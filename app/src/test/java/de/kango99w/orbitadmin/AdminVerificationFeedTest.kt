package de.kango99w.orbitadmin

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AdminVerificationFeedTest {
    private fun item(realm:String)=JSONObject()
        .put("realm",realm).put("id","message-12345678").put("mailbox_id","mailbox-12345678")
        .put("mailbox_address","test@example.test").put("sender","sender@example.test")
        .put("subject","登入驗證").put("code","123456").put("received_at",1000L)
    private fun payload(vararg rows:JSONObject)=JSONObject().put("window_hours",24)
        .put("scan_limit_per_realm",30).put("scanned",rows.size).put("unavailable",0)
        .put("items",JSONArray().apply { rows.forEach { put(it) } })
    @Test fun sameMessageIdInDifferentRealmsRemainsDistinct() {
        val feed=AdminVerificationFeed.parse(payload(item("private"),item("ordinary")))!!
        assertEquals(2,feed.rows.size)
        assertNotEquals(feed.rows[0].key,feed.rows[1].key)
    }
    @Test fun malformedOrDuplicateFeedFailsClosed() {
        assertNull(AdminVerificationFeed.parse(payload(item("private"),item("private"))))
        assertNull(AdminVerificationFeed.parse(payload(item("public"))))
        assertNull(AdminVerificationFeed.parse(payload(item("private").put("code","https://example.test"))))
        assertNull(AdminVerificationFeed.parse(payload(item("private")).put("scanned",61)))
        assertNull(AdminVerificationFeed.parse(payload(item("private")).put("unavailable",1)))
    }

    @Test fun strictFeedTypesAndLeadingZeroPreservation() {
        assertEquals("012345",AdminVerificationFeed.parse(payload(item("private").put("code","012345")))!!.rows.single().code)
        assertEquals("AB12",AdminVerificationFeed.parse(payload(item("ordinary").put("code","AB12")))!!.rows.single().code)
        assertEquals("AB12-CD34",AdminVerificationFeed.parse(payload(item("ordinary").put("code","AB12-CD34")))!!.rows.single().code)
        assertNull(AdminVerificationFeed.parse(payload(item("private").put("code",123456))))
        assertNull(AdminVerificationFeed.parse(payload(item("private").put("code","prefix 123456"))))
        assertNull(AdminVerificationFeed.parse(payload(item("private").put("id",12345678))))
        assertNull(AdminVerificationFeed.parse(payload(item("private").put("received_at","1000"))))
        assertNull(AdminVerificationFeed.parse(payload(item("private").put("received_at",JSONObject.NULL))))
        assertNull(AdminVerificationFeed.parse(payload(item("private").put("received_at",-1))))
        assertNull(AdminVerificationFeed.parse(payload(item("private").put("received_at",1.5))))
        assertNull(AdminVerificationFeed.parse(payload(item("private")).put("scanned","1")))
        assertNull(AdminVerificationFeed.parse(payload(item("private")).put("scanned",1.5)))
    }

    @Test fun nativeClientAllowsOnlyExactReadOnlyVerificationRoute() {
        assertTrue(NativeAdminClient.allows("GET","/api/admin/verification-center"))
        assertFalse(NativeAdminClient.allows("POST","/api/admin/verification-center"))
        assertFalse(NativeAdminClient.allows("GET","/api/admin/verification-center?limit=500"))
        assertFalse(NativeAdminClient.allows("GET","/api/admin/verification-center/other"))
    }
}
