package lk.fade.tempobreath.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineInfoTest {

    @Test
    fun engineMetadataMatchesPhase0Contract() {
        assertEquals("v1", EngineInfo.DESIGN_VERSION)
        assertTrue(EngineInfo.OFFLINE_ONLY)
    }
}
