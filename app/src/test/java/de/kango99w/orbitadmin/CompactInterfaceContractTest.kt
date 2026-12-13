package de.kango99w.orbitadmin

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class CompactInterfaceContractTest {
    private fun source(name:String)=listOf(File("src/main/java/de/kango99w/orbitadmin/$name.kt"),File("app/src/main/java/de/kango99w/orbitadmin/$name.kt")).first{it.isFile}.readText()
    @Test fun taskControlsStayReachableAndForegroundBound(){
        val s=source("RepiPrivatePanel")
        assertTrue(s.contains("foreground&&!reauth"))
        assertTrue(s.indexOf("请求取消任务")<s.indexOf("OrbitSectionHeader(\"自动历史研究\""))
        for(action in listOf("onAuto(true)","onAuto(false)","onUploadDataset()","onJobHistory()","onReadJob(old.id)","onEnrollTrust()","onRevokeTrust","onLogout","onSecResearch","onCpuResults"))assertTrue(action,s.contains(action))
        assertTrue(s.contains("confirmAuto)AlertDialog"))
        assertTrue(s.contains("confirmUpload)AlertDialog"))
    }
    @Test fun researchValidityRemainsVisibleBeforeDisclosure(){
        val s=source("RepiOfflineResearchPanel")
        assertTrue(s.indexOf("探索性结果 · 未通过独立验证")<s.indexOf("if(comparisonExpanded)"))
        assertTrue(s.contains("独立验证 0"))
        assertTrue(s.contains("目前没有实验超过买入持有基准"))
        assertTrue(s.contains("RepiPageControls"))
        val c=source("RepiCampaignPanel")
        assertTrue(c.contains("if(busy||!foreground)return@LaunchedEffect"))
        assertTrue(c.contains("repiCampaignRefreshDelay(expanded,auto,compactAuto,busy,foreground,readError!=null)"))
        assertTrue(c.contains("while(true)"))
        assertTrue(c.contains("delay(interval)"))
        assertTrue(c.contains("var compactAuto by remember{mutableStateOf(false)}"))
    }
    @Test fun compactMonitorIntervalsStayOptInAndForegroundOnly(){
        fun interval(expanded:Boolean=false,auto:Boolean=true,compact:Boolean=false,busy:Boolean=false,foreground:Boolean=true,failed:Boolean=false)=
            repiCampaignRefreshDelay(expanded,auto,compact,busy,foreground,failed)
        assertNull(interval())
        assertEquals(120000L,interval(compact=true))
        assertEquals(240000L,interval(compact=true,failed=true))
        assertEquals(30000L,interval(expanded=true,compact=true))
        assertEquals(60000L,interval(expanded=true,failed=true))
        for(expanded in listOf(false,true)){
            assertNull(interval(expanded=expanded,compact=true,auto=false))
            assertNull(interval(expanded=expanded,compact=true,busy=true))
            assertNull(interval(expanded=expanded,compact=true,foreground=false))
        }
    }
    @Test fun compactHeaderHasTouchTargetAndAccessState(){
        val s=source("OrbitSectionHeader")
        assertTrue(s.contains("heightIn(min=48.dp)"))
        assertTrue(s.contains("stateDescription"))
        val a=source("MainActivity")
        assertTrue(a.contains("返回应用入口"))
        assertTrue(a.contains("TextButton(onClick=::lock)"))
        assertTrue(a.contains("openSection(MailSection.DECOR)"))
    }
}
