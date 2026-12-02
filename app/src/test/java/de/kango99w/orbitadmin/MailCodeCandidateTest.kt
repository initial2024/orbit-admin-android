package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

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
    @Test fun traditionalChineseSystemLocaleLocalizesVerificationFeedback() {
        val traditional = Locale.forLanguageTag("zh-Hant-TW")
        val simplified = Locale.forLanguageTag("zh-Hans-CN")
        val candidate = MailCodeCandidate.Candidate("012345", true)
        assertTrue(MailCodeCandidate.isTraditionalChinese(traditional))
        assertTrue(MailCodeCandidate.isTraditionalChinese(Locale.forLanguageTag("zh-HK")))
        assertFalse(MailCodeCandidate.isTraditionalChinese(simplified))
        assertEquals("本機辨識的候選驗證碼", MailCodeCandidate.label(candidate, traditional))
        assertEquals("驗證碼", MailCodeCandidate.clipboardLabel(traditional))
        assertEquals("複製", MailCodeCandidate.copyAction(traditional))
        assertEquals("驗證碼已複製；請留意系統剪貼簿的隱私保護。", MailCodeCandidate.copiedNotice(traditional))
        assertEquals("本机识别的候选验证码", MailCodeCandidate.label(candidate, simplified))
    }
    @Test fun normalizedCodesRejectPasswordsAndUrlTokens() {
        assertEquals("012345", MailCodeCandidate.find("", "驗證碼：０１２３４５", "")?.value)
        assertEquals("654321", MailCodeCandidate.find("", "校驗碼為 654321", "")?.value)
        assertEquals("123456", MailCodeCandidate.find("", "校验码：123456", "")?.value)
        assertEquals("654321", MailCodeCandidate.find("", "登入碼：654321", "")?.value)
        assertEquals("123456", MailCodeCandidate.find("", "인증 코드: 123456", "")?.value)
        for (text in listOf("密碼：123456", "密码：654321", "https://example.com/驗證碼:123456", "驗證碼:123456/12/01", "訂單編號 123456")) {
            assertNull(text, MailCodeCandidate.find("", text, ""))
        }
    }
    @Test fun ambiguousOrUnlabeledNumbersAreNotPromoted() {
        assertNull(MailCodeCandidate.find("","Order 123456","Phone 12345678"))
        assertNull(MailCodeCandidate.find("","OTP: 123456","Security code: 654321"))
        assertNull(MailCodeCandidate.find("","OTP: 123456789",""))
        assertNull(MailCodeCandidate.find("","OTP: 123456abc",""))
    }

    @Test fun englishSystemLocaleLocalizesVerificationFeedback() {
        val english = Locale.forLanguageTag("en-US")
        val candidate = MailCodeCandidate.Candidate("012345", true)
        assertTrue(MailCodeCandidate.isEnglish(english))
        assertEquals("Locally detected code candidate", MailCodeCandidate.label(candidate, english))
        assertEquals("Verification code", MailCodeCandidate.clipboardLabel(english))
        assertEquals("Copy", MailCodeCandidate.copyAction(english))
        assertEquals("Code copied. Be mindful of clipboard privacy.", MailCodeCandidate.copiedNotice(english))
    }
    @Test fun groupedTraditionalCodesAndExplicitReverseLabels() {
        assertEquals("012345",MailCodeCandidate.find("","您的驗證碼：０１２－３４５","")?.value)
        assertEquals("123456",MailCodeCandidate.find("","","一次性通行碼：12 34 56")?.value)
        assertEquals("123456",MailCodeCandidate.find("","","123456 是您的驗證碼")?.value)
        assertEquals("654321",MailCodeCandidate.find("","您的驗證碼","6 5 4 3 2 1")?.value)
        assertNull(MailCodeCandidate.find("","","驗證碼：123-456-789"))
        assertNull(MailCodeCandidate.find("","","驗證碼：20261202"))
        assertNull(MailCodeCandidate.find("","","驗證碼：2026"))
        assertNull(MailCodeCandidate.find("","驗證碼：123-456","確認碼：654-321"))
        assertNull(MailCodeCandidate.find("","訂單編號","123456"))
    }
}
