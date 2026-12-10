package de.kango99w.orbitadmin

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun RepiOfflineResearchPanel(snapshot:RepiOfflineResearchStatus?,busy:Boolean,onRefresh:()->Unit){
    var expanded by remember{mutableStateOf(true)}
    var page by remember{mutableStateOf(0)}
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            TextButton(onClick={expanded=!expanded}){Text(if(expanded)"离线库存研究 · 收起" else "离线库存研究 · 展开")}
            if(expanded){
                Text("独立历史日线实验 · 仅读取已保存成果",style=MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick=onRefresh,enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("读取离线研究成果")}
                if(snapshot==null)Text("尚无有效回执。旧版主机可能未提供接口；不显示假数据。")
                else{
                    val fmt=DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())
                    Text("回执读取于 "+fmt.format(Instant.ofEpochSecond(snapshot.observed)),style=MaterialTheme.typography.bodySmall)
                    Text("完成 ${snapshot.completed}/${snapshot.planned} · 待研究 ${snapshot.pending}",style=MaterialTheme.typography.titleMedium)
                    if(snapshot.planned>0)LinearProgressIndicator(progress={snapshot.completed.toFloat()/snapshot.planned},modifier=Modifier.fillMaxWidth())
                    Text("已验库存 ${snapshot.windows} 窗口 · ${snapshot.bars} 根 · 待复核 ${snapshot.review}")
                    Text("测试折 ${snapshot.assetFolds} · 不同日期块 ${snapshot.distinctBlocks} · 独立验证 0",style=MaterialTheme.typography.bodySmall)
                    Text("当前训练进程状态未知。历史结果未验证复权及行情实际可用时刻。",style=MaterialTheme.typography.bodySmall)
                    val pages=snapshot.items.chunked(3)
                    val index=page.coerceIn(0,(pages.size-1).coerceAtLeast(0))
                    for(r in pages.getOrNull(index).orEmpty()){
                        HorizontalDivider()
                        Text("${r.symbol} · ${r.bars} 根 · ${r.folds} 折",style=MaterialTheme.typography.titleSmall)
                        fun pct(v:Double)=String.format(Locale.ROOT,"%+.2f%%",v)
                        Text("模型 "+pct(r.net)+" · EMA "+pct(r.ema))
                        Text("持有 "+pct(r.hold)+" · 最大回撤 "+String.format(Locale.ROOT,"%.2f%%",r.drawdown))
                        Text("盈利折 ${r.positive}/${r.folds} · 实验 "+r.id.take(12),style=MaterialTheme.typography.bodySmall)
                    }
                    RepiPageControls(index,pages.size){page=it}
                }
                Text("模拟平均收益不等于实际成交收益；无自动交易能力。",style=MaterialTheme.typography.bodySmall)
            }
        }
    }
}
