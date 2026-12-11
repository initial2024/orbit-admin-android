package de.kango99w.orbitadmin

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NativeModerationFeedbackTest {
    private fun report(status:String,review:String?=null)=JSONObject().put("kind","orbit_account_internal").put("status",status).apply{if(review!=null)put("review",review)}
    @Test fun reportFeedbackNeverTreatsAnAllegationAsConfirmed(){
        val p=NativeAccountInternalProtocol
        assertEquals("举报已记录；证据尚不足，不自动处罚。",p.reportFeedback(report("report_recorded","unconfirmed")))
        assertEquals("举报已记录；服务器确认重复群发证据。",p.reportFeedback(report("report_recorded","confirmed_bulk_pattern")))
        assertEquals("该邮件已举报，不重复计入。",p.reportFeedback(report("already_reported")))
        assertEquals("举报已记录；审核结果尚未提供。",p.reportFeedback(report("report_recorded")))
        assertFalse(p.receipt("report",report("report_recorded","unknown_verdict")))
        assertFalse(p.receipt("report",report("confirmed_abuse")))
    }
    @Test fun reportQuotaAndPolicyMustAgree(){
        val j=JSONObject("""{"kind":"orbit_account_internal","daily_limit":10,"effective_daily_limit":3,"minute_limit":1,"daily_used":0,"minute_used":0,"resend_used":0,"retention_days":3,"reset_at":1797033600000,"report_daily_limit":1,"sender_policy":{"policy_version":1,"confirmed_count":1,"warning":true,"restricted_until":1797033600000,"daily_limit":3},"reporter_policy":{"policy_version":1,"confirmed_count":2,"warning":false,"restricted_until":1797033600000,"daily_limit":1}}""")
        val q=NativeAccountInternalProtocol.quota(j)!!
        assertEquals(1,q.reports)
        assertEquals(3,q.senderPolicy!!.limit)
        assertTrue(q.senderPolicy!!.warning)
        assertEquals(2,q.reporterPolicy!!.count)
        assertNull(NativeAccountInternalProtocol.quota(JSONObject(j.toString()).put("report_daily_limit",5)))
        assertNull(NativeAccountInternalProtocol.quota(JSONObject(j.toString()).put("report_daily_limit","1")))
        val old=JSONObject(j.toString()).apply{remove("report_daily_limit");remove("sender_policy");remove("reporter_policy")}
        assertNull(NativeAccountInternalProtocol.quota(old)!!.reports)
    }
}
