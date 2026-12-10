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
internal fun RepiCampaignPanel(snapshot:RepiCampaign?,busy:Boolean,onRefresh:()->Unit){
    var expanded by remember{mutableStateOf(true)}
    var auto by remember{mutableStateOf(false)}
    var showSteps by remember{mutableStateOf(false)}
    var showResults by remember{mutableStateOf(false)}
    val refresh by rememberUpdatedState(onRefresh)
    LaunchedEffect(auto,expanded,busy){
        if(auto&&expanded&&!busy){delay(30000);refresh()}
    }
    val formatter=remember{DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())}
    fun at(t:Long?)=t?.let{formatter.format(Instant.ofEpochSecond(it))}?:"—"
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            TextButton(onClick={expanded=!expanded}){Text(if(expanded)"长期研究监控 · 收起" else "长期研究监控 · 展开")}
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
                    val label=when(s.state){"NOT_STARTED"->"尚未启动";"READY"->"准备就绪";"RUNNING"->"采集／回测中";"WAITING"->"等待下一时段";"PAUSED"->"暂停";"BLOCKED"->"阻断";"STOPPED"->"停止";"EXPIRED"->"到期";"COMPLETE"->"完成";else->"进程离线"}
                    Text(label+" · "+if(s.active)"进程锁在线" else "未检测到运行进程",style=MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator(progress={s.completed/112f},modifier=Modifier.fillMaxWidth())
                    Text("已完成 ${s.completed}/112 · ${s.bars} 根日线")
                    Text("当前标的："+(s.attempts.firstOrNull{it.state=="ATTEMPTED"}?.symbol?:"—"))
                    Text("下次执行 ${at(s.next)} · 截止 ${at(s.deadline)}")
                    Text("读取于 ${at(s.observed)}；回执更新于 ${at(s.updated)}",style=MaterialTheme.typography.bodySmall)
                    TextButton(onClick={showSteps=!showSteps}){Text("采集与回测步骤（${s.attempts.size}）")}
                    if(showSteps)for(a in s.attempts.asReversed())Text("${a.symbol} · ${a.state} · ${at(a.at)} ${a.code}",style=MaterialTheme.typography.bodySmall)
                    TextButton(onClick={showResults=!showResults}){Text("各标的回测成绩（${s.results.size}）")}
                    if(showResults)for(r in s.results){
                        HorizontalDivider()
                        Text("${r.symbol} · ${r.bars}根 · ${r.folds}折",style=MaterialTheme.typography.titleSmall)
                        if(r.warning)Text("大幅价格跳变：须核对公司行动")
                        for((name,value) in r.returns)Text(name+"： "+String.format(Locale.ROOT,"%.2f%%",value))
                    }
                    Text("相同历史区间跨标的相关；平均测试折收益不等于未来收益。",style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
