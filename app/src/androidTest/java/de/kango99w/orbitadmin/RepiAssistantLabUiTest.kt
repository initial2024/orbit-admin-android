package de.kango99w.orbitadmin

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import java.util.concurrent.atomic.AtomicLong
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class RepiAssistantLabUiTest {
    @get:Rule val rule=createComposeRule()

    @Test fun unconfirmedCostNeverProducesShareableEvidence(){
        rule.setContent{MaterialTheme{Column(Modifier.verticalScroll(rememberScrollState())){RepiCostEvidenceLab()}}}
        rule.onNodeWithText("查看 AI 凭据").assertDoesNotExist()
        rule.onNodeWithTag("repi_cost_confirm").performScrollTo().performClick()
        rule.onNodeWithText("查看 AI 凭据").assertDoesNotExist()
        rule.onNodeWithTag("repi_cost_标的").performScrollTo().performTextInput("DEMO/USD")
        rule.onNodeWithTag("repi_cost_confirm").assertIsOff()
        rule.onNodeWithText("查看 AI 凭据").assertDoesNotExist()
    }

    @Test fun actualFillRequiresBalancedQuantityAndFreshConfirmation(){
        rule.setContent{MaterialTheme{Column(Modifier.verticalScroll(rememberScrollState())){RepiClosedFillLab()}}}
        fun input(i:Int,value:String){
            rule.onNodeWithTag("repi_fill_"+i).performScrollTo().performTextReplacement(value)
        }
        input(0,"DEMO/USD");input(1,"DEMO")
        input(2,".1,124.3,.02\n.2,124.5,.03")
        input(3,".2,125,.04")
        input(4,"0")
        rule.onNodeWithTag("repi_fill_confirm").performScrollTo().performClick()
        rule.onNodeWithText("开平数量不相等，不计完整往返").assertExists()
        rule.onNodeWithText("查看 AI 凭据").assertDoesNotExist()
        input(3,".3,125,.04")
        rule.onNodeWithTag("repi_fill_confirm").assertIsOff().performScrollTo().performClick()
        rule.onNodeWithText("实际净额 0.08 USD",substring=true).assertExists()
        rule.onNodeWithText("查看 AI 凭据").performScrollTo().performClick()
        rule.onNodeWithText("主动分享给 AI").assertExists()
        // No external share activity is launched. Changing inputs revokes the old receipt.
        input(4,".01")
        rule.onNodeWithTag("repi_fill_confirm").assertIsOff()
        rule.onNodeWithText("主动分享给 AI").assertDoesNotExist()
    }

    @Test fun hourlyMonitorUsesActualPlanAndMarksHistoricalData(){
        val now=Instant.now().epochSecond
        val rows=(0 until 113).map{RepiCampaignResult("S"+it,479,4,mapOf("CASH" to 0.0),false)}
        val attempts=rows.map{RepiCampaignAttempt(it.symbol,"SAVED",now-100,"")}
        val snapshot=RepiCampaign("WAITING",true,113,113*479,now,now-100,now+3500,now+86400,attempts,rows,280,3600,167)
        rule.setContent{MaterialTheme{Column(Modifier.verticalScroll(rememberScrollState())){RepiCampaignPanel(snapshot,false,{})}}}
        rule.onNodeWithText("113/280",substring=true).assertExists()
        rule.onNodeWithText("展开").performClick()
        rule.onNodeWithText("已保存 113/280",substring=true).assertExists()
        rule.onNodeWithText("已尝试 113 · 失败 0 · 未结束 0").assertExists()
        rule.onNodeWithText("自动训练由主机独立运行；刷新仅查询状态，不启动、重启或增加采集。").assertExists()
        rule.onNodeWithText("最小采集间隔 60 分钟",substring=true).assertExists()
        rule.onNodeWithText("历史日线研究不是实时报价。").assertExists()
    }
    @Test fun failedCampaignReadShowsHistoricalCountsNotLiveWorker(){
        val snapshot=RepiCampaign("WAITING",true,0,0,1000,990,4600,87400,emptyList(),emptyList(),280,3600,280)
        rule.setContent{MaterialTheme{Column(Modifier.verticalScroll(rememberScrollState())){
            RepiCampaignPanel(snapshot,false,{},clock={1010L},readError="HTTP_503",checkedAt=1010L)
        }}}
        rule.onNodeWithText("最近刷新失败 · 历史回执",substring=true).assertExists()
        rule.onNodeWithText("展开").performClick()
        rule.onNodeWithText("当前进程未知（刷新失败）").assertExists()
        rule.onNodeWithText("读取时检测到进程锁").assertDoesNotExist()
        rule.onNodeWithText("已保存 0/280",substring=true).assertExists()
    }

    @Test fun collapsedMonitorUpdatesOnReceiptAndForegroundResume(){
        val time=AtomicLong(1000L)
        val initial=RepiCampaign("WAITING",true,0,0,1000,1000,4600,87400,emptyList(),emptyList(),280,3600,280)
        val snapshot=mutableStateOf(initial)
        val foreground=mutableStateOf(true)
        rule.setContent{MaterialTheme{RepiCampaignPanel(snapshot.value,false,{},foreground.value,clock={time.get()})}}
        rule.onNodeWithText("0/280 · 失败 0 · 等待下一时段",substring=true).assertExists()
        // A refresh while collapsed must use its new observation clock.
        rule.runOnIdle{time.set(1100L);snapshot.value=initial.copy(observed=1100L)}
        rule.onNodeWithText("0/280 · 失败 0 · 等待下一时段",substring=true).assertExists()
        rule.runOnIdle{foreground.value=false}
        rule.runOnIdle{time.set(1221L);foreground.value=true}
        rule.onNodeWithText("0/280 · 失败 0 · 回执已过期或设备时间异常",substring=true).assertExists()
        rule.onNodeWithText("刷新长期训练结果").assertDoesNotExist()
    }
}
