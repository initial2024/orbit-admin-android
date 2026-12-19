package de.kango99w.orbitadmin

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class EncryptedCandidateApprovalTest {
    @Test fun encryptedCandidateCannotUploadPlaintextOrPublish() {
        val path = ".github/workflows/android-stable-release.yml"
        val source = listOf(File("../" + path), File(path)).first(File::isFile).readText()
        val mode = "BUILD_ENCRYPTED_DEVICE_CANDIDATE"
        val build = source.substringBefore("\n  sign:")
        val sign = source.substringAfter("\n  sign:").substringBefore("\n  publish:")
        val publish = source.substringAfter("\n  publish:")
        assertTrue(sign.contains("environment: Production"))
        assertTrue(!build.contains("secrets.ORBIT_PRIVATE_TRANSPORT_KEY_PEM"))
        assertTrue(sign.contains("secrets.ORBIT_PRIVATE_TRANSPORT_KEY_PEM"))
        assertTrue(build.contains("path: orbit-unsigned.cms"))
        assertTrue(sign.contains("path: orbit-device-candidate.cms"))
        assertTrue(build.contains("if: inputs.acknowledgement != '" + mode + "'"))
        assertTrue(sign.contains("if: inputs.acknowledgement != '" + mode + "'"))
        assertTrue(publish.contains("inputs.acknowledgement == 'PUBLISH_SIGNED_STABLE'"))
        assertTrue(!publish.contains(mode))
    }
}
