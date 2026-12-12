package de.kango99w.orbitadmin
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NativeAccountInternalProtocolTest {
    private val p=NativeAccountInternalProtocol
    private fun envelope()=JSONObject().put("kind","orbit_account_internal")
    @Test fun exactOperationAndScope(){
        assertEquals(23,p.ops.size)
        assertTrue("appeal-submit" in p.writes)
        assertFalse("appeals-list" in p.writes)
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
    @Test fun reportUsageIsOptionalAndBoundedByBaseNotRestrictedLimit(){
        val q=envelope().put("daily_limit",10).put("effective_daily_limit",10)
            .put("minute_limit",1).put("daily_used",0).put("minute_used",0)
            .put("resend_used",0).put("retention_days",3).put("reset_at",1000)
            .put("report_daily_limit",1)
        assertNotNull(p.quota(q))
        assertNull(p.quota(q)?.reportUsed)
        assertEquals(2,p.quota(JSONObject(q.toString()).put("report_daily_used",2))?.reportUsed)
        for(bad in listOf(-1,6,1.5,"1"))assertNull(p.quota(JSONObject(q.toString()).put("report_daily_used",bad)))
        assertNull(p.quota(JSONObject(q.toString()).apply{remove("report_daily_limit");put("report_daily_used",1)}))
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
    @Test fun appealDoesNotAcceptUnknownOutcomeOrFalseSuccess(){
        val a=JSONObject().put("id","appeal-id").put("state","pending")
            .put("outcome",JSONObject.NULL).put("submitted_at",1200).put("reviewed_at",JSONObject.NULL)
        val c=JSONObject().put("case_id","report-case").put("reason","internal_abuse")
            .put("decided_at",1100).put("corrected_at",JSONObject.NULL).put("eligible",false).put("appeal",a)
        val j=envelope().put("case",c).put("replayed",false)
        assertTrue(p.receipt("appeal-submit",j))
        assertNotNull(p.appeals(envelope().put("items",JSONArray().put(c)).put("next",JSONObject.NULL)))
        a.put("state","accepted").put("outcome","review_error").put("reviewed_at",1300)
        assertFalse(p.receipt("appeal-submit",j))
        c.put("corrected_at",1300)
        assertTrue(p.receipt("appeal-submit",j))
        a.put("outcome","unverified")
        assertFalse(p.receipt("appeal-submit",j))
    }
}
