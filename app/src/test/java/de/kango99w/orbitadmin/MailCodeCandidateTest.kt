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
    @Test fun traditionalChineseLabelsAndConnectorsAreRecognized() {
        assertEquals("012345", MailCodeCandidate.find("", "您的驗證碼為：012345", "")?.value)
        assertEquals("654321", MailCodeCandidate.find("", "登入驗證碼是 654321", "")?.value)
        assertEquals("123456", MailCodeCandidate.find("", "一次性驗證碼：123456", "")?.value)
        assertEquals("789012", MailCodeCandidate.find("", "您的認證碼為 789012", "")?.value)
        assertEquals("456789", MailCodeCandidate.find("", "安全認證碼 456789", "")?.value)
        assertEquals("321098", MailCodeCandidate.find("", "", "請輸入您的驗證碼：321098")?.value)
        assertEquals("987654", MailCodeCandidate.find("", "", "您的帳戶驗證碼是：987654")?.value)
    }
    @Test fun ambiguousOrUnlabeledNumbersAreNotPromoted() {
        assertNull(MailCodeCandidate.find("","Order 123456","Phone 12345678"))
        assertNull(MailCodeCandidate.find("","OTP: 123456","Security code: 654321"))
        assertNull(MailCodeCandidate.find("","OTP: 123456789",""))
        assertNull(MailCodeCandidate.find("","OTP: 123456abc",""))
    }
}
