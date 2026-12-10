package de.kango99w.orbitadmin

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Source contract only; real administrator/password/TOTP acceptance needs phone testing. */
class NativeRegistrationControlContractTest {
 private fun source(name:String):String=listOf(
  File("src/main/java/de/kango99w/orbitadmin/$name"),
  File("app/src/main/java/de/kango99w/orbitadmin/$name")
 ).first(File::isFile).readText()

 @Test fun signupIsFirstPartyUserInitiatedAndCannotBypassTurnstile() {
  val ui=source("MainActivity.kt")
  val login=ui.substringAfter("private fun NativeLoginContent()")
    .substringBefore("private fun NativeMailboxLanding(")
  assertTrue(login.contains("https://inbox.kango99w.de/?register=1"))
  assertTrue(login.contains("Intent.ACTION_VIEW"))
  assertTrue(login.contains("CATEGORY_BROWSABLE"))
  assertFalse(login.contains("nativeDeviceClient.registerPush"))
  assertFalse(login.contains("/api/account/register"))
 }
 @Test fun policyUsesExactAdminSessionRoutesAndTwoFactor() {
  val client=source("NativeAdminClient.kt")
  val ui=source("MainActivity.kt")
  assertTrue(client.contains("\"/api/admin/registration-control\""))
  assertTrue(client.contains("if (path.any"))
  assertTrue(client.contains("adminCookies("))
  assertTrue(ui.contains("nativeAdminClient.get(\"/api/admin/registration-control\",epoch)"))
  assertTrue(ui.contains("nativeAdminClient.post(\"/api/admin/registration-control\",body,epoch)"))
  assertTrue(ui.contains("\"current_password\",adminRegPassword"))
  assertTrue(ui.contains("\"current_totp\",adminRegTotp"))
  assertTrue(ui.contains("showAdminRegConfirm=true"))
  assertFalse(ui.contains("ordinaryAccountGrantForAdmin"))
 }
 @Test fun registrationStepUpClearsAfterLogoutExpiryAndNavigation() {
  val ui=source("MainActivity.kt")
  val logout=ui.substringAfter("private fun logoutNativeAdmin()")
    .substringBefore("private fun refreshAdminGlyphs()")
  val pane=ui.substringAfter("private fun openAdminNativePane(")
    .substringBefore("private fun updateNativeAdminMailbox(")
  assertTrue(logout.contains("adminRegPassword = \"\""))
  assertTrue(logout.contains("adminRegTotp = \"\""))
  assertTrue(logout.contains("adminRegPolicy = null"))
  assertTrue(pane.contains("if (pane != \"registration\")"))
  assertTrue(pane.contains("adminRegPassword = \"\""))
  assertTrue(pane.contains("adminRegTotp = \"\""))
  assertTrue(pane.contains("adminRegPolicy = null"))
  assertTrue(pane.contains("服务器读取失败") || pane.contains("服务器读取失败（"))
  assertTrue(pane.contains("尚未上线或数据库尚未迁移"))
 }
 @Test fun credentialsClearedOnLockAndNoUnverifiedSaveClaim() {
  val ui=source("MainActivity.kt")
  val lock=ui.substringAfter("private fun lock() {").substringBefore("@SuppressLint")
  assertTrue(lock.contains("adminRegPassword = \"\""))
  assertTrue(lock.contains("adminRegTotp = \"\""))
  assertTrue(lock.contains("adminRegPolicy = null"))
  assertTrue(ui.contains("if(result.status==200 && result.value!=null)"))
  assertTrue(ui.contains("if(result.status==401) {"))
  assertTrue(ui.contains("adminAuthenticated=false"))
  assertTrue(ui.contains("adminRegPolicy=null"))
 }

 @Test fun orbitHubPasskeysAndRegistrationHaveVisibleNativeEntryPoints() {
  val ui=source("MainActivity.kt")
  val main=ui.substringAfter("private fun NativeAdminContent()").substringBefore("if (!adminAuthenticated)")
  assertTrue(main.contains("Orbit Hub 通行密钥 / 安全中心"))
  assertTrue(main.contains("Text(\"通行密钥\")"))
  assertTrue(main.contains("Text(\"注册控制\")"))
  // The security controls now live inside the scrollable security branch.
  // Inspect only this composable, not other screens or login fallbacks.
  val pane=ui.substringAfter("private fun NativeAdminManagementContent()")
    .substringBefore("private fun NativeAdminContent()")
  assertTrue(pane.contains("通行密钥 · Passkey"))
  assertTrue(pane.contains("管理通行密钥 ▾"))
  assertTrue(pane.contains("passkeyExpanded=!passkeyExpanded"))
  assertTrue(pane.contains("if(passkeyExpanded)"))
  assertTrue(pane.contains("adminPasskeyCapability?.registration==true&&!adminPasskeyBusy"))
  assertTrue(pane.contains("登记暂不可用"))
  assertTrue(pane.contains("#admin-screen=orbit-passkey-panel"))
  assertTrue(pane.contains("adminPasskeyReauthAction=\"register\""))
  assertTrue(pane.contains("adminPasskeyReauthAction=\"revoke\""))
  assertTrue(pane.contains("NativePasskeyReauthDialog()"))
  assertTrue(pane.contains("浏览器登录不会自动授权此应用"))
  assertTrue(ui.contains("if(pane==\"security\"||pane==\"registration\") probeNativeAdminPasskeys(force=true)"))
 }

 @Test fun nativeRegistrationStepUpNeverUsesLoginOrPasswordShortcut() {
  val ui=source("MainActivity.kt")
  val client=source("NativeAdminClient.kt")
  assertTrue(client.contains("/api/admin/passkeys/registration-control/options"))
  assertTrue(client.contains("/api/admin/passkeys/registration-control/verify"))
  val action=ui.substringAfter("private fun beginRegistrationPolicyPasskey(").substringBefore("private fun NativeRegistrationControlContent()")
  assertTrue(action.contains("nativeAdminPasskeys.signIn(challenge)"))
  assertTrue(action.contains("credential.put(\"policy\",policy)"))
  assertTrue(action.contains("result.optInt(\"revision\")==revision+1"))
  assertFalse(action.contains("current_password"))
  assertTrue(ui.contains("if(passwordFallback){"))
 }

 @Test fun registrationPolicyRequiresActualEnrollmentNotPublicCapability() {
  val ui=source("MainActivity.kt")
  val client=source("NativeAdminClient.kt")
  assertTrue(client.contains("/api/admin/passkeys/enrollment-status"))
  assertTrue(ui.contains("adminPasskeyEnrollment?.policyReady==true"))
  assertTrue(ui.contains("服务器尚无已登记通行密钥"))
  assertTrue(ui.contains("系统凭证已创建，正在等待服务器登记验证"))
  assertTrue(ui.contains("adminPasskeyEnrollment=null"))
 }

 @Test fun browserFallbackDoesNotSubmitNativeDraftOrTransferSession(){
  val ui=source("MainActivity.kt")
  val pane=ui.substringAfter("private fun NativeRegistrationControlContent()").substringBefore("private fun NativeAdminManagementContent()")
  assertTrue(pane.contains("https://inbox.kango99w.de/admin/#admin-screen=admin-registration-panel"))
  assertTrue(pane.contains("不会自动提交本页草稿"))
  val settings=ui.substringAfter("private fun openAdminCredentialProviderSettings()").substringBefore("private fun openAdvancedAdminWebsite(")
  assertTrue(settings.contains("android.settings.CREDENTIAL_PROVIDER"))
  assertTrue(settings.contains("Settings.ACTION_SETTINGS"))
  assertFalse(settings.contains("putExtra"))
  val browser=ui.substringAfter("private fun openAdvancedAdminWebsite(").substringBefore("private fun navigateTo(")
  assertTrue(browser.contains("AdminUrlPolicy.isTrustedMainFrame"))
  assertTrue(browser.contains("Intent.ACTION_VIEW"))
  assertFalse(browser.contains("CookieManager"))
 }

 @Test fun credentialActionsAreMutuallyExclusiveAndPolicyRequiresForeground(){
  val ui=source("MainActivity.kt")
  val choose=ui.substringAfter("private fun chooseAdminSystemCredential()").substringBefore("private fun saveVerifiedAdminPasswordToSystem()")
  val login=ui.substringAfter("private fun submitAdminNativeLogin()").substringBefore("val username = adminSignInUsername")
  val revoke=ui.substringAfter("private fun revokeNativeAdminPasskeys(").substringBefore("val generation=adminPasskeyGeneration.incrementAndGet()")
  val policy=ui.substringAfter("private fun beginRegistrationPolicyPasskey(").substringBefore("private fun NativeRegistrationControlContent()")
  assertTrue(choose.substringBefore("adminSystemCredentialBusy=true").contains("adminPasskeyBusy"))
  assertTrue(login.contains("adminPasskeyBusy") && login.contains("adminSystemCredentialBusy"))
  assertTrue(revoke.contains("adminPasskeyProbeBusy") && revoke.contains("adminSystemCredentialBusy"))
  assertTrue(revoke.contains("payload.remove(\"current_password\")"))
  assertTrue(policy.substringBefore("val epoch=").contains("adminSystemCredentialBusy"))
  assertTrue(policy.indexOf("Lifecycle.State.RESUMED") in 0 until policy.indexOf("nativeAdminPasskeys.signIn(challenge)"))
  assertTrue(ui.contains("服务器能力及 APK 签名已核验；本机凭证需实际验证"))
 }
}
