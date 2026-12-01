package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test

class MailCodeCandidateTest {
    @Test fun serverCandidateWinsAndIsNotRelabeled() {
        assertEquals(MailCodeCandidate.Candidate("AB-123",false),MailCodeCandidate.find("AB-123","Verification code: 654321",""))
    }
    @Test fun explicitMultilingualLabelsAndRepeatedCode() {
        assertEquals(MailCodeCandidate.Candidate("012345",true),MailCodeCandidate.find("","验证码：012345","Your verification code is 012345"))
        assertEquals("1234",MailCodeCandidate.find("","","認証コード: 1234")?.value)
    }
    @Test fun ambiguousOrUnlabeledNumbersAreNotPromoted() {
        assertNull(MailCodeCandidate.find("","Order 123456","Phone 12345678"))
        assertNull(MailCodeCandidate.find("","OTP: 123456","Security code: 654321"))
        assertNull(MailCodeCandidate.find("","OTP: 123456789",""))
        assertNull(MailCodeCandidate.find("","OTP: 123456abc",""))
    }
}
