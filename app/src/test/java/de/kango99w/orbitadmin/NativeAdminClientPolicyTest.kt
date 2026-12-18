package de.kango99w.orbitadmin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeAdminClientPolicyTest {
    @Test fun privateMessageRegistrationIsAnExactSingleResource() {
        val id="11111111-1111-4111-8111-111111111111"
        val path="/api/admin/pieterj-productivity/messages/$id/registration"
        assertTrue(NativeAdminClient.allows("GET",path))
        assertTrue(NativeAdminClient.allows("POST",path))
        assertFalse(NativeAdminClient.allows("DELETE",path))
        assertFalse(NativeAdminClient.allows("PATCH",path))
        for (invalid in listOf("$path?admin=another","$path/extra","$path#link",
            path.replace(id,"%2f"),path.replace("pieterj-productivity","ordinary-inbox"))) {
            assertFalse(NativeAdminClient.allows("GET",invalid))
            assertFalse(NativeAdminClient.allows("POST",invalid))
        }
    }

    @Test fun administratorGlyphsAreStrictlyAdminOwned() {
        assertTrue(NativeAdminClient.allows("GET","/api/admin/lucky-glyphs/status"))
        for(path in listOf("/api/admin/lucky-glyphs/checkin",
            "/api/admin/lucky-glyphs/draw",
            "/api/admin/lucky-glyphs/equip",
            "/api/admin/lucky-glyphs/shop/buy"))
            assertTrue(NativeAdminClient.allows("POST",path))
        for(path in listOf("/api/lucky-glyphs/status",
            "/api/admin/lucky-glyphs/users/another/status",
            "/api/admin/lucky-glyphs/status?user=another",
            "/api/admin/lucky-glyphs/sell",
            "/api/admin/lucky-glyphs/../status")) {
            assertFalse(NativeAdminClient.allows("GET",path))
            assertFalse(NativeAdminClient.allows("POST",path))
        }
        assertFalse(NativeAdminClient.allows("POST","/api/admin/lucky-glyphs/status"))
        assertFalse(NativeAdminClient.allows("GET","/api/admin/lucky-glyphs/draw"))
        assertFalse(NativeAdminClient.allows("DELETE","/api/admin/lucky-glyphs/checkin"))
    }

    @Test fun administratorApiAllowsOnlyKnownReadWriteRoutes() {
        assertTrue(NativeAdminClient.allows("GET", "/api/admin/status"))
        assertTrue(NativeAdminClient.allows("POST", "/api/admin/login"))
        assertTrue(NativeAdminClient.allows("POST", "/api/admin/login/totp"))
        assertTrue(NativeAdminClient.allows("POST", "/api/admin/pieterj-mail/mailboxes"))
        assertTrue(NativeAdminClient.allows("GET", "/api/admin/ordinary-inbox/mailboxes"))
        assertTrue(NativeAdminClient.allows("GET", "/api/admin/ordinary-inbox/recorded-addresses"))
        assertTrue(NativeAdminClient.allows("GET", "/api/admin/pieterj-mail/status"))
        assertTrue(NativeAdminClient.allows("GET", "/api/admin/domain-control/inventory"))
        assertTrue(NativeAdminClient.allows("GET", "/api/admin/external-emails"))
        assertTrue(NativeAdminClient.allows("GET",
            "/api/admin/external-emails/11111111-1111-4111-8111-111111111111"))
        assertFalse(NativeAdminClient.allows("GET",
            "/api/admin/external-emails/other-user/registrations"))
        assertFalse(NativeAdminClient.allows("POST", "/api/admin/external-emails"))
        assertFalse(NativeAdminClient.allows("DELETE",
            "/api/admin/external-emails/11111111-1111-4111-8111-111111111111"))
        assertFalse(NativeAdminClient.allows("GET",
            "/api/admin/external-emails?scope=all"))
        assertFalse(NativeAdminClient.allows("POST", "/api/admin/domain-control/inventory"))
        assertFalse(NativeAdminClient.allows("GET", "/api/admin/domain-control/inventory?limit=500"))
        assertFalse(NativeAdminClient.allows("GET", "/api/admin/domain-control/connections"))
        assertTrue(NativeAdminClient.allows("GET", "/api/admin/2fa/status"))
        assertTrue(NativeAdminClient.allows("GET", "/api/admin/trusted-devices"))
        assertFalse(NativeAdminClient.allows("GET", "/api/admin/account-registry/registrations"))
        assertTrue(NativeAdminClient.allows("GET", "/api/admin/account-registry/registrations?limit=100"))
        assertFalse(NativeAdminClient.allows("POST", "/api/admin/account-registry/registrations?limit=100"))
        assertFalse(NativeAdminClient.allows("POST", "/api/admin/account-registry/registrations"))
        assertTrue(NativeAdminClient.allows("GET", "/api/admin/account-registry/registrations?limit=500"))
        assertFalse(NativeAdminClient.allows("GET", "/api/admin/account-registry/registrations?limit=501"))
        assertFalse(NativeAdminClient.allows("GET", "/api/admin/account-registry/registrations?limit=100&user=other"))
        assertFalse(NativeAdminClient.allows("GET", "/api/admin/account-registry/registrations/secret"))
        assertTrue(NativeAdminClient.allows("POST", "/api/admin/trusted-devices/11111111-1111-4111-8111-111111111111/revoke"))
        assertFalse(NativeAdminClient.allows("GET", "/api/admin/trusted-devices/11111111-1111-4111-8111-111111111111/revoke"))
        assertFalse(NativeAdminClient.allows("POST", "/api/admin/trusted-devices/%2e%2e/revoke"))
        assertTrue(NativeAdminClient.allows("PATCH", "/api/admin/pieterj-mail/mailboxes/11111111-1111-4111-8111-111111111111"))
        assertTrue(NativeAdminClient.allows("POST", "/api/admin/ordinary-inbox/mailboxes/11111111-1111-4111-8111-111111111111/renew"))
        assertTrue(NativeAdminClient.allows("DELETE", "/api/admin/ordinary-inbox/mailboxes/11111111-1111-4111-8111-111111111111"))
        assertTrue(NativeAdminClient.allows("DELETE", "/api/admin/pieterj-mail/mailboxes/11111111-1111-4111-8111-111111111111"))
        assertTrue(NativeAdminClient.allows("GET",
            "/api/admin/pieterj-mail/mailboxes/11111111-1111-4111-8111-111111111111/messages"))
        assertTrue(NativeAdminClient.allows("GET",
            "/api/admin/pieterj-mail/messages/11111111-1111-4111-8111-111111111111"))
        assertFalse(NativeAdminClient.allows("POST", "/api/admin/credentials"))
        assertFalse(NativeAdminClient.allows("GET", "/api/account/native-device/mailboxes"))
        assertFalse(NativeAdminClient.allows("GET", "/api/admin/users"))
        assertFalse(NativeAdminClient.allows("GET", "/api/admin/status?x=1"))
        assertFalse(NativeAdminClient.allows("GET", "/api/admin/%2e%2e/status"))
        assertFalse(NativeAdminClient.allows("POST", "/api/admin/login/anything"))
        assertFalse(NativeAdminClient.allows("DELETE", "/api/admin/pieterj-mail/mailboxes"))
        assertFalse(NativeAdminClient.allows("DELETE", "/api/admin/2fa/status"))
        assertFalse(NativeAdminClient.allows("DELETE", "/api/account/native-device/revoke-self"))
        assertFalse(NativeAdminClient.allows("POST", "/api/admin/credentials"))
        assertFalse(NativeAdminClient.allows("PATCH", "/api/admin/pieterj-mail/mailboxes/%2e%2e"))
        assertFalse(NativeAdminClient.allows("POST", "/api/admin/ordinary-inbox/mailboxes/11111111-1111-4111-8111-111111111111/renew?minutes=999"))
    }

    @Test fun deleteMessageRequiresExactMailboxAndMessagePath() {
        val box="11111111-1111-4111-8111-111111111111"
        val msg="22222222-2222-4222-8222-222222222222"
        for(kind in listOf("pieterj-mail","ordinary-inbox")){
            val base="/api/admin/$kind/mailboxes/$box/messages"
            assertTrue(NativeAdminClient.allows("DELETE","$base/$msg"))
            assertFalse(NativeAdminClient.allows("DELETE",base))
            assertFalse(NativeAdminClient.allows("DELETE","$base/$msg?all=true"))
            assertFalse(NativeAdminClient.allows("DELETE","$base/$msg/qr-images"))
        }
        assertFalse(NativeAdminClient.allows("DELETE","/api/admin/pieterj-mail/messages/$msg"))
        assertFalse(NativeAdminClient.allows("DELETE","/api/account/native-device/mailboxes/$box/messages/$msg"))
    }

    @Test fun ordinaryAccountCookiesCannotEnterAdminRequests() {
        val raw = "kango_site_access=ordinary; foo=bar; " +
            "kango_admin_session=admin-token; " +
            "kango_admin_2fa_challenge=challenge; " +
            "kango_admin_trusted_device=trusted"
        val selected=NativeAdminClient.adminCookies(raw)
        assertEquals("kango_admin_session=admin-token; " +
            "kango_admin_2fa_challenge=challenge",selected)
        assertFalse(selected.contains("kango_site_access"))
        assertFalse(selected.contains("foo=bar"))
        assertFalse(selected.contains("kango_admin_trusted_device"))
        assertEquals("", NativeAdminClient.adminCookies("kango_site_access=user"))
    }

    @Test fun responseCanOnlyStoreKnownAdministratorCookies() {
        assertTrue(NativeAdminClient.mayPersistCookie(
            "kango_admin_session=abc; Path=/; HttpOnly; Secure; SameSite=Strict"))
        assertTrue(NativeAdminClient.mayPersistCookie(
            "kango_admin_2fa_challenge=abc; Path=/api/admin; HttpOnly; Secure; SameSite=Strict"))
        assertFalse(NativeAdminClient.mayPersistCookie("kango_site_access=x; Path=/"))
        assertFalse(NativeAdminClient.mayPersistCookie(
            "kango_admin_trusted_device=x; Path=/api/admin; HttpOnly; Secure; SameSite=Strict"))
        assertFalse(NativeAdminClient.mayPersistCookie("evil=x; Path=/"))
        assertFalse(NativeAdminClient.mayPersistCookie(
            "kango_admin_session=x; Domain=.kango99w.de; Path=/; HttpOnly; Secure; SameSite=Strict"))
        assertFalse(NativeAdminClient.mayPersistCookie(
            "kango_admin_session=x; Path=/; Secure; SameSite=Strict"))
        assertFalse(NativeAdminClient.adminCookies(
            "kango_admin_session=bad" + 13.toChar() + 10.toChar() + "injected=1")
            .contains("injected"))
        assertFalse(NativeAdminClient.mayPersistCookie(
            "kango_admin_session=x\\r\\nX-Fake: yes"))
    }

    @Test fun usageRecordMutationsAreNarrowlyScoped() {
        val id="11111111-1111-4111-8111-111111111111"
        for(prefix in listOf("/api/admin/account-registry/registrations/","/api/admin/external-emails/registrations/")) {
            assertTrue(NativeAdminClient.allows("PATCH",prefix+id))
            assertTrue(NativeAdminClient.allows("DELETE",prefix+id))
            assertFalse(NativeAdminClient.allows("DELETE",prefix+id+"/all"))
            assertFalse(NativeAdminClient.allows("PATCH",prefix+id+"?owner=other"))
            assertFalse(NativeAdminClient.allows("DELETE",prefix+"%2e%2e"))
        }
        assertFalse(NativeAdminClient.allows("DELETE","/api/admin/external-emails/"+id))
    }

    @Test fun categoryMutationOnlyUsesExistingPrivateMessageEndpoint() {
        val id="11111111-1111-4111-8111-111111111111"
        assertTrue(NativeAdminClient.allows("PATCH","/api/admin/pieterj-mail/messages/"+id))
        assertFalse(NativeAdminClient.allows("PATCH","/api/admin/ordinary-inbox/mailboxes/"+id+"/messages/"+id))
        assertFalse(NativeAdminClient.allows("PATCH","/api/admin/pieterj-mail/messages/"+id+"/all"))
    }
}
