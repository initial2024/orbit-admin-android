package de.kango99w.orbitadmin

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.MathContext

/** Decimal quantities must balance exactly. User-entered closed fills only. */
internal object RepiClosedFillEvidence {
    private val mc=MathContext.DECIMAL128
    private fun number(raw:String,lo:String,hi:String):BigDecimal {
        require(raw.length in 1..64&&raw.matches(Regex("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]{1,3})?"))){"无效数值"}
        val n=raw.toBigDecimal()
        require(n>=lo.toBigDecimal()&&n<=hi.toBigDecimal()){"数值范围错误"}
        return n
    }
    private fun price(x:String)=number(x,"0.00000001","1000000000")
    private fun money(x:String)=number(x,"-1000000000000","1000000000000")
    private data class Total(val q:BigDecimal,val value:BigDecimal,val fee:BigDecimal,val rows:JSONArray)
    private fun total(raw:String):Total{
        require(raw.length<=40000){"成交文本过长"}
        val lines=raw.lines().filter{it.isNotBlank()}
        require(lines.size in 1..200){"每侧需1至200笔成交"}
        var q=BigDecimal.ZERO;var v=BigDecimal.ZERO;var f=BigDecimal.ZERO
        val rows=JSONArray()
        for(line in lines){
            val parts=line.split(",").map{it.trim()}
            require(parts.size==3){"每行填写 数量,成交价,报价币手续费"}
            val n=number(parts[0],"0.0000000001","1000000000")
            q+=n;v+=n*price(parts[1]);f+=money(parts[2])
            rows.put(JSONObject().put("quantity",parts[0]).put("price",parts[1]).put("fee",parts[2]))
        }
        return Total(q,v,f,rows)
    }
    fun calculate(opens:String,closes:String,extra:String,expectedEntry:String,expectedExit:String,side:String,product:String,symbol:String,venue:String,currency:String,confirmed:Boolean):JSONObject {
        require(confirmed){"请确认实际费用及完整平仓"}
        require(side in listOf("long","short")&&product in listOf("spot","linear")&&(product!="spot"||side=="long"))
        require(symbol.matches(Regex("[A-Za-z0-9_.:/-]{1,48}"))&&venue.matches(Regex("[A-Za-z0-9_.:/-]{1,48}"))&&currency in listOf("USD","USDT"))
        val a=total(opens);val b=total(closes)
        require(a.q.compareTo(b.q)==0){"开平数量不相等，不计完整往返"}
        val d=if(side=="long")BigDecimal.ONE else -BigDecimal.ONE
        val gross=d*(b.value-a.value);val fee=a.fee+b.fee;val cost=money(extra)
        fun optional(x:String,calc:(BigDecimal)->BigDecimal):Any=if(x.isBlank())JSONObject.NULL else calc(price(x))
        val result=JSONObject().put("quantity",a.q).put("entry",a.value.divide(a.q,mc)).put("exit",b.value.divide(b.q,mc))
            .put("entryNotional",a.value).put("gross",gross).put("fees",fee).put("extra",cost).put("net",gross-fee-cost)
            .put("entrySlippage",optional(expectedEntry){d*(a.value-it*a.q)})
            .put("exitSlippage",optional(expectedExit){d*(it*b.q-b.value)}).put("execution","DISABLED")
        val input=JSONObject().put("side",side).put("opens",a.rows).put("closes",b.rows).put("extra",extra).put("confirmed",true)
            .put("expectedEntry",expectedEntry.trim()).put("expectedExit",expectedExit.trim())
        val meta=JSONObject().put("symbol",symbol).put("venue",venue).put("currency",currency).put("product",product).put("source","USER_ENTERED")
        return JSONObject().put("schema","repi.assistant.cost.v1").put("kind","CLOSED_FILLS").put("execution","DISABLED")
            .put("metadata",meta).put("inputs",input).put("result",result)
    }
}

@Composable
internal fun RepiClosedFillLab(){
    var fields by remember { mutableStateOf(List(7){""}) }
    var side by remember { mutableStateOf("long") }
    var product by remember { mutableStateOf("spot") }
    var currency by remember { mutableStateOf("USD") }
    var confirm by remember { mutableStateOf(false) }
    var show by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val ctx=LocalContext.current
    val calc=remember(fields,side,product,currency,confirm){runCatching{RepiClosedFillEvidence.calculate(fields[2],fields[3],fields[4],fields[5],fields[6],side,product,fields[0].trim(),fields[1].trim(),currency,confirm)}}
    val receipt=calc.getOrNull()
    fun invalidate(){confirm=false;show=false;error=false}
    @Composable fun Field(i:Int,label:String,multi:Boolean=false){
        OutlinedTextField(value=fields[i],onValueChange={raw->fields=fields.mapIndexed{j,v->if(j==i)raw.take(if(multi)40000 else 64) else v};invalidate()},label={Text(label)},singleLine=!multi,minLines=if(multi)3 else 1,modifier=Modifier.fillMaxWidth().testTag("repi_fill_"+i))
    }
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("实际成交复核",style=MaterialTheme.typography.titleMedium)
            Text("同一品种完整平仓。每行：数量,实际成交价,报价币手续费。费用已换算；不重复扣滑点。无费用才填0。",style=MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                FilterChip(selected=product=="spot",onClick={product="spot";side="long";invalidate()},label={Text("现货")})
                FilterChip(selected=product=="linear",onClick={product="linear";invalidate()},label={Text("线性合约")})
                FilterChip(selected=side=="short",enabled=product=="linear",onClick={side=if(side=="short")"long" else "short";invalidate()},label={Text(if(side=="short")"空头" else "多头")})
            }
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){for(u in listOf("USD","USDT"))FilterChip(selected=currency==u,onClick={currency=u;invalidate()},label={Text(u)})}
            Field(0,"标的");Field(1,"平台");Field(2,"开仓成交（逐行）",true);Field(3,"平仓成交（逐行）",true);Field(4,"其他实际净成本")
            Field(5,"计划开仓价（可空）");Field(6,"计划退出价（可空）")
            Row{Checkbox(checked=confirm,onCheckedChange={confirm=it;show=false;error=false},modifier=Modifier.testTag("repi_fill_confirm"));Text("确认完整成交与费用",Modifier.padding(top=12.dp))}
            if(receipt!=null){
                val r=receipt.getJSONObject("result")
                Text("实际净额 "+r.get("net").toString()+" "+currency,style=MaterialTheme.typography.titleMedium)
                Text("毛额 "+r.get("gross")+" · 手续费 "+r.get("fees"))
                Text("开仓均价 "+r.get("entry")+" · 平仓均价 "+r.get("exit"))
                Text("不利价差金额：入场 "+r.optString("entrySlippage","—")+" / 退出 "+r.optString("exitSlippage","—"),style=MaterialTheme.typography.bodySmall)
                Text("价差不等于挂单异常原因；需要成交和订单状态独立证据。",style=MaterialTheme.typography.labelSmall)
                OutlinedButton(onClick={show=!show}){Text(if(show)"隐藏凭据" else "查看 AI 凭据")}
                if(show){
                    SelectionContainer{Text(receipt.toString(2),style=MaterialTheme.typography.bodySmall)}
                    OutlinedButton(onClick={error=runCatching{ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,receipt.toString()),"选择可信分析工具"))}.isFailure}){Text("主动分享给 AI")}
                    if(error)Text("分享失败，可手动选择文本。")
                }
            }else Text(if(!confirm)"请确认实际数据。" else calc.exceptionOrNull()?.message?:"无效数据")
            TextButton(onClick={fields=List(7){""};invalidate()}){Text("清空本次录入")}
            Text("仅当前界面内存，不保存或自动发送交易数据。",style=MaterialTheme.typography.labelSmall)
        }
    }
}
