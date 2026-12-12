package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test

class ResultCadenceTest {
    @Test fun unrelatedBusyEventsDoNotRestartLongerRefresh() {
        val cadence=ResultCadence(10L)
        assertEquals(60_000L,cadence.remaining(60_010L,120_000L))
        assertEquals(0L,cadence.remaining(120_011L,120_000L))
        cadence.sent(480_000L)
        assertEquals(120_000L,cadence.remaining(480_000L,120_000L))
        assertEquals(239_999L,cadence.remaining(480_001L,240_000L))
        assertEquals(240_000L,cadence.remaining(0L,240_000L))
    }

    @Test fun onlySameBoundDeviceCanContinue() {
        assertFalse(samePersonalBinding(null,null))
        assertFalse(samePersonalBinding("",""))
        assertFalse(samePersonalBinding("personal",null))
        assertFalse(samePersonalBinding("personal","other"))
        assertTrue(samePersonalBinding("personal","personal"))
    }
}
