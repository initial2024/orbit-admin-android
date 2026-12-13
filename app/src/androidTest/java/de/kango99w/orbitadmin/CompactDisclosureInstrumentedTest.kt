package de.kango99w.orbitadmin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
class CompactDisclosureInstrumentedTest{
 @get:Rule val rule=createComposeRule()
 @Test fun narrowLargeFontAllModesCanExpandAndCollapse(){
  rule.setContent{
   var expanded by remember{mutableStateOf(false)}
   var mode by remember{mutableStateOf(OrbitAppearanceMode.DAY)}
   val density=LocalDensity.current.density
   CompositionLocalProvider(LocalDensity provides Density(density,1.6f)){
    OrbitMailTheme(mode){
     androidx.compose.foundation.layout.Column{
      androidx.compose.material3.TextButton(onClick={mode=OrbitAppearanceMode.entries[(mode.ordinal+1)%4]}){androidx.compose.material3.Text("切换主题")}
      Box(Modifier.width(280.dp)){OrbitSectionHeader("邮件管理与安全",expanded,{expanded=!expanded},subtitle="分类、垃圾邮件、联系人及删除")}
     }
    }
   }
  }
  repeat(4){
   rule.onNodeWithText("展开").assertIsDisplayed().performClick()
   rule.onNodeWithText("收起").assertIsDisplayed().performClick()
   rule.onNodeWithText("切换主题").performClick()
  }
 }

 @Test fun offlineResearchIsCollapsedAndCanStillRefresh(){
  var refreshes=0
  rule.setContent{
   OrbitMailTheme(OrbitAppearanceMode.DAY){
    RepiOfflineResearchPanel(
     hostSnapshot=null, busy=false, onRefresh={refreshes++}, imported=null,
     onImport={}, onClear={}, checkedAt=null, readError=null
    )
   }
  }
  rule.onNodeWithText("研究成果").assertIsDisplayed()
  rule.onNodeWithText("刷新").assertDoesNotExist()
  rule.onNodeWithText("展开").performClick()
  rule.onNodeWithText("刷新").assertIsDisplayed().performClick()
  rule.runOnIdle{org.junit.Assert.assertEquals(1,refreshes)}
  rule.onNodeWithText("收起").performClick()
  rule.onNodeWithText("刷新").assertDoesNotExist()
 }
}
