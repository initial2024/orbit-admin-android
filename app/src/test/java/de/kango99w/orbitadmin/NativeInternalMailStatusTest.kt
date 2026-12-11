package de.kango99w.orbitadmin
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NativeInternalMailStatusTest {
    private fun good()=JSONObject("""{"kind":"orbit_native_internal_status","schema":1,"mailbox_count":2,"daily_used":3,"base_daily_limit":10,"retention_days":3,"resend_used":0,"discovery_enabled":false,"observed_at":1796990400000,"reset_at":1797033600000,"read_only":true,"effective_limit_verified":false}""").apply {
        val stamp=1796990400000L
        put("reset_at",(stamp/86400000L+1)*86400000L)
    }
    @Test fun parsesStrictSnapshot() {
        val p=NativeInternalMailStatus.parse(good())
        assertNotNull(p)
        assertEquals(2,p!!.mailboxCount)
        assertEquals(3,p.dailyUsed)
        assertFalse(p.discoveryEnabled)
        assertFalse(p.writesEnabled)
        assertTrue(NativeInternalMailStatus.parse(good().put("writes_enabled",true))!!.writesEnabled)
        assertNull(NativeInternalMailStatus.parse(good().put("writes_enabled","true")))
    }
    @Test fun rejectsWrongKindAndWriteClaims(){
        for((k,v) in listOf("kind" to "orbit_internal","read_only" to false,
            "effective_limit_verified" to true,"schema" to 2,"resend_used" to 1,
            "base_daily_limit" to 100,"retention_days" to 7,"discovery_enabled" to "false",
            "mailbox_count" to -1,"daily_used" to 1.5,"reset_at" to 0L)) {
            assertNull(k,NativeInternalMailStatus.parse(good().put(k,v)))
        }
        assertNull(NativeInternalMailStatus.parse(null))
        assertNull(NativeInternalMailStatus.parse(good().apply{remove("daily_used")}))
    }
}
