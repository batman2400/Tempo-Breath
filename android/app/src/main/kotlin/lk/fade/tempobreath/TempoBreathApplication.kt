package lk.fade.tempobreath

import android.app.Application
import lk.fade.tempobreath.app.AppContainer

class TempoBreathApplication : Application() {

    @Volatile
    private var overrideContainer: AppContainer? = null

    private val defaultContainer: AppContainer by lazy {
        AppContainer(appContext = applicationContext)
    }

    val container: AppContainer
        get() = overrideContainer ?: defaultContainer

    /** Replaces the container in instrumentation tests for deterministic virtual-time walkthroughs. */
    fun setTestContainer(testContainer: AppContainer?) {
        overrideContainer = testContainer
    }
}
