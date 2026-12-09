package de.kango99w.orbitadmin

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class RepiPasswordVaultPolicyTest {
    private fun source(name:String)=sequenceOf(
        File("src/main/java/de/kango99w/orbitadmin/$name"),
        File("app/src/main/java/de/kango99w/orbitadmin/$name")
    ).first(File::isFile).readText()
    @Test fun systemVaultIsSeparatedAndDoesNotAutoSubmit(){
        val s=source("MainActivity.kt")
        val choose=s.substringAfter("private fun chooseRepiVault()").substringBefore("private fun saveRepiVault")
        assertTrue(s.contains("repi:$"+"it").not()) // Kotlin origin is interpolated with braces.
        assertTrue(s.contains("repi:$"+"it".replace("it","{it}"))||s.contains("repi:$"+"it"))
        assertTrue(choose.contains("username!=id"))
        assertTrue(choose.contains("repiPasswordInput=password"))
        assertFalse(choose.contains("repiLogin("))
    }
    @Test fun saveIsExplicitAndAfterSuccessfulServerAuthentication(){
        val s=source("MainActivity.kt")
        val panel=source("RepiPrivatePanel.kt")
        assertTrue(panel.contains("var savePassword by remember{mutableStateOf(false)}"))
        assertTrue(panel.contains("onLogin(password,totp,savePassword)"))
        assertTrue(s.contains("if(value!=null&&signed)onVerified?.invoke()"))
        assertTrue(s.contains("saveAfterVerifiedLogin(id,password)"))
        assertTrue(s.substringAfter("private fun closeRepi()").substringBefore("private fun importRepiReports").contains("cancelRepiVault()"))
    }
}
