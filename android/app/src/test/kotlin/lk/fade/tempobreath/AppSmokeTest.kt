package lk.fade.tempobreath

import lk.fade.tempobreath.engine.EngineInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSmokeTest {

    @Test
    fun appLinksToEngineModule() {
        assertEquals("v1", EngineInfo.DESIGN_VERSION)
        assertTrue(EngineInfo.OFFLINE_ONLY)
    }
}
