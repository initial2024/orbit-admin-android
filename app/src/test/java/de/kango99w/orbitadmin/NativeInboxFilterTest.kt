package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test

class NativeInboxFilterTest {
    @Test fun normalizedSearchAndExplicitCodeLabels() {
        assertTrue(NativeInboxFilter.matches("Service", "您的驗證碼為 ０１２３４５", "012345", true))
        assertTrue(NativeInboxFilter.matches("Service", "認証コード", "SERVICE", true))
        assertTrue(NativeInboxFilter.matches("Service", "인증 코드", "", true))
        assertTrue(NativeInboxFilter.matches("Service", "Security code", "", true))
        assertFalse(NativeInboxFilter.matches("Shop", "Order 123456", "", true))
        assertFalse(NativeInboxFilter.matches("Shop", "OTP: 123456", "another sender", true))
        assertTrue(NativeInboxFilter.matches("Shop", "Order 123456", "123456", false))
    }
}
