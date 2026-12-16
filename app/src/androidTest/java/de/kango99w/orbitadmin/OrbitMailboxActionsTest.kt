package de.kango99w.orbitadmin

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Synthetic fixtures: no MainActivity login, inbox access, network, or real mutation. */
class OrbitMailboxActionsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun adminFolderAndAccountMenusExposeOnlySupportedActions() {
        val actions = mutableListOf<String>()
        val rules = mutableStateOf(true)
        compose.setContent {
            OrbitMailTheme(OrbitAppearanceMode.DAY) {
                var spam by remember { mutableStateOf(false) }
                Surface(Modifier.fillMaxSize().testTag("mail-fixture-screen")) {
                    Column {
                        OrbitSelectedMailboxBar("studio@example.test", "管理员固定邮箱", false, false,
                            { actions.add("back") }, { actions.add("copy") }, "标星邮箱",
                            { actions.add("star") }, { actions.add("delete mailbox") })
                        HorizontalDivider()
                        OrbitAdminFolderBar(
                            spam, 4, 1, if (spam) 0 else 2,
                            if (rules.value) {{ spam = it }} else null, { actions.add("blacklist") },
                            false, { actions.add("refresh") }, if (rules.value) {{ actions.add("select") }} else null)
                        OrbitSearchToolbar(false, false, "", false, false, true, false, {}, {}, {})
                        if (!spam) {
                            OrbitInboxMailRow("林夏 <xia@studio.example.test>", "周六的集合地点", "19:42", true, false, onOpen = {})
                            OrbitInboxMailRow("Reader <reader@club.example.test>", "十二月共读｜自然史", "18:16", false, false, onOpen = {})
                            OrbitInboxMailRow("Studio", "登录验证码", "16:30", true, true, onOpen = {})
                            OrbitInboxMailRow("Library <service@library.example.test>", "阅览室预约成功", "14:55", false, false, onOpen = {})
                        } else OrbitInboxMailRow("Unknown <noise@example.test>", "Fixture spam", "11:15", false, false, onOpen = {})
                    }
                }
            }
        }
        capture("inbox")
        compose.onNodeWithContentDescription("邮箱操作").performClick()
        compose.onNodeWithText("复制邮箱地址").performClick()
        compose.onNodeWithContentDescription("邮箱操作").performClick()
        compose.onNodeWithText("标星邮箱").performClick()
        compose.onNodeWithText("收件箱 · 4 ▾").performClick()
        compose.onNodeWithText("垃圾邮件 · 1").performClick()
        compose.onNodeWithText("本文件夹未读 · 0").assertIsDisplayed()
        compose.onNodeWithText("垃圾邮件 · 1 ▾").performClick()
        compose.onNodeWithText("黑名单").performClick()
        compose.onNodeWithText("多选").performClick()
        compose.onNodeWithText("垃圾邮件 · 1 ▾").performClick()
        compose.onNodeWithText("收件箱 · 4").performClick()
        compose.runOnIdle { rules.value = false }
        compose.onNodeWithText("收件箱 · 4").assertHasNoClickAction()
        compose.onNodeWithText("垃圾邮件 · 1").assertDoesNotExist()
        compose.onNodeWithText("黑名单").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("copy", "star", "blacklist", "select"), actions) }
    }

    @Test fun batchBarKeepsFiftyMessageGuardAtLargeText() {
        var deletes = 0
        var cancels = 0
        val count = mutableStateOf(0)
        compose.setContent {
            OrbitMailTheme(OrbitAppearanceMode.SOFT) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.6f)) {
                    Box(Modifier.width(280.dp)) {
                        OrbitBatchBar(count.value, true, { count.value = 51 }, { count.value = 50 },
                            { cancels++ }, { deletes++ })
                    }
                }
            }
        }
        compose.onNodeWithText("删除所选").assertIsNotEnabled()
        compose.onNodeWithText("全选").performClick()
        compose.onNodeWithText("已选 51 封").assertIsDisplayed()
        compose.onNodeWithText("删除所选").assertIsNotEnabled()
        compose.onNodeWithText("反选").performClick()
        compose.onNodeWithText("删除所选").assertIsEnabled().performClick()
        compose.onNodeWithText("取消").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, deletes)
            assertEquals(1, cancels)
        }
    }

    @Test fun readingActionsAreAboveBodyAndDoNotPretendUnavailableReply() {
        val connected = mutableStateOf(true)
        var expandedAuthorizations = 0
        var attemptedDeletes = 0
        compose.setContent {
            OrbitMailTheme(OrbitAppearanceMode.SOFT) {
                Surface(Modifier.fillMaxSize().testTag("mail-fixture-screen")) {
                    Column {
                        OrbitSelectedMailboxBar("studio@example.test", "管理员固定邮箱", true, false,
                            {}, {}, "标星邮箱", {}, {})
                        HorizontalDivider()
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OrbitMessageHeading("周六的集合地点", "林夏 <xia@studio.example.test>",
                                "studio@example.test", "2026-12-15 19:42")
                            OrbitReaderActionStrip(
                                busy = false, onReply = if (connected.value) {{ expandedAuthorizations++ }} else null,
                                onForward = if (connected.value) {{ expandedAuthorizations++ }} else null,
                                onConnect = if (!connected.value) {{ expandedAuthorizations++ }} else null,
                                onDelete = { TextButton(onClick = { attemptedDeletes++ }) { Text("删除邮件") } }
                            )
                            OrbitSectionHeader("更多邮件操作", false, {}, subtitle = "分类、垃圾邮件、黑名单、联系人")
                            HorizontalDivider()
                            NativeMailReadingContent("sample", "晚上好！\n\n周六我们在地铁站南口集合，沿河走到旧书店。\n\n我也把路线写在下面了。\n\n周六见！\n林夏", "", emptyList())
                        }
                    }
                }
            }
        }
        capture("reader")
        compose.onNodeWithText("回复").assertIsDisplayed().performClick()
        compose.onNodeWithText("转发").assertIsDisplayed().performClick()
        compose.onNodeWithText("删除邮件").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("邮箱操作").assertDoesNotExist()
        compose.runOnIdle { connected.value = false }
        compose.onNodeWithText("回复").assertDoesNotExist()
        compose.onNodeWithText("连接私人发信以回复 / 转发").performClick()
        compose.runOnIdle {
            assertEquals(3, expandedAuthorizations)
            assertEquals(1, attemptedDeletes)
        }
    }

    @Test fun composerFooterStaysVisibleAndOpensConfirmationOnlyWhenValid() {
        val valid = mutableStateOf(true)
        val scheduled = mutableStateOf(false)
        var confirms = 0
        compose.setContent {
            OrbitMailTheme(OrbitAppearanceMode.NIGHT) {
                Surface(Modifier.fillMaxSize().testTag("mail-fixture-screen")) {
                    Column {
                        Text("新邮件", Modifier.padding(16.dp), style = MaterialTheme.typography.titleLarge)
                        HorizontalDivider()
                        OrbitComposerFrame(footer = { OrbitSendBar(valid.value, false, scheduled.value) { confirms++ } }) {
                            Text("私人发信 · 外部投递 · 独立授权", style = MaterialTheme.typography.labelMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {}) { Text("发信回执") }
                                OutlinedButton(onClick = {}) { Text("本机草稿") }
                            }
                            OutlinedButton(onClick = {}) { Text("发件人 · studio@example.test") }
                            OutlinedTextField(value = "xia@studio.example.test", onValueChange = {}, label = { Text("收件人") },
                                modifier = Modifier.fillMaxWidth(), singleLine = true)
                            OrbitComposeFields("Re: 周六的集合地点", "周六见！\n我会带上画册。\n\nSky", true, {}, {}, "邮件正文", 20000)
                            OrbitSectionHeader("定时发送（可选）", false, {})
                            Spacer(Modifier.height(1800.dp))
                            Text("表单底部")
                        }
                    }
                }
            }
        }
        capture("compose")
        compose.onNodeWithText("发送邮件").assertIsDisplayed().performClick()
        compose.onNodeWithText("表单底部").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("发送邮件").assertIsDisplayed()
        compose.runOnIdle { valid.value = false }
        compose.onNodeWithText("发送邮件").assertIsNotEnabled()
        compose.runOnIdle { valid.value = true; scheduled.value = true }
        compose.onNodeWithText("安排发送").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(2, confirms) }
    }

    @Test fun ordinaryCalendarIsStandaloneLocalAndReopensOnlyForItsOwnDeviceBinding() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = PrivateSentStore(context)
        val first = requireNotNull(LocalAgendaScope.ordinary(java.util.UUID.randomUUID().toString()))
        val second = requireNotNull(LocalAgendaScope.ordinary(java.util.UUID.randomUUID().toString()))
        val principal = mutableStateOf<LocalAgendaScope?>(first)
        val fileName = java.security.MessageDigest.getInstance("SHA-256")
            .digest(("orbit-private-agenda-v1:" + first.owner).toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        val file = File(context.noBackupFilesDir, "orbit-private-sent/$fileName.agenda")
        val privacy = "本地日历：日程仅保存在此设备，不上传服务器"
        fun open() {
            compose.onNodeWithTag("local-calendar-nav").assertIsDisplayed().performClick()
            compose.waitUntil(10_000L) { compose.onAllNodesWithText(privacy).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(privacy).assertIsDisplayed()
            compose.onNodeWithTag("local-calendar-nav").assertDoesNotExist()
            compose.onNodeWithText("私人发信", substring = true).assertDoesNotExist()
            compose.onNodeWithText("定时记录", substring = true).assertDoesNotExist()
            compose.onNodeWithText("发信回执", substring = true).assertDoesNotExist()
        }
        fun save(note: String) {
            compose.onNodeWithTag("agenda-input").performTextReplacement(note)
            compose.onNodeWithText("保存").performClick()
            compose.waitUntil(10_000L) { compose.onAllNodesWithTag("agenda-input").fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithText(note).performScrollTo().assertIsDisplayed()
        }
        compose.setContent {
            OrbitMailTheme(OrbitAppearanceMode.DAY) {
                Surface(Modifier.fillMaxSize().testTag("mail-fixture-screen")) {
                    LocalAgendaNavigation(store, { principal.value }) { open ->
                        Row { Text("普通邮箱"); LocalAgendaButton(open) }
                    }
                }
            }
        }
        try {
            open()
            compose.onNodeWithText("记一件事").performScrollTo().performClick()
            save("reading")
            compose.onNodeWithText("编辑").performScrollTo().performClick()
            save("读书会")
            compose.onNodeWithText("返回").performClick()
            compose.onNodeWithText("普通邮箱").assertIsDisplayed()
            assertEquals("读书会", PrivateSentStore(context).memos(first.owner, 0L)?.single()?.text)
            assertTrue(!String(file.readBytes(), Charsets.ISO_8859_1)
                .contains(String("读书会".toByteArray(), Charsets.ISO_8859_1)))
            open()
            compose.onNodeWithText("读书会").assertExists()
            capture("calendar")
            compose.runOnIdle { principal.value = second }
            compose.waitUntil(10_000L) { compose.onAllNodesWithTag("local-calendar-nav").fetchSemanticsNodes().isNotEmpty() }
            open()
            compose.onNodeWithText("读书会").assertDoesNotExist()
            compose.onNodeWithText("当天没有本机记事").assertExists()
            compose.onNodeWithText("返回").performClick()
            compose.runOnIdle { principal.value = first }
            open()
            compose.onNodeWithText("删除").performScrollTo().performClick()
            compose.onNodeWithText("确认删除").performClick()
            compose.waitUntil(10_000L) { compose.onAllNodesWithText("确认删除").fetchSemanticsNodes().isEmpty() }
            assertEquals(emptyList<AgendaMemo>(), PrivateSentStore(context).memos(first.owner, 0L))
            compose.onNodeWithText("返回").performClick()
            compose.runOnIdle { principal.value = null }
            compose.onNodeWithTag("local-calendar-nav").performClick()
            compose.onNodeWithText("知道了").assertIsDisplayed().performClick()
            compose.onNodeWithText("记一件事").assertDoesNotExist()
        } finally {
            file.delete()
        }
    }

    @Test fun ordinaryCalendarNeverRendersAnInjectedPrivateSlotOrItsDayMarker() {
        val today = java.time.LocalDate.of(2026, 12, 16)
        compose.setContent {
            OrbitMailTheme(OrbitAppearanceMode.DAY) {
                AgendaScreen(today, java.time.ZoneId.of("UTC"), listOf(AgendaSlot(today, "12:00", "hidden")),
                    emptyList(), {}, showReceipts = true, deviceBound = true) { _, _ -> false }
            }
        }
        compose.onNodeWithContentDescription("2026-12-16，今天，0 项").assertIsSelected()
        compose.onNodeWithText("hidden").assertDoesNotExist()
        compose.onNodeWithText("定时发信回执", substring = true).assertDoesNotExist()
    }

    @Test fun agendaShowsScopedScheduleAndSupportsDayMemoEditing() {
        val today = java.time.LocalDate.of(2026, 12, 16)
        val zone = java.time.ZoneId.of("Asia/Shanghai")
        val memos = mutableStateOf(listOf(AgendaMemo(java.util.UUID.randomUUID().toString(), today, "整理周末的读书清单")))
        val slots = listOf(AgendaSlot(today, "18:30", "周六的集合地点"))
        compose.setContent {
            OrbitMailTheme(OrbitAppearanceMode.DAY) {
                Surface(Modifier.fillMaxSize().testTag("mail-fixture-screen")) {
                    AgendaScreen(today, zone, slots, memos.value, {}, showReceipts = true) { before, after ->
                        assertEquals(memos.value, before)
                        memos.value = after
                        true
                    }
                }
            }
        }
        capture("agenda")
        compose.onNodeWithContentDescription("2026-12-16，今天，2 项").assertIsSelected()
        compose.onNodeWithText("周六的集合地点").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("下月").performScrollTo().performClick()
        compose.onNodeWithText("2027 年 1 月").assertExists()
        compose.onNodeWithText("周六的集合地点").assertDoesNotExist()
        compose.onNodeWithText("上月").performClick()
        compose.onNodeWithText("周一起始").performScrollTo().performClick()
        compose.onNodeWithText("周日起始").assertExists()
        compose.onNodeWithTag("agenda-2026-12-15").performScrollTo().performClick()
        compose.onNodeWithText("记一件事").performScrollTo().performClick()
        compose.onNodeWithText("保存").assertIsNotEnabled()
        compose.onNodeWithTag("agenda-input").performTextInput("draft")
        compose.onNodeWithText("保存").performClick()
        compose.onNodeWithText("draft").assertExists()
        compose.onNodeWithText("编辑").performScrollTo().performClick()
        compose.onNodeWithTag("agenda-input").performTextReplacement("revised")
        compose.onNodeWithText("保存").performClick()
        compose.onNodeWithText("revised").assertExists()
        compose.onNodeWithText("删除").performScrollTo().performClick()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("revised").assertExists()
        compose.onNodeWithText("删除").performScrollTo().performClick()
        compose.onNodeWithText("确认删除").performClick()
        compose.onNodeWithText("revised").assertDoesNotExist()
        compose.onNodeWithText("今天").performClick()
        compose.onNodeWithText("整理周末的读书清单").assertExists()
        compose.runOnIdle { assertEquals(1, memos.value.size) }
    }

    @Test fun agendaNarrowLargeTextLeapDayAndUnreadableStoreAreAccessible() {
        val today = java.time.LocalDate.of(2028, 2, 29)
        val mode = mutableStateOf(OrbitAppearanceMode.NIGHT)
        compose.setContent {
            OrbitMailTheme(mode.value) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.6f)) {
                    Surface(Modifier.width(280.dp).fillMaxHeight().testTag("mail-fixture-screen")) {
                        AgendaScreen(today, java.time.ZoneId.of("UTC"), null, null, {}, showReceipts = true) { _, _ -> error("must not save") }
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("2028-02-29，今天，0 项").assertIsSelected()
        compose.onNodeWithText("下月").performScrollTo().performClick()
        compose.onNodeWithTag("agenda-2028-03-29").assertIsSelected()
        compose.onNodeWithText("今天").performClick()
        compose.onNodeWithTag("agenda-2028-02-27").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithTag("agenda-2028-02-27").assertIsSelected()
        compose.runOnIdle { mode.value = OrbitAppearanceMode.SOFT }
        compose.onNodeWithText("本机记事无法读取，已禁止写入。").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("发信回执无法读取，未列出定时记录。").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("记一件事").assertDoesNotExist()
        compose.onNodeWithText("当天没有本机记事或定时记录").assertDoesNotExist()
    }

    private fun capture(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val image = compose.onNodeWithTag("mail-fixture-screen").captureToImage().asAndroidBitmap()
        val file = File(context.cacheDir, "orbit-synthetic-$name.png")
        file.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        assertTrue(file.length() > 3000)
        if (InstrumentationRegistry.getArguments().getString("orbitSyntheticScreens") == "true") {
            check(name in setOf("inbox", "reader", "compose", "agenda", "calendar"))
            check(context.packageName == "de.kango99w.orbitadmin")
            // The local tmp copy outlives Gradle's debug package uninstall.
            // Known filenames only, and the source file was generated from these fixtures above.
            check(android.os.Build.VERSION.SDK_INT >= 35)
            val (stdout, stdin, stderr) = instrumentation.uiAutomation.executeShellCommandRwe("sh")
            ParcelFileDescriptor.AutoCloseOutputStream(stdin).bufferedWriter().use {
                it.write("run-as de.kango99w.orbitadmin cat cache/orbit-synthetic-$name.png > /data/local/tmp/orbit-synthetic-$name.png && echo SCREEN_EXPORTED\n")
            }
            val result = ParcelFileDescriptor.AutoCloseInputStream(stdout).bufferedReader().use { it.readText() }
            val errors = ParcelFileDescriptor.AutoCloseInputStream(stderr).bufferedReader().use { it.readText() }
            assertEquals(errors, "SCREEN_EXPORTED", result.trim())
        }
    }
}
