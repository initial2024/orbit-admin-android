package de.kango99w.orbitadmin

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.json.JSONArray
import java.util.Locale

/** Same v1.13 scenario contract as REPI browser; offline, user-entered, no execution. */
internal object RepiCostEvidence {
    val keys=listOf("entry","exit","margin","leverage","openFee","closeFee","openSlip","closeSlip","extra","stop")
    fun scenario(values:Map<String,String>,targets:List<String>,side:String,product:String,
                 symbol:String,venue:String,currency:String,confirmed:Boolean):JSONObject {
        require(confirmed){"先确认成本口径"}
        require(side in listOf("long","short")&&product in listOf("spot","linear"))
        require(symbol.matches(Regex("[A-Za-z0-9_.:/-]{1,48}"))&&venue.matches(Regex("[A-Za-z0-9_.:/-]{1,48}"))&&currency in listOf("USD","USDT")){"填写有效标的、平台及报价币"}
        fun n(raw:String?,low:Double,high:Double):Double {
            require(raw!=null&&raw.length in 1..64){"缺少数值"}
            val v=raw.toDoubleOrNull() ?: throw IllegalArgumentException("数值无效")
            require(v.isFinite()&&v in low..high){"数值超出范围"}
            return v
        }
        fun v(key:String,low:Double,high:Double)=n(values[key],low,high)
        fun price(raw:String?)=n(raw,1e-8,1e9)
        val d=if(side=="long")1.0 else -1.0
        val a=price(values["entry"])
        val b=price(values["exit"])
        val margin=v("margin",1e-6,1e9)
        val lev=v("leverage",1.0,100.0)
        require(product!="spot"||(d==1.0&&lev==1.0)){"现货仅支持1倍多头"}
        val f1=v("openFee",0.0,10.0)/100
        val f2=v("closeFee",0.0,10.0)/100
        val s1=v("openSlip",0.0,10.0)/100
        val s2=v("closeSlip",0.0,10.0)/100
        val extra=v("extra",-1e12,1e12)
        val entry=a*(1+d*s1)
        val q=margin*lev/entry
        val openCost=q*entry*f1
        val multiplier=1-d*s2
        fun at(x:Double):JSONObject {
            val fill=x*multiplier
            val gross=d*q*(fill-entry)
            val closeCost=q*fill*f2
            val fees=openCost+closeCost
            val net=gross-fees-extra
            return JSONObject().put("quote",x).put("fill",fill).put("gross",gross)
                .put("openCost",openCost).put("closeCost",closeCost).put("fees",fees)
                .put("extra",extra).put("net",net).put("returnPct",net/margin*100)
        }
        require(targets.size==3)
        val ts=targets.map{price(it)}
        require(ts.zipWithNext().all{(x,y)->d*(y-x)>0}){"三档退出需按有利方向排序"}
        val stopPrice=price(values["stop"])
        require(d*(stopPrice-a)<0){"止损必须在不利一侧"}
        val stop=at(stopPrice)
        val result=at(b)
        val be=(d*entry+entry*f1+extra/q)/((d-f2)*multiplier)
        val stopNet=stop.getDouble("net")
        val net=result.getDouble("net")
        result.put("quantity",q).put("entry",entry).put("notional",margin*lev).put("margin",margin)
            .put("breakEven",if(be>0)be else JSONObject.NULL)
            .put("targets",JSONArray(ts.map(::at))).put("stop",stop)
            .put("plannedLoss",maxOf(0.0,-stopNet))
            .put("ratio",if(net>0&&stopNet<0)net/-stopNet else JSONObject.NULL)
            .put("execution","DISABLED")
        val inputs=JSONObject().put("side",side).put("product",product).put("confirmed",confirmed).put("targets",JSONArray(targets))
        for(k in keys)inputs.put(k,values.getValue(k))
        val meta=JSONObject().put("symbol",symbol).put("venue",venue).put("currency",currency)
            .put("product",product).put("source","USER_ENTERED")
        return JSONObject().put("schema","repi.assistant.cost.v1").put("kind","SCENARIO")
            .put("execution","DISABLED").put("metadata",meta).put("inputs",inputs).put("result",result)
    }
}

@Composable
internal fun RepiCostEvidenceLab(){
    var product by remember { mutableStateOf("spot") }
    var side by remember { mutableStateOf("long") }
    var symbol by remember { mutableStateOf("") }
    var venue by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("USD") }
    var values by remember { mutableStateOf(mapOf("leverage" to "1")) }
    var targets by remember { mutableStateOf(listOf("","","")) }
    var confirmed by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var showReceipt by remember { mutableStateOf(false) }
    var shareError by remember { mutableStateOf(false) }
    val ctx=LocalContext.current
    val calculated=remember(values,targets,side,product,symbol,venue,currency,confirmed){
        runCatching{RepiCostEvidence.scenario(values,targets,side,product,symbol.trim(),venue.trim(),currency,confirmed)}
    }
    val receipt=calculated.getOrNull()
    val result=receipt?.getJSONObject("result")
    fun invalidate(){confirmed=false;showReceipt=false;shareError=false}
    fun display(key:String)=if(result==null||result.isNull(key))"—" else String.format(Locale.ROOT,"%.6f",result.getDouble(key))
    val labels=listOf("开仓价","退出价","本金/保证金","杠杆","开仓费率 %","平仓费率 %","开仓滑点 %","平仓滑点 %","其他净成本","止损情景")
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("成本优先 · AI 辅助凭据",style=MaterialTheme.typography.titleMedium)
            Text("仅手动输入情景。费用未知不计算，不含强平，不是实时行情或买卖信号。",style=MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                FilterChip(selected=product=="spot",onClick={product="spot";side="long";values=values+("leverage" to "1");invalidate()},label={Text("现货")})
                FilterChip(selected=product=="linear",onClick={product="linear";invalidate()},label={Text("线性合约")})
                FilterChip(selected=side=="short",enabled=product=="linear",onClick={side=if(side=="short")"long" else "short";invalidate()},label={Text(if(side=="short")"空头" else "多头")})
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                CostField("标的",symbol,{symbol=it;invalidate()},Modifier.weight(1f),false)
                CostField("平台",venue,{venue=it;invalidate()},Modifier.weight(1f),false)
            }
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                for(u in listOf("USD","USDT"))FilterChip(selected=currency==u,onClick={currency=u;invalidate()},label={Text(u)})
            }
            for(i in listOf(0,2)){
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    for(j in i..i+1){val k=RepiCostEvidence.keys[j];CostField(labels[j],values[k].orEmpty(),{values=values+(k to it);invalidate()},Modifier.weight(1f))}
                }
            }
            TextButton(onClick={expanded=!expanded}){Text(if(expanded)"收起费用与退出情景" else "展开费用与退出情景")}
            if(expanded){
                for(i in listOf(4,6,8)){
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        for(j in i..i+1){val k=RepiCostEvidence.keys[j];CostField(labels[j],values[k].orEmpty(),{values=values+(k to it);invalidate()},Modifier.weight(1f))}
                    }
                }
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    for(i in 0..2)CostField(listOf("保守","常规","扩展")[i],targets[i],{s->targets=targets.mapIndexed{j,v->if(j==i)s else v};invalidate()},Modifier.weight(1f))
                }
                Text("三档均为用户输入；资金费收到填负数，无费用才显式填0。",style=MaterialTheme.typography.labelSmall)
            }
            Row{
                Checkbox(checked=confirmed,onCheckedChange={confirmed=it;showReceipt=false;shareError=false},modifier=Modifier.testTag("repi_cost_confirm"))
                Text("确认全部成本及品种口径",Modifier.padding(top=12.dp))
            }
            if(result!=null){
                Text("保本报价 "+display("breakEven")+" "+currency,style=MaterialTheme.typography.titleMedium)
                Text("预计净额 "+display("net")+" "+currency,style=MaterialTheme.typography.titleMedium)
                Text("毛额 "+display("gross")+" · 费用 "+display("fees"))
                Text("计划亏损 "+display("plannedLoss")+" · 净盈亏比 "+display("ratio"))
                Text("保证金净收益率 "+display("returnPct")+"% · 非实际最大亏损",style=MaterialTheme.typography.bodySmall)
                val ts=result.getJSONArray("targets")
                for(i in 0 until ts.length()){
                    val t=ts.getJSONObject(i)
                    Text(listOf("保守","常规","扩展")[i]+" "+t.getDouble("quote")+" → 净额 "+String.format(Locale.ROOT,"%.6f",t.getDouble("net")))
                }
                OutlinedButton(onClick={showReceipt=!showReceipt},modifier=Modifier.fillMaxWidth()){Text(if(showReceipt)"隐藏凭据" else "查看 AI 凭据")}
                if(showReceipt&&receipt!=null){
                    Text("凭据包含手动录入的金融数据。主动选择分享目标；不会自动上传。",style=MaterialTheme.typography.labelSmall)
                    SelectionContainer{Text(receipt.toString(2),style=MaterialTheme.typography.bodySmall)}
                    OutlinedButton(onClick={
                        shareError=runCatching{
                            val intent=Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,receipt.toString())
                            ctx.startActivity(Intent.createChooser(intent,"选择可信分析工具"))
                        }.isFailure
                    },modifier=Modifier.fillMaxWidth()){Text("手动分享给 AI")}
                    if(shareError)Text("无法打开分享面板，可手动选择凭据文本。",color=MaterialTheme.colorScheme.error)
                }
            }else Text(if(!confirmed)"请展开并填写全部成本，再确认。" else calculated.exceptionOrNull()?.message?:"参数无效",style=MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun CostField(label:String,value:String,onChange:(String)->Unit,modifier:Modifier,numeric:Boolean=true){
    OutlinedTextField(value=value,onValueChange={onChange(it.take(if(numeric)64 else 48))},
        label={Text(label)},singleLine=true,modifier=modifier.testTag("repi_cost_"+label),
        keyboardOptions=KeyboardOptions(keyboardType=if(numeric)KeyboardType.Decimal else KeyboardType.Text))
}
