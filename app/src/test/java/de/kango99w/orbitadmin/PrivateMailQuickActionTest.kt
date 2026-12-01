package de.kango99w.orbitadmin
import org.junit.Assert.*
import org.junit.Test
class PrivateMailQuickActionTest {
 @Test fun replyPrefillsOneValidSenderWithoutQuotingOrAutomaticRecipientExpansion(){
    val seed=PrivateMailQuickAction.reply("Alice <alice@example.test>","Re: Original")!!
    assertEquals("alice@example.test",seed.to)
    assertEquals("Re: Original",seed.subject)
    assertEquals("",seed.body)
    assertNull(PrivateMailQuickAction.reply("alice@example.test,bob@example.test","Original"))
 }
 @Test fun forwardRequiresExplicitRecipientAndBoundsPlainText(){
    assertNull(PrivateMailQuickAction.forward("a@example.test","Subject"," "))
    val seed=PrivateMailQuickAction.forward("a@example.test","subject\r\nBcc: ignored","x".repeat(20001))!!
    assertEquals("",seed.to);assertTrue(seed.subject.startsWith("Fwd:"))
    assertFalse(seed.subject.contains('\n'))
    assertTrue(seed.body.contains("已截断"))
    assertTrue(seed.body.length<=20000)
 }
}
