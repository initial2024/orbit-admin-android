package de.kango99w.orbitadmin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun NativeAdminGlyphGallery(
    state: NativeGlyphSnapshot?, busy: Boolean, error: String,
    onRefresh: () -> Unit, onCheckin: () -> Unit, onDraw: () -> Unit,
    onEquip: (String) -> Unit, onBuy: (NativeGlyphItem) -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    var progressExpanded by remember { mutableStateOf(false) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val offers = state?.shop.orEmpty().associateBy { it.id }
    val catalog = state?.catalog.orEmpty()
    val selected = catalog.firstOrNull { it.id == selectedId }
        ?: offers[selectedId]
    val shown = when(tab) {
        1 -> catalog.filter { it.owned }
        2 -> offers.values.toList()
        else -> catalog
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive((96f * fontScale).dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("字符收藏", Modifier.semantics { heading() }, style = type.titleLarge)
                        Text("管理员专用收藏，与普通账号独立", style = type.bodySmall)
                    }
                    TextButton(enabled = !busy, onClick = onRefresh) { Text("刷新") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (error.isNotBlank()) Text(error.take(180), color = colors.error, style = type.bodySmall)
                if (state == null && !busy) Text("还没有读取到字符资料，请刷新重试。")
                if (state != null) {
                    Surface(shape = MaterialTheme.shapes.large, color = colors.primaryContainer) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(state.equipped?.symbol?.ifBlank { "✧" } ?: "✧", style = type.headlineMedium)
                            Column(Modifier.weight(1f)) {
                                Text(state.equipped?.name ?: "尚未佩戴", style = type.titleMedium)
                                Text("${state.points} 积分 · 连续 ${state.streak} 天", style = type.bodySmall)
                                Text("已收集 ${state.owned} / ${state.total}", style = type.labelMedium)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onCheckin, modifier = Modifier.weight(1f), enabled = !busy && !state.checkedIn) {
                            Text(if (state.checkedIn) "已签到" else "签到")
                        }
                        FilledTonalButton(onClick = onDraw, modifier = Modifier.weight(1f), enabled = !busy && state.draws > 0) {
                            Text("抽取 ${state.draws}")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("图鉴", "已拥有", "兑换").forEachIndexed { index, label ->
                            FilterChip(selected = tab == index, onClick = { tab = index }, label = { Text(label) })
                        }
                    }
                    if (state.activity.isNotEmpty()) {
                        OrbitSectionHeader("成就与保底", progressExpanded, { progressExpanded = !progressExpanded })
                        if (progressExpanded) state.activity.forEach { Text(it, style = type.bodySmall) }
                    }
                    if (shown.isEmpty()) Text(when (tab) {
                        1 -> "尚无已拥有的字符"
                        2 -> "暂无可兑换字符"
                        else -> "暂无字符图鉴"
                    }, style = type.bodyMedium)
                }
            }
        }
        items(shown, key = { it.id }) { item ->
            val actual = catalog.firstOrNull { it.id == item.id } ?: item
            Surface(shape = MaterialTheme.shapes.medium, color = if (actual.equipped) colors.secondaryContainer else colors.surfaceVariant) {
                Column(Modifier.fillMaxWidth().clickable(onClickLabel = "查看 ${actual.name}") { selectedId = item.id }
                    .heightIn(min = 84.dp).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(actual.symbol.ifBlank { "✧" }, style = type.headlineSmall)
                    Text(actual.name, style = type.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(when {
                        actual.equipped -> "佩戴中"
                        tab == 2 -> "${item.price} 积分"
                        actual.owned -> "已拥有"
                        else -> actual.rarity.ifBlank { "未解锁" }
                    }, style = type.labelSmall)
                }
            }
        }
    }
    if (selected != null) {
        val offer = offers[selected.id]
        AlertDialog(onDismissRequest = { selectedId = null },
            title = { Text("${selected.symbol} ${selected.name}") },
            text = { Text(listOf(selected.rarity, selected.description,
                if (selected.equipped) "佩戴中" else if (selected.owned) "已拥有"
                    else offer?.let { "${it.price} 游戏积分兑换" } ?: "未解锁")
                .filter { it.isNotBlank() }.joinToString("\n")) },
            confirmButton = {
                if (selected.owned && !selected.equipped) TextButton(enabled = !busy, onClick = {
                    selectedId = null; onEquip(selected.id)
                }) { Text("佩戴") }
                else if (!selected.owned && offer != null) TextButton(enabled = !busy && (state?.points ?: 0) >= offer.price, onClick = {
                    selectedId = null; onBuy(offer)
                }) { Text("兑换") }
            },
            dismissButton = { TextButton(onClick = { selectedId = null }) { Text("关闭") } })
    }
}

