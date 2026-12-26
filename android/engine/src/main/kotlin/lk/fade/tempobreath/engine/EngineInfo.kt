package lk.fade.tempobreath.engine

/**
 * Minimal Phase 0 metadata proving the pure Kotlin/JVM :engine module builds
 * and links cleanly into :app with zero Android framework dependencies.
 */
object EngineInfo {
    const val DESIGN_VERSION: String = "v1"
    const val OFFLINE_ONLY: Boolean = true
}
