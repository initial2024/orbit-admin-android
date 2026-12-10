package de.kango99w.orbitadmin

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class NativeMailLinksTest {
    @Test fun onlyHTTPSAndPublicDomainMayBeOpened() {
        assertNotNull(NativeMailLinks.approved("https://accounts.example.com/verify?token=a%2Bb"))
        for (url in listOf("javascript:alert(1)","http://accounts.example.com",
            "https://user:pass@example.com/x","https://localhost/x",
            "https://192.168.1.1/x","https://host.internal/","https://host.local/",
            "https://example.com:8080/x","https://example.com/a b")) {
            assertNull(url,NativeMailLinks.approved(url))
        }
    }
    @Test fun rejectsAmbiguousNumericHosts() {
        for (url in listOf("https://0x7f.1/", "https://127.1/",
            "https://0177.0.0.1/", "https://0x7f.0x0.0x0.0x1/",
            "https://example.123/")) {
            assertNull(url, NativeMailLinks.approved(url))
        }
        assertNotNull(NativeMailLinks.approved("https://a1.example.com/verify"))
        assertNotNull(NativeMailLinks.approved("https://xn--bcher-kva.example/"))
    }
    @Test fun parsesDeduplicatesAndBoundsServerLinks() {
        val json=JSONArray("""[
          {"url":"https://accounts.example.com/verify?a=1","label":"确认邮箱"},
          {"url":"https://accounts.example.com/verify?a=1","label":"重复项"},
          {"url":"javascript:alert(1)","label":"危险"},
          {"url":"https://google.example.com/","label":"Google"}]""")
        val links=NativeMailLinks.read(json,"https://accounts.example.com/verify?a=1","")
        assertEquals(2,links.size)
        assertEquals("确认邮箱",links[0].label)
    }
    @Test fun oldBackendPlainTextFallbackIsBounded() {
        val links=NativeMailLinks.read(null,
            "登录 https://portal.example.com/sign-in?t=123。 和 javascript:alert(1)","")
        assertEquals(1,links.size)
        assertTrue(links[0].url.startsWith("https://portal.example.com/sign-in"))
    }
    @Test fun priorityShowsVerificationLinkFirstWithoutClaimingItIsTrusted() {
        val links=listOf(
            NativeSafeMailLink("https://news.example.com/article","news.example.com","新闻"),
            NativeSafeMailLink("https://accounts.example.com/confirm?t=123",
                "accounts.example.com","确认您的账户"),
            NativeSafeMailLink("javascript:alert(1)","evil.test","验证")
        )
        val target=NativeMailLinks.priority(links)
        assertEquals("accounts.example.com",target?.host)
        assertNull(NativeMailLinks.priority(listOf(links.last())))
        assertNull(NativeMailLinks.priority(emptyList()))
    }


    @Test fun signedHtmlAnchorPreservesOrderAndEscapes() {
        val raw = "https://verify.example.com/email/verify/demo?expires=1799999999&signature=72ab%2f%2B&z=3&z=1"
        val html = "<a href=\"" + raw.replace("&", "&amp;") + "\">Verify email</a>"
        val links = NativeMailLinks.read(null, "", html)
        assertEquals(1, links.size)
        assertEquals(raw, links[0].url)
        assertEquals("Verify email", links[0].label)
    }
    @Test fun signedServerDtoRemainsUnmodified() {
        val raw = "https://verify.example.com/verify?signature=72ab%2f&z=3&z=1"
        val dto = JSONArray().put(org.json.JSONObject().put("url", raw).put("label", "Verify"))
        assertEquals(raw, NativeMailLinks.read(dto, "", "")[0].url)
    }
    @Test fun inertHtmlFallbackRejectsUnsafeAnchor() {
        val html = "<a href=\"javascript:alert(1)\">Verify</a><a href=\"https://user:secret@example.com/\">Login</a>"
        assertTrue(NativeMailLinks.read(null, "", html).isEmpty())
    }

    @Test fun unrelatedLinksAreNotPresentedAsVerificationActions() {
        val ordinary=NativeSafeMailLink("https://news.example.com/article","news.example.com","新闻")
        assertNull(NativeMailLinks.priority(listOf(ordinary)))
        val traditional=NativeSafeMailLink("https://account.example.com/a","spoofed.example.com","確認電子郵件")
        val preferred=NativeMailLinks.priority(listOf(ordinary,traditional))
        assertEquals("account.example.com",preferred?.host)
        assertEquals(traditional.url,preferred?.url)
    }
    @Test fun signedQueryTrailingAsciiPunctuationIsNotRewritten() {
        val raw="https://account.example.com/verify?signature=a%2B&z=3&z=1."
        assertEquals(raw,NativeMailLinks.read(null,raw,"").single().url)
    }
    @Test fun commentsAndScriptDoNotSupplyVerificationAnchors() {
        val html="""<!-- <a href="https://a.example.com/verify">Verify</a> -->
            <script>const x="https://b.example.com/verify";</script>
            <a href="https://c.example.com/verify?t=a%2B&amp;z=1">確認</a>"""
        assertEquals(listOf("https://c.example.com/verify?t=a%2B&z=1"),
            NativeMailLinks.read(null,"",html).map { it.url })
    }
    @Test fun quotedAttributesAndInertElementsDoNotCreateFakeLinks(){
        val html="""<div data-note='<a href="https://fake.example.com/verify">Verify</a>'>Text</div>
            <template><a href="https://hidden.example.com/verify">Verify</a></template>
            <a title="x > y" href="https://real.example.com/verify?z=2&amp;z=1">確認電子郵件</a>"""
        assertEquals(listOf("https://real.example.com/verify?z=2&z=1"),NativeMailLinks.read(null,"",html).map{it.url})
    }
    @Test fun verifiedActionLabelCanEnrichGenericServerLabelWithoutRewritingUrl(){
        val url="https://real.example.com/a?sig=a%2B&z=3&z=1"
        val dto=JSONArray().put(org.json.JSONObject().put("url",url))
        val html="""<a href="${url.replace("&","&amp;")}">確認電子郵件</a>"""
        val links=NativeMailLinks.read(dto,"",html)
        assertEquals(url,links.single().url)
        assertEquals("確認電子郵件",NativeMailLinks.priority(links)?.label)
    }
    @Test fun verificationButtonSurvivesLongFooterAndLateHtml(){
        val dto=JSONArray()
        repeat(18){dto.put(org.json.JSONObject().put("url","https://news.example.com/item/$it"))}
        val raw="https://real.example.com/verify?sig=a%2B&z=2&z=1"
        val html=" ".repeat(20000)+"<a href=\"https://real.example.com/verify?sig&#61;a%2B&#x26;z=2&amp;z=1\">確認電子郵件</a>"
        val found=NativeMailLinks.read(dto,"",html)
        assertEquals(12,found.size);assertEquals(raw,found.first().url)
        assertEquals(raw,NativeMailLinks.priority(found)?.url)
    }
    @Test fun privacyTermsAreNotVerificationActions(){
        for(path in listOf("verify-privacy","confirm-terms","confirm-cookie-policy")){
            assertNull(NativeMailLinks.priority(listOf(NativeSafeMailLink("https://mail.example.com/$path","mail.example.com","Verify"))))
        }
    }
    @Test fun unsubscribeIsNotPromotedToVerification(){
        val item=NativeSafeMailLink("https://mail.example.com/confirm-unsubscribe","mail.example.com","Confirm unsubscribe")
        assertNull(NativeMailLinks.priority(listOf(item)))
        val other=NativeSafeMailLink("https://mail.example.com/a","mail.example.com","確認取消訂閱")
        assertNull(NativeMailLinks.priority(listOf(other)))
    }
}
