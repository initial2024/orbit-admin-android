package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class NativeMailEmptyStateIntegrityTest {
    private val src=sequenceOf(File("src/main/java/de/kango99w/orbitadmin/MainActivity.kt"),
        File("app/src/main/java/de/kango99w/orbitadmin/MainActivity.kt"))
        .first(File::isFile).readText()

    @Test fun nativeMailboxReadMustNotPassOffErrorsAsEmpty() {
        assertTrue(src.contains("val responseKind = NativeInboxResponsePolicy.classify("))
        assertTrue(src.contains("NativeInboxRows.messages(messages,::formatNativeMessageTime)"))
        assertTrue(src.contains("val messageListVerified = (unchanged && requestedValidator != null) || parsedMessages != null"))
        assertTrue(src.contains("else if(parsedMessages != null) mail.addAll(parsedMessages)"))
        assertTrue(src.contains("nativeApiActive = true"))
        assertTrue(src.contains("nativeLastSuccessfulSyncMs=if(messageListVerified"))
        assertTrue(src.contains("nativeReadSupported = messageListVerified && !locked"))
        assertTrue(src.contains("未核实最新邮件"))
        assertTrue(src.contains("响应缺少 messages"))
        assertTrue(src.contains("邮件列表未核验"))
        assertTrue(src.contains("nativeSearchQuery=\"\""))
    }

    @Test fun responsePolicyRejectsUnverifiedAndMalformedEmptyStates() {
        val token = "a".repeat(64)
        val kind = NativeInboxResponsePolicy.Kind.INVALID
        fun classify(status: Int = 200, box: String? = "box", flag: Any? = null,
            field: Boolean = false, array: Boolean = false, sent: String? = null,
            received: String? = null) = NativeInboxResponsePolicy.classify(
            status, "box", box, flag, field, array, sent, received)
        assertEquals(NativeInboxResponsePolicy.Kind.FULL, classify(field=true,array=true))
        assertEquals(NativeInboxResponsePolicy.Kind.UNCHANGED,
            classify(flag=true,sent=token,received=token))
        assertEquals(kind, classify(status=401,flag=true,sent=token,received=token))
        assertEquals(kind, classify(status=423,field=true,array=true))
        assertEquals(kind, classify(box="other",flag=true,sent=token,received=token))
        assertEquals(kind, classify())
        assertEquals(kind, classify(flag=true,sent=null,received=token))
        assertEquals(kind, classify(flag=true,sent=token,received="b".repeat(64)))
        assertEquals(kind, classify(flag=true,field=true,array=true,sent=token,received=token))
        assertEquals(kind, classify(flag=true,field=true,sent=token,received=token))
        assertEquals(kind, classify(flag="true",field=true,array=true))
        assertEquals(kind, classify(flag=true,sent="full",received="full"))
    }

    @Test fun historyCannotOpenDetailAndFailedReadsCanBeRetried() {
        val ordinary = src.substringAfter("private fun openNativeMessage(")
            .substringBefore("private fun openNativeMailbox(")
        assertTrue(ordinary.indexOf("nativeInbox?.nativeReadSupported != true") >= 0)
        assertTrue(ordinary.indexOf("nativeInbox?.nativeReadSupported != true") <
            ordinary.indexOf("ordinaryDetailCache[key]"))
        val read = src.substringAfter("private fun readMessageViaNativeApi(")
            .substringBefore("private fun revokeNativeDeviceOnServer(")
        assertTrue(read.contains("nativeInbox?.messages?.any { it.id == id } != true"))
        assertTrue(read.contains("pendingNativeMessageId = null"))
        assertTrue(read.contains("ordinaryDetailCache.remove(ordinaryDetailKey(mailbox,id))"))
        val admin = src.substringAfter("private fun openNativeAdminMessage(")
            .substringBefore("private fun openNativeAdminCreateDialog(")
        assertTrue(admin.contains("!adminMessagesLoaded || adminInboxLoading"))
        assertTrue(admin.contains("adminDetailCache.remove(cacheKey)"))
    }

    @Test fun adminInboxSupportsRefreshAndVerifiedEmptyState() {
        assertTrue(src.contains("adminMessagesLoaded=false"))
        assertTrue(src.contains("response.value?.optJSONArray(\"messages\")!=null"))
        val mailboxUi = sequenceOf(File("src/main/java/de/kango99w/orbitadmin/OrbitMailboxActions.kt"),
            File("app/src/main/java/de/kango99w/orbitadmin/OrbitMailboxActions.kt"))
            .first(File::isFile).readText()
        assertTrue(src.substringAfter("OrbitAdminFolderBar(").substringBefore("Row(Modifier")
            .contains("onSync = { openNativeAdminMailbox(selected) }"))
        assertTrue(mailboxUi.contains("IconButton(enabled = !refreshing, onClick = onSync)"))
        assertTrue(src.contains("adminSearchQuery=\"\""))
        assertTrue(src.contains("搜索过滤了当前邮件"))
        assertTrue(src.contains("selected.messageCount>0"))
    }
}
