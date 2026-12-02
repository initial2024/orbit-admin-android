package de.kango99w.orbitadmin

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Compile + read-only source contract; device/Keystore runtime needs Android instrumentation. */
class NativeDeviceSecurityContractTest {
    private fun source(name: String): String {
        val files = listOf(
            File("src/main/java/de/kango99w/orbitadmin/$name"),
            File("app/src/main/java/de/kango99w/orbitadmin/$name")
        )
        return (files.firstOrNull { it.isFile } ?: error("$name missing")).readText()
    }

    @Test fun nativeRequestsUseP256AndCannotReadWebCookies() {
        val code = source("NativeDeviceClient.kt")
        assertTrue(code.contains("AndroidKeyStore"))
        assertTrue(code.contains("secp256r1"))
        assertTrue(code.contains("SHA256withECDSA"))
        assertTrue(code.contains("orbit-native-request-v1"))
        assertTrue(code.contains("X-Orbit-Signature"))
        assertTrue(code.contains("instanceFollowRedirects = false"))
        assertTrue(code.contains("Looper.myLooper() != Looper.getMainLooper()"))
        assertFalse(code.contains("CookieManager"))
        assertFalse(code.contains("getCookie("))
        assertFalse(code.contains("access_token"))
        assertFalse(code.contains("setRequestProperty(\"Authorization\""))
        assertFalse(code.contains("setRequestProperty(\"Cookie\""))
    }

    @Test fun pairingRequiresExactFirstPartyOriginAndOnePendingNonce() {
        val source = source("MainActivity.kt")
        val start = source.indexOf("\"orbitNativeDeviceBinding\"")
        assertTrue(start > 0)
        val listener = source.substring(start).substringBefore("// The only website")
        assertTrue(listener.contains("NativeInboxPolicy.acceptsSource"))
        assertTrue(listener.contains("pendingPairNonce"))
        assertTrue(listener.contains("publicWebView() !== view"))
        assertTrue(listener.contains("nativeDeviceClient.completePair"))
        assertTrue(listener.contains("refreshNativeApi()"))
        assertFalse(listener.contains("CookieManager"))
    }

    @Test fun nativeAccountLoginNeverUsesWebViewOrCookies() {
        val client = source("NativeDeviceClient.kt")
        val activity = source("MainActivity.kt")
        val login = client.substringAfter("fun login(email: String")
            .substringBefore("fun completePair(")
        assertTrue(login.contains("/api/account/native-device/login"))
        assertTrue(login.contains("connection.requestMethod = \"POST\""))
        assertTrue(login.contains("connection.setRequestProperty(\"Origin\", ORIGIN)"))
        assertTrue(login.contains("createNativeLoginPayload("))
        assertTrue(login.contains("completePair("))
        assertFalse(login.contains("CookieManager"))
        assertFalse(login.contains("loadUrl("))
        val render = activity.substringAfter("if (nativeVisible) {")
            .substringBefore("if (activeSection == MailSection.TRANSFER")
        assertTrue(render.contains("NativeLoginContent()"))
        assertTrue(render.contains("!nativeDeviceClient.isBound()"))
        val submit = activity.substringAfter("private fun submitNativeLogin()")
            .substringBefore("    private fun refreshNativeApi()")
        assertTrue(submit.contains("nativeDeviceClient.login("))
        assertFalse(submit.contains("navigateTo("))
        assertFalse(submit.contains("publicWebView("))
    }

    @Test fun lockInvalidatesPendingNativeLoginBeforeItsNetworkReplyCanPersist() {
        val client = source("NativeDeviceClient.kt")
        val activity = source("MainActivity.kt")
        val login = client.substringAfter("fun login(email: String").substringBefore("fun completePair(")
        val logout = client.substringAfter("fun clearLocalBinding()").substringBefore("/** Execute off")
        val lock = activity.substringAfter("private fun lock() {").substringBefore("@SuppressLint")
        val submit = activity.substringAfter("private fun submitNativeLogin()")
            .substringBefore("    private fun refreshNativeApi()")
        assertTrue(login.contains("loginCommitGate.isCurrent(loginEpoch)"))
        assertTrue(login.contains("completeLoginGrant(loginEpoch"))
        assertTrue(login.contains("loginCommitGate.commitIfCurrent(epoch)"))
        assertTrue(submit.contains("val loginGrantEpoch = nativeDeviceClient.snapshotLoginEpoch()"))
        assertTrue(submit.contains("nativeDeviceClient.login(email, password, totp, loginLabel, loginGrantEpoch)"))
        assertTrue(logout.contains("cancelPendingLogin()"))
        assertTrue(lock.contains("nativeDeviceClient.cancelPendingLogin()"))
    }

    @Test fun websiteBridgeCannotOverwriteBoundNativeMailData() {
        val source = source("MainActivity.kt")
        assertTrue(source.contains("if (!unlocked || nativeDeviceClient.isBound()) return@runOnUiThread"))
        assertTrue(source.contains("if (!unlocked || nativeDeviceClient.isBound() ||"))
        assertTrue(source.contains("if (publicSelected && !nativeVisible) AndroidView("))
        assertFalse(source.contains("if (!nativeDeviceClient.isBound() || !nativeVisible ||"))
    }

    @Test fun accountMailCreationCannotPretendNativeSuccess() {
        val source = source("MainActivity.kt")
        val method = source.substringAfter("private fun requestMailboxCreation(")
            .substringBefore("/** Stay in Compose")
        val create = source.substringAfter("private fun NativeCreateMailboxDialog(")
            .substringBefore("private fun requestMailboxCreation(")
        assertTrue(method.contains("showCreateMailbox = true"))
        assertTrue(create.contains("if(nativeApiActive || nativeDeviceClient.isBound())"))
        assertTrue(create.contains("navigateTo(\"https://inbox.kango99w.de/?orbit_app=android#orbit-create\")"))
        assertTrue(create.contains("return@TextButton"))
        assertFalse(method.contains("sendNativeMailboxCommand(\"create_custom\""))
    }

    @Test fun ordinaryMailboxRowClickUsesNativeSelector() {
        val source = source("MainActivity.kt")
        val content = source.substringAfter("private fun NativeInboxContent(")
            .substringBefore("private fun NativeMailboxLanding(")
        assertTrue(content.contains(".clickable { openNativeMailbox(mailbox.id) }"))
        assertTrue(source.contains("private fun openNativeMailbox(id: String)"))
        assertTrue(source.contains("if (nativeApiActive) {"))
    }

    @Test fun htmlOnlyMailRendersWithNativeTextNotRemoteWebView() {
        val screen = source("MainActivity.kt")
        val model = source("NativeMailDetailPolicy.kt")
        val nativeReader = source("NativeMailReadingContent.kt")
        assertTrue(model.contains("val htmlBody: String = \"\""))
        assertTrue(model.contains("val safeLinks: List<NativeSafeMailLink>"))
        val render = screen.substringAfter("private fun NativeMailDetailContent(")
            .substringBefore("private fun NativeMailLoadingContent()")
        assertTrue(render.contains("NativeMailReadingContent("))
        assertTrue(render.contains("detail.safeLinks"))
        assertTrue(nativeReader.contains("Html.fromHtml(html"))
        assertTrue(nativeReader.contains("NativeMailLinks.approved("))
        // Test actual security wiring rather than a fixed Chinese label (OA-16).
        assertTrue(nativeReader.contains("SensitiveMailClipboard.copy(context, ClipData.newPlainText("))
        assertTrue(nativeReader.contains("confirmLink=link"))
        assertTrue(nativeReader.contains("linksClickable=false"))
        assertTrue(nativeReader.contains("movementMethod=null"))
        assertTrue(nativeReader.contains("autoLinkMask=0"))
        assertTrue(nativeReader.contains("AlertDialog("))
        assertTrue(nativeReader.contains("NativeMailLinks.approved(target.url)"))
        assertFalse(nativeReader.contains("WebView("))
        assertFalse(nativeReader.contains("loadUrl("))
        assertFalse(render.contains("WebView("))
        assertFalse(render.contains("loadUrl("))
        val response = screen.substringAfter("private fun readMessageViaNativeApi(")
            .substringBefore("/** Revocation is performed")
        assertTrue(response.contains("item.optString(\"html_body\").take(16000)"))
        assertTrue(response.contains("item.optJSONArray(\"safe_links\")"))
        assertTrue(response.contains("item.optString(\"possible_code\")"))
        assertTrue(render.contains("MailCodeCandidate.find(detail.possibleCode, detail.subject, detail.textBody)"))
        assertTrue(render.contains("if (codeCandidate != null)"))
        assertTrue(render.contains("ClipData.newPlainText(MailCodeCandidate.clipboardLabel(), codeCandidate.value)"))
    }

    @Test fun rejectedReadDoesNotEraseDeviceBindingAndCannotExposeStaleDetails() {
        val activity = source("MainActivity.kt")
        val rejection = activity.substringAfter("private fun rejectNativeReadAuthorization()")
            .substringBefore("private fun readMessageViaNativeApi(")
        assertTrue(rejection.contains("nativeRequestGeneration.incrementAndGet()"))
        assertTrue(rejection.contains("ordinaryReadGeneration.incrementAndGet()"))
        assertTrue(rejection.contains("nativeOfflineCache.cancelPendingWrites()"))
        assertTrue(rejection.contains("nativeOfflineCache.clear()"))
        assertTrue(rejection.contains("ordinaryDetailCache.clear()"))
        assertTrue(rejection.contains("nativeApiActive = false"))
        assertTrue(rejection.contains("nativeInbox = null"))
        assertTrue(rejection.contains("nativeMailDetail = null"))
        assertFalse(rejection.contains("clearLocalBinding("))
        assertFalse(rejection.contains("setPushOptIn("))
        val read = activity.substringAfter("private fun readMessageViaNativeApi(")
            .substringBefore("private fun revokeNativeDeviceOnServer()")
        assertTrue(read.contains("ordinaryReadGeneration.get() != readGeneration"))
        assertTrue(read.contains("nativeDeviceClient.currentId() != deviceId"))
        assertTrue(read.contains("if (result.status == 401)"))
        assertTrue(read.contains("rejectNativeReadAuthorization()"))
        val sync = activity.substringAfter("private fun refreshNativeApi()")
            .substringBefore("private fun rejectNativeReadAuthorization()")
        assertTrue(sync.contains("if (mailboxes.status == 401)"))
        assertTrue(sync.contains("if (messageResult?.status == 401)"))
        assertFalse(sync.contains("clearLocalBinding("))
    }

    @Test fun signedSelfRevocationRequiresRealServerAcknowledgment() {
        val client = source("NativeDeviceClient.kt")
        val screen = source("MainActivity.kt")
        assertTrue(client.contains("fun revokeSelf(): Response"))
        assertTrue(client.contains("\"/api/account/native-device/revoke-self\", \"POST\""))
        assertTrue(client.contains("instanceFollowRedirects = false"))
        val body = screen.substringAfter("private fun revokeNativeDeviceOnServer() {")
            .substringBefore("/** Explicit user action only: website performs")
        assertTrue(body.contains("nativeDeviceClient.revokeSelf()"))
        assertTrue(body.contains("response.status == 200"))
        assertTrue(body.contains("optBoolean(\"revoked\") == true"))
        assertTrue(body.contains("if (revoked)"))
        assertTrue(body.contains("else \"服务器撤销失败"))
        assertTrue(body.contains("nativeRequestGeneration.incrementAndGet()"))
        assertFalse(body.contains("loadUrl("))
    }

    @Test fun boundDeviceDoesNotCreateAHiddenWebview() {
        val source = source("MainActivity.kt")
        assertTrue(source.contains("if (publicSelected && !nativeVisible) AndroidView("))
        assertTrue(source.contains("NativeInboxSnapshot("))
        assertTrue(source.contains("readMessageViaNativeApi("))
        assertTrue(source.contains("nativeIo.execute"))
        assertFalse(source.contains("sectionBrowsers.containsKey(MailSection.INBOX)"))
        assertFalse(source.contains("factory = { obtainBrowser(MailSection.ADMIN) }"))
        assertFalse(source.contains("adminWebVisible"))
        assertTrue(source.contains("Administrator must use native Compose, not WebView"))
    }
}
