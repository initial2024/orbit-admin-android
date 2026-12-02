package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class StableSigningWorkflowContractTest {
    @Test fun protectedReleasePinsCertificateAndRefusesDebugVersion() {
        val path=sequenceOf(
            File("../.github/workflows/android-stable-release.yml"),
            File(".github/workflows/android-stable-release.yml")
        ).first { it.isFile }
        val workflow=path.readText()
        assertTrue(workflow.contains("environment: Production"))
        assertTrue(workflow.contains("vars.ORBIT_RELEASE_CERT_SHA256"))
        assertTrue(workflow.contains("ORBIT_EXPECTED_CERT_SHA256"))
        assertTrue(workflow.contains("ACTUAL_CERT"))
        assertTrue(workflow.contains("EXPECTED_CERT"))
        assertTrue(workflow.contains("test \"\$ACTUAL_CERT\" = \"\$EXPECTED_CERT\""))
        assertTrue(workflow.contains("apksigner") || workflow.contains("APK_SIGNER"))
        assertTrue("Unreleased FCM must be disabled unless explicitly approved",
            workflow.contains("vars.ORBIT_ENABLE_PRODUCTION_PUSH == 'true'"))
        assertTrue("Push requires a separate backend approval gate",
            workflow.contains("ORBIT_PUSH_BACKEND_APPROVED"))
        assertTrue("Push must be absent when not approved",
            workflow.contains("FCM_CLIENT_DISABLED"))
        assertTrue("Stable build must test its own minified Release variant",
            workflow.contains(":app:testReleaseUnitTest"))
        assertTrue("APK package must match the original installation ID",
            workflow.contains("package: name='de.kango99w.orbitadmin'"))
        assertTrue("APK manifest version must match the source version",
            workflow.contains("versionCode='\$VERSION_CODE' versionName='\$VERSION'"))
        assertTrue("Unexpected additional APK signers must fail closed",
            workflow.contains("Unexpected additional signer; stable release denied"))
        assertTrue("Protected release must verify all APK signatures",
            workflow.contains("verify --verbose --print-certs"))
        assertTrue(workflow.contains("Refuse unsigned/unreviewed -dev version"))
        assertTrue(workflow.contains("refusing overwrite"))
        assertFalse(workflow.contains("--insecure"))
    }

    @Test fun signingSecretsAreScopedToAnIsolatedStepAndJob() {
        val path=sequenceOf(
            File("../.github/workflows/android-stable-release.yml"),
            File(".github/workflows/android-stable-release.yml")
        ).first { it.isFile }
        val workflow=path.readText()
        val build=workflow.substringAfter("\n  build:\n").substringBefore("\n  sign:\n")
        val sign=workflow.substringAfter("\n  sign:\n").substringBefore("\n  publish:\n")
        val publish=workflow.substringAfter("\n  publish:\n")
        assertTrue(build.contains(":app:assembleRelease"))
        assertFalse(build.contains("environment: Production"))
        assertFalse(build.contains("secrets."))
        assertTrue(build.contains("ORBIT_EXPECTED_CERT_SHA256: '6e3e5b0837be9708238fec5b20bd80cf51a2aa63b244f1946257401f3aee0491'"))
        assertFalse(build.contains("vars.ORBIT_RELEASE_CERT_SHA256"))
        assertTrue(sign.contains("vars.ORBIT_RELEASE_CERT_SHA256"))
        assertFalse(build.contains("contents: write"))
        assertTrue(sign.contains("needs: build"))
        assertTrue(sign.contains("environment: Production"))
        assertFalse(sign.contains("gradle --"))
        assertFalse(sign.contains("actions/checkout"))
        assertFalse(sign.contains("contents: write"))
        val keyStep=sign.substringAfter("      - name: Sign isolated APK")
            .substringBefore("\n      - name:")
        assertEquals(4,Regex("secrets[.]ORBIT_RELEASE_").findAll(keyStep).count())
        assertEquals(4,Regex("secrets[.]ORBIT_RELEASE_").findAll(sign).count())
        assertTrue(keyStep.contains("trap 'rm -f"))
        assertFalse(sign.contains("GITHUB_ENV"))
        assertTrue(sign.contains("needs.build.outputs.apk_digest"))
        assertTrue(sign.contains("needs.build.outputs.config_digest"))
        assertTrue(publish.contains("needs: sign"))
        assertFalse(publish.contains("secrets."))
        assertFalse(publish.contains("environment: Production"))
        assertTrue(publish.contains("sha256sum -c"))
        for(line in workflow.lineSequence().filter { it.contains("uses:") }) {
            assertTrue(line,Regex("@[0-9a-f]{40}(?:\\s|$)").containsMatchIn(line))
        }
    }

    @Test fun signedDeviceCandidateCannotPublishStableRelease() {
        val path=sequenceOf(
            File("../.github/workflows/android-stable-release.yml"),
            File(".github/workflows/android-stable-release.yml")
        ).first { it.isFile }
        val workflow=path.readText()
        val build=workflow.substringAfter("\n  build:\n").substringBefore("\n  sign:\n")
        val sign=workflow.substringAfter("\n  sign:\n").substringBefore("\n  publish:\n")
        val publish=workflow.substringAfter("\n  publish:\n")
        assertTrue(build.contains("inputs.acknowledgement == 'BUILD_SIGNED_DEVICE_CANDIDATE'"))
        assertTrue(sign.contains("inputs.acknowledgement == 'BUILD_SIGNED_DEVICE_CANDIDATE'"))
        assertTrue(sign.contains("environment: Production"))
        assertTrue(sign.contains("retention-days: 1"))
        assertTrue(sign.contains("orbit-device-candidate"))
        assertTrue(sign.contains("DEVICE-CANDIDATE"))
        assertTrue(sign.contains("echo \"tag=\""))
        assertFalse(build.contains("gh release create"))
        assertFalse(sign.contains("gh release create"))
        assertFalse(publish.contains("BUILD_SIGNED_DEVICE_CANDIDATE"))
        assertTrue(publish.contains("inputs.acknowledgement == 'PUBLISH_SIGNED_STABLE'"))
        assertTrue(publish.contains("github.event_name == 'workflow_dispatch'"))
        assertTrue(publish.contains("test \"\$APK\" = \"Orbit-Mail-\${TAG#orbit-mail-}.apk\""))
        assertTrue(publish.contains("gh release create"))
    }

    @Test fun stablePublicationReusesExactDeviceTestedBytes() {
        val path=sequenceOf(
            File("../.github/workflows/android-stable-release.yml"),
            File(".github/workflows/android-stable-release.yml")
        ).first { it.isFile }
        val workflow=path.readText()
        val sign=workflow.substringAfter("\n  sign:\n").substringBefore("\n  publish:\n")
        val keyStep=sign.substringAfter("      - name: Sign isolated APK")
            .substringBefore("\n      - name:")
        assertTrue(keyStep.contains("if: inputs.acknowledgement == 'BUILD_SIGNED_DEVICE_CANDIDATE'"))
        assertTrue(sign.contains("actions: read"))
        assertTrue(sign.contains("r['head_sha']==os.environ['GITHUB_SHA']"))
        assertTrue(sign.contains("r['path']=='.github/workflows/android-stable-release.yml'"))
        assertTrue(sign.contains("r['conclusion']=='success'"))
        assertTrue(sign.contains("CANDIDATE_PROVENANCE.json"))
        assertTrue(sign.contains("json.loads(meta.read_text())==expected"))
        assertTrue(sign.contains("digest==expected['apk_sha256']"))
        assertTrue(sign.contains("config_sha256=os.environ['EXPECTED_CONFIG']"))
        assertTrue(sign.contains("avenqir_mode=os.environ['AVENQIR_MODE']"))
        assertTrue(sign.contains("EXACT_DEVICE_TESTED_APK=PASS"))
    }
}
