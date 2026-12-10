package de.kango99w.orbitadmin
import org.junit.Assert.*
import org.junit.Test
class NativeInboxOperatorTest {
    @Test fun scopedSearch(){
        assertTrue(NativeInboxFilter.matches("alice@example.test","Project update","from:ALICE",false))
        assertFalse(NativeInboxFilter.matches("bob@example.test","Alice update","from:alice",false))
        assertTrue(NativeInboxFilter.matches("bob@example.test","Project update","subject:project",false))
        assertFalse(NativeInboxFilter.matches("project@example.test","Hello","subject:project",false))
        assertTrue(NativeInboxFilter.matches("bob@example.test","Verification code","subject:verification",true))
        assertFalse(NativeInboxFilter.matches("bob@example.test","Project update","from:bob",true))
    }
}
