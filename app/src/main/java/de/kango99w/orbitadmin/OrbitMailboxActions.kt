package de.kango99w.orbitadmin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Top row for a selected admin mailbox, not a workspace or authentication switch. */
@Composable
internal fun OrbitSelectedMailboxBar(
    address: String, description: String, inReader: Boolean, busy: Boolean,
    onBack: () -> Unit, onCopy: () -> Unit, maintenanceLabel: String,
    onMaintain: () -> Unit, onDeleteMailbox: () -> Unit
) {
    var menu by remember(address, inReader) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_mail_back), contentDescription = if (inReader) "返回邮件列表" else "返回邮箱列表")
        }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp, vertical = 4.dp)) {
            Text(address, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!inReader) Text(description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!inReader) Box {
            IconButton(onClick = { menu = true }) {
                Icon(painterResource(R.drawable.ic_more), contentDescription = "邮箱操作")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("复制邮箱地址") }, onClick = { menu = false; onCopy() })
                DropdownMenuItem(enabled = !busy, text = { Text(maintenanceLabel) }, onClick = { menu = false; onMaintain() })
                DropdownMenuItem(enabled = !busy, text = { Text("删除此邮箱", color = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; onDeleteMailbox() })
            }
        }
    }
}

@Composable
internal fun OrbitAdminFolderBar(
    spam: Boolean, inboxCount: Int?, spamCount: Int?, unreadInFolder: Int?,
    onFolder: ((Boolean) -> Unit)?, onBlacklist: () -> Unit,
    refreshing: Boolean, onSync: () -> Unit, onSelect: (() -> Unit)?
) {
    var menu by remember { mutableStateOf(false) }
    fun title(label: String, count: Int?) = label + (count?.let { " · $it" } ?: "")
    val active = if (spam) title("垃圾邮件", spamCount) else title("收件箱", inboxCount)
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Column(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).then(
                    if (onFolder == null) Modifier else Modifier.clickable(
                        role = Role.Button, onClickLabel = "选择邮件文件夹", onClick = { menu = true })
                ).padding(vertical = 5.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(active + if (onFolder != null) " ▾" else "", style = MaterialTheme.typography.titleMedium)
                if (unreadInFolder != null) Text("本文件夹未读 · $unreadInFolder",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (onFolder != null) DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text((if (!spam) "✓ " else "") + title("收件箱", inboxCount)) },
                    onClick = { menu = false; onFolder(false) })
                DropdownMenuItem(text = { Text((if (spam) "✓ " else "") + title("垃圾邮件", spamCount)) },
                    onClick = { menu = false; onFolder(true) })
                HorizontalDivider()
                DropdownMenuItem(text = { Text("黑名单") }, onClick = { menu = false; onBlacklist() })
            }
        }
        if (onSelect != null) TextButton(onClick = onSelect) { Text("多选") }
        IconButton(enabled = !refreshing, onClick = onSync) {
            Icon(painterResource(R.drawable.ic_refresh), contentDescription = "重新同步")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OrbitBatchBar(
    count: Int, canSelect: Boolean, onSelectAll: () -> Unit,
    onInvert: () -> Unit, onCancel: () -> Unit, onDelete: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), color = colors.secondaryContainer) {
        FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Column(Modifier.heightIn(min = 48.dp).padding(end = 4.dp), verticalArrangement = Arrangement.Center) {
                Text("已选 $count 封", style = MaterialTheme.typography.titleSmall, color = colors.onSecondaryContainer)
            }
            TextButton(enabled = canSelect, onClick = onSelectAll) { Text("全选") }
            TextButton(enabled = canSelect, onClick = onInvert) { Text("反选") }
            TextButton(onClick = onCancel) { Text("取消") }
            TextButton(enabled = canSelect && count in 1..50, onClick = onDelete) {
                Text("删除所选", color = if (canSelect && count in 1..50) colors.error else colors.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OrbitReaderActionStrip(
    busy: Boolean, onReply: (() -> Unit)? = null, onForward: (() -> Unit)? = null,
    onConnect: (() -> Unit)? = null, onDelete: (@Composable () -> Unit)? = null
) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onReply != null || onForward != null) {
            FilledTonalButton(enabled = !busy && onReply != null, onClick = { onReply?.invoke() }) { Text("回复") }
            OutlinedButton(enabled = !busy && onForward != null, onClick = { onForward?.invoke() }) { Text("转发") }
        } else if (onConnect != null) {
            TextButton(enabled = !busy, onClick = onConnect) { Text("连接私人发信以回复 / 转发") }
        }
        onDelete?.invoke()
    }
}

/** Composer is scrollable, but the send confirmation entry stays in reach. */
@Composable
internal fun OrbitComposerFrame(
    footer: (@Composable () -> Unit)?,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxSize().imePadding()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
        if (footer != null) footer()
    }
}

@Composable
internal fun OrbitSendBar(ready: Boolean, busy: Boolean, scheduled: Boolean, onConfirm: () -> Unit) {
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            val wide = maxWidth > 305.dp && LocalDensity.current.fontScale <= 1.25f
            val send: @Composable (Modifier) -> Unit = { modifier ->
                Button(enabled = ready && !busy, onClick = onConfirm, modifier = modifier) {
                    Text(if (busy) "正在提交…" else if (scheduled) "安排发送" else "发送邮件")
                }
            }
            if (wide) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("发送前先确认收件人", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                send(Modifier)
            } else send(Modifier.fillMaxWidth())
        }
    }
}
