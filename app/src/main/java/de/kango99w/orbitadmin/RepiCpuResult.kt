package de.kango99w.orbitadmin

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.time.OffsetDateTime
import java.time.Instant
import java.util.Locale
import kotlin.math.abs

internal data class RepiCpuFold(val start:Instant,val end:Instant,val candidate:String,val equity:Double,val control:Double,
    val hold:Double,val drawdown:Double,val halted:Boolean,val fees:Double)
internal data class RepiCpuResult(val name:String,val digest:String,val symbol:String,val currency:String,val source:String,
    val inputDigest:String,val mode:String,val fee:Double,val slip:Double,val minimum:Double,val folds:List<RepiCpuFold>){
    val better get()=folds.count{it.equity-it.control>1e-8}
    val delta get()=folds.map{it.equity-it.control}.average()
    val worst get()=folds.maxOf{it.drawdown}
}
internal object RepiCpuResultParser{
    private fun finite(o:JSONObject,key:String,lo:Double,hi:Double):Double{
        val raw=o.get(key);require(raw is Number)
        return raw.toDouble().also{require(it.isFinite()&&it in lo..hi)}
    }
    private fun time(v:String)=OffsetDateTime.parse(v).toInstant()
    fun parse(root:JSONObject):RepiReport{
        require(root.getString("schema")=="repi.cpu.result-summary.v1"&&root.getString("execution")=="DISABLED")
        val name=root.getString("file");val digest=root.getString("result_sha256")
        require(name.matches(Regex("""run-[A-Za-z0-9_-]{1,80}\.json"""))&&digest.matches(Regex("[0-9a-f]{64}")))
        val p=root.getJSONObject("provenance");val symbol=p.getString("symbol");val currency=p.getString("currency")
        val product=p.getString("product");val source=p.getString("source");val input=p.getString("input_sha256");val mode=p.getString("mode")
        require((product to currency) in setOf("US_EQUITY" to "USD","STOCK_TOKEN_SPOT" to "USDT")&&mode in listOf("HISTORICAL","PUBLIC_SNAPSHOT"))
        require(symbol.matches(Regex("[A-Z0-9][A-Z0-9._-]{0,31}"))&&input.matches(Regex("[0-9a-f]{64}"))&&source.length in 1..300)
        require(p.getString("availability")=="RETROSPECTIVE_CLOSE_TIME_ONLY")
        val c=root.getJSONObject("costs");val a=root.getJSONArray("folds")
        require(a.length() in 1..20)
        val folds=(0 until a.length()).map{i->
            val f=a.getJSONObject(i);val start=time(f.getString("test_start"));val end=time(f.getString("test_end"))
            val candidate=f.getString("candidate");require(start<end&&candidate in listOf("EMA7_14","EMA5_14","EMA9_14","LOGISTIC_V1"))
            val halted=f.get("halted");require(halted is Boolean)
            RepiCpuFold(start,end,candidate,finite(f,"equity",0.0,1e100),finite(f,"control",0.0,1e100),
                finite(f,"hold",0.0,1e100),finite(f,"drawdown_pct",0.0,100.0),halted,finite(f,"fees",0.0,1e100))
        }
        require(folds.zipWithNext().all{(a,b)->a.end<b.start})
        val r=RepiCpuResult(name,digest,symbol,currency,source,input,mode,finite(c,"fee_pct",0.0,10.0),
            finite(c,"slippage_pct",0.0,10.0),finite(c,"minimum_notional",0.0,1e6),folds)
        val s=root.getJSONObject("summary")
        require(finite(s,"folds",1.0,20.0)==folds.size.toDouble()&&finite(s,"strictly_better",0.0,20.0)==r.better.toDouble())
        require(abs(finite(s,"mean_test_delta",-1e100,1e100)-r.delta)<=maxOf(1e-8,abs(r.delta)*1e-12))
        require(abs(finite(s,"worst_test_drawdown_pct",0.0,100.0)-r.worst)<=1e-8)
        return RepiReport("CPU_ONLY",source,folds.last().end.toString(),"READ_ONLY_RESULT","UNKNOWN","—","—",
            emptyList(),emptyList(),emptyList(),listOf("主机已完成研究结果；回溯收盘时点模拟，不证明真实可交易性。"),emptyList(),emptyList(),cpuResult=r)
    }
}
@Composable
internal fun RepiCpuResultPanel(r:RepiCpuResult){
    fun fmt(v:Double)=String.format(Locale.ROOT,"%.4f",v)
    var expanded by androidx.compose.runtime.remember(r.digest){androidx.compose.runtime.mutableStateOf(false)}
    Text("CPU 滚动样本外结果",style=MaterialTheme.typography.titleMedium)
    Text(r.symbol+" · "+r.currency+" · "+r.mode)
    Text("文件 "+r.name+" · SHA-256 "+r.digest.take(16))
    Text("数据摘要 "+r.inputDigest.take(16))
    Text("手续费 ${r.fee}% · 滑点 ${r.slip}% · 最小成交额 ${r.minimum}")
    Text("优于 EMA7/14 的轮数 ${r.better}/${r.folds.size} · 平均权益差 "+fmt(r.delta),style=MaterialTheme.typography.titleMedium)
    Text("最差收盘估算回撤 "+fmt(r.worst)+"%")
    Text("每轮独立虚拟本金10，不可把分段权益相加作为实际账户余额。")
    val equal=r.folds.count{kotlin.math.abs(it.equity-it.control)<=1e-8}
    Text("胜 / 平 / 负：${r.better} / $equal / ${r.folds.size-r.better-equal}")
    Text("熔断轮数：${r.folds.count{it.halted}} · 平均相对持有差 "+fmt(r.folds.map{it.equity-it.hold}.average()))
    TextButton(onClick={expanded=!expanded}){Text(if(expanded)"收起逐轮结果" else "展开 ${r.folds.size} 轮详细结果")}
    if(expanded)r.folds.forEachIndexed{i,f->
        HorizontalDivider()
        Text("第${i+1}轮 · "+f.candidate,style=MaterialTheme.typography.titleSmall)
        Text("${f.start} 至 ${f.end}",style=MaterialTheme.typography.labelSmall)
        Text("策略 "+fmt(f.equity)+" / EMA "+fmt(f.control)+" / 持有 "+fmt(f.hold))
        Text("回撤 "+fmt(f.drawdown)+"% · 费用 "+fmt(f.fees)+if(f.halted)" · 熔断" else "")
    }
    Text("结果仅供比较，不自动升级策略，不构成实盘收益证据。",style=MaterialTheme.typography.labelSmall)
}
