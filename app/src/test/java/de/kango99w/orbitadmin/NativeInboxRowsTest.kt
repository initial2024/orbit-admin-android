package de.kango99w.orbitadmin

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class NativeInboxRowsTest {
    private val box="""{"id":"box","address":"mail@example.test","protected":false,"account_owned":true}"""
    private val mail="""{"id":"m1","sender":"Sender","subject":"Hello","received_at":1800000000000}"""
    @Test fun realEmptyAndProtectedMailboxAreDistinguishedFromInvalidRows() {
        assertEquals(emptyList<NativeMailboxRow>(),NativeInboxRows.mailboxes(JSONArray("[]")))
        assertEquals(false,NativeInboxRows.mailboxes(JSONArray("[$box]"))!!.single().isProtected)
        assertEquals(true,NativeInboxRows.mailboxes(JSONArray("[${box.replace("false","true")}]"))!!.single().isProtected)
        assertNull(NativeInboxRows.mailboxes(JSONArray("[$box,$box]")))
        assertNull(NativeInboxRows.mailboxes(JSONArray("[${box.replace("false","0")}]")))
        assertNull(NativeInboxRows.mailboxes(JSONArray("[${box.replace("\"box\"","123")}]")))
    }
    @Test fun malformedAndDuplicateMessagesCannotAuthorizeDetail() {
        fun parse(raw:String)=NativeInboxRows.messages(JSONArray(raw)){it.toString()}
        assertEquals("1800000000000",parse("[$mail]")!!.single().receivedAt)
        assertEquals(emptyList<NativeMailRow>(),parse("[]"))
        assertNull(parse("[$mail,$mail]"))
        assertNull(parse("[${mail.replace("1800000000000","\"1800000000000\"")}]"))
        assertNull(parse("[${mail.replace("1800000000000","1800000000000.5")}]"))
        assertNull(parse("[${mail.replace("\"Hello\"","false")}]"))
    }
}
