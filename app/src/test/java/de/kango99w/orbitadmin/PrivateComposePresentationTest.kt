package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test

class PrivateComposePresentationTest {
    @Test fun recipientCountsMatchComposerSeparators(){
        assertEquals(3,PrivateComposePresentation.recipientCount("a@b.test; b@b.test,\nc@b.test"))
        assertEquals(0,PrivateComposePresentation.recipientCount(" , ; "))
    }
    @Test fun exactRecipientReviewAndScheduleValidation(){
        assertEquals("a@b.test\nb@b.test",PrivateComposePresentation.recipientSummary(" a@b.test; b@b.test, "))
        val now=java.time.Instant.parse("2026-12-02T00:00:00Z").toEpochMilli()
        assertNull(PrivateComposePresentation.scheduleError("",true,now))
        assertNull(PrivateComposePresentation.scheduleError("2026-12-02T00:01:00Z",false,now))
        assertNotNull(PrivateComposePresentation.scheduleError("2026-12-02T00:00:59Z",false,now))
        assertNotNull(PrivateComposePresentation.scheduleError("2026-12-02T00:01:00Z",true,now))
        assertNotNull(PrivateComposePresentation.scheduleError("invalid",false,now))
    }
    @Test fun attachmentMetadataNeverPretendsUnknownSizeIsZero(){
        assertTrue(PrivateComposePresentation.attachments(listOf(-1)).contains("待核实"))
        assertTrue(PrivateComposePresentation.attachments(listOf(3L*1048576,3L*1048576)).contains("超过"))
        assertTrue(PrivateComposePresentation.attachments(listOf(1048576L)).contains("1.00 MiB"))
    }
}
