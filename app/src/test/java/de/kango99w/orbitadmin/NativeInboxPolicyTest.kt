package de.kango99w.orbitadmin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeInboxPolicyTest {
    private val json = """
        {"v":1,"kind":"mail_snapshot","scope":"public",
          "current":{"id":"a-123","address":"reader@example.test","locked":false},
          "selectedDomain":"example.test","availableDomains":["example.test"],"canCreate":true,
          "busy":false,"statusText":"",
          "mailboxes":[{"id":"a-123","address":"reader@example.test","protected":false}],
          "messages":[{"id":"m-11","sender":"Team","subject":"Test notice","receivedAt":"2026-11-07T09:00:00Z"}]}
    """.trimIndent()

    @Test fun exactMainframeOriginAndOptInRequired() {
        val good = "https://inbox.kango99w.de/?orbit_app=android#orbit-inbox"
        assertTrue(NativeInboxPolicy.acceptsSource("https","inbox.kango99w.de",-1,true,good))
        assertFalse(NativeInboxPolicy.acceptsSource("https","inbox.kango99w.de",-1,false,good))
        assertFalse(NativeInboxPolicy.acceptsSource("https","inbox.kango99w.de",8443,true,good))
        assertFalse(NativeInboxPolicy.acceptsSource("https","inbox.kango99w.de",-1,true,
            "https://inbox.kango99w.de/admin/?orbit_app=android"))
        assertFalse(NativeInboxPolicy.acceptsSource("https","evil.test",-1,true,good))
        assertFalse(NativeInboxPolicy.acceptsSource("http","inbox.kango99w.de",-1,true,good))
        assertFalse(NativeInboxPolicy.acceptsSource("https","inbox.kango99w.de",-1,true,
            "https://inbox.kango99w.de/"))
    }

    @Test fun strictDisplayMetadataParsing() {
        val event = NativeInboxPolicy.parse(json) as NativeInboxEvent.Snapshot
        assertEquals("reader@example.test",event.data.currentAddress)
        assertEquals("m-11",event.data.messages.first().id)
        assertEquals("Test notice",event.data.messages.first().subject)
        assertEquals(1,event.data.mailboxes.size)
        assertEquals("example.test",event.data.selectedDomain)
        assertTrue(event.data.canCreate)
        assertFalse(event.data.nativeReadSupported)
        val current = json.replace("\"canCreate\":true","\"canCreate\":true,\"nativeReadSupported\":true")
        assertTrue((NativeInboxPolicy.parse(current) as NativeInboxEvent.Snapshot).data.nativeReadSupported)
    }

    @Test fun rejectsCommandsUnboundedDataAndCredentialFields() {
        assertNull(NativeInboxPolicy.parse(json.replace("mail_snapshot","delete_mail")))
        assertNull(NativeInboxPolicy.parse(json.replace("\"scope\":\"public\"","\"scope\":\"admin\"")))
        assertNull(NativeInboxPolicy.parse(json.replace("\"subject\":", "\"access_token\":\"secret\",\"subject\":")))
        assertNull(NativeInboxPolicy.parse(json.replace("\"m-11\"","\"../evil\"")))
        assertNull(NativeInboxPolicy.parse("x".repeat(20001)))
        assertNull(NativeInboxPolicy.parse("{\"v\":1,\"kind\":\"clear\",\"token\":\"bad\"}"))
        assertEquals(NativeInboxEvent.Clear,NativeInboxPolicy.parse("{\"v\":1,\"kind\":\"clear\"}"))
    }
    @Test fun emptyAccountCanCreateFirstMailbox() {
        val empty = json.replace("\"mailboxes\":[{\"id\":\"a-123\",\"address\":\"reader@example.test\",\"protected\":false}]",
                "\"mailboxes\":[]")
            .replace("\"id\":\"a-123\"","\"id\":\"\"")
        assertTrue(NativeInboxPolicy.parse(empty) is NativeInboxEvent.Snapshot)
    }
    @Test fun rejectsDuplicateKeysAndCoercedFields() {
        val base=org.json.JSONObject(json)
        for(key in listOf("mailboxes","messages")) {
            val obj=org.json.JSONObject(json)
            val rows=obj.getJSONArray(key)
            rows.put(rows.getJSONObject(0))
            assertNull(key,NativeInboxPolicy.parse(obj.toString()))
        }
        assertNull(NativeInboxPolicy.parse(base.put("v","1").toString()))
        val bad=org.json.JSONObject(json)
        bad.getJSONObject("current").put("locked","false")
        assertNull(NativeInboxPolicy.parse(bad.toString()))
        val badId=org.json.JSONObject(json)
        badId.getJSONArray("messages").getJSONObject(0).put("id",1234)
        assertNull(NativeInboxPolicy.parse(badId.toString()))
    }
    @Test fun rejectsInvalidCreationMetadata() {
        assertNull(NativeInboxPolicy.parse(json.replace("\"canCreate\":true","\"canCreate\":\"yes\"")))
        assertNull(NativeInboxPolicy.parse(json.replace("\"selectedDomain\":\"example.test\"",
            "\"selectedDomain\":\"evil.test\"")))
        assertNull(NativeInboxPolicy.parse(json.replace("\"availableDomains\":[\"example.test\"]",
            "\"availableDomains\":[\"example.test\",\"example.test\"]")))
    }

}
