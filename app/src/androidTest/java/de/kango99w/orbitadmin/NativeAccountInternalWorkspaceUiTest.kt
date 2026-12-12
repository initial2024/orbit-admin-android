package de.kango99w.orbitadmin

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(AndroidJUnit4::class)
class NativeAccountInternalWorkspaceUiTest {
    @get:Rule val compose=createComposeRule()

    @Test fun appealRequiresStepUp(){
        val calls=CopyOnWriteArrayList<String>()
        val sent=java.util.concurrent.atomic.AtomicBoolean(false)
        val base=fakeServer(calls)
        val statement="Please review this decision."
        fun case():JSONObject {
            val item=JSONObject("""{"case_id":"case-00001","reason":"internal_abuse","decided_at":1796990400000,"corrected_at":null,"eligible":true,"appeal":null}""")
            if(sent.get()) item.put("eligible",false).put("appeal",JSONObject("""{"id":"appeal-0001","state":"pending","outcome":null,"submitted_at":1796990500000,"reviewed_at":null}"""))
            return item
        }
        val server:(String,JSONObject,String,String)->NativeDeviceClient.Response={op,data,password,totp->
            when(op){
                "quota"->NativeDeviceClient.Response(200,JSONObject("""{"kind":"orbit_account_internal","daily_limit":10,"effective_daily_limit":10,"minute_limit":1,"daily_used":0,"minute_used":0,"resend_used":0,"retention_days":3,"reset_at":1797033600000,"appeals_enabled":true}"""))
                "profile"->NativeDeviceClient.Response(200,JSONObject("""{"kind":"orbit_account_internal","profile":{"nickname":"","bio":"","allow_strangers":true,"share_intro":false}}"""))
                "blocks"->NativeDeviceClient.Response(200,JSONObject("""{"kind":"orbit_account_internal","items":[],"partial":false}"""))
                "appeals-list"->{
                    calls.add(op)
                    NativeDeviceClient.Response(200,JSONObject("""{"kind":"orbit_account_internal","next":null}""")
                        .put("items",org.json.JSONArray().put(case())))
                }
                "appeal-submit"->{
                    calls.add(op)
                    assertEquals("case-00001",data.getString("case_id"))
                    assertEquals(statement,data.getString("statement"))
                    assertEquals("",password)
                    assertEquals("234567",totp)
                    sent.set(true)
                    NativeDeviceClient.Response(201,JSONObject("""{"kind":"orbit_account_internal","replayed":false}""").put("case",case()))
                }
                else->base(op,data,password,totp)
            }
        }
        compose.setContent{MaterialTheme{NativeAccountInternalWorkspace({true},server,writesEnabled=true){}}}
        compose.waitUntil(10000){compose.onAllNodesWithText("Fixture internal mail").fetchSemanticsNodes().isNotEmpty()}
        assertTrue("appeals-list" !in calls)
        compose.onNodeWithText("设置",substring=false).performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("处罚与申诉").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("处罚与申诉").performScrollTo().performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("申诉此案").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("申诉此案").performScrollTo().performClick()
        compose.onNodeWithText("私人申诉说明").performScrollTo().performTextInput(statement)
        compose.onNodeWithText("提交申诉",substring=false).performScrollTo().performClick()
        compose.onNodeWithText("账户二次验证").assertIsDisplayed()
        compose.onNodeWithText("确认",substring=false).assertIsNotEnabled()
        assertTrue("appeal-submit" !in calls)
        compose.onNodeWithText("动态验证码",substring=false).performTextInput("234567")
        compose.onNodeWithText("确认",substring=false).performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("等待私密复核").fetchSemanticsNodes().isNotEmpty()}
        assertEquals(1,calls.count{it=="appeal-submit"})
        compose.onNodeWithText("私人申诉说明").assertDoesNotExist()
    }

    @Test fun readOnlyServerDoesNotRequestCredentials(){
        val calls=CopyOnWriteArrayList<String>()
        compose.setContent {
            MaterialTheme {
                NativeAccountInternalWorkspace({true},fakeServer(calls),writesEnabled=false){}
            }
        }
        compose.waitUntil(10000){compose.onAllNodesWithText("Fixture internal mail").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("写信").assertIsNotEnabled()
        compose.onNodeWithText("当前只读").assertIsDisplayed()
        compose.onNodeWithText("账户二次验证").assertDoesNotExist()
        assertTrue(calls.none{it in NativeAccountInternalProtocol.writes})
    }

    @Test fun directFriendEntryUsesOnlyAuthorizedReads(){
        val calls=CopyOnWriteArrayList<String>()
        val base=fakeServer(calls)
        compose.setContent{MaterialTheme{
            NativeAccountInternalWorkspace({true},{op,p,pwd,otp->
                when(op){
                    "friends-settings"->{calls.add(op);NativeDeviceClient.Response(200,JSONObject("""{"kind":"orbit_account_internal","settings":{"enabled":false,"mailbox_id":"","topics":0,"gender":"undisclosed"}}"""))}
                    "friends-list"->{calls.add(op);NativeDeviceClient.Response(200,JSONObject("""{"kind":"orbit_account_internal","items":[],"partial":false}"""))}
                    else->base(op,p,pwd,otp)
                }
            },writesEnabled=false,initialTab="friends"){}
        }}
        compose.waitUntil(10000){compose.onAllNodesWithText("暂无好友或申请").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("匹配好友").assertIsNotEnabled()
        assertTrue(calls.contains("friends-settings")&&calls.contains("friends-list"))
        assertTrue(calls.none{it in NativeAccountInternalProtocol.writes})
        assertTrue("inbox" !in calls)
    }

    @Test fun reportUsageShowsVerifiedRemainingAndHandlesReducedCap(){
        val calls=CopyOnWriteArrayList<String>()
        val base=fakeServer(calls)
        val reads=java.util.concurrent.atomic.AtomicInteger()
        compose.setContent{MaterialTheme{
            NativeAccountInternalWorkspace({true},{op,p,pwd,otp->
                val res=base(op,p,pwd,otp)
                if(op=="quota"){
                    val limit=if(reads.incrementAndGet()==1)5 else 1
                    val q=JSONObject("""{"kind":"orbit_account_internal","daily_limit":10,"effective_daily_limit":10,"minute_limit":1,"daily_used":0,"minute_used":0,"resend_used":0,"retention_days":3,"reset_at":1797033600000,"report_daily_used":2}""").put("report_daily_limit",limit)
                    NativeDeviceClient.Response(200,q)
                }else res
            },writesEnabled=true){}
        }}
        compose.waitUntil(10000){compose.onAllNodesWithText("Fixture internal mail").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("详情",substring=false).performClick()
        compose.onNodeWithText("今日举报 2/5 · 剩余 3").assertExists()
        compose.onNodeWithText("刷新",substring=false).performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("今日举报 2/1 · 剩余 0").fetchSemanticsNodes().isNotEmpty()}
        assertTrue(calls.none{it in NativeAccountInternalProtocol.writes})
    }

    @Test fun matchingRequiresSavedDiscoveryAndCurrentMailbox(){
        val calls=CopyOnWriteArrayList<String>()
        val base=fakeServer(calls)
        compose.setContent{MaterialTheme{
            NativeAccountInternalWorkspace({true},{op,p,pwd,otp->
                when(op){
                    "friends-settings"->{calls.add(op);NativeDeviceClient.Response(200,JSONObject("""{"kind":"orbit_account_internal","settings":{"enabled":true,"mailbox_id":"box-a","topics":0,"gender":"undisclosed"}}"""))}
                    "friends-list"->{calls.add(op);NativeDeviceClient.Response(200,JSONObject("""{"kind":"orbit_account_internal","items":[],"partial":false}"""))}
                    else->base(op,p,pwd,otp)
                }
            },writesEnabled=true,initialTab="friends"){}
        }}
        compose.waitUntil(10000){compose.onAllNodesWithText("暂无好友或申请").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("匹配好友").assertIsEnabled()
        compose.onNodeWithText("发现设置").performClick()
        compose.onNodeWithTag("friend_topic_0").performScrollTo().performClick()
        compose.onNodeWithText("匹配好友").assertIsNotEnabled()
        compose.onNodeWithText("发现设置尚未保存，保存后才能匹配。").assertExists()
        compose.onNodeWithTag("friend_topic_0").performScrollTo().performClick()
        compose.onNodeWithText("匹配好友").assertIsEnabled()
        compose.onNodeWithTag("friend_discover").performScrollTo().performClick()
        compose.onNodeWithText("匹配好友").assertIsNotEnabled()
        assertTrue(calls.none{it in NativeAccountInternalProtocol.writes})
    }

    private fun fakeServer(calls:CopyOnWriteArrayList<String>):(String,JSONObject,String,String)->NativeDeviceClient.Response =
        {op,_,_,_->
            calls.add(op)
            val data=when(op){
                "mailboxes"->"""{"kind":"orbit_account_internal","items":[{"id":"box-a","address":"a@example.test"}],"partial":false}"""
                "quota"->"""{"kind":"orbit_account_internal","daily_limit":10,"effective_daily_limit":10,"minute_limit":1,"daily_used":0,"minute_used":0,"resend_used":0,"retention_days":3,"reset_at":1797033600000}"""
                "inbox"->"""{"kind":"orbit_account_internal","items":[{"kind":"orbit_account_internal","id":"message-1","from":"b@example.test","to":"a@example.test","subject":"Fixture internal mail","created_at":1796990400000,"expires_at":1797249600000}],"partial":false}"""
                "read"->"""{"kind":"orbit_account_internal","id":"message-1","from":"b@example.test","to":"a@example.test","subject":"Fixture internal mail","text":"Fixture body","created_at":1796990400000,"expires_at":1797249600000}"""
                "sent"->"""{"kind":"orbit_account_internal","items":[],"partial":false}"""
                else->error("Unexpected mutation without explicit credentials")
            }
            NativeDeviceClient.Response(200,JSONObject(data))
        }
    @Test fun readAndComposeRequireExplicitStepUpBeforeSending(){
        val calls=CopyOnWriteArrayList<String>()
        compose.setContent{MaterialTheme{NativeAccountInternalWorkspace({true},fakeServer(calls),writesEnabled=true){}}}
        compose.waitUntil(10000){compose.onAllNodesWithText("Fixture internal mail").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("写信").performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("内部收件地址").fetchSemanticsNodes().isNotEmpty()&&calls.count{it=="quota"}>=2}
        compose.onNodeWithText("内部收件地址").performTextInput("b@example.test")
        compose.onNodeWithText("主题").performTextInput("hello")
        compose.onNodeWithText("正文（纯文本）").performTextInput("fixture body")
        compose.onNodeWithText("核实并发送").performScrollTo().performClick()
        compose.onNodeWithText("账户二次验证").assertIsDisplayed()
        compose.onNodeWithText("确认").assertIsNotEnabled()
        compose.onNodeWithText("取消").performClick()
        assertTrue(calls.none{it in NativeAccountInternalProtocol.writes})
    }

    @Test fun confirmedSendSurvivesFailedFollowupRead(){
        val calls=CopyOnWriteArrayList<String>()
        val sent=java.util.concurrent.atomic.AtomicBoolean(false)
        val base=fakeServer(calls)
        compose.setContent{MaterialTheme{
            NativeAccountInternalWorkspace({true},{op,p,pwd,otp->
                when{
                    op=="send"->{calls.add(op);sent.set(true);NativeDeviceClient.Response(201,JSONObject("""{"kind":"orbit_account_internal","status":"stored_internal","id":"sent-1","created_at":1796990400000,"expires_at":1797249600000,"replayed":false}"""))}
                    op=="mailboxes"&&sent.get()->{calls.add(op);NativeDeviceClient.Response(503,JSONObject())}
                    else->base(op,p,pwd,otp)
                }
            },writesEnabled=true){}
        }}
        compose.waitUntil(10000){compose.onAllNodesWithText("Fixture internal mail").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("写信").performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("内部收件地址").fetchSemanticsNodes().isNotEmpty()&&calls.count{it=="quota"}>=2}
        compose.onNodeWithText("内部收件地址").performTextInput("b@example.test")
        compose.onNodeWithText("主题").performTextInput("receipt fixture")
        compose.onNodeWithText("正文（纯文本）").performTextInput("fixture body")
        compose.onNodeWithText("核实并发送").performScrollTo().performClick()
        compose.onNodeWithText("密码",substring=false).performTextInput("fixture-password")
        compose.onNodeWithText("确认",substring=false).performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("已收到服务器确认；后续状态刷新未确认，请刷新列表，不要重复操作。").fetchSemanticsNodes().isNotEmpty()}
        assertTrue(calls.count{it=="send"}==1)
    }

    @Test fun draftCloseRequiresConfirmationAndNoWrite(){
        val calls=CopyOnWriteArrayList<String>()
        val closed=java.util.concurrent.atomic.AtomicInteger()
        compose.setContent { MaterialTheme {
            NativeAccountInternalWorkspace({true},fakeServer(calls),writesEnabled=true){closed.incrementAndGet()}
        } }
        compose.waitUntil(10000){compose.onAllNodesWithText("Fixture internal mail").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("写信").performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("内部收件地址").fetchSemanticsNodes().isNotEmpty()&&calls.count{it=="quota"}>=2}
        compose.onNodeWithText("主题").performTextInput("unsent fixture")
        compose.onNodeWithText("关闭",substring=false).performClick()
        compose.onNodeWithText("尚有未发送的草稿").assertIsDisplayed()
        compose.onNodeWithText("继续编辑").performClick()
        compose.onNodeWithText("unsent fixture").assertExists()
        assertTrue(closed.get()==0)
        compose.onNodeWithText("关闭",substring=false).performClick()
        compose.onNodeWithText("丢弃并关闭").performClick()
        assertTrue(closed.get()==1)
        assertTrue(calls.none{it in NativeAccountInternalProtocol.writes})
    }

    @Test fun failedQuotaRefreshBlocksNewSendUntilRevalidated(){
        val calls=CopyOnWriteArrayList<String>()
        val count=java.util.concurrent.atomic.AtomicInteger()
        val base=fakeServer(calls)
        compose.setContent { MaterialTheme {
            NativeAccountInternalWorkspace({true},{op,p,pwd,otp->
                if(op=="quota"&&count.incrementAndGet()==2){
                    calls.add(op)
                    NativeDeviceClient.Response(503,JSONObject())
                }else base(op,p,pwd,otp)
            },writesEnabled=true){}
        } }
        compose.waitUntil(10000){compose.onAllNodesWithText("Fixture internal mail").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("写信").performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("额度尚未核实，刷新成功后才能发送。").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("内部收件地址").performTextInput("b@example.test")
        compose.onNodeWithText("主题").performTextInput("fixture subject")
        compose.onNodeWithText("正文（纯文本）").performTextInput("fixture body")
        compose.onNodeWithText("核实并发送").assertIsNotEnabled()
        compose.onNodeWithText("刷新",substring=false).performClick()
        compose.waitUntil(10000){count.get()==3&&compose.onAllNodesWithText("已核实服务器状态").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("核实并发送").assertIsEnabled()
        assertTrue(calls.none{it in NativeAccountInternalProtocol.writes})
    }

    @Test fun replyCannotSilentlyReplaceUnsentDraft(){
        val calls=CopyOnWriteArrayList<String>()
        compose.setContent { MaterialTheme {
            NativeAccountInternalWorkspace({true},fakeServer(calls),writesEnabled=true){}
        } }
        compose.waitUntil(10000){compose.onAllNodesWithText("Fixture internal mail").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("写信").performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("内部收件地址").fetchSemanticsNodes().isNotEmpty()&&calls.count{it=="quota"}>=2}
        compose.onNodeWithText("主题").performTextInput("keep original draft")
        compose.onNodeWithText("收件",substring=false).performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("Fixture internal mail").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("Fixture internal mail").performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("回复",substring=false).fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("回复",substring=false).performScrollTo().performClick()
        compose.onNodeWithText("替换现有草稿？").assertIsDisplayed()
        compose.onNodeWithText("保留原草稿").performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("keep original draft").fetchSemanticsNodes().isNotEmpty()}
        assertTrue(calls.none{it in NativeAccountInternalProtocol.writes})
    }

    @Test fun deviceDetailsAreFoldedAndRefreshRevalidates(){
        val attempts=java.util.concurrent.atomic.AtomicInteger()
        val stamp=1796990400000L
        val status=JSONObject("""{"kind":"orbit_native_internal_status","schema":1,"mailbox_count":2,"daily_used":3,"base_daily_limit":10,"retention_days":3,"resend_used":0,"discovery_enabled":false,"read_only":true,"effective_limit_verified":false}""")
            .put("observed_at",stamp).put("reset_at",(stamp/86400000L+1)*86400000L)
        compose.setContent { MaterialTheme {
            NativeInternalMailStatusPanel("fixture-device",{true},{
                attempts.incrementAndGet()
                NativeDeviceClient.Response(200,status)
            },fakeServer(CopyOnWriteArrayList()))
        } }
        compose.onNodeWithText("内部邮件与好友 · 设备状态",substring=true).performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("查看状态详情").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("今日已发送 3 / 基础额度 10").assertIsDisplayed()
        compose.onNodeWithText("额度重置（本地时间）：",substring=true).assertDoesNotExist()
        compose.onNodeWithText("查看状态详情").performClick()
        compose.onNodeWithText("额度重置（本地时间）：",substring=true).assertIsDisplayed()
        compose.onNodeWithText("刷新设备状态").performClick()
        compose.waitUntil(10000){attempts.get()==2&&compose.onAllNodesWithText("查看状态详情").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("额度重置（本地时间）：",substring=true).assertDoesNotExist()
    }

    @Test fun statusTransportFailureRemainsRetryable(){
        val attempts=java.util.concurrent.atomic.AtomicInteger()
        compose.setContent { MaterialTheme {
            NativeInternalMailStatusPanel("fixture-device",{true},{
                attempts.incrementAndGet()
                throw java.io.IOException("synthetic connection failure")
            },fakeServer(CopyOnWriteArrayList()))
        } }
        compose.onNodeWithText("内部邮件与好友 · 设备状态",substring=true).performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("连接暂不可用，请刷新重试；未取得额度。").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("打开原生内部邮件与好友").assertIsNotEnabled()
        compose.onNodeWithText("刷新设备状态").performClick()
        compose.waitUntil(10000){attempts.get()==2&&compose.onAllNodesWithText("连接暂不可用，请刷新重试；未取得额度。").fetchSemanticsNodes().isNotEmpty()}
    }
    @Test fun revokedDraftMailboxRequiresExplicitSenderSelection(){
        val calls=CopyOnWriteArrayList<String>()
        val reads=java.util.concurrent.atomic.AtomicInteger()
        val base=fakeServer(calls)
        compose.setContent { MaterialTheme {
            NativeAccountInternalWorkspace({true},{op,p,pwd,otp->
                if(op=="mailboxes"&&reads.incrementAndGet()>1){
                    calls.add(op)
                    NativeDeviceClient.Response(200,JSONObject("""{"kind":"orbit_account_internal","items":[{"id":"box-c","address":"c@example.test"}],"partial":false}"""))
                }else base(op,p,pwd,otp)
            },writesEnabled=true){}
        } }
        compose.waitUntil(10000){compose.onAllNodesWithText("Fixture internal mail").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("写信").performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("内部收件地址").fetchSemanticsNodes().isNotEmpty()&&calls.count{it=="quota"}>=2}
        compose.onNodeWithText("内部收件地址").performTextInput("b@example.test")
        compose.onNodeWithText("主题").performTextInput("preserve draft")
        compose.onNodeWithText("正文（纯文本）").performTextInput("fixture body")
        compose.onNodeWithText("刷新",substring=false).performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("草稿原发件邮箱已变更或不可用，请重新选择。").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("preserve draft").assertExists()
        compose.onNodeWithText("核实并发送").assertIsNotEnabled()
        compose.onNodeWithText("没有可用邮箱").performScrollTo().performClick()
        compose.onNodeWithText("c@example.test").performClick()
        compose.onNodeWithText("核实并发送").performScrollTo().assertIsEnabled()
        assertTrue(calls.none{it in NativeAccountInternalProtocol.writes})
    }
}
