package de.kango99w.orbitadmin

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * A binding is a local device grant, not a mailbox address. The ordinary
 * namespace can never collide with a private sender username (no colon).
 * Keep the original administrator owner unchanged for existing encrypted notes.
 */
internal data class LocalAgendaScope private constructor(val owner: String, val includeReceipts: Boolean) {
    companion object {
        private val ordinaryOwner = Regex("ordinary:[A-Fa-f0-9]{8}(-[A-Fa-f0-9]{4}){3}-[A-Fa-f0-9]{12}")
        fun isOrdinary(owner: String) = ordinaryOwner.matches(owner)

        fun ordinary(binding: String?): LocalAgendaScope? {
            if (binding == null) return null
            val owner = "ordinary:$binding"
            return if (isOrdinary(owner)) LocalAgendaScope(owner, false) else null
        }

        fun administrator(verifiedName: String?, privateSender: String?): LocalAgendaScope? {
            if (verifiedName == null || !PrivateMailDraftStore.validOwner(verifiedName)) return null
            return LocalAgendaScope(verifiedName, privateSender == verifiedName)
        }
    }

    // Don't even open the receipt store for ordinary or unverified senders.
    fun slots(zone: ZoneId, read: () -> List<PrivateSentReceipt>?): List<AgendaSlot>? =
        if (includeReceipts && !isOrdinary(owner)) read()?.let { MailAgenda.project(it, zone) }
        else emptyList()
}

/** A local date is a floating day, not midnight UTC. No background notifications. */
internal data class AgendaMemo(val id: String, val date: LocalDate, val text: String) {
    fun valid() = runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false) &&
        date.year in 1..9999 && text.length in 1..MAX_TEXT && text.isNotBlank() &&
        text == text.trim() && text.none { it.isISOControl() } &&
        text.toByteArray(Charsets.UTF_8).toString(Charsets.UTF_8) == text

    companion object {
        const val MAX_TEXT = 100
        const val LIMIT = 256

        fun validList(items: List<AgendaMemo>) = items.size <= LIMIT && items.all { it.valid() } &&
            items.map { it.id }.distinct().size == items.size

        fun encode(items: List<AgendaMemo>): JSONArray {
            require(validList(items))
            return JSONArray().also { array ->
                items.forEach { item ->
                    array.put(JSONObject().put("id", item.id).put("date", item.date.toString()).put("text", item.text))
                }
            }
        }

        fun decode(array: JSONArray): List<AgendaMemo>? {
            if (array.length() > LIMIT) return null
            return runCatching {
                List(array.length()) { i ->
                    val row = array.getJSONObject(i)
                    AgendaMemo(row.get("id") as String, LocalDate.parse(row.get("date") as String),
                        row.get("text") as String)
                }.takeIf { validList(it) }
            }.getOrNull()
        }
    }
}

internal data class AgendaSlot(val day: LocalDate, val time: String, val subject: String)

internal object MailAgenda {
    private val clock = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

    fun weeks(month: YearMonth, firstDay: DayOfWeek): List<List<LocalDate?>> {
        val offset = (month.atDay(1).dayOfWeek.value - firstDay.value + 7) % 7
        val cells = ((offset + month.lengthOfMonth() + 6) / 7) * 7
        return List(cells) { index ->
            val day = index - offset + 1
            if (day in 1..month.lengthOfMonth()) month.atDay(day) else null
        }.chunked(7)
    }

    // Preserve absolute ordering across DST changes; don't retain addresses or provider IDs in the view.
    fun project(rows: List<PrivateSentReceipt>, zone: ZoneId): List<AgendaSlot> =
        rows.filter { !it.canceled && it.scheduledAt.isNotBlank() }.mapNotNull { row ->
            runCatching { Instant.parse(row.scheduledAt) to row.subject }.getOrNull()
        }.sortedBy { it.first }.map { (instant, subject) ->
            val local = instant.atZone(zone)
            AgendaSlot(local.toLocalDate(), local.format(clock), subject)
        }
}
