package de.kango99w.orbitadmin

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NativePickerSecurityContractTest {
    private val source by lazy {
        listOf(File("src/main/java/de/kango99w/orbitadmin/MainActivity.kt"),
            File("app/src/main/java/de/kango99w/orbitadmin/MainActivity.kt"))
            .first(File::isFile).readText()
    }
    @Test fun nativeFileAndPrivateAttachmentUseBoundedSystemPickerReturn() {
        val launcher=source.substringAfter("private fun launchNativeDocumentPicker(")
            .substringBefore("private fun pickerReturnAllowed()")
        assertTrue(launcher.contains("pickerPending = true"))
        assertTrue(launcher.contains("pickerLaunchedAtMs = SystemClock.elapsedRealtime()"))
        assertTrue(launcher.contains("privateMailFilePicker.launch"))
        assertTrue(launcher.contains("nativeFilePicker.launch"))
        assertTrue(source.contains("onClick = { launchNativeDocumentPicker(false) }"))
        assertTrue(source.contains("onClick={launchNativeDocumentPicker(true)}"))
        assertFalse(source.contains("onClick = { nativeFilePicker.launch"))
    }
    @Test fun webPickerCannotDeliverAfterLockOrNavigation() {
        val result = source.substringAfter("private fun finishFilePick(")
            .substringBefore("override fun onCreate(")
        assertTrue(result.contains("owner !== browser"))
        assertTrue(result.contains("owner.url != source"))
        assertTrue(result.contains("!safeReturn || !unlocked"))
        assertTrue(result.contains("it.scheme == \"content\""))
        assertTrue(result.contains("cancelWebFileSelection()"))
        assertFalse(source.contains("deferredFileUris"))
        val lock = source.substringAfter("private fun lock()").substringBefore("@SuppressLint")
        assertTrue(lock.contains("cancelWebFileSelection()"))
        val navigation = source.substringAfter("override fun onPageStarted(")
            .substringBefore("override fun onPageFinished(")
        assertTrue(navigation.contains("if (webFileOwner === view)"))
        assertTrue(navigation.contains("cancelWebFileSelection()"))
    }
    @Test fun fileCallbackMustConsumePickerWindowAndRejectExpiredReturn() {
        val first=source.substringAfter("private val nativeFilePicker =")
            .substringBefore("private val privateMailFilePicker =")
        val second=source.substringAfter("private val privateMailFilePicker =")
            .substringBefore("private val pushPermission =")
        for(callback in listOf(first,second)) {
            assertTrue(callback.contains("pickerPending && pickerReturnAllowed()"))
            assertTrue(callback.contains("pickerPending = false"))
            assertTrue(callback.contains("pickerLaunchedAtMs = 0L"))
            assertTrue(callback.contains("if (!unlocked || !safeReturn)"))
            assertTrue(callback.contains("lock()"))
        }
    }
}
