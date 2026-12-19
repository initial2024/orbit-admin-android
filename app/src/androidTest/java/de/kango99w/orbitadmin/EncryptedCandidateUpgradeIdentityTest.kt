package de.kango99w.orbitadmin

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EncryptedCandidateUpgradeIdentityTest {
    @Test fun testedAppKeepsOrbitPackageAndAdvancesPastBaseline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val pkg = context.packageName
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageInfo(pkg, 0)
        assertEquals("de.kango99w.orbitadmin", pkg)
        assertTrue(info.longVersionCode >= 70L)
        assertTrue(info.versionName.orEmpty().isNotBlank())
    }
}
