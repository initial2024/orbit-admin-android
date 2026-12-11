package de.kango99w.orbitadmin

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
internal fun RepiCampaignPanel(snapshot:RepiCampaign?,busy:Boolean,onRefresh:()->Unit,foreground:Boolean=true,clock:()->Long={Instant.now().epochSecond}){
    var expanded by remember{mutableStateOf(false)}
    var auto by remember{mutableStateOf(false)}
    var showSteps by remember{mutableStateOf(false)}
    var showResults by remember{mutableStateOf(false)}
    var stepPage by remember { mutableStateOf(0) }
    var resultPage by remember { mutableStateOf(0) }
    val refresh by rememberUpdatedState(onRefresh)
    val currentClock by rememberUpdatedState(clock)
    var now by remember{mutableStateOf(clock())}
    // The collapsed summary must age too, and a newly fetched receipt or
    // foreground resume must immediately use the current device clock.
    LaunchedEffect(snapshot?.observed,foreground){
        now=currentClock()
        while(foreground&&snapshot!=null){
            delay(15000)
            now=currentClock()
        }
    }
    LaunchedEffect(auto,expanded,busy,foreground){
        if(auto&&expanded&&!busy&&foreground){delay(30000);refresh()}
    }
    val formatter=remember{DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())}
    fun at(t:Long?)=t?.let{formatter.format(Instant.ofEpochSecond(it))}?:"—"
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            OrbitSectionHeader("长期研究监控",expanded,{expanded=!expanded},subtitle=snapshot?.let{"${it.completed}/${it.targetCap} · "+it.statusLabel(now)}?:"尚无主机回执")
            if(expanded){
                Text("独立美股及ETF研究 · 不执行交易",style=MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled=!busy,onClick=onRefresh,modifier=Modifier.fillMaxWidth()){Text("刷新长期训练结果")}
                Row(verticalAlignment=Alignment.CenterVertically){
                    Switch(checked=auto,onCheckedChange={auto=it})
                    Text("每30秒刷新（仅当前界面）",Modifier.padding(start=8.dp))
                }
                if(snapshot==null)Text("尚未取得有效主机回执。请刷新；不会展示缓存为实时结果。")
                else {
                    val s=snapshot
                    val fresh=s.receiptFresh(now)
                    Text(s.statusLabel(now),style=MaterialTheme.typography.titleMedium)
                    Text(if(!fresh)"历史回执 · 不代表当前进程或CPU状态" else if(s.active)"回执读取时检测到进程锁" else "回执读取时未检测到进程",
                        color=if(fresh)MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(progress={s.completed/s.targetCap.toFloat()},modifier=Modifier.fillMaxWidth())
                    Text("已完成 ${s.completed}/${s.targetCap} · ${s.bars} 根日线")
                    Text("累计测试折：${s.results.sumOf{it.folds}}（跨标的不是独立时间窗口）",style=MaterialTheme.typography.bodySmall)
                    Text("当前标的："+(s.attempts.firstOrNull{it.state=="ATTEMPTED"}?.symbol?:"—"))
                    Text("计划下次 ${at(s.next)} · 截止 ${at(s.deadline)}")
                    Text("读取于 "+at(s.observed)+"；回执更新于 "+at(s.updated),style=MaterialTheme.typography.bodySmall)
                    Text("回执年龄："+(s.receiptAgeSeconds(now)?.toString()?:"未知")+" 秒 · 最后状态更新时间距今："+(s.updateAgeSeconds(now)?.toString()?:"未知")+" 秒",style=MaterialTheme.typography.bodySmall)
                    Text("最小采集间隔 "+s.intervalSeconds/60+" 分钟 · 未尝试 "+(s.pending?.toString()?:"未确认"),style=MaterialTheme.typography.bodySmall)
                    if(s.overdue(now))Text("计划采集已超期；刷新只读，不会重新采集。",color=MaterialTheme.colorScheme.error)
                    Text("历史日线研究不是实时报价。",style=MaterialTheme.typography.labelSmall)
                    TextButton(onClick={showSteps=!showSteps}){Text("采集与回测步骤（${s.attempts.size}）")}
                    if(showSteps){
                        val page=s.attempts.asReversed().chunked(6)
                        val index=stepPage.coerceIn(0,(page.size-1).coerceAtLeast(0))
                        for(a in page.getOrNull(index).orEmpty())Text("${a.symbol} · ${a.state} · ${at(a.at)} ${a.code}",style=MaterialTheme.typography.bodySmall)
                        RepiPageControls(index,page.size){stepPage=it}
                    }
                    TextButton(onClick={showResults=!showResults}){Text("各标的回测成绩（${s.results.size}）")}
                    if(showResults){
                      val pages=s.results.chunked(1)
                      val index=resultPage.coerceIn(0,(pages.size-1).coerceAtLeast(0))
                      for(r in pages.getOrNull(index).orEmpty()){
                        HorizontalDivider()
                        Text("${r.symbol} · ${r.bars}根 · ${r.folds}折",style=MaterialTheme.typography.titleSmall)
                        if(r.warning)Text("大幅价格跳变：须核对公司行动")
                        val scale=s.results.flatMap{it.returns.values}.maxOfOrNull{kotlin.math.abs(it)}?.coerceAtLeast(1.0)?:1.0
                        for((name,value) in r.returns){
                            val label=when(name){"CASH"->"现金";"EMA7_14"->"EMA 7/14";"EMA_HYSTERESIS"->"EMA 滞回";"TREND_FILTER"->"趋势过滤";"TREND_VOL_FILTER"->"趋势波动";else->name}
                            val color=when(name){"CASH"->MaterialTheme.colorScheme.onSurfaceVariant;"EMA7_14"->MaterialTheme.colorScheme.tertiary;else->MaterialTheme.colorScheme.primary}
                            ResearchReturnBar(label,value,scale,color)
                        }
                    }
                      RepiPageControls(index,pages.size){resultPage=it}
                    }
                    Text("相同历史区间跨标的相关；平均测试折收益不等于未来收益。",style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
internal fun RepiPageControls(index:Int,count:Int,onPage:(Int)->Unit){
    if(count>1)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
        TextButton(enabled=index>0,onClick={onPage(index-1)}){Text("上一页")}
        Text("${index+1}/$count",style=MaterialTheme.typography.labelMedium)
        TextButton(enabled=index+1<count,onClick={onPage(index+1)}){Text("下一页")}
    }
}
