package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test

class RepiNativeApiTest {
    @Test fun failedPasswordStepUpIsDistinctFromExpiredSession(){
        assertEquals("REPI_LOGIN_REJECTED",repiUnauthorizedReason("/auth/password",false))
        assertEquals("REPI_LOGIN_REJECTED",repiUnauthorizedReason("/auth/password",true))
        assertEquals("RECENT_OWNER_VERIFICATION_REQUIRED",repiUnauthorizedReason("/api/cpu-auto",true))
        assertEquals("AUTH_REQUIRED",repiUnauthorizedReason("/api/quota",false))
    }

    @Test fun compiledOriginIsApprovedOrExplicitlyOffline(){
        val configured = BuildConfig.REPI_PRIVATE_ORIGIN
        assertTrue(configured.isEmpty() || configured == "https://repi.kango99w.de")
        val api = RepiNativeApi(configured)
        assertEquals(configured.ifEmpty { null }, api.origin)
        assertFalse(api.signedIn())
    }

    @Test fun onlyCanonicalPrivateHttpsOrigin(){
        assertEquals("https://research.example.com",RepiNativeApi.validateOrigin("https://research.example.com"))
        for(origin in listOf("","http://research.example.com","https://example.workers.dev",
            "https://research.example.com/","https://research.example.com:443",
            "https://user@research.example.com","https://127.0.0.1","https://host.internal",
            "https://research.example.com?x=1","https://research.example.com#x")){
            assertNull(origin,RepiNativeApi.validateOrigin(origin))
        }
    }
    @Test fun localQuotaConservativelyBlocksWholeBatch(){
        val q=RepiQuota(6,8,598,600,false)
        assertTrue(q.allows(2))
        assertFalse(q.allows(3))
        assertFalse(q.allows(0))
        assertFalse(q.copy(cooldown=true).allows(1))
        assertFalse(q.copy(dayUsed=600).allows(1))
    }
    @Test fun unconfiguredClientCannotLogin(){
        val api=RepiNativeApi("")
        assertFalse(api.signedIn())
        val result=runCatching{api.login("fixture","123456")}
        assertEquals("PRIVATE_ORIGIN_NOT_CONFIGURED",(result.exceptionOrNull() as? RepiApiFailure)?.reason)
        assertFalse(api.signedIn())
    }
    @Test fun queuedOperationsFromBeforeLockCannotReauthenticateOrAccessNetwork(){
        val api=RepiNativeApi("")
        val prior=api.epoch()
        api.clear()
        assertNotEquals(prior,api.epoch())
        for(result in listOf(
            runCatching{api.login("fixture","123456",prior)},
            runCatching{api.quota(prior)},
            runCatching{api.research(listOf("NVDA"),5,prior)},
            runCatching{api.tokenResearch(15,prior)},
            runCatching{api.logout(prior)}
        )){
            assertEquals("SESSION_CANCELLED",(result.exceptionOrNull() as? RepiApiFailure)?.reason)
        }
        assertFalse(api.signedIn())
    }
}
