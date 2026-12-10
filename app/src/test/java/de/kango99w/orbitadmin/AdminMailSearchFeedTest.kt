package de.kango99w.orbitadmin
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class AdminMailSearchFeedTest {
    private fun row()=JSONObject().put("realm","private").put("id","message-12345").put("mailbox_id","mailbox-12345").put("mailbox_address","a@example.test").put("sender","sender").put("subject","verify").put("received_at",1000L)
    private fun payload()=JSONObject().put("search_scope","active_admin_mailboxes_metadata").put("window_days",7).put("scan_limit_per_realm",60).put("scanned",1).put("unavailable",0).put("partial",false).put("coverage",JSONObject().put("private",JSONObject().put("scanned",1).put("unavailable",0).put("truncated",false))).put("items",JSONArray().put(row()))
    @Test fun validAndWrongRealm(){
        assertEquals(1,AdminSearchFeed.parse(payload(),"private")!!.rows.size)
        assertNull(AdminSearchFeed.parse(payload(),"all"))
        assertNull(AdminSearchFeed.parse(payload(),"ordinary"))
    }
    @Test fun malformedAndExtraFieldsFailClosed(){
        assertNull(AdminSearchFeed.parse(payload().put("partial",true),"private"))
        assertNull(AdminSearchFeed.parse(payload().put("items",JSONArray().put(row().put("body","secret"))),"private"))
        assertNull(AdminSearchFeed.parse(payload().put("items",JSONArray().put(row().put("realm","ordinary"))),"private"))
        assertNull(AdminSearchFeed.parse(payload().put("scanned","1"),"private"))
    }
    @Test fun ordinaryFeedCannotContainAdminRealmOrHiddenFields(){
        val owned=row().apply{remove("realm")}
        val p=JSONObject().put("search_scope","active_owned_mailboxes_metadata").put("window_days",7).put("scan_limit",60).put("scanned",1).put("unavailable",0).put("truncated",false).put("partial",false).put("items",JSONArray().put(owned))
        assertEquals("owned",AdminSearchFeed.parseOrdinary(p)!!.rows.single().realm)
        assertNull(AdminSearchFeed.parse(p,"private"))
        assertNull(AdminSearchFeed.parseOrdinary(p.put("items",JSONArray().put(row()))))
        assertNull(AdminSearchFeed.parseOrdinary(p.put("items",JSONArray().put(owned)).put("truncated",true)))
    }
    @Test fun onlyExactAdminSearchPost(){
        assertTrue(NativeAdminClient.allows("POST","/api/admin/mail-search"))
        assertFalse(NativeAdminClient.allows("GET","/api/admin/mail-search"))
        assertFalse(NativeAdminClient.allows("POST","/api/admin/mail-search?query=verify"))
        assertFalse(NativeAdminClient.allows("DELETE","/api/admin/mail-search"))
    }
}
