package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class AdminTrustDurationContractTest {
 @Test fun trustIsOptInAndChoiceIsCapturedBeforeIo(){
  val source=listOf(File("src/main/java/de/kango99w/orbitadmin/MainActivity.kt"),File("app/src/main/java/de/kango99w/orbitadmin/MainActivity.kt")).first(File::isFile).readText()
  assertTrue(source.contains("adminTrustThisDevice by mutableStateOf(false)"))
  assertTrue(source.contains("adminTrustDays by mutableStateOf(7)"))
  val submit=source.substringAfter("private fun submitAdminNativeTotp()").substringBefore("private fun openNativeAdminMailbox(")
  assertTrue(submit.indexOf("val wantsTrust=adminTrustThisDevice") in 0 until submit.indexOf("adminIo.execute"))
  assertTrue(submit.contains("if(wantsTrust)payload.put"))
  assertTrue(submit.contains(".put(\"trust_days\",trustDays)"))
  assertTrue(submit.contains("trusted_device_created"))
  assertTrue(submit.contains("trusted_device_expires_at"))
  assertTrue(source.contains("listOf(7,30).forEach"))
  assertTrue(source.substringAfter("private fun lock() {").contains("adminTrustThisDevice=false;adminTrustDays=7"))
 }
}
