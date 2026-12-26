package lk.fade.tempobreath.session

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import lk.fade.tempobreath.MainActivity
import lk.fade.tempobreath.R
import lk.fade.tempobreath.TempoBreathApplication
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.SessionState

/** Abstraction allowing tests to bypass Android foreground service startup. */
interface LiveRunServiceBridge {
    fun startLiveTracking(sessionId: SessionId): Boolean
    fun stopLiveTracking()
}

object NoOpRunServiceBridge : LiveRunServiceBridge {
    override fun startLiveTracking(sessionId: SessionId): Boolean = true
    override fun stopLiveTracking() = Unit
}

class AndroidRunServiceBridge(
    private val context: Context,
) : LiveRunServiceBridge {

    override fun startLiveTracking(sessionId: SessionId): Boolean {
        return try {
            val intent = Intent(context, RunService::class.java).apply {
                action = RunService.ACTION_START
                putExtra(RunService.EXTRA_SESSION_ID, sessionId.value)
            }
            ContextCompat.startForegroundService(context, intent)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalStateException) {
            false
        }
    }

    override fun stopLiveTracking() {
        val intent = Intent(context, RunService::class.java).apply {
            action = RunService.ACTION_STOP_FOREGROUND
        }
        runCatching { context.stopService(intent) }
    }
}

/**
 * Single non-sticky health foreground service for live Run/Walk tracking with the screen locked.
 *
 * Contracts (implementation.md Android integration checklist):
 * - Non-exported, foregroundServiceType="health", START_NOT_STICKY.
 * - Immediately posts its foreground notification on ACTION_START.
 * - Delivers explicit, immutable session-scoped Pause and Finish actions through SessionController.
 * - Keeps Full cues disabled/omitted until Phase 4 Ghost Cue fading exists.
 * - Listens for ACTION_AUDIO_BECOMING_NOISY (headset unplug) -> cancels cues & pauses for explicit resume.
 * - Uses a bounded partial wake lock ONLY when accelerometer is non-wake-up, always released on pause/stop/error.
 */
class RunService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateObserverJob: Job? = null
    private var wakeLockRenewJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var noisyReceiverRegistered: Boolean = false
    private var activeSessionId: SessionId? = null

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != AudioManager.ACTION_AUDIO_BECOMING_NOISY) return
            val id = activeSessionId ?: return
            val container = (application as TempoBreathApplication).container
            serviceScope.launch {
                container.cuePlayer?.refreshReadiness()
                container.sessionController.pauseForSession(id, PauseReason.ROUTE_LOST)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = (application as TempoBreathApplication).container
        val action = intent?.action
        val extraId = intent?.getStringExtra(EXTRA_SESSION_ID)?.takeIf { it.isNotBlank() }?.let(::SessionId)

        when (action) {
            ACTION_START -> {
                val targetId = extraId ?: container.sessionController.state.value.sessionId
                if (targetId == null) {
                    stopForegroundAndSelf()
                    return START_NOT_STICKY
                }
                activeSessionId = targetId
                ensureNotificationChannel()
                val initialNotification = buildNotification(container.sessionController.state.value, targetId)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        ServiceCompat.startForeground(
                            this,
                            NOTIFICATION_ID,
                            initialNotification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH,
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, initialNotification)
                    }
                } catch (_: SecurityException) {
                    stopForegroundAndSelf()
                    return START_NOT_STICKY
                }

                registerNoisyReceiverIfNeeded()
                // Hold bounded partial wake lock during active live Run/Walk so screen-off
                // pocket sensor callbacks and CuePlayer deadlines never stall in CPU sleep.
                acquireBoundedWakeLock()
                observeSessionState(targetId)
            }

            ACTION_PAUSE -> {
                if (extraId != null) {
                    serviceScope.launch {
                        container.sessionController.pauseForSession(extraId, PauseReason.USER_PAUSED)
                    }
                }
            }

            ACTION_FULL_CUES -> {
                if (extraId != null) {
                    serviceScope.launch {
                        container.sessionController.requestFullCuesForSession(extraId)
                    }
                }
            }

            ACTION_FINISH -> {
                if (extraId != null) {
                    serviceScope.launch {
                        container.sessionController.finishForSession(extraId)
                    }
                }
            }

            ACTION_STOP_FOREGROUND -> {
                stopForegroundAndSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun observeSessionState(expectedSessionId: SessionId) {
        stateObserverJob?.cancel()
        val container = (application as TempoBreathApplication).container
        stateObserverJob = serviceScope.launch {
            container.sessionController.state.collect { state ->
                val stillActive = state.sessionId == expectedSessionId &&
                    (state.phase == LifecyclePhase.PREPARING ||
                        state.phase == LifecyclePhase.FINDING ||
                        state.phase == LifecyclePhase.GUIDING)
                if (!stillActive) {
                    stopForegroundAndSelf()
                    return@collect
                }
                val manager = getSystemService(NotificationManager::class.java)
                manager?.notify(NOTIFICATION_ID, buildNotification(state, expectedSessionId))
            }
        }
    }

    private fun buildNotification(
        state: SessionState,
        sessionId: SessionId,
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val pauseIntent = Intent(this, RunService::class.java).apply {
            action = ACTION_PAUSE
            putExtra(EXTRA_SESSION_ID, sessionId.value)
        }
        val pausePendingIntent = PendingIntent.getService(
            this,
            REQ_PAUSE,
            pauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val fullCuesIntent = Intent(this, RunService::class.java).apply {
            action = ACTION_FULL_CUES
            putExtra(EXTRA_SESSION_ID, sessionId.value)
        }
        val fullCuesPendingIntent = PendingIntent.getService(
            this,
            REQ_FULL_CUES,
            fullCuesIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val finishIntent = Intent(this, RunService::class.java).apply {
            action = ACTION_FINISH
            putExtra(EXTRA_SESSION_ID, sessionId.value)
        }
        val finishPendingIntent = PendingIntent.getService(
            this,
            REQ_FINISH,
            finishIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val statusText = when {
            state.phase == LifecyclePhase.GUIDING && state.currentCadenceSpm != null -> {
                val cueMode = if (state.ghostFadingEnabled) {
                    if (state.isQuietCycle) "Quiet · ${state.ghostDensity.label}" else state.ghostDensity.label
                } else {
                    "Full cues"
                }
                "${state.currentCadenceSpm} steps/min · ${state.activeRatio.label} · $cueMode"
            }

            state.phase == LifecyclePhase.FINDING && state.lastSignalLossReason != null ->
                "Steps unclear · Cues are off"

            else -> "Finding your rhythm · ${state.activeRatio.label}"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_tempobreath)
            .setContentTitle("TempoBreath · Run/Walk")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setContentIntent(contentPendingIntent)
            .addAction(0, "Pause", pausePendingIntent)

        if (state.ghostFadingEnabled) {
            builder.addAction(0, "Full cues", fullCuesPendingIntent)
        }

        return builder
            .addAction(0, "Finish", finishPendingIntent)
            .build()
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Active Run/Walk tracking",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Ongoing workout status with Pause and Finish controls"
                setSound(null, null)
                enableVibration(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun registerNoisyReceiverIfNeeded() {
        if (noisyReceiverRegistered) return
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        ContextCompat.registerReceiver(
            this,
            becomingNoisyReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        noisyReceiverRegistered = true
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        runCatching { unregisterReceiver(becomingNoisyReceiver) }
        noisyReceiverRegistered = false
    }

    private fun acquireBoundedWakeLock() {
        releaseWakeLock()
        val pm = getSystemService(PowerManager::class.java) ?: return
        val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
            setReferenceCounted(false)
            acquire(WAKE_LOCK_TIMEOUT_MS)
        }
        wakeLock = lock
        wakeLockRenewJob = serviceScope.launch {
            while (isActive) {
                delay(WAKE_LOCK_RENEW_MS)
                if (activeSessionId != null && wakeLock != null) {
                    wakeLock?.acquire(WAKE_LOCK_TIMEOUT_MS)
                }
            }
        }
    }

    private fun releaseWakeLock() {
        wakeLockRenewJob?.cancel()
        wakeLockRenewJob = null
        wakeLock?.let { lock ->
            if (lock.isHeld) {
                runCatching { lock.release() }
            }
        }
        wakeLock = null
    }

    private fun stopForegroundAndSelf() {
        activeSessionId = null
        stateObserverJob?.cancel()
        stateObserverJob = null
        unregisterNoisyReceiver()
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        unregisterNoisyReceiver()
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "tempobreath_live_session"
        const val NOTIFICATION_ID = 1004
        const val ACTION_START = "lk.fade.tempobreath.action.START_LIVE"
        const val ACTION_PAUSE = "lk.fade.tempobreath.action.PAUSE"
        const val ACTION_FULL_CUES = "lk.fade.tempobreath.action.FULL_CUES"
        const val ACTION_FINISH = "lk.fade.tempobreath.action.FINISH"
        const val ACTION_STOP_FOREGROUND = "lk.fade.tempobreath.action.STOP_FOREGROUND"
        const val EXTRA_SESSION_ID = "extra_session_id"

        private const val REQ_OPEN = 10
        private const val REQ_PAUSE = 11
        private const val REQ_FINISH = 12
        private const val REQ_FULL_CUES = 13
        private const val WAKE_LOCK_TAG = "TempoBreath:LiveRunTracking"
        private const val WAKE_LOCK_TIMEOUT_MS = 10 * 60 * 1_000L
        private const val WAKE_LOCK_RENEW_MS = 8 * 60 * 1_000L
    }
}
