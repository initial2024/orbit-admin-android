package de.kango99w.orbitadmin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun OrbitMailboxHeader(
    address: String, count: Int, managing: Boolean, refreshing: Boolean,
    onAccount: () -> Unit, onRefresh: () -> Unit,
    onSwitch: () -> Unit, onCreate: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        val stack = maxWidth < 320.dp || LocalDensity.current.fontScale > 1.25f
        val actions: @Composable () -> Unit = {
            IconButton(enabled = !refreshing, onClick = onRefresh) {
                Icon(painterResource(R.drawable.ic_refresh), contentDescription = "刷新")
            }
            TextButton(onClick = onSwitch) { Text(if (managing) "返回收件箱" else "切换邮箱") }
            if (managing) FilledTonalButton(onClick = onCreate) { Text("＋ 新建") }
        }
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = 56.dp)
                        .clickable(role = Role.Button, onClickLabel = "账户详情", onClick = onAccount)
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OrbitLetterAvatar(address, 38)
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (managing) "邮箱管理 · $count" else "收件箱 · $count",
                            Modifier.semantics { heading() }, style = type.titleMedium, fontWeight = FontWeight.SemiBold
                        )
                        Text(address.ifBlank { "尚未选择邮箱" }, style = type.bodySmall,
                            color = colors.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (!stack || address.isNotBlank()) {
                        Text("›", style = type.titleMedium, color = colors.primary,
                            modifier = Modifier.clearAndSetSemantics {})
                    }
                }
                if (!stack && !managing) actions()
            }
            if (stack || managing) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    actions()
                }
            }
        }
    }
}

@Composable
internal fun OrbitSearchToolbar(
    managing: Boolean, expanded: Boolean, query: String,
    canSearchAll: Boolean, busy: Boolean, canFilter: Boolean, codesOnly: Boolean,
    onToggle: () -> Unit, onSearchAll: () -> Unit, onCodes: () -> Unit,
    compact: Boolean = false, onDensity: (() -> Unit)? = null
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(onClick = onToggle, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
            Row(
                Modifier.widthIn(min = 126.dp, max = 190.dp).heightIn(min = 44.dp).padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(painterResource(R.drawable.ic_mail_search), contentDescription = null,
                    modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(when {
                    expanded -> "返回列表"
                    query.isNotBlank() -> "搜索 · $query"
                    managing -> "搜索邮箱"
                    else -> "搜索邮件"
                }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (canSearchAll || canFilter || onDensity != null) {
            var toolsExpanded by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            Box {
                TextButton(onClick = { toolsExpanded = true }) { Text("筛选与显示") }
                DropdownMenu(expanded = toolsExpanded, onDismissRequest = { toolsExpanded = false }) {
                    if (canSearchAll) DropdownMenuItem(enabled = !busy, text = { Text("跨邮箱搜索") },
                        onClick = { toolsExpanded = false; onSearchAll() })
                    if (canFilter) DropdownMenuItem(text = { Text(if (codesOnly) "显示所有邮件" else "只看疑似验证邮件") },
                        onClick = { toolsExpanded = false; onCodes() })
                    if (onDensity != null) DropdownMenuItem(text = { Text(if (compact) "舒展列表" else "紧凑列表") },
                        onClick = { toolsExpanded = false; onDensity() })
                }
            }
        }
    }
}

/** Real envelope data in reading order. This header neither resolves contacts nor fetches content. */
@Composable
internal fun OrbitMessageHeading(
    subject: String, sender: String, recipient: String, time: String,
    internalMail: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (internalMail) {
            Surface(shape = CircleShape, color = colors.secondaryContainer) {
                Text("内部邮件 · 非外部收信", Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    color = colors.onSecondaryContainer, style = type.labelMedium)
            }
        }
        Text(subject.ifBlank { "（无主题）" }, Modifier.semantics { heading() },
            style = type.titleLarge, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OrbitLetterAvatar(sender)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(sender.ifBlank { "未知发件人" }, style = type.titleSmall)
                Text("收件人：" + recipient.ifBlank { "未提供" }, style = type.bodySmall, color = colors.onSurfaceVariant)
                if (time.isNotBlank()) Text(time, style = type.labelSmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun OrbitComposeFields(
    subject: String, body: String, enabled: Boolean,
    onSubject: (String) -> Unit, onBody: (String) -> Unit,
    bodyLabel: String, bodyLimit: Int
) {
    val colors = MaterialTheme.colorScheme
    val fieldColors = TextFieldDefaults.colors(
        focusedContainerColor = colors.surface, unfocusedContainerColor = colors.surface,
        unfocusedIndicatorColor = colors.outline.copy(alpha = .26f)
    )
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surface) {
        Column {
            TextField(
                value = subject, onValueChange = { onSubject(it.take(200)) },
                label = { Text("主题") }, singleLine = true, enabled = enabled,
                colors = fieldColors, textStyle = MaterialTheme.typography.titleMedium,
                supportingText = if (subject.length >= 180) {{ Text(subject.length.toString() + "/200") }} else null,
                modifier = Modifier.fillMaxWidth()
            )
            TextField(
                value = body, onValueChange = { onBody(it.take(bodyLimit)) },
                label = { Text(bodyLabel) }, enabled = enabled, colors = fieldColors,
                minLines = 5, maxLines = 12, textStyle = MaterialTheme.typography.bodyLarge,
                supportingText = if (body.length >= bodyLimit * 9 / 10) {{ Text(body.length.toString() + "/" + bodyLimit) }} else null,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
