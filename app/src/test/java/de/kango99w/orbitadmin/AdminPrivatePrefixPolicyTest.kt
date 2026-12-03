package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test

class AdminPrivatePrefixPolicyTest {
    @Test fun shortAlphanumericAndLegacyNamesWork() {
        for(value in listOf(""," ","y","my","01","AI","88","my_box","claude-test","legacy.name","a".repeat(32)))
            assertTrue(value,AdminPrivatePrefixPolicy.valid(value))
    }
    @Test fun invalidShortSymbolsReservedNamesAndBadDotsStayBlocked() {
        for(value in listOf("_","a-",".a","a_","a+b","a..b","admin","ROOT","postmaster","a".repeat(33),"中文"))
            assertFalse(value,AdminPrivatePrefixPolicy.valid(value))
    }
    @Test fun distinctServerFailureReasonsAreNotCollapsedToInvalidPrefix() {
        assertTrue(AdminPrivatePrefixPolicy.failure(400,"PIETERJ_LOCAL_PART_INVALID").contains("前缀"))
        assertTrue(AdminPrivatePrefixPolicy.failure(409,"PIETERJ_ADDRESS_EXISTS").contains("已存在"))
        assertTrue(AdminPrivatePrefixPolicy.failure(401,null).contains("会话"))
        assertTrue(AdminPrivatePrefixPolicy.failure(404,null).contains("HTTP 404"))
    }
}
