package de.kango99w.orbitadmin

import org.json.JSONObject
import android.text.Html

data class AdminNativeMailbox(
    val id: String,
    val address: String,
    val privateMailbox: Boolean,
    val unread: Int = 0,
    val messageCount: Int = 0,
    val status: String = "active",
    val expiresAt: Long = 0,
    val starred: Boolean = false,
    val registrationId: String? = null,
    val revivable: Boolean = false
)

data class AdminMailIntent(val platform:String,val purpose:String,val category:String,val confidence:Int) {
    fun label() = listOf(platform,purpose).filter { it.isNotBlank() }.joinToString(" · ") + " · 推测 $confidence%"
}

data class AdminNativeMessage(
    val id: String,
    val sender: String,
    val subject: String,
    val time: Long,
    val read: Boolean,
    val intent: AdminMailIntent? = null,
    val categoryOverride: String = ""
)

data class AdminNativeDetail(
    val id: String,
    val sender: String,
    val recipient: String,
    val subject: String,
    val text: String,
    val htmlText: String,
    val possibleCode: String,
    val time: Long,
    val htmlBody: String = "",
    val safeLinks: List<NativeSafeMailLink> = emptyList(),
    val intent: AdminMailIntent? = null,
    val categoryOverride: String = ""
)

/** Decode only bounded, server-authorized DTOs, never render HTML as WebView. */
object AdminNativeModels {
    val categories=linkedMapOf("verification" to "验证码","security" to "安全通知","billing" to "账单","account" to "账户","social" to "社交","marketing" to "营销","system" to "系统","other" to "其他")
    fun categoryOverride(o:JSONObject):String=if(o.isNull("category_override"))"" else o.optString("category_override").takeIf { it in categories }.orEmpty()
    private val safeId = Regex("^[A-Za-z0-9-]{8,64}$")

    // Html.fromHtml with no ImageGetter only extracts inert text; it does not
    // load remote images, execute JavaScript, or mount a WebView.
    private fun htmlAsPlainText(value: String): String =
        if (value.isBlank()) "" else try {
            Html.fromHtml(value.take(24_000), Html.FROM_HTML_MODE_COMPACT)
                .toString().replace('\uFFFC', ' ').trim().take(16_000)
        } catch (_: Exception) { "" }
    fun validId(id: String): Boolean = safeId.matches(id)

    fun mailboxes(body: JSONObject?, privateMailbox: Boolean): List<AdminNativeMailbox> {
        val rows = body?.optJSONArray("mailboxes") ?: return emptyList()
        return (0 until minOf(rows.length(), 100)).mapNotNull { i ->
            val o = rows.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id")
            val address = o.optString("address")
            val registrationId = o.optString("registration_id")
                .takeIf(::validId)
            // Historical ordinary registration rows use a synthetic
            // "registration:<uuid>" list key. It is NEVER a mailbox API ID.
            val historical = !privateMailbox && registrationId != null &&
                id == "registration:$registrationId"
            if ((!validId(id) && !historical) || address.isBlank() ||
                address.length > 254) return@mapNotNull null
            AdminNativeMailbox(
                id, address, privateMailbox,
                o.optInt("unread_count").coerceIn(0, 100_000),
                o.optInt("message_count").coerceIn(0, 100_000),
                o.optString("status").take(24),
                o.optLong("expires_at"),
                o.optInt("is_starred") == 1 || o.optBoolean("is_starred", false),
                registrationId,
                !privateMailbox && registrationId != null && o.optBoolean("revivable", false)
            )
        }
    }

    fun intent(o: JSONObject?): AdminMailIntent? {
        if(o==null)return null
        fun clean(key:String)=o.optString(key).filterNot { it.isISOControl() }.take(100)
        val platform=clean("platform_label");val purpose=clean("purpose_label")
        val confidence=o.optDouble("confidence",Double.NaN)
        if((platform.isBlank()&&purpose.isBlank())||!confidence.isFinite()||confidence !in 0.0..1.0)return null
        return AdminMailIntent(platform,purpose,clean("category"),(confidence*100).toInt())
    }
    fun messages(body: JSONObject?): List<AdminNativeMessage> {
        val rows = body?.optJSONArray("messages") ?: return emptyList()
        return (0 until minOf(rows.length(), 100)).mapNotNull { i ->
            val o = rows.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id")
            if (!validId(id)) return@mapNotNull null
            AdminNativeMessage(id, o.optString("sender").take(180),
                o.optString("subject").take(300),
                o.optLong("received_at"), o.optBoolean("is_read"),intent(o.optJSONObject("mail_intent")),categoryOverride(o))
        }
    }

    fun detail(body: JSONObject?): AdminNativeDetail? {
        val o = body?.optJSONObject("message") ?: return null
        val id = o.optString("id")
        if (!validId(id)) return null
        val plain = o.optString("text_body").take(16_000)
        val htmlText = o.optString("html_text_body").take(16_000).ifBlank {
            if (plain.isBlank()) htmlAsPlainText(o.optString("html_body")) else ""
        }
        val safeHtml = o.optString("html_body").take(16_000)
        val links = NativeMailLinks.read(o.optJSONArray("safe_links"),plain,safeHtml)
        return AdminNativeDetail(
            id, o.optString("sender").take(180),
            o.optString("recipient").take(254),
            o.optString("subject").take(300),
            plain, htmlText,
            o.optString("possible_code").take(32),
            o.optLong("received_at"),
            safeHtml,
            links,intent(o.optJSONObject("mail_intent")),categoryOverride(o)
        )
    }
}
