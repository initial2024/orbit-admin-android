package de.kango99w.orbitadmin

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test

class NativeMailReaderCompactInstrumentedTest {
    @get:Rule val rule=createComposeRule()

    @Test fun dark320ReaderShowsBodyAndTwoLinksWithoutExposingToken() {
        val first="https://id.example.com/login?token=FAKE_NATIVE_READER"
        rule.setContent {
            OrbitMailTheme(OrbitAppearanceMode.NIGHT){
                Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())){
                    NativeMailReadingContent(
                        messageKey="synthetic-admin-mail",
                        plainText="Sample body "+first,
                        htmlBody="",
                        safeLinks=listOf(
                            NativeSafeMailLink(first,"id.example.com","Verify account"),
                            NativeSafeMailLink("https://second.example.com/status","second.example.com","Second preview"),
                            NativeSafeMailLink("https://third.example.com/more","third.example.com","Third collapsed")
                        )
                    )
                }
            }
        }
        rule.onNodeWithText("Sample body",substring=true).assertIsDisplayed()
        rule.onNodeWithText("FAKE_NATIVE_READER",substring=true).assertDoesNotExist()
        rule.onNodeWithText("Verify account").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Second preview").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Third collapsed").assertDoesNotExist()
        val show=hasText("Show more links",substring=true) or hasText("展开其他链接",substring=true) or hasText("展開其他連結",substring=true)
        rule.onNode(show).performScrollTo().performClick()
        rule.onNodeWithText("Third collapsed").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("FAKE_NATIVE_READER",substring=true).assertDoesNotExist()
    }
}
