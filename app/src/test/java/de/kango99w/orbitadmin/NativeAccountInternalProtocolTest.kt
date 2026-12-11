package de.kango99w.orbitadmin
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NativeAccountInternalProtocolTest {
    private val p=NativeAccountInternalProtocol
    private fun envelope()=JSONObject().put("kind","orbit_account_internal")
    @Test fun exactOperationAndScope(){
        assertEquals(21,p.ops.size)
        for(op in p.ops){
            assertEquals(op,p.operation(p.prefix+op))
            assertNull(p.operation(p.prefix+op+"?account=b"))
            assertNull(p.operation(p.prefix+op+"/"))
        }
        assertTrue("friends-match" in p.writes)
        assertTrue("send" in p.writes)
        assertFalse("friends-list" in p.writes)
        assertNull(p.operation("/api/admin/internal-mail/send"))
        assertNull(p.operation(p.prefix+"external"))
    }
    @Test fun privacyAndUnknownReceipt(){
        val card=JSONObject().put("token","token-001").put("nickname","Alice").put("bio","text")
            .put("gender","undisclosed").put("topics",3).put("state","pending").put("incoming",true)
        assertNotNull(p.friend(card,true))
        assertNull(p.friend(JSONObject(card.toString()).put("address","a@example.test"),true))
        assertNotNull(p.friend(JSONObject(card.toString()).put("state","accepted").put("address","a@example.test"),true))
        val r=envelope().put("status","stored_internal").put("id","id-01").put("created_at",1000).put("expires_at",2000).put("replayed",false)
        assertTrue(p.receipt("send",r))
        assertFalse(p.receipt("send",JSONObject(r.toString()).put("kind","orbit_internal")))
        assertFalse(p.receipt("send",JSONObject(r.toString()).put("replayed","false")))
        assertFalse(p.receipt("send",envelope().put("status","stored_internal")))
        assertTrue(p.receipt("friends-match",envelope().put("match",JSONObject.NULL)))
        assertFalse(p.receipt("friends-match",envelope()))
    }
    @Test fun cursorAndDuplicateMailboxContracts(){
        val row=envelope().put("id","message-1").put("from","b@example.test").put("to","a@example.test")
            .put("subject","Hi").put("created_at",1000).put("expires_at",2000)
        val page=envelope().put("items",JSONArray().put(row)).put("partial",true)
            .put("next_cursor",JSONObject().put("before_id","message-1").put("before_created_at",1000))
        assertNotNull(p.page(page))
        assertNull(p.page(JSONObject(page.toString()).put("next_cursor",JSONObject().put("before_id","other").put("before_created_at",1000))))
        val box=JSONObject().put("id","box-a").put("address","a@example.test")
        assertNull(p.boxes(envelope().put("items",JSONArray().put(box).put(box)).put("partial",false)))
        assertNull(p.boxes(envelope().put("items",JSONArray().put(box)).put("partial",true)))
    }
}
