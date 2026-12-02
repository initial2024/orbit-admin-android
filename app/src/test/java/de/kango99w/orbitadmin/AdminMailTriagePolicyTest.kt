package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test

class AdminMailTriagePolicyTest {
    private val box="aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
    private val other="bbbbbbbb-bbbb-cccc-dddd-eeeeeeeeeeee"
    private val id="cccccccc-bbbb-cccc-dddd-eeeeeeeeeeee"
    @Test fun manualSpamIsMailboxScopedAndReversible(){
        val empty=AdminMailTriage()
        val marked=empty.mark(box,id,true)!!
        assertTrue(marked.isSpam(box,id,"Example <sender@example.com>"))
        assertFalse(marked.isSpam(other,id,"sender@example.com"))
        assertEquals(empty,marked.mark(box,id,false))
        assertNull(empty.mark("../invalid",id,true))
    }
    @Test fun senderBlockIsExactAndDoesNotEraseManualMark(){
        val marked=AdminMailTriage().mark(box,id,true)!!
        val blocked=marked.block("Example <Sender@example.com>",true)!!
        assertTrue(blocked.isSpam(other,id,"sender@example.com"))
        assertFalse(blocked.isSpam(other,id,"different@example.com"))
        assertFalse(blocked.isSpam(other,id,"sender@example.net"))
        assertEquals(marked,blocked.block("sender@example.com",false))
        assertNull(marked.block("first@example.com,second@example.com",true))
    }
}
