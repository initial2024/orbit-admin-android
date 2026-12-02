package de.kango99w.orbitadmin

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AvenqirUrlPolicyTest {
    @Test fun onlyExactHttpsAvenqirOriginIsInternal() {
        assertTrue(AvenqirUrlPolicy.isFirstParty("https://avenqir.bg5.net/"))
        assertTrue(AvenqirUrlPolicy.isFirstParty("https://avenqir.bg5.net/directory.html?lang=ja"))
        assertTrue(AvenqirUrlPolicy.isFirstParty("https://avenqir.bg5.net:443/leave.html"))
        assertFalse(AvenqirUrlPolicy.isFirstParty("http://avenqir.bg5.net/"))
        assertFalse(AvenqirUrlPolicy.isFirstParty("https://avenqir.bg5.net.evil.example/"))
        assertFalse(AvenqirUrlPolicy.isFirstParty("https://evil.example@avenqir.bg5.net/"))
        assertFalse(AvenqirUrlPolicy.isFirstParty("https://avenqir.bg5.net:8443/"))
        assertFalse(AvenqirUrlPolicy.isFirstParty("https://inbox.kango99w.de/"))
        assertFalse(AvenqirUrlPolicy.isFirstParty("javascript:alert(1)"))
        assertFalse(AvenqirUrlPolicy.isFirstParty("file:///data/local/tmp/a"))
        assertFalse(AvenqirUrlPolicy.isFirstParty("intent://somewhere"))
    }
    @Test fun backupRoutesMatchTheActualWebsiteLinks() {
        assertTrue(AvenqirUrlPolicy.isBackupExport("https://avenqir.bg5.net/admin.php?export=1"))
        assertTrue(AvenqirUrlPolicy.isBackupExport("https://avenqir.bg5.net/feedback-admin.php?export=1"))
        for (url in listOf(
            "https://avenqir.bg5.net/other/admin.php?export=1",
            "https://avenqir.bg5.net/admin.php/extra?export=1",
            "https://avenqir.bg5.net/%61dmin.php?export=1",
            "https://avenqir.bg5.net/?path=/admin.php&export=1",
            "https://avenqir.bg5.net/admin.php?note=export",
            "https://avenqir.bg5.net/admin.php?export=1&action=delete",
            "https://avenqir.bg5.net/admin.php?export=1#x",
            "https://evil.example/admin.php?export=1"
        )) assertFalse(url, AvenqirUrlPolicy.isBackupExport(url))
    }

    @Test fun documentReturnRequiresSameTrustedNavigationAndBoundedLifetime() {
        val url = "https://avenqir.bg5.net/admin.php"
        val launch = 1000L
        assertTrue(AvenqirUrlPolicy.documentContinuationAllowed(url, url, 2L, 2L, launch, 2000L))
        assertFalse(AvenqirUrlPolicy.documentContinuationAllowed(url, url, 2L, 3L, launch, 2000L))
        assertFalse(AvenqirUrlPolicy.documentContinuationAllowed(url, url + "?other=1", 2L, 2L, launch, 2000L))
        assertFalse(AvenqirUrlPolicy.documentContinuationAllowed(url, url, 2L, 2L, launch, launch + PickerReturnPolicy.GRACE_MS + 1))
        assertFalse(AvenqirUrlPolicy.documentContinuationAllowed(null, null, 2L, 2L, launch, 2000L))
        assertFalse(AvenqirUrlPolicy.documentContinuationAllowed("https://evil.example/", "https://evil.example/", 2L, 2L, launch, 2000L))
    }
    @Test fun onlyHttpsWithoutCredentialsCanOpenExternally() {
        assertTrue(AvenqirUrlPolicy.isExternalHttps("https://example.org/"))
        assertFalse(AvenqirUrlPolicy.isExternalHttps("https://avenqir.bg5.net/"))
        assertFalse(AvenqirUrlPolicy.isExternalHttps("https://user@example.org/"))
        assertFalse(AvenqirUrlPolicy.isExternalHttps("http://example.org/"))
        assertFalse(AvenqirUrlPolicy.isExternalHttps("https://example.org:8443/"))
        assertFalse(AvenqirUrlPolicy.isExternalHttps("data:text/html,hello"))
    }
}