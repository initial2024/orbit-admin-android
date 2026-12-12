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

internal fun repiCampaignRefreshDelay(expanded:Boolean,auto:Boolean,compactAuto:Boolean,busy:Boolean,foreground:Boolean,failed:Boolean):Long? =
    when {
        !auto||busy||!foreground -> null
        expanded -> if(failed)60000L else 30000L
        compactAuto -> if(failed)240000L else 120000L
        else -> null
    }

@Composable
internal fun RepiCampaignPanel(snapshot:RepiCampaign?,busy:Boolean,onRefresh:()->Unit,foreground:Boolean=true,clock:()->Long={Instant.now().epochSecond},readError:String?=null,checkedAt:Long?=null){
    var expanded by remember{mutableStateOf(false)}
    var auto by remember{mutableStateOf(true)}
    var compactAuto by remember{mutableStateOf(false)}
    var showSteps by remember{mutableStateOf(false)}
    var showResults by remember{mutableStateOf(false)}
    var showAssist by remember{mutableStateOf(false)}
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
    val currentSnapshot by rememberUpdatedState(snapshot)
    var initialRead by remember(expanded,foreground){mutableStateOf(false)}
    val cadence = remember(auto,compactAuto,expanded,foreground,checkedAt,readError){
        ResultCadence(android.os.SystemClock.elapsedRealtime())
    }
    // The read loop must continue even if the callback is refused by a busy
    // network gate and therefore does not trigger recomposition.
    LaunchedEffect(auto,compactAuto,expanded,busy,foreground,readError){
        if(busy||!foreground)return@LaunchedEffect
        if(expanded&&!initialRead){
            initialRead=true
            if(currentSnapshot?.receiptFresh(currentClock())!=true||readError!=null)refresh()
        }
        val period=repiCampaignRefreshDelay(expanded,auto,compactAuto,busy,foreground,readError!=null)
            ?:return@LaunchedEffect
        while(true){
            // A different authenticated read can interrupt the wait. Keep its deadline.
            val interval=cadence.remaining(android.os.SystemClock.elapsedRealtime(),period)
            delay(interval)
            cadence.sent(android.os.SystemClock.elapsedRealtime())
            refresh()
        }
    }
    val formatter=remember{DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())}
    fun at(t:Long?)=t?.let{formatter.format(Instant.ofEpochSecond(it))}?:"—"
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            OrbitSectionHeader("长期研究监控",expanded,{expanded=!expanded},subtitle=snapshot?.let{it.completionLabel()+" · "+(if(readError!=null)"最近刷新失败 · 历史回执" else it.statusLabel(now))}?:if(readError!=null)"读取未确认" else "尚无主机回执")
            if(!expanded && checkedAt!=null){
                Text("上次查询 "+at(checkedAt)+" · "+(if(auto&&compactAuto)"低频同步" else "展开可刷新"),
                    style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if(expanded){
                Text("研究辅助模式 · 人工决定 · 不执行交易",style=MaterialTheme.typography.titleSmall)
                Text("模型仅辅助整理证据；历史表现不构成实时交易信号。",style=MaterialTheme.typography.bodySmall)
                Text("自动训练由主机独立运行；刷新仅查询状态，不启动、重启或增加采集。",style=MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled=!busy,onClick=onRefresh,modifier=Modifier.fillMaxWidth()){Text("刷新长期训练结果")}
                Row(verticalAlignment=Alignment.CenterVertically){
                    Switch(checked=auto,onCheckedChange={auto=it})
                    Text("自动刷新状态（30秒，失败后60秒，仅当前界面）",Modifier.padding(start=8.dp))
                }
                Row(verticalAlignment=Alignment.CenterVertically){
                    Switch(checked=compactAuto,enabled=auto,onCheckedChange={compactAuto=it})
                    Text("收起后低频刷新（2分钟，失败后4分钟，仅当前界面）",Modifier.padding(start=8.dp))
                }
                if(readError!=null){
                    Text("最近刷新失败：$readError",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                    Text("最近尝试 "+at(checkedAt)+"；保留的回执仅代表历史观测，不确认当前进程。",style=MaterialTheme.typography.bodySmall)
                }
                if(snapshot==null)Text("尚未取得有效主机回执。请刷新；不会展示缓存为实时结果。")
                else {
                    val s=snapshot
                    val fresh=readError==null&&s.receiptFresh(now)
                    Text(if(readError!=null)"历史回执 · 当前状态未确认" else s.statusLabel(now),style=MaterialTheme.typography.titleMedium)
                    Text(if(readError!=null)"当前进程未知（刷新失败）" else s.workerLabel(now),
                        color=if(fresh)MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(progress={s.completed/s.targetCap.toFloat()},modifier=Modifier.fillMaxWidth())
                    Text("已保存 ${s.completed}/${s.targetCap} · ${s.bars} 根日线")
                    Text("已尝试 ${s.attempts.size} · 失败 ${s.failedAttempts} · 未结束 ${s.unresolvedAttempts}",style=MaterialTheme.typography.bodySmall)
                    Text("累计测试折：${s.results.sumOf{it.folds}}（跨标的不是独立时间窗口）",style=MaterialTheme.typography.bodySmall)
                    Text("回执中的未结束标的："+(s.attempts.firstOrNull{it.state=="ATTEMPTED"}?.symbol?:"—"))
                    Text("计划下次 ${at(s.next)} · 截止 ${at(s.deadline)}")
                    Text("读取于 "+at(s.observed)+"；回执更新于 "+at(s.updated),style=MaterialTheme.typography.bodySmall)
                    Text("回执年龄："+(s.receiptAgeSeconds(now)?.toString()?:"未知")+" 秒 · 最后状态更新时间距今："+(s.updateAgeSeconds(now)?.toString()?:"未知")+" 秒",style=MaterialTheme.typography.bodySmall)
                    Text("最小采集间隔 "+s.intervalSeconds/60+" 分钟 · 未尝试 "+(s.pending?.toString()?:"未确认"),style=MaterialTheme.typography.bodySmall)
                    if(s.overdue(now))Text("历史计划时刻已过，不能据此判断当前主机故障。刷新只读。",color=MaterialTheme.colorScheme.error)
                    Text("历史日线研究不是实时报价。",style=MaterialTheme.typography.labelSmall)
                    TextButton(onClick={showAssist=!showAssist}){Text(if(showAssist)"收起历史对照" else "辅助研究：历史现金对照")}
                    if(showAssist){
                        val counts=remember(s.results){repiAssistCounts(s.results)}
                        Text("只统计具有现金基准且无大幅价格跳变警告的标的；未独立验证。",style=MaterialTheme.typography.bodySmall)
                        Text("跳变警告标的 ${s.results.count{it.warning}} 个（不纳入本对照）",style=MaterialTheme.typography.bodySmall)
                        if(counts.isEmpty())Text("暂无可比较证据。")
                        for(c in counts)Text("${c.policy}：高于现金 ${c.above} / 持平 ${c.equal} / 低于 ${c.below}（可比 ${c.comparable}）",style=MaterialTheme.typography.bodySmall)
                        Text("历史均值对照不是收益保证、实时信号或仓位建议。",style=MaterialTheme.typography.labelSmall)
                    }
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
