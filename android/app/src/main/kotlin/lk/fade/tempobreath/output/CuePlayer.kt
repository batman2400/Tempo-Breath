package lk.fade.tempobreath.output

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import lk.fade.tempobreath.R
import lk.fade.tempobreath.engine.cues.CueDeadlineQueue
import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.Cue
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.EngineConfig
import lk.fade.tempobreath.engine.model.GymConfig
import lk.fade.tempobreath.engine.model.Phase
import lk.fade.tempobreath.engine.output.CueOutput
import lk.fade.tempobreath.engine.time.MonotonicClock

/** Readiness snapshot for audio and haptic output channels (ui-ux.md S03 & S07). */
data class OutputReadiness(
    val audioReady: Boolean = false,
    val hapticAvailable: Boolean = false,
    val audioRouteLabel: String = "Phone speaker",
    val isAudioMuted: Boolean = false,
    val isPreviewPlaying: Boolean = false,
) {
    fun isChannelSupported(channel: CueChannel): Boolean = when (channel) {
        CueChannel.AUDIO -> audioReady
        CueChannel.HAPTIC -> hapticAvailable
        CueChannel.BOTH -> audioReady && hapticAvailable
    }
}

/**
 * Android SoundPool + Vibrator cue player implementing [CueOutput] with a monotonic deadline queue.
 *
 * Guarantees (architecture.md & implementation.md):
 * - Preloads short local In / Out spoken cues and tracks load completion before Start.
 * - Uses SoundPool with separate stream tracking and transient ducking audio focus.
 * - Uses distinct tactile patterns: Inhale = 90 ms pulse; Exhale = 55 ms, 60 ms gap, 55 ms.
 * - Drops commands over 80 ms late at dispatch.
 * - Cancels pending jobs, active audio streams, vibration, and focus immediately on [cancelAll].
 * - Provides one-cycle 120 spm preview cancelled automatically before Start.
 */
class CuePlayer(
    context: Context?,
    private val monotonicClock: MonotonicClock,
    private val config: EngineConfig = EngineConfig(),
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val onAudioFocusLost: () -> Unit = {},
) : CueOutput {

    private val audioManager: AudioManager? =
        context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val vibrator: Vibrator? = resolveVibrator(context)
    private val hasVibrator: Boolean = vibrator?.hasVibrator() == true

    private val soundPool: SoundPool?
    private var inSoundId: Int = 0
    private var outSoundId: Int = 0
    private var lowerSoundId: Int = 0
    private var liftSoundId: Int = 0
    private var inLoaded: Boolean = false
    private var outLoaded: Boolean = false
    private var lowerLoaded: Boolean = false
    private var liftLoaded: Boolean = false
    private var activeStreamId: Int = 0

    private val deadlineQueue = CueDeadlineQueue(config)
    private val queueLock = Any()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private var schedulerJob: Job? = null
    private var focusAbandonJob: Job? = null
    private var previewJob: Job? = null
    private var activeFocusRequest: AudioFocusRequest? = null

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            -> {
                stopPlaybackImmediately()
                onAudioFocusLost()
            }
        }
    }

    private val _readiness = MutableStateFlow(
        OutputReadiness(
            audioReady = false,
            hapticAvailable = hasVibrator,
            audioRouteLabel = detectAudioRouteLabel(),
            isAudioMuted = isMediaMuted(),
            isPreviewPlaying = false,
        ),
    )
    val readiness: StateFlow<OutputReadiness> = _readiness.asStateFlow()

    init {
        if (context != null) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val pool = SoundPool.Builder()
                .setMaxStreams(2)
                .setAudioAttributes(attrs)
                .build()
            pool.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    if (sampleId == inSoundId) inLoaded = true
                    if (sampleId == outSoundId) outLoaded = true
                    if (sampleId == lowerSoundId) lowerLoaded = true
                    if (sampleId == liftSoundId) liftLoaded = true
                    refreshReadiness()
                }
            }
            inSoundId = pool.load(context, R.raw.cue_in, 1)
            outSoundId = pool.load(context, R.raw.cue_out, 1)
            lowerSoundId = pool.load(context, R.raw.cue_lower, 1)
            liftSoundId = pool.load(context, R.raw.cue_lift, 1)
            soundPool = pool
        } else {
            soundPool = null
        }
    }

    fun refreshReadiness() {
        _readiness.value = _readiness.value.copy(
            audioReady = inLoaded && outLoaded && lowerLoaded && liftLoaded,
            hapticAvailable = hasVibrator,
            audioRouteLabel = detectAudioRouteLabel(),
            isAudioMuted = isMediaMuted(),
        )
    }

    override fun enqueue(cue: Cue, channel: CueChannel) {
        stopPreview()
        val nowNs = monotonicClock.nowNs()
        val accepted = synchronized(queueLock) {
            deadlineQueue.enqueue(cue = cue, channel = channel, nowNs = nowNs)
        }
        if (accepted) {
            scheduleNextWakeup()
        }
    }

    override fun cancelAll(sessionId: String, newGeneration: Long) {
        stopPreview()
        synchronized(queueLock) {
            deadlineQueue.cancelAll(sessionId, newGeneration)
        }
        schedulerJob?.cancel()
        schedulerJob = null
        stopPlaybackImmediately()
    }

    /** Plays a single example cycle at 120 steps/min (500 ms per step), labelled "Sample pace". */
    fun startPreview(ratio: BreathingRatio, channel: CueChannel) {
        stopPreview()
        refreshReadiness()
        _readiness.value = _readiness.value.copy(isPreviewPlaying = true)
        val stepPeriodMs = 500L // 120 steps/min
        previewJob = scope.launch {
            try {
                playNow(Phase.INHALE, channel)
                delay(ratio.inhaleSteps * stepPeriodMs)
                playNow(Phase.EXHALE, channel)
                delay(ratio.exhaleSteps * stepPeriodMs)
            } finally {
                _readiness.value = _readiness.value.copy(isPreviewPlaying = false)
            }
        }
    }

    /** Plays one Gym interval preview (Lower -> Lift) using breath cues only if Moderate opt-in is enabled. */
    fun startGymPreview(gymConfig: GymConfig, channel: CueChannel) {
        stopPreview()
        refreshReadiness()
        _readiness.value = _readiness.value.copy(isPreviewPlaying = true)
        val firstPhase = if (gymConfig.breathingEnabled) Phase.INHALE else Phase.LOWER
        val secondPhase = if (gymConfig.breathingEnabled) Phase.EXHALE else Phase.LIFT
        previewJob = scope.launch {
            try {
                playNow(firstPhase, channel)
                delay(gymConfig.lowerSeconds * 1_000L)
                playNow(secondPhase, channel)
                delay(gymConfig.liftSeconds * 1_000L)
            } finally {
                _readiness.value = _readiness.value.copy(isPreviewPlaying = false)
            }
        }
    }

    /** Plays one Recovery preview cycle (4 s Inhale -> 6 s Exhale). */
    fun startRecoveryPreview(channel: CueChannel) {
        stopPreview()
        refreshReadiness()
        _readiness.value = _readiness.value.copy(isPreviewPlaying = true)
        previewJob = scope.launch {
            try {
                playNow(Phase.INHALE, channel)
                delay(4_000L)
                playNow(Phase.EXHALE, channel)
                delay(6_000L)
            } finally {
                _readiness.value = _readiness.value.copy(isPreviewPlaying = false)
            }
        }
    }

    fun stopPreview() {
        previewJob?.cancel()
        previewJob = null
        if (_readiness.value.isPreviewPlaying) {
            stopPlaybackImmediately()
            _readiness.value = _readiness.value.copy(isPreviewPlaying = false)
        }
    }

    fun release() {
        stopPreview()
        schedulerJob?.cancel()
        schedulerJob = null
        stopPlaybackImmediately()
        soundPool?.release()
    }

    private fun scheduleNextWakeup() {
        schedulerJob?.cancel()
        schedulerJob = scope.launch {
            while (true) {
                val nextDeadlineNs = synchronized(queueLock) { deadlineQueue.nextDeadlineNs() } ?: break
                val waitNs = nextDeadlineNs - monotonicClock.nowNs()
                if (waitNs > 2_000_000L) {
                    val waitMs = (waitNs + 999_999L) / 1_000_000L
                    delay(waitMs)
                }
                // Include 2 ms early-wakeup tolerance so ceiling delay never spin-loops
                val poll = synchronized(queueLock) {
                    deadlineQueue.pollDue(monotonicClock.nowNs() + 2_000_000L)
                }
                for (due in poll.readyToPlay) {
                    playNow(due.cue.phase, due.channel)
                }
            }
        }
    }

    private fun playNow(phase: Phase, channel: CueChannel) {
        if (channel == CueChannel.AUDIO || channel == CueChannel.BOTH) {
            playAudioCue(phase)
        }
        if (channel == CueChannel.HAPTIC || channel == CueChannel.BOTH) {
            playHapticCue(phase)
        }
    }

    private fun playAudioCue(phase: Phase) {
        val pool = soundPool ?: return
        if (!inLoaded || !outLoaded || !lowerLoaded || !liftLoaded) return
        val soundId = when (phase) {
            Phase.INHALE -> inSoundId
            Phase.EXHALE -> outSoundId
            Phase.LOWER -> lowerSoundId
            Phase.LIFT -> liftSoundId
        }
        if (soundId == 0) return

        val granted = requestTransientAudioFocus()
        if (!granted) return

        if (activeStreamId != 0) {
            pool.stop(activeStreamId)
        }
        activeStreamId = pool.play(soundId, 1.0f, 1.0f, 1, 0, 1.0f)

        // Abandon transient focus promptly after the short spoken cue completes
        focusAbandonJob?.cancel()
        focusAbandonJob = scope.launch {
            delay(320L)
            abandonAudioFocus()
        }
    }

    private fun playHapticCue(phase: Phase) {
        val vib = vibrator ?: return
        if (!hasVibrator) return
        vib.cancel()
        val effect = when (phase) {
            // ui-ux.md: Inhale = one 90 ms pulse
            Phase.INHALE -> VibrationEffect.createOneShot(90L, VibrationEffect.DEFAULT_AMPLITUDE)
            // ui-ux.md: Exhale = two 55 ms pulses with 60 ms gap
            Phase.EXHALE -> VibrationEffect.createWaveform(longArrayOf(0L, 55L, 60L, 55L), -1)
            Phase.LOWER -> VibrationEffect.createOneShot(60L, VibrationEffect.DEFAULT_AMPLITUDE)
            Phase.LIFT -> VibrationEffect.createOneShot(110L, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        vib.vibrate(effect)
    }

    private fun stopPlaybackImmediately() {
        focusAbandonJob?.cancel()
        focusAbandonJob = null
        if (activeStreamId != 0) {
            soundPool?.stop(activeStreamId)
            activeStreamId = 0
        }
        vibrator?.cancel()
        abandonAudioFocus()
    }

    private fun requestTransientAudioFocus(): Boolean {
        val manager = audioManager ?: return true
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(focusChangeListener)
            .build()
        activeFocusRequest = request
        val result = manager.requestAudioFocus(request)
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        val manager = audioManager ?: return
        val req = activeFocusRequest ?: return
        manager.abandonAudioFocusRequest(req)
        activeFocusRequest = null
    }

    private fun detectAudioRouteLabel(): String {
        val manager = audioManager ?: return "Phone speaker"
        val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val hasBluetooth = outputs.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
        }
        if (hasBluetooth) return "Bluetooth audio"

        val hasWired = outputs.any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        if (hasWired) return "Wired headphones"

        return "Phone speaker"
    }

    private fun isMediaMuted(): Boolean {
        val manager = audioManager ?: return false
        return manager.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
    }

    companion object {
        private fun resolveVibrator(context: Context?): Vibrator? {
            if (context == null) return null
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }
    }
}
