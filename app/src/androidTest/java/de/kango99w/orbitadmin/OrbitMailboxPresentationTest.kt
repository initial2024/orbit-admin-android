package de.kango99w.orbitadmin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** No account, activity session, network, storage or real mail is needed. */
class OrbitMailboxPresentationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun inboxShowsIdentityKeepsUnknownStateAndDisablesHistory() {
        var opened = 0
        compose.setContent {
            OrbitMailTheme(OrbitAppearanceMode.DAY) {
                Column {
                    OrbitInboxMailRow("Mia <Studio@example.test>", "Campus walk", "11:18",
                        null, false, onOpen = { opened++ })
                    OrbitInboxMailRow("Reader", "A new issue", "10:59",
                        true, false, onOpen = { opened++ })
                    OrbitInboxMailRow("History", "Old copy", "Yesterday",
                        false, true, historical = true, enabled = false, onOpen = { opened++ })
                }
            }
        }
        compose.onNodeWithText("Studio@example.test")
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
            .performClick()
        compose.onNodeWithText("A new issue").assert(hasStateDescription(
            if (MailCodeCandidate.isTraditionalChinese()) "未讀" else "未读"))
        compose.onNodeWithText("Old copy").assertIsNotEnabled()
        compose.onNodeWithText(if (MailCodeCandidate.isTraditionalChinese()) "未核驗" else "未核验").assertIsDisplayed()
        compose.onNodeWithText(if (MailCodeCandidate.isTraditionalChinese()) "疑似驗證" else "疑似验证").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, opened) }
    }

    @Test fun longPressStartsSelectionAndClickTogglesIt() {
        var opens = 0
        compose.setContent {
            OrbitMailTheme(OrbitAppearanceMode.NIGHT) {
                var selecting by remember { mutableStateOf(false) }
                var picked by remember { mutableStateOf(false) }
                OrbitInboxMailRow("Ari", "Parcel", "11:18", false, false,
                    selected = picked, selectionMode = selecting,
                    onOpen = { if (selecting) picked = !picked else opens++ },
                    onLongPress = { selecting = true; picked = true })
            }
        }
        compose.onNodeWithText("Parcel").performTouchInput { longClick() }
        compose.onNodeWithText("Parcel").assertIsOn().performClick()
        compose.onNodeWithText("Parcel").assertIsOff()
        compose.runOnIdle { assertEquals(0, opens) }
    }

    @Test fun narrowLargeTypeKeepsTimeLabelsAndAddressInEveryTheme() {
        val mode = mutableStateOf(OrbitAppearanceMode.DAY)
        compose.setContent {
            val scale = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(scale, 1.6f)) {
                OrbitMailTheme(mode.value) {
                    Column(Modifier.width(280.dp).verticalScroll(rememberScrollState())) {
                        OrbitInboxMailRow("Team", "Study plan", "12-15 16:30", null, false,
                            sourceLabel = "内部收件", onOpen = {})
                        OrbitMessageHeading("Study plan", "team@example.test", "reader@example.test",
                            "2026-12-15 16:30 UTC+08:00", internalMail = true)
                    }
                }
            }
        }
        OrbitAppearanceMode.entries.forEach { theme ->
            compose.runOnIdle { mode.value = theme }
            listOf("12-15 16:30", "内部收件", "内部邮件 · 非外部收信", "收件人：reader@example.test",
                "2026-12-15 16:30 UTC+08:00").forEach {
                compose.onNodeWithText(it, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            }
        }
    }

    @Test fun mailActionsRemainReachableWhenNarrow() {
        val actions = mutableListOf<String>()
        compose.setContent {
            OrbitMailTheme(OrbitAppearanceMode.SOFT) {
                Surface(Modifier.width(280.dp).testTag("synthetic-inbox")) {
                    Column {
                        OrbitMailboxHeader("reader@example.test", 2, false, false,
                            { actions.add("account") }, { actions.add("refresh") },
                            { actions.add("switch") }, { actions.add("create") })
                        OrbitSearchToolbar(false, false, "", true, false, true, false,
                            { actions.add("find") }, { actions.add("all") }, { actions.add("codes") })
                        OrbitInboxMailRow("Mia", "Notes for the weekend", "18:25", null, false, onOpen = {})
                        OrbitInboxMailRow("Studio", "Afternoon session", "16:00", null, false, onOpen = {})
                    }
                }
            }
        }
        val preview = compose.onNodeWithTag("synthetic-inbox").captureToImage()
        assertTrue(preview.width > 0 && preview.height > 0)
        compose.onNodeWithText("reader@example.test").performClick()
        compose.onNodeWithContentDescription("刷新").performClick()
        compose.onNodeWithText("切换邮箱").performClick()
        compose.onNodeWithText("搜索邮件").performClick()
        compose.onNodeWithText("筛选与显示").performScrollTo().performClick()
        compose.onNodeWithText("跨邮箱搜索").assertIsDisplayed().performClick()
        compose.onNodeWithText("筛选与显示").performScrollTo().performClick()
        compose.onNodeWithText("只看疑似验证邮件").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("account", "refresh", "switch", "find", "all", "codes"), actions) }
    }

    @Test fun composerEnforcesLimitsAndDisablesEditingDuringSubmission() {
        val editable = mutableStateOf(true)
        compose.setContent {
            OrbitMailTheme(OrbitAppearanceMode.DAY) {
                var subject by remember { mutableStateOf("") }
                var text by remember { mutableStateOf("") }
                OrbitComposeFields(subject, text, editable.value, { subject = it }, { text = it }, "正文", 5000)
            }
        }
        compose.onNodeWithText("主题").performTextInput("S".repeat(201))
        compose.onNodeWithText("正文").performTextInput("A".repeat(5001))
        compose.onNodeWithText("200/200").assertExists()
        compose.onNodeWithText("5000/5000").assertExists()
        compose.runOnIdle { editable.value = false }
        compose.onNodeWithText("主题").assertIsNotEnabled()
        compose.onNodeWithText("正文").assertIsNotEnabled()
    }
}
