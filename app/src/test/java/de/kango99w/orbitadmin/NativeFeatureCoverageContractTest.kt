package de.kango99w.orbitadmin

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Native means implemented Android actions, not a menu linking to a website. */
class NativeFeatureCoverageContractTest {
    private val source: String by lazy {
        listOf(
            File("src/main/java/de/kango99w/orbitadmin/MainActivity.kt"),
            File("app/src/main/java/de/kango99w/orbitadmin/MainActivity.kt")
        ).firstOrNull(File::isFile)?.readText()
            ?: error("MainActivity source not found")
    }

    @Test fun adminManagementScreensAreComposeAndDoNotOpenWebsite() {
        val body = source.substringAfter("private fun NativeAdminManagementContent()")
            .substringBefore("@Composable\n    private fun NativeAdminContent()")
        assertTrue(body.contains("adminManagedDomains"))
        assertTrue(body.contains("adminRecordedAddresses"))
        assertTrue(body.contains("adminSecurityState"))
        // Passkey compatibility is the only deliberate website action allowed
        // here; all mailbox and account management remains native Compose.
        val permitted = "onClick={openAdvancedAdminWebsite(\"https://inbox.kango99w.de/admin/#admin-screen=orbit-passkey-panel\")}"
        assertTrue(body.contains(permitted))
        assertTrue(body.contains("在系统浏览器管理 Orbit Hub 通行密钥"))
        assertTrue(body.contains("浏览器登录不会自动授权此应用"))
        assertFalse(body.replace(permitted, "").contains("openAdvancedAdminWebsite"))
        assertFalse(body.contains("navigateTo("))
        assertFalse(body.contains("AndroidView("))
        assertFalse(body.contains("WebView("))
    }

    @Test fun mailboxOperationsRequireServerAndExplicitDestructiveConfirmation() {
        val update = source.substringAfter("private fun updateNativeAdminMailbox(")
            .substringBefore("private fun deleteNativeAdminMailbox()")
        assertTrue(update.contains("nativeAdminClient.patch("))
        assertTrue(update.contains("nativeAdminClient.post("))
        assertTrue(update.contains("reply.status == 200"))
        val delete = source.substringAfter("private fun deleteNativeAdminMailbox()")
            .substringBefore("@Composable\n    private fun NativeAdminManagementContent()")
        assertTrue(delete.contains("nativeAdminClient.delete("))
        assertTrue(delete.contains("reply.status == 200"))
        assertTrue(delete.contains("value?.opt(\"deleted\") == true"))
        assertTrue(delete.contains("value.opt(\"id\")==target.id"))
        assertTrue(delete.contains("value.opt(\"cleanup_pending\")!=true"))
        assertTrue(delete.contains("adminMutationNotice="))
        assertTrue(delete.contains("adminDetailCache.clear()"))
        assertTrue(delete.contains("refreshNativeAdmin()"))
        assertTrue(source.contains("private fun NativeAdminDeleteDialog()"))
        assertTrue(source.contains("确认永久删除"))
        assertFalse(delete.contains("navigateTo("))
    }

    @Test fun fileTabUsesNativePickerAndDoesNotMisrepresentUploadAsComplete() {
        val transfer = source.substringAfter("private fun NativeTransferContent()")
            .substringBefore("private fun refreshNativeAdmin()")
        assertTrue(transfer.contains("launchNativeDocumentPicker(false)"))
        assertTrue(source.contains("nativeFilePicker.launch(arrayOf(\"*/*\"))"))
        assertTrue(source.contains("pickerReturnAllowed()"))
        assertTrue(transfer.contains("仅选取不等于已上传"))
        assertTrue(transfer.contains("if(transferShare.isNotBlank())"))
        assertTrue(transfer.contains("服务器已确认加密分享就绪"))
        assertTrue(source.contains("分片已上传；正在提交并等待服务器确认就绪"))
        assertTrue(source.contains("if(result.link!=null){transferShare=result.link"))
        assertFalse(transfer.contains("private fun refreshNativeAdmin()"))
        assertFalse(transfer.contains("navigateTo("))
        assertFalse(transfer.contains("WebView("))
    }

    @Test fun administratorAndOrdinaryNativeApiCredentialsStayIndependent() {
        val client = listOf(
            File("src/main/java/de/kango99w/orbitadmin/NativeAdminClient.kt"),
            File("app/src/main/java/de/kango99w/orbitadmin/NativeAdminClient.kt")
        ).firstOrNull(File::isFile)?.readText() ?: error("NativeAdminClient missing")
        assertTrue(client.contains("ALLOWED_COOKIES"))
        assertTrue(client.contains("kango_admin_session"))
        assertFalse(client.contains("setRequestProperty(\"Authorization\""))
        assertFalse(client.contains("account_mail_read"))
    }
}
