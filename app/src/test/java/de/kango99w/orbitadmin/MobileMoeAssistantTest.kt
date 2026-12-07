package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test

class MobileMoeAssistantTest {
    private fun mail(subject: String = "报告", body: String = "请明天复核。", code: String = "") =
        NativeMailDetail("box", "mail", "sender@example.com", "recipient@example.com", subject, "", body,
            possibleCode = code)

    @Test fun acceptsBoundedPlainTextAndDropsLinksAndAddressesOutsideBody() {
        val output = MobileMoeAssistant.summaryInput(mail(body = "明天复核 https://example.com/sensitive"))!!
        assertTrue(output.contains("明天复核"))
        assertFalse(output.contains("example.com"))
        assertTrue(MobileMoeAssistant.summaryInput(mail(body = "正文".repeat(3000)))!!.length <= 2400)
    }

    @Test fun excludesCodesAndCredentialMessages() {
        assertNull(MobileMoeAssistant.summaryInput(mail(code = "ABCD")))
        assertNull(MobileMoeAssistant.summaryInput(mail(body = "201516")))
        assertNull(MobileMoeAssistant.summaryInput(mail(subject = "您的验\u200B证码", body = "正文")))
        assertNull(MobileMoeAssistant.summaryInput(mail(body = "Verify with your one-time passcode")))
        assertNull(MobileMoeAssistant.summaryInput(mail(body = "")))
    }

    @Test fun acceptsOnlyAPrefixFromTheModel() {
        assertEquals("course-notes", MobileMoeAssistant.validAlias("course-notes"))
        assertNull(MobileMoeAssistant.validAlias("course-notes@example.com"))
        assertNull(MobileMoeAssistant.validAlias("delete mailbox"))
    }
}
