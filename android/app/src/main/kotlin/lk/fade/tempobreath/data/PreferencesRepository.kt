package lk.fade.tempobreath.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.CueChannel

/**
 * User preferences stored in DataStore (architecture.md#storage-and-lifecycle).
 * Deliberately excludes gym effort consent (never persisted across sessions).
 */
data class UserPreferences(
    val defaultRatio: BreathingRatio = BreathingRatio.THREE_TWO,
    val defaultCueChannel: CueChannel = CueChannel.BOTH,
    val defaultGhostCueEnabled: Boolean = true,
    val reducedMotion: Boolean = false,
    val onboardingCompleted: Boolean = false,
)

interface PreferencesStore {
    val preferences: Flow<UserPreferences>
    suspend fun setDefaultRatio(ratio: BreathingRatio)
    suspend fun setDefaultCueChannel(channel: CueChannel)
    suspend fun setDefaultGhostCueEnabled(enabled: Boolean)
    suspend fun setReducedMotion(enabled: Boolean)
    suspend fun setOnboardingCompleted(completed: Boolean)
}

class InMemoryPreferencesStore(
    initial: UserPreferences = UserPreferences(),
) : PreferencesStore {
    private val state = MutableStateFlow(initial)
    override val preferences: Flow<UserPreferences> = state.asStateFlow()

    override suspend fun setDefaultRatio(ratio: BreathingRatio) {
        state.value = state.value.copy(defaultRatio = ratio)
    }

    override suspend fun setDefaultCueChannel(channel: CueChannel) {
        state.value = state.value.copy(defaultCueChannel = channel)
    }

    override suspend fun setDefaultGhostCueEnabled(enabled: Boolean) {
        state.value = state.value.copy(defaultGhostCueEnabled = enabled)
    }

    override suspend fun setReducedMotion(enabled: Boolean) {
        state.value = state.value.copy(reducedMotion = enabled)
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        state.value = state.value.copy(onboardingCompleted = completed)
    }
}

private val Context.tempoBreathDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "tempobreath_preferences",
)

class DataStorePreferencesRepository(
    context: Context,
) : PreferencesStore {

    private val dataStore = context.applicationContext.tempoBreathDataStore

    override val preferences: Flow<UserPreferences> = dataStore.data.map { prefs ->
        val ratioLabel = prefs[KEY_RATIO]
        val ratio = BreathingRatio.entries.firstOrNull { it.label == ratioLabel }
            ?: BreathingRatio.THREE_TWO
        val channelName = prefs[KEY_CUE_CHANNEL]
        val channel = channelName?.let { runCatching { CueChannel.valueOf(it) }.getOrNull() }
            ?: CueChannel.BOTH
        UserPreferences(
            defaultRatio = ratio,
            defaultCueChannel = channel,
            defaultGhostCueEnabled = prefs[KEY_GHOST_CUE] ?: true,
            reducedMotion = prefs[KEY_REDUCED_MOTION] ?: false,
            onboardingCompleted = prefs[KEY_ONBOARDING] ?: false,
        )
    }

    override suspend fun setDefaultRatio(ratio: BreathingRatio) {
        dataStore.edit { it[KEY_RATIO] = ratio.label }
    }

    override suspend fun setDefaultCueChannel(channel: CueChannel) {
        dataStore.edit { it[KEY_CUE_CHANNEL] = channel.name }
    }

    override suspend fun setDefaultGhostCueEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_GHOST_CUE] = enabled }
    }

    override suspend fun setReducedMotion(enabled: Boolean) {
        dataStore.edit { it[KEY_REDUCED_MOTION] = enabled }
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { it[KEY_ONBOARDING] = completed }
    }

    companion object {
        private val KEY_RATIO = stringPreferencesKey("default_ratio")
        private val KEY_CUE_CHANNEL = stringPreferencesKey("default_cue_channel")
        private val KEY_GHOST_CUE = booleanPreferencesKey("default_ghost_cue")
        private val KEY_REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        private val KEY_ONBOARDING = booleanPreferencesKey("onboarding_completed")
    }
}
