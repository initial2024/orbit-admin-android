package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test

class PrivateComposePresentationTest {
    @Test fun recipientCountsMatchComposerSeparators(){
        assertEquals(3,PrivateComposePresentation.recipientCount("a@b.test; b@b.test,\nc@b.test"))
        assertEquals(0,PrivateComposePresentation.recipientCount(" , ; "))
    }
    @Test fun attachmentMetadataNeverPretendsUnknownSizeIsZero(){
        assertTrue(PrivateComposePresentation.attachments(listOf(-1)).contains("待核实"))
        assertTrue(PrivateComposePresentation.attachments(listOf(3L*1048576,3L*1048576)).contains("超过"))
        assertTrue(PrivateComposePresentation.attachments(listOf(1048576L)).contains("1.00 MiB"))
    }
}
