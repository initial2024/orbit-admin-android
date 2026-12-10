package de.kango99w.orbitadmin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.util.Locale

internal object RepiValuationMath {
    data class Scenario(val multiple:Double,val price:Double,val change:Double)
    fun pe(reference:Double,eps:Double,multiples:List<Double>):List<Scenario>{
        require(reference.isFinite()&&reference in 1e-8..1e12&&eps.isFinite()&&eps in 1e-8..1e12)
        require(multiples.size==3&&multiples.all{it.isFinite()&&it in 0.01..1000.0})
        require(multiples.zipWithNext().all{(a,b)->a<=b})
        return multiples.map{m->Scenario(m,eps*m,(eps*m/reference-1)*100)}
    }
    data class ExitResult(val gross:Double,val fees:Double,val net:Double,val change:Double,val average:Double)
    // Existing position: historical net cash invested is supplied explicitly, not inferred from chart average.
    fun exits(quantity:Double,netInvested:Double,prices:List<Double>,quantities:List<Double>,feePct:Double):ExitResult{
        require(quantity.isFinite()&&quantity in 1e-8..1e9&&netInvested.isFinite()&&netInvested in 1e-8..1e18)
        require(feePct.isFinite()&&feePct in 0.0..10.0)
        require(prices.size in 1..5&&prices.size==quantities.size)
        require(prices.all{it.isFinite()&&it in 1e-8..1e9}&&quantities.all{it.isFinite()&&it>=0&&it<=quantity})
        require(kotlin.math.abs(quantities.sum()-quantity)<=quantity*1e-9)
        val gross=prices.zip(quantities).sumOf{(p,q)->p*q}
        val fees=gross*feePct/100
        val net=gross-fees-netInvested
        return ExitResult(gross,fees,net,net/netInvested*100,gross/quantity)
    }
}
@Composable
internal fun RepiValuationLab(){
    var price by remember{mutableStateOf("")}
    var eps by remember{mutableStateOf("")}
    var low by remember{mutableStateOf("")}
    var mid by remember{mutableStateOf("")}
    var high by remember{mutableStateOf("")}
    val values=listOf(price,eps,low,mid,high).map{it.toDoubleOrNull()}
    val result=if(values.all{it!=null})runCatching{RepiValuationMath.pe(values[0]!!,values[1]!!,values.drop(2).map{it!!})}.getOrNull()else null
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("原股 P/E 情景估值",style=MaterialTheme.typography.titleMedium)
            Text("仅适用于正 EPS。手工输入同一币种、同一原股口径的价格和每股收益；不直接适用于 xStocks 代币。倍数是用户假设，不是自动目标价。")
            RepiLabField("原股参考价格",price){price=it}
            RepiLabField("每股收益 EPS",eps){eps=it}
            RepiLabField("悲观 P/E 倍数",low){low=it}
            RepiLabField("基准 P/E 倍数",mid){mid=it}
            RepiLabField("乐观 P/E 倍数",high){high=it}
            result?.forEachIndexed{i,r->
                Text(listOf("悲观","基准","乐观")[i]+" · 假设价格 "+fmt(r.price)+" · 相对参考价 "+fmt(r.change)+"%")
            }?:Text("需要有效正数及从低到高排列的 P/E。")
            Text("未计入盈利预测误差、估值压缩、股本变化及汇率；不代表公允价值或概率。",style=MaterialTheme.typography.labelSmall)
        }
    }
}
@Composable
internal fun RepiExitLab(){
    var qty by remember{mutableStateOf("")}
    var invested by remember{mutableStateOf("")}
    var firstQty by remember{mutableStateOf("")}
    var firstPrice by remember{mutableStateOf("")}
    var lastPrice by remember{mutableStateOf("")}
    var fee by remember{mutableStateOf("")}
    val v=listOf(qty,invested,firstQty,firstPrice,lastPrice,fee).map{it.toDoubleOrNull()}
    val result=if(v.all{it!=null})runCatching{RepiValuationMath.exits(v[0]!!,v[1]!!,listOf(v[3]!!,v[4]!!),listOf(v[2]!!,v[0]!!-v[2]!!),v[5]!!)}.getOrNull()else null
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("现货分批退出测算",style=MaterialTheme.typography.titleMedium)
            Text("手动输入已有持仓及累计净投入，不读取账户。第二批为第一批之后的剩余数量；不生成挂单。")
            RepiLabField("现有总数量",qty){qty=it}
            RepiLabField("累计净投入（报价币，含历史成本）",invested){invested=it}
            RepiLabField("第一批数量",firstQty){firstQty=it}
            RepiLabField("第一批假设价格",firstPrice){firstPrice=it}
            RepiLabField("第二批假设价格",lastPrice){lastPrice=it}
            RepiLabField("卖出手续费 %",fee){fee=it}
            if(result!=null){
                Text("第二批数量："+fmt(v[0]!!-v[2]!!))
                Text("毛回收："+fmt(result.gross)+" · 手续费 "+fmt(result.fees))
                Text("净盈亏："+fmt(result.net)+" ("+fmt(result.change)+"%)",style=MaterialTheme.typography.titleMedium)
                Text("加权假设卖价："+fmt(result.average))
            }else Text("请输入完整有效的数量、价格、净投入和费用；不能用未知成本替代。")
            Text("假设两批全部成交、卖出费用按报价币计，不模拟部分成交、滑点、价格跳空或手续费币种变化。",style=MaterialTheme.typography.labelSmall)
        }
    }
}
private fun fmt(v:Double)=String.format(Locale.ROOT,"%.4f",v)
@Composable
private fun RepiLabField(label:String,value:String,onChange:(String)->Unit){
    OutlinedTextField(value=value,onValueChange={onChange(it.take(24))},label={Text(label)},singleLine=true,
        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth())
}
