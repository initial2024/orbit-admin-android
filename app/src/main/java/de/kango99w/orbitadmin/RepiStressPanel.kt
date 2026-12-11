package de.kango99w.orbitadmin

import org.json.JSONObject
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.math.abs

internal data class RepiStressScenario(val factor:Double,val net:Double,val ema:Double,val hold:Double,val drawdown:Double,val beatsAll:Int)
internal data class RepiStressItem(val id:String,val symbol:String,val folds:Int,val scenarios:List<RepiStressScenario>,val revision:String,val replayRevision:String)
internal data class RepiStressStatus(val baselineObserved:Long,val observed:Long,val eligible:Int,val items:List<RepiStressItem>){
    fun matches(baseline:RepiOfflineResearchStatus):Boolean{
        if(baselineObserved!=baseline.observed||eligible!=baseline.completed)return false
        return items.all{r->
            val b=baseline.items.firstOrNull{it.id==r.id}?:return@all false
            val s=r.scenarios.first()
            fun same(a:Double,b:Double)=abs(a-b)<=1e-8*maxOf(1.0,abs(a),abs(b))
            r.symbol==b.symbol&&r.folds==b.folds&&same(s.net,b.net)&&same(s.ema,b.ema)&&same(s.hold,b.hold)&&same(s.drawdown,b.drawdown)
        }
    }
    companion object{
        fun parse(j:JSONObject):RepiStressStatus{
            require(j.getString("schema")=="repi.offline.stress.status.v1"&&j.getString("execution")=="DISABLED"&&j.getString("qualification")=="EXPLORATORY_NOT_VALIDATED")
            fun metric(o:JSONObject,k:String,lo:Double,hi:Double):Double{
                val x=o.get(k);require(x is Number);return x.toDouble().also{require(it.isFinite()&&it in lo..hi)}
            }
            fun count(o:JSONObject,k:String,lo:Int,hi:Int):Int{
                val v=metric(o,k,lo.toDouble(),hi.toDouble());require(v==v.toInt().toDouble());return v.toInt()
            }
            fun time(k:String):Long{
                val v=metric(j,k,1.0,4102444800.0);require(v==v.toLong().toDouble());return v.toLong()
            }
            count(j,"independent_validation_windows",0,0)
            val baseline=time("baseline_observed_unix");val observed=time("observed_unix");require(observed+60>=baseline)
            val eligible=count(j,"eligible",0,65);val completed=count(j,"completed",0,eligible)
            val arr=j.getJSONArray("items");require(arr.length()==completed)
            val items=(0 until completed).map{i->
                val x=arr.getJSONObject(i);val id=x.getString("experiment_id");val symbol=x.getString("symbol")
                val rev=x.getString("stress_revision");val replay=x.getString("replay_revision")
                require(listOf(id,rev,replay).all{it.matches(Regex("[0-9a-f]{64}"))}&&symbol.matches(Regex("[A-Z0-9-]{1,12}")))
                val folds=count(x,"folds",1,20);val a=x.getJSONArray("scenarios");require(a.length()==3)
                val scenarios=listOf(1.0,1.5,2.0).mapIndexed{k,f->
                    val v=a.getJSONObject(k);require(metric(v,"factor",1.0,2.0)==f)
                    RepiStressScenario(f,metric(v,"net",-100.0,1e30),metric(v,"ema",-100.0,1e30),metric(v,"hold",-100.0,1e30),metric(v,"drawdown",0.0,100.0),count(v,"beats_all",0,folds))
                }
                RepiStressItem(id,symbol,folds,scenarios,rev,replay)
            }
            require(items.map{it.id}.distinct().size==completed)
            return RepiStressStatus(baseline,observed,eligible,items)
        }
    }
}

@Composable
internal fun RepiStressPanel(status:RepiStressStatus?,baseline:RepiOfflineResearchStatus?,busy:Boolean,onRead:()->Unit){
    var expanded by remember{mutableStateOf(false)}
    var page by remember{mutableStateOf(0)}
    val valid=status?.takeIf{baseline!=null&&it.matches(baseline)}
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            OrbitSectionHeader("成本压力测试",expanded,{expanded=!expanded},subtitle=valid?.let{"已复核 ${it.items.size}/${it.eligible}"}?:"尚无匹配回执")
            if(expanded){
                Text("同一策略与权重 · 模拟成本 ×1 / ×1.5 / ×2",style=MaterialTheme.typography.labelSmall)
                OutlinedButton(enabled=!busy&&baseline!=null,onClick=onRead,modifier=Modifier.fillMaxWidth()){Text("读取压力测试成果")}
                if(valid==null)Text("需取得与主机基准报告一致的压力回执；不展示推测值。",style=MaterialTheme.typography.bodySmall)
                else if(valid.items.isEmpty())Text("暂无已复核实验。",style=MaterialTheme.typography.bodySmall)
                else{
                    val pages=valid.items.chunked(1);val index=page.coerceIn(0,pages.lastIndex)
                    val scale=valid.items.flatMap{it.scenarios}.maxOf{maxOf(abs(it.net),abs(it.ema),abs(it.hold))}.coerceAtLeast(1.0)
                    pages[index].forEach{r->
                        Text(r.symbol+" · "+r.folds+"折",style=MaterialTheme.typography.titleSmall)
                        for(s in r.scenarios){
                            Text("成本 ×"+s.factor+" · 回撤 "+String.format(java.util.Locale.ROOT,"%.2f%%",s.drawdown)+" · 超过全部基准 "+s.beatsAll+"/"+r.folds,style=MaterialTheme.typography.labelSmall)
                            ResearchReturnBar("模型",s.net,scale,MaterialTheme.colorScheme.primary)
                            ResearchReturnBar("EMA",s.ema,scale,MaterialTheme.colorScheme.tertiary)
                            ResearchReturnBar("持有",s.hold,scale,MaterialTheme.colorScheme.secondary)
                        }
                        Text("实验 "+r.id.take(12)+" · 复核版本 "+r.replayRevision.take(8),style=MaterialTheme.typography.labelSmall)
                    }
                    RepiPageControls(index,pages.size){page=it}
                }
                Text("探索性结果 · 独立验证0 · 不代表真实成交",style=MaterialTheme.typography.labelSmall)
            }
        }
    }
}
