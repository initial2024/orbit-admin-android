package de.kango99w.orbitadmin

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextClearance
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(AndroidJUnit4::class)
class InternalMailWorkspaceUiTest {
    @get:Rule val compose=createComposeRule()

    @Test fun nativeTabsAndAuthorizedFeedRenderWithoutExternalTransport(){
        val requests=CopyOnWriteArrayList<String>()
        val fixture: (String,JSONObject)->NativeAdminClient.Reply={path,_->
            requests.add(path)
            val data=when(path){
                "/api/admin/internal-mail/mailboxes" -> """{"kind":"orbit_internal","items":[{"id":"mailbox-a","address":"a@example.test"},{"id":"mailbox-b","address":"b@example.test"}],"partial":false}"""
                "/api/admin/internal-mail/inbox" -> """{"kind":"orbit_internal","items":[{"kind":"orbit_internal","id":"message-0001","from":"b@example.test","to":"a@example.test","subject":"Synthetic internal mail","created_at":1796940000000,"expires_at":1797544800000}],"partial":false}"""
                "/api/admin/internal-mail/sent" -> """{"kind":"orbit_internal","items":[],"partial":false}"""
                "/api/admin/internal-mail/quota" -> """{"kind":"orbit_internal","daily_limit":100,"daily_used":3,"minute_limit":5,"minute_used":0,"resend_used":0,"reset_at":1797033600000}"""
                else -> error("Unexpected fixture request")
            }
            NativeAdminClient.Reply(200,JSONObject(data),"")
        }
        compose.setContent{
            MaterialTheme{InternalMailPanel(fixture,{true},{},{})}
        }
        compose.waitUntil(10000){compose.onAllNodesWithText("Synthetic internal mail").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("收件箱").assertIsDisplayed()
        compose.onNodeWithText("发件箱").assertIsDisplayed()
        compose.onNodeWithText("写信").assertIsDisplayed()
        compose.onNodeWithText("Synthetic internal mail").assertIsDisplayed()
        compose.waitUntil(10000){compose.onAllNodesWithText("今日 3/100 · 60秒 0/5").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("Resend 0").assertIsDisplayed()
        compose.onNodeWithText("发件箱").performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("暂无内部邮件").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("写信").performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("主题").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("主题").assertIsDisplayed()
        compose.onNodeWithText("选择内部收件人").performClick()
        compose.onNodeWithText("手动输入收件地址").performTextInput("unknown@example.test")
        compose.onNodeWithText("此地址不在已加载的授权邮箱中").assertIsDisplayed()
        compose.onNodeWithText("手动输入收件地址").performTextClearance()
        compose.onNodeWithText("手动输入收件地址").performTextInput("b@example.test")
        compose.onNodeWithTag("internal-recipient-mailbox-b").performClick()
        compose.onNodeWithText("b@example.test").assertIsDisplayed()
        assertTrue(requests.all{it.startsWith("/api/admin/internal-mail/")&&!it.endsWith("/send")})
    }
}
