package de.kango99w.orbitadmin

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

internal const val AGENDA_PRIVACY = "本地日历：日程仅保存在此设备，不上传服务器"

@Composable
internal fun LocalAgendaButton(open: () -> Unit) {
    TextButton(onClick = open, modifier = Modifier.testTag("local-calendar-nav")) { Text("日历") }
}

/**
 * Root-level navigation inside the unlocked, FLAG_SECURE mail surface.
 * Not a compose dialog; neither workspace needs to enter private mail.
 * Do not retain the destination or editor across locks or identity changes.
 */
@Composable
internal fun LocalAgendaNavigation(store: PrivateSentStore, currentScope: () -> LocalAgendaScope?,
                                   workspace: @Composable (open: () -> Unit) -> Unit) {
    var selected by remember { mutableStateOf<LocalAgendaScope?>(null) }
    var unavailable by remember { mutableStateOf(false) }
    val page = selected
    if (page == null) {
        workspace {
            val access = currentScope()
            if (access == null) unavailable = true else selected = access
        }
        if (unavailable) AlertDialog(
            onDismissRequest = { unavailable = false },
            title = { Text("本地日历") },
            text = { Text("请先在当前邮箱完成账号登录或设备绑定。日程仅保存在此设备，不上传服务器。") },
            confirmButton = { TextButton(onClick = { unavailable = false }) { Text("知道了") } }
        )
    } else {
        BackHandler { selected = null }
        key(page, store) {
            AgendaSession(page, store, { currentScope() == page }, { selected = null })
        }
    }
}

@Composable
private fun AgendaSession(page: LocalAgendaScope, store: PrivateSentStore, stillAuthorized: () -> Boolean,
                          onDismiss: () -> Unit) {
    val owner = page.owner
    val epoch = remember { store.epoch() }
    fun authorized() = stillAuthorized() && epoch == store.epoch()
    if (!authorized()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    var zone by remember { mutableStateOf(ZoneId.systemDefault()) }
    var today by remember { mutableStateOf(LocalDate.now(zone)) }
    var slots by remember { mutableStateOf<List<AgendaSlot>?>(null) }
    var memos by remember { mutableStateOf<List<AgendaMemo>?>(null) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        while (authorized()) {
            zone = ZoneId.systemDefault()
            today = LocalDate.now(zone)
            delay(30_000L)
        }
        onDismiss()
    }
    LaunchedEffect(zone) {
        loading = true
        val result = withContext(Dispatchers.IO) {
            page.slots(zone) { store.load(owner, epoch) } to store.memos(owner, epoch)
        }
        if (authorized()) {
            slots = result.first
            memos = result.second
            loading = false
        } else onDismiss()
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        else AgendaScreen(today, zone, slots, memos, onDismiss, page.includeReceipts,
            LocalAgendaScope.isOrdinary(owner)) { before, after ->
            if (!authorized()) false
            else {
                val ok = withContext(Dispatchers.IO) { store.replaceMemos(owner, epoch, before, after) }
                if (ok && authorized()) {
                    memos = after
                    true
                } else false
            }
        }
    }
}

private data class MemoEdit(val memo: AgendaMemo, val deleting: Boolean = false)

@Composable
internal fun AgendaScreen(today: LocalDate, zone: ZoneId, slots: List<AgendaSlot>?, memos: List<AgendaMemo>?,
                          onDismiss: () -> Unit, showReceipts: Boolean = false, deviceBound: Boolean = false,
                          persist: suspend (List<AgendaMemo>, List<AgendaMemo>) -> Boolean) {
    var date by remember { mutableStateOf(today) }
    var first by remember { mutableStateOf(DayOfWeek.MONDAY) }
    var edit by remember { mutableStateOf<MemoEdit?>(null) }
    val month = YearMonth.from(date)
    val colors = MaterialTheme.colorScheme
    val canShowReceipts = showReceipts && !deviceBound
    val visibleSlots = if (canShowReceipts) slots else emptyList()
    val counts = remember(memos, visibleSlots) {
        (memos.orEmpty().map { it.date } + visibleSlots.orEmpty().map { it.day }).groupingBy { it }.eachCount()
    }
    val local = memos.orEmpty().filter { it.date == date }
    val scheduled = visibleSlots.orEmpty().filter { it.day == date }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("日历", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            TextButton(onClick = { date = today }) { Text("今天") }
            TextButton(onClick = onDismiss) { Text("返回") }
        }
        Text(AGENDA_PRIVACY, color = colors.primary, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
        HorizontalDivider()
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
               verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${date.year} 年 ${date.monthValue} 月", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(enabled = !(date.year == 1 && date.monthValue == 1),
                    onClick = { date = date.minusMonths(1) }) { Text("上月") }
                TextButton(enabled = !(date.year == 9999 && date.monthValue == 12),
                    onClick = { date = date.plusMonths(1) }) { Text("下月") }
            }
            AgendaGrid(month, first, counts, date, today) { date = it }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("圆点表示有事项", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                TextButton(onClick = {
                    first = if (first == DayOfWeek.MONDAY) DayOfWeek.SUNDAY else DayOfWeek.MONDAY
                }) { Text(if (first == DayOfWeek.MONDAY) "周一起始" else "周日起始") }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val weekday = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.CHINA)
                Text("${date.monthValue} 月 ${date.dayOfMonth} 日 · $weekday", Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium)
                if (memos != null && memos.size < AgendaMemo.LIMIT)
                    FilledTonalButton(onClick = { edit = MemoEdit(AgendaMemo(UUID.randomUUID().toString(), date, "")) }) {
                        Text("记一件事")
                    }
            }
            if (memos == null) Text("本机记事无法读取，已禁止写入。", color = colors.error)
            else if (memos.size >= AgendaMemo.LIMIT) Text("本机记事已满，请先删除不再需要的事项。", color = colors.error)
            if (visibleSlots == null) Text("发信回执无法读取，未列出定时记录。", color = colors.error)
            if (visibleSlots != null && memos != null && local.isEmpty() && scheduled.isEmpty())
                Text(if (canShowReceipts) "当天没有本机记事或定时记录" else "当天没有本机记事",
                    color = colors.onSurfaceVariant)
            local.forEach { memo ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(start = 14.dp, top = 12.dp, end = 14.dp)) {
                        Text(memo.text, style = MaterialTheme.typography.bodyLarge)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("本机记事", Modifier.weight(1f), color = colors.primary, style = MaterialTheme.typography.labelMedium)
                            TextButton(onClick = { edit = MemoEdit(memo) }) { Text("编辑") }
                            TextButton(onClick = { edit = MemoEdit(memo, true) }) { Text("删除", color = colors.error) }
                        }
                    }
                }
            }
            scheduled.forEach { item ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(item.time + "  ·  定时发信回执", color = colors.primary, style = MaterialTheme.typography.labelLarge)
                        Text(item.subject, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            Text("日程按当前身份在本机加密保存，不发通知。清除本机网站数据时会一并删除。" +
                (if (deviceBound) "更换设备绑定后无法读取原日程。" else ""),
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            if (canShowReceipts) Text("按本机时区 ${zone.id} 显示最近 100 条外部发信回执中的定时记录，排除已确认取消的记录。不代表已送达。",
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (memos != null) edit?.let { request ->
        key(request) { MemoEditor(request, memos, { edit = null }, persist) }
    }
}

@Composable
private fun AgendaGrid(month: YearMonth, first: DayOfWeek, counts: Map<LocalDate, Int>,
                       date: LocalDate, today: LocalDate, pick: (LocalDate) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val weeks = remember(month, first) { MailAgenda.weeks(month, first) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Keep seven aligned, accessible columns. At 280dp or large type the grid pans instead of clipping.
        val size = maxOf(48.dp, (32 * LocalDensity.current.fontScale).dp)
        val width = maxOf(maxWidth, size * 7)
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            Column(Modifier.width(width)) {
                Row(Modifier.fillMaxWidth()) {
                    repeat(7) { i ->
                        Box(Modifier.weight(1f).padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                            Text(first.plus(i.toLong()).getDisplayName(TextStyle.NARROW, Locale.CHINA),
                                color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                weeks.forEach { week ->
                    Row(Modifier.fillMaxWidth()) {
                        week.forEach { day ->
                            if (day == null) Spacer(Modifier.weight(1f).height(size))
                            else {
                                val active = day == date
                                val n = counts[day] ?: 0
                                val description = day.toString() + (if (day == today) "，今天" else "") + "，$n 项"
                                val ink = if (active) colors.onPrimary else if (day == today) colors.primary else colors.onSurface
                                Box(Modifier.weight(1f).height(size).testTag("agenda-$day")
                                    .clip(CircleShape).clickable(role = Role.Button) { pick(day) }
                                    .semantics { contentDescription = description; selected = active },
                                    contentAlignment = Alignment.Center) {
                                    Box(Modifier.size(size - 4.dp).clip(CircleShape)
                                        .background(if (active) colors.primary else Color.Transparent)
                                        .then(if (!active && day == today) Modifier.border(1.dp, colors.primary, CircleShape) else Modifier),
                                        contentAlignment = Alignment.Center) {
                                        Text(day.dayOfMonth.toString(), Modifier.clearAndSetSemantics { },
                                            color = ink, style = MaterialTheme.typography.bodyMedium)
                                        if (n > 0) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)
                                            .size(4.dp).background(ink, CircleShape))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoEditor(request: MemoEdit, before: List<AgendaMemo>, close: () -> Unit,
                       persist: suspend (List<AgendaMemo>, List<AgendaMemo>) -> Boolean) {
    val original = request.memo
    val adding = before.none { it.id == original.id }
    var text by remember { mutableStateOf(original.text) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val updated = original.copy(text = text.trim())
    AlertDialog(
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = { if (!busy) close() },
        title = { Text(if (request.deleting) "删除这条本机记事？" else if (adding) "新增记事" else "编辑记事") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(original.date.toString())
                if (request.deleting) Text(original.text)
                else OutlinedTextField(value = text, onValueChange = { if (it.length <= AgendaMemo.MAX_TEXT) text = it },
                    enabled = !busy, singleLine = true, label = { Text("本机记事") },
                    supportingText = { Text("${text.length} / ${AgendaMemo.MAX_TEXT} · 无系统通知") },
                    modifier = Modifier.fillMaxWidth().testTag("agenda-input"))
                if (failed) Text("变更未确认，请重新打开日历核对。", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && !failed && (request.deleting || updated.valid()), onClick = {
                if (!busy) {
                    busy = true
                    val after = when {
                        request.deleting -> before.filterNot { it.id == original.id }
                        adding -> before + updated
                        else -> before.map { if (it.id == original.id) updated else it }
                    }
                    scope.launch {
                        if (persist(before, after)) close()
                        else { failed = true; busy = false }
                    }
                }
            }) { Text(if (request.deleting) "确认删除" else "保存") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = close) { Text("取消") } }
    )
}
