package de.kango99w.orbitadmin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.Instant
import java.util.Locale

internal object RepiReplayMath {
    fun period(c:List<RepiCandle>):Long? {
        if(c.size<2)return null
        val gaps=c.zipWithNext{a,b->Duration.between(a.end,b.end)}
        val first=gaps.first()
        return first.seconds.takeIf{it>0&&first.nano==0&&gaps.all{g->g==first}}
    }
    fun prefix(c:List<RepiCandle>,count:Int):List<RepiCandle>{
        require(period(c)!=null&&count in 2..c.size)
        return c.take(count)
    }
    fun ema(c:List<RepiCandle>,n:Int):Double?{
        require(n>=2)
        if(c.size<n)return null
        var value=c.take(n).map{it.close}.average()
        for(b in c.drop(n))value+=(b.close-value)*2/(n+1)
        return value.takeIf{it.isFinite()}
    }
    data class Slice(val period:Long,val candles:List<RepiCandle>,val cutoff:Instant)
    // Only exact same mode, source and symbol; don't mix original shares with token prices.
    fun compare(reports:List<RepiReport>,anchor:RepiReport,symbol:String):List<Slice>{
        val reference=anchor.rows.firstOrNull{it.symbol==symbol}?:return emptyList()
        if(anchor.mode=="SEC_ONLY"||anchor.source=="本地报告")return emptyList()
        val identified=anchor.source.startsWith("Bybit V5 public spot API")||
            reference.instrument.split(" · ").let{it.size>=2&&it[0]=="US_EQUITY"&&it[1]=="USD"}
        if(!identified)return emptyList()
        val sets=reports.filter{it.mode==anchor.mode&&it.source==anchor.source&&it.status in setOf("COLLECTED","PARTIAL")}
            .mapNotNull{r->r.rows.firstOrNull{it.symbol==symbol}}
            .mapNotNull{row->
                if(!anchor.source.startsWith("Bybit V5 public spot API")&&
                    row.instrument.split(" · ").take(2)!=reference.instrument.split(" · ").take(2))null
                else period(row.candles)?.let{it to row.candles}
            }.groupBy{it.first}.mapValues{(_,v)->v.maxByOrNull{it.second.last().end}!!.second}
        if(sets.size<2)return emptyList()
        val cutoff=sets.values.minOf{it.last().end}
        return sets.entries.sortedBy{it.key}.mapNotNull{(period,bars)->
            val known=bars.takeWhile{it.end<=cutoff}
            if(known.size<2||Duration.between(known.last().end,cutoff).seconds>=period)null
            else Slice(period,known,cutoff)
        }.takeIf{it.size>=2}.orEmpty()
    }
}

@Composable
internal fun RepiReplayScreen(report:RepiReport,onExit:()->Unit){
    val eligible=report.rows.filter{it.paperBars.size>=12&&RepiReplayMath.period(it.paperBars)!=null}
    var symbol by remember(report){mutableStateOf(eligible.firstOrNull()?.symbol)}
    val row=eligible.firstOrNull{it.symbol==symbol}
    var count by remember(row){mutableStateOf(10)}
    var decision by remember(row){mutableStateOf("")}
    var locked by remember(row){mutableStateOf(false)}
    var note by remember(row){mutableStateOf("")}
    BackHandler{onExit()}
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        contentPadding=PaddingValues(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        item{
            TextButton(onClick=onExit){Text("退出回放")}
            Text("历史 K 线回放",style=MaterialTheme.typography.headlineSmall)
            Text("手动训练 · 不显示后续K线、最终评分或事件结论。仅按收盘时间截断；不能证明历史数据在当时已实际发布，也不是未见过案例的严格盲测。")
            Row(Modifier.horizontalScroll(rememberScrollState())){
                eligible.forEach{r->FilterChip(selected=symbol==r.symbol,enabled=!locked,onClick={symbol=r.symbol},label={Text(r.symbol)})}
            }
        }
        if(row==null)item{Text("需要至少12根连续且有效的已收盘K线。")}
        else{
            val bars=RepiReplayMath.prefix(row.paperBars,count)
            item{
                Text("可见截止 UTC："+bars.last().end,style=MaterialTheme.typography.titleMedium)
                RepiChart(bars.takeLast(40))
                Text("最近最多60根 EMA7："+(RepiReplayMath.ema(bars.takeLast(60),7)?.let{String.format(Locale.ROOT,"%.4f",it)}?:"样本不足"))
            }
            item{
                if(!locked){
                    Text("先记录判断再揭晓",style=MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){
                        for(d in listOf("上涨","下跌","观望"))FilterChip(selected=decision==d,onClick={decision=d},label={Text(d)})
                    }
                    OutlinedTextField(value=note,onValueChange={note=it.take(500)},label={Text("判断依据（可选）")},modifier=Modifier.fillMaxWidth())
                    Button(enabled=decision.isNotBlank(),onClick={locked=true}){Text("锁定判断")}
                }else{
                    Text("已锁定："+decision)
                    if(note.isNotBlank())Text(note)
                    if(count>10){
                        val change=(bars.last().close/row.paperBars[9].close-1)*100
                        Text("自决策时点的价格变动："+String.format(Locale.ROOT,"%+.2f%%",change))
                    }
                    Button(enabled=count<row.paperBars.size,onClick={count++}){Text("揭晓下一根已收盘K线")}
                    if(count==row.paperBars.size)Text("本片段已结束。价格方向不等于实际交易盈亏。")
                    TextButton(onClick={count=10;decision="";note="";locked=false}){Text("重新开始（已见结果）")}
                }
            }
        }
    }
}

@Composable
internal fun RepiComparePanel(reports:List<RepiReport>,report:RepiReport){
    var symbol by remember(report){mutableStateOf(report.rows.firstOrNull()?.symbol)}
    Text("同源多周期比较",style=MaterialTheme.typography.titleMedium)
    Text("导入或分别查询同一来源、同一标的的多个周期。仅比较共同截止时点已收盘K线；不自动额外请求。")
    Row(Modifier.horizontalScroll(rememberScrollState())){
        report.rows.take(100).forEach{r->FilterChip(selected=symbol==r.symbol,onClick={symbol=r.symbol},label={Text(r.symbol)})}
    }
    val rows=symbol?.let{RepiReplayMath.compare(reports,report,it)}.orEmpty()
    if(rows.isEmpty())Text("暂无两个可对齐且来源、产品身份一致的周期。")
    else rows.forEach{r->
        val b=r.candles
        Text("周期 ${r.period} 秒 · 收盘 ${b.last().end}")
        Text("共同截止 UTC：${r.cutoff}")
        Text("收盘 ${b.last().close} · 窗口 EMA7/14/28："+listOf(7,14,28).joinToString(" / "){n->RepiReplayMath.ema(b,n)?.let{String.format(Locale.ROOT,"%.4f",it)}?:"—"})
        RepiChart(b)
    }
    Text("EMA仅按可见窗口重算，可能不同于使用完整历史的服务端指标。不是交易信号。",style=MaterialTheme.typography.labelSmall)
}
