package de.kango99w.orbitadmin

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class OrbitPolishInstrumentedTest {
    @get:Rule val rule = createComposeRule()

    @Test fun dark320GlyphGridKeepsDetailsAndEquipBehindExplicitTap() {
        val first=NativeGlyphItem("fixture_a","月亮","☽","稀有",true,false,0,"测试说明")
        val second=NativeGlyphItem("fixture_b","星光","✦","普通",false,false,10,"测试说明")
        val state=NativeGlyphSnapshot(false,1,20,1,null,1,2,
            listOf(first,second),listOf(second),emptyList(),emptyList())
        var equipped=""
        rule.setContent {
            MaterialTheme(colorScheme=darkColorScheme()) {
                Box(Modifier.width(320.dp)){
                    NativeAdminGlyphGallery(state,false,"",{},{},{},{equipped=it},{})
                }
            }
        }
        rule.onNodeWithText("字符收藏").assertIsDisplayed()
        rule.onAllNodes(androidx.compose.ui.test.hasText("已拥有"))[0].performClick()
        rule.onNodeWithText("月亮").performClick()
        rule.onNodeWithText("测试说明",substring=true).assertIsDisplayed()
        rule.onNodeWithText("佩戴").performClick()
        rule.runOnIdle { assertEquals("fixture_a",equipped) }
    }

    @Test fun narrowSearchKeepsDisplayToolsBehindSingleMenu() {
        var densityChanged=false
        rule.setContent {
            MaterialTheme(colorScheme=darkColorScheme()) {
                Box(Modifier.width(320.dp)){
                    OrbitSearchToolbar(false,false,"",true,false,true,false,
                        {},{},{},compact=true,onDensity={densityChanged=true})
                }
            }
        }
        rule.onNodeWithText("搜索邮件").assertIsDisplayed()
        rule.onNodeWithText("筛选与显示").performClick()
        rule.onNodeWithText("舒展列表").performClick()
        rule.runOnIdle { assertEquals(true,densityChanged) }
    }
}
