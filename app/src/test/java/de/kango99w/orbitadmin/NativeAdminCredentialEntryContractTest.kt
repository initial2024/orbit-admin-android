package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class NativeAdminCredentialEntryContractTest {
    @Test fun nativePasswordPickerFailureExplainsNoCredentialAndProviderDisabled() {
        val f=sequenceOf(
            File("src/main/java/de/kango99w/orbitadmin/NativeAdminPasswordCredentials.kt"),
            File("app/src/main/java/de/kango99w/orbitadmin/NativeAdminPasswordCredentials.kt")
        ).first(File::isFile).readText()
        assertTrue(f.contains("is NoCredentialException"))
        assertTrue(f.contains("is GetCredentialProviderConfigurationException"))
        assertTrue(f.contains("is CreateCredentialProviderConfigurationException"))
        assertTrue(f.contains("系统没有找到本 APK 可用的账号密码"))
        assertFalse(f.contains("未选取系统凭据；可以使用管理员密码登录。"))
    }

    @Test fun passwordProviderIsBoundedAndCancelledOnLifecycleExit(){
        fun src(name:String)=sequenceOf(
            File("src/main/java/de/kango99w/orbitadmin/$name"),
            File("app/src/main/java/de/kango99w/orbitadmin/$name")
        ).first(File::isFile).readText()
        val gateway=src("NativeAdminPasswordCredentials.kt")
        val ui=src("MainActivity.kt")
        assertFalse(gateway.contains("cancellationSignal = null"))
        assertTrue(gateway.contains("pending!==signal||signal.isCanceled"))
        assertTrue(gateway.contains("85_000L"))
        assertTrue(gateway.contains("pending=null"))
        assertTrue(gateway.contains("signal?.cancel()"))
        assertTrue(ui.substringAfter("private fun lock() {").contains("cancelAdminPasswordCredentialAction()"))
        assertTrue(ui.substringAfter("override fun onDestroy() {").contains("cancelAdminPasswordCredentialAction()"))
        assertTrue(ui.substringAfter("private fun openSection(").substringBefore("invalidateTransferReceive()").contains("adminPasskeyBusy||adminSystemCredentialBusy"))
        assertTrue(ui.contains("if(checkEnrollment!=adminAuthenticated)"))
    }
}
