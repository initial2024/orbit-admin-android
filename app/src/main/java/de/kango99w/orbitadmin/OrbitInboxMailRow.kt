package de.kango99w.orbitadmin

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Local only. Decorative initials must not be announced before the real sender. */
@Composable
internal fun OrbitLetterAvatar(label: String, sizeDp: Int = 40) {
    val clean = label.trim().trimStart('"')
    val initial = if (clean.isBlank()) "✉" else clean.substring(0, clean.offsetByCodePoints(0, 1)).uppercase()
    val colors = MaterialTheme.colorScheme
    val pair = when ((clean.hashCode() and Int.MAX_VALUE) % 3) {
        0 -> colors.primaryContainer to colors.onPrimaryContainer
        1 -> colors.secondaryContainer to colors.onSecondaryContainer
        else -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    Box(
        Modifier.size(sizeDp.dp).background(pair.first, CircleShape).clearAndSetSemantics {},
        contentAlignment = Alignment.Center
    ) {
        Text(initial, style = MaterialTheme.typography.titleMedium, color = pair.second, maxLines = 1)
    }
}

/** No body fetch or local read tracking. null is an unknown read state, not unread. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun OrbitInboxMailRow(
    sender: String, subject: String, receivedAt: String,
    unread: Boolean?, possibleCode: Boolean, historical: Boolean = false,
    enabled: Boolean = true, onOpen: () -> Unit, sourceLabel: String = "",
    manualLabel: String = "", selected: Boolean = false, selectionMode: Boolean = false,
    onLongPress: (() -> Unit)? = null, compact: Boolean = false,
    avatar: @Composable () -> Unit = { OrbitLetterAvatar(sender) }
) {
    val palette = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val traditional = MailCodeCandidate.isTraditionalChinese()
    val status = when (unread) {
        true -> if (traditional) "未讀" else "未读"
        false -> if (traditional) "已讀" else "已读"
        null -> null
    }
    // Retain the address, even when a message supplies a friendly display name.
    val identified = remember(sender) {
        PrivateContactPolicy.fromSender(sender)?.takeIf { it.name.isNotBlank() }
    }
    val senderTitle = identified?.let { sender.substringBefore('<').trim().trim('"') } ?: sender.ifBlank { if (traditional) "未知寄件者" else "未知发件人" }
    Surface(
        modifier = Modifier.fillMaxWidth()
            .combinedClickable(
                enabled = enabled, role = if (selectionMode) Role.Checkbox else Role.Button,
                onClick = onOpen, onLongClick = onLongPress,
                onLongClickLabel = if (onLongPress == null) null else if (traditional) "選取郵件" else "选择邮件"
            )
            .semantics {
                if (selectionMode) toggleableState = ToggleableState(selected)
                else if (status != null) stateDescription = status
            },
        color = if (selected) palette.primaryContainer else palette.surface
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (compact) 8.dp else 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                    if (selectionMode) Checkbox(checked = selected, onCheckedChange = null, modifier = Modifier.clearAndSetSemantics {})
                    else avatar()
                    if (unread == true) {
                        Box(Modifier.align(Alignment.TopEnd).size(12.dp)
                            .background(if (selected) palette.primaryContainer else palette.surface, CircleShape)
                            .padding(2.dp).background(palette.primary, CircleShape))
                    }
                }
                BoxWithConstraints(Modifier.weight(1f)) {
                    val placeTimeBelow = maxWidth < (if (compact) 192.dp else 235.dp) || LocalDensity.current.fontScale > 1.15f || receivedAt.length > 16
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(senderTitle, Modifier.weight(1f), maxLines = if (placeTimeBelow) 2 else 1,
                                overflow = TextOverflow.Ellipsis, style = type.titleSmall,
                                fontWeight = if (unread == true) FontWeight.Bold else FontWeight.Medium)
                            if (!placeTimeBelow && receivedAt.isNotBlank()) {
                                Text(receivedAt, style = type.labelSmall, color = if (unread == true) palette.primary else palette.onSurfaceVariant)
                            }
                        }
                        if (identified != null && !compact) {
                            Text(sender.substringAfter('<').substringBefore('>').trim(), style = type.bodySmall, color = palette.onSurfaceVariant,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Text(subject.ifBlank { if (traditional) "（無主旨）" else "（无主题）" },
                            maxLines = 2, overflow = TextOverflow.Ellipsis, style = type.bodyMedium,
                            color = if (unread == false) palette.onSurfaceVariant else palette.onSurface,
                            fontWeight = if (unread == true) FontWeight.SemiBold else FontWeight.Normal)
                        if ((placeTimeBelow && receivedAt.isNotBlank()) || sourceLabel.isNotBlank() ||
                            possibleCode || historical || manualLabel.isNotBlank()) {
                            FlowRow(
                                modifier = Modifier.padding(top = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                if (placeTimeBelow && receivedAt.isNotBlank()) Text(receivedAt, style = type.labelSmall, color = palette.onSurfaceVariant)
                                if (historical) Text(if (traditional) "未核驗" else "未核验", style = type.labelSmall, color = palette.onSurfaceVariant)
                                else if (possibleCode) {
                                    Surface(shape = RoundedCornerShape(6.dp), color = palette.secondaryContainer) {
                                        Text(if (traditional) "疑似驗證" else "疑似验证", Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                            style = type.labelSmall, color = palette.onSecondaryContainer)
                                    }
                                }
                                if (sourceLabel.isNotBlank()) Text(sourceLabel, style = type.labelSmall, color = palette.primary)
                                if (manualLabel.isNotBlank()) Text(manualLabel, style = type.labelSmall, color = palette.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(start = 70.dp), color = palette.outline.copy(alpha = .18f))
        }
    }
}
