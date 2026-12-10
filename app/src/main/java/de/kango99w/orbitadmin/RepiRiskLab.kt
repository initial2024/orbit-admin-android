package de.kango99w.orbitadmin

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.util.Locale

/** Hypothetical cashflows only; no order sizing, liquidation forecast or execution API. */
internal object RepiRiskMath {
    data class Result(val gross:Double,val fees:Double,val net:Double,val breakeven:Double)
    fun simulate(short:Boolean,entry:Double,exit:Double,quantity:Double,
        entryFeePct:Double,exitFeePct:Double,interestQuote:Double):Result {
        require(listOf(entry,exit,quantity,entryFeePct,exitFeePct,interestQuote).all{it.isFinite()})
        require(entry in 0.00000001..1e9&&exit in 0.00000001..1e9&&quantity in 0.00000001..1e9)
        require(entryFeePct in 0.0..10.0&&exitFeePct in 0.0..10.0&&interestQuote in 0.0..1e18)
        val a=entryFeePct/100;val b=exitFeePct/100
        val gross=quantity*(if(short)entry-exit else exit-entry)
        val fees=quantity*(entry*a+exit*b)
        val breakeven=if(short)(entry*(1-a)-interestQuote/quantity)/(1+b)
            else (entry*(1+a)+interestQuote/quantity)/(1-b)
        return Result(gross,fees,gross-fees-interestQuote,breakeven)
    }
}

@Composable
internal fun RepiRiskLab(){
    var short by remember{mutableStateOf(false)}
    var entry by remember{mutableStateOf("")}
    var exit by remember{mutableStateOf("")}
    var qty by remember{mutableStateOf("")}
    var feeIn by remember{mutableStateOf("")}
    var feeOut by remember{mutableStateOf("")}
    var interest by remember{mutableStateOf("")}
    fun fmt(x:Double)=String.format(Locale.ROOT,"%.4f",x)
    val parsed=listOf(entry,exit,qty,feeIn,feeOut,interest).map{it.toDoubleOrNull()}
    val result=if(parsed.all{it!=null})runCatching{
        RepiRiskMath.simulate(short,parsed[0]!!,parsed[1]!!,parsed[2]!!,parsed[3]!!,parsed[4]!!,parsed[5]!!)
    }.getOrNull()else null
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("风险情景实验室",style=MaterialTheme.typography.titleMedium)
            Text("纯离线假设计算 · 不读取账户、不借币、不下单。价格和费率须手动填写；未确认的成本不能填零代替。")
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                FilterChip(selected=!short,onClick={short=false},label={Text("现货多头")})
                FilterChip(selected=short,onClick={short=true},label={Text("假设借币空头")})
            }
            if(short)Text("空头损失没有固定上限；此模型不判断借币资格、可用额度、保证金或强平价。",color=MaterialTheme.colorScheme.error)
            RepiRiskInput("假设开仓价格",entry){entry=it}
            RepiRiskInput("假设平仓价格",exit){exit=it}
            RepiRiskInput("数量",qty){qty=it}
            RepiRiskInput("开仓手续费 %",feeIn){feeIn=it}
            RepiRiskInput("平仓手续费 %",feeOut){feeOut=it}
            RepiRiskInput("累计借币利息及其他成本（报价币）",interest){interest=it}
            if(result!=null){
                Text("毛盈亏：${fmt(result.gross)}")
                Text("双边手续费：${fmt(result.fees)}")
                Text("净盈亏：${fmt(result.net)}",style=MaterialTheme.typography.titleMedium)
                Text(if(result.breakeven>0)"理论保本平仓价：${fmt(result.breakeven)}" else "给定成本下不存在正价格保本点")
                Text("压力情景（其他成本固定）",style=MaterialTheme.typography.titleSmall)
                for(change in listOf(-0.20,-0.10,0.0,0.10,0.20)){
                    val p=parsed[0]!!*(1+change)
                    val scenario=runCatching{RepiRiskMath.simulate(short,parsed[0]!!,p,parsed[2]!!,parsed[3]!!,parsed[4]!!,parsed[5]!!)}.getOrNull()
                    if(scenario!=null)Text("价格变动 ${(change*100).toInt()}% · 净盈亏 ${fmt(scenario.net)}")
                }
            }else Text("请输入全部有效数据。")
            Text("未计入动态抵押折扣、强平、滑点、停牌、借币召回或币本位利息换算变化；不作为下单依据。",style=MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun RepiRiskInput(label:String,value:String,onChange:(String)->Unit){
    OutlinedTextField(value=value,onValueChange={onChange(it.take(24))},label={Text(label)},
        singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),
        modifier=Modifier.fillMaxWidth())
}
