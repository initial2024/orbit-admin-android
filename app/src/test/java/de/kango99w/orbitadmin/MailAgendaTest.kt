package de.kango99w.orbitadmin

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID

class MailAgendaTest {
    @Test fun ordinaryScopeIsIndependentOfSenderAndCannotReadItsReceipts() {
        val binding = UUID.randomUUID().toString()
        assertNull(LocalAgendaScope.ordinary(null))
        assertNull(LocalAgendaScope.ordinary("admin"))
        assertNull(LocalAgendaScope.ordinary("-".repeat(36)))
        val ordinary = requireNotNull(LocalAgendaScope.ordinary(binding))
        assertEquals(ordinary, LocalAgendaScope.ordinary(binding))
        assertNotEquals(ordinary, LocalAgendaScope.ordinary(UUID.randomUUID().toString()))
        assertFalse(PrivateMailDraftStore.validOwner(ordinary.owner))
        assertNull(LocalAgendaScope.administrator(ordinary.owner, ordinary.owner))
        assertNull(LocalAgendaScope.administrator(null, "admin"))
        assertNull(LocalAgendaScope.administrator("a".repeat(33), "a".repeat(32)))
        val basic = requireNotNull(LocalAgendaScope.administrator("admin", null))
        assertEquals("admin", basic.owner)
        assertEquals(basic, LocalAgendaScope.administrator("admin", "other"))
        for (scope in listOf(ordinary, basic)) {
            assertFalse(scope.includeReceipts)
            assertEquals(emptyList<AgendaSlot>(), scope.slots(ZoneId.of("UTC")) { error("must not read mail") })
        }
        val entitled = requireNotNull(LocalAgendaScope.administrator("admin", "admin"))
        assertTrue(entitled.includeReceipts)
        assertEquals(basic.owner, entitled.owner)
        assertNull(entitled.slots(ZoneId.of("UTC")) { null })
    }

    @Test fun agendaIsAStandaloneLocalRouteWithNoMailOrServerDispatch() {
        val root = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
        fun read(file: String) = File(root, "java/de/kango99w/orbitadmin/$file.kt").readText()
        val activity = read("MainActivity")
        val scope = activity.substringAfter("private fun currentAgendaScope()").substringBefore("private fun AdminScreen()")
        assertTrue(scope.contains("if (!unlocked) return null"))
        assertTrue(scope.contains("MailWorkspace.ORDINARY -> LocalAgendaScope.ordinary(nativeDeviceClient.currentId())"))
        assertTrue(scope.contains("privateDraftScope()"))
        assertTrue(scope.contains("privateMailClient.hasLocalSession()"))
        val toolbar = activity.substringAfter("// Single non-overlapping toolbar").substringBefore("bottomBar = {")
        assertTrue(toolbar.contains("LocalAgendaButton(openCalendar)"))
        assertTrue(activity.contains("LocalAgendaNavigation(privateSentStore, ::currentAgendaScope)"))
        val store = read("PrivateSentStore")
        assertTrue(store.contains("context.noBackupFilesDir"))
        assertTrue(File(root, "AndroidManifest.xml").readText().contains("android:allowBackup=\"false\""))
        val code = listOf(scope, read("LocalAgendaPage"), read("MailAgenda"), store).joinToString()
        for (call in listOf("https://", "http://", "java.net.", "okhttp", ".fetch(", ".post(",
                            "WorkManager", "openSection(", "connectPrivateMail(", "refreshNative",
                            "ContentResolver", "CalendarContract", "WebView", "Intent(")) {
            assertFalse("local calendar must not dispatch: $call", code.contains(call))
        }
    }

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
