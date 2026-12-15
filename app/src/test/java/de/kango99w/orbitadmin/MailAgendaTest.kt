package de.kango99w.orbitadmin

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID

class MailAgendaTest {
    @Test fun leapYearsWeekStartAndEveryDayExactlyOnce() {
        for (year in 2000..2099) for (m in 1..12) {
            val month = YearMonth.of(year, m)
            for (start in listOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY)) {
                val weeks = MailAgenda.weeks(month, start)
                assertTrue(weeks.size in 4..6)
                assertTrue(weeks.all { it.size == 7 })
                val days = weeks.flatten().filterNotNull()
                assertEquals((1..month.lengthOfMonth()).map { month.atDay(it) }, days)
                weeks.forEach { week ->
                    week.forEachIndexed { i, day -> if (day != null) assertEquals(start.plus(i.toLong()), day.dayOfWeek) }
                }
            }
        }
        assertEquals(LocalDate.of(2028, 2, 29), LocalDate.of(2028, 1, 31).plusMonths(1))
        assertEquals(LocalDate.of(2027, 1, 1), LocalDate.of(2026, 12, 1).plusMonths(1))
    }

    @Test fun projectionUsesLocalDateAndExcludesCanceledUnscheduledAndBadDates() {
        fun row(text: String, at: String, canceled: Boolean = false) =
            PrivateSentReceipt("fixture", "ignored", "ignored", text, 1L, at, canceled)
        val rows = listOf(row("later", "2026-12-31T16:05:00Z"), row("now", ""),
            row("earlier", "2026-12-31T15:59:00Z"), row("bad", "invalid"),
            row("canceled", "2026-12-31T16:00:00Z", true))
        val china = MailAgenda.project(rows, ZoneId.of("Asia/Shanghai"))
        assertEquals(listOf(AgendaSlot(LocalDate.of(2026,12,31), "23:59", "earlier"),
            AgendaSlot(LocalDate.of(2027,1,1), "00:05", "later")), china)
        assertTrue(MailAgenda.project(rows, ZoneId.of("UTC")).all { it.day.year == 2026 })
    }

    @Test fun memosRoundTripAndRejectInvalidOrDuplicateData() {
        val item = AgendaMemo(UUID.randomUUID().toString(), LocalDate.of(2028, 2, 29), "小组会")
        assertEquals(listOf(item), AgendaMemo.decode(AgendaMemo.encode(listOf(item))))
        assertFalse(AgendaMemo.validList(listOf(item, item)))
        assertFalse(item.copy(text = " ").valid())
        assertFalse(item.copy(text = "x".repeat(101)).valid())
        assertFalse(item.copy(text = "a\nb").valid())
        assertNull(AgendaMemo.decode(JSONArray("[1]")))
        assertFalse(AgendaMemo.validList(List(257) { item.copy(id = UUID.randomUUID().toString()) }))
    }
}
