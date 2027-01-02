package com.moa.terminal

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import com.moa.terminal.data.HostConfig
import com.moa.terminal.terminal.TerminalEmulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Launches the real MainActivity with the real Compose tree on Robolectric's native graphics
 * renderer. 1.1.0 replaced the old navigation rail/bottom bar with the ~/ + top-tab workspace.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w1280dp-h800dp-land-xhdpi")
class AppSmokeTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun saveScreenshot(name: String, lastRoot: Boolean = false) {
        rule.waitForIdle()
        val dir = System.getenv("MOA_SCREENSHOT_DIR") ?: return
        try {
            if (lastRoot) return
            val decor = rule.activity.window.decorView
            if (decor.width <= 0 || decor.height <= 0) return
            val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            rule.runOnUiThread { decor.draw(canvas) }
            File(dir).mkdirs()
            File(dir, "$name.png").outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        } catch (t: Throwable) {
            println("SCREENSHOT_CAPTURE_FAILED $name: ${t.javaClass.name}: ${t.message}")
        }
    }

    @Test
    fun workspaceHomeCombinesSnippetsAndHostSettingsAndHasTopBarActions() {
        rule.waitForIdle()
        // The ~/ home now shows both panels on the same screen; there is no navigation rail.
        rule.onNodeWithText("스니펫 추가").assertIsDisplayed()
        assertEquals(1, rule.onAllNodesWithText("스니펫 추가").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("스니펫으로 터미널을 한 번에").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("자주 쓰는 접속 조합", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithContentDescription("설정").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("접속할 Mac을 등록하세요").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("개인키 파일이나 고급 SSH 옵션", substring = true).fetchSemanticsNodes().size)
        assertEquals(1, rule.onAllNodesWithText("호스트 추가").fetchSemanticsNodes().size)
        rule.onAllNodesWithContentDescription("스니펫과 호스트 설정").onFirst().assertIsDisplayed()
        rule.onAllNodesWithContentDescription("탭 추가").onFirst().assertIsDisplayed()
        saveScreenshot("01-workspace-home")

        rule.onAllNodesWithText("호스트 추가").onFirst().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("원격 로그인(SSH) 정보를 입력하세요.").assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithText("Mac의 원격", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("Mac 계정", substring = true).fetchSemanticsNodes().size)
        rule.onNodeWithText("호스트 IP 또는 도메인").assertIsDisplayed()
        rule.onNodeWithText("비밀번호(보안상 비워 두고 tailscale up --ssh 이용 추천)").assertIsDisplayed()
        saveScreenshot("02-host-dialog", lastRoot = true)
        rule.onNodeWithText("취소").performClick()
        rule.waitForIdle()

        // + opens the add-tab chooser (no host exists yet, so explain how to add one).
        rule.onAllNodesWithContentDescription("탭 추가").onFirst().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("탭 추가").assertIsDisplayed()
        rule.onNodeWithText("새 터미널 탭").assertIsDisplayed()
        rule.onNodeWithText("SFTP 탭 열기").assertIsDisplayed()
        rule.onNodeWithText("스니펫과 호스트 설정 열기").assertIsDisplayed()
        rule.onAllNodesWithContentDescription("탭 추가 닫기").onFirst().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("스니펫 추가").assertIsDisplayed()
    }

    @Test
    fun privacyPolicyOpensFromHostsAfterSettingsButtonWasRemoved() {
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithContentDescription("설정").fetchSemanticsNodes().size)
        rule.onNodeWithTag("privacy-policy-button").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText("옵션 · 기능 설명 · 개인정보 처리방침").onFirst().assertIsDisplayed()
        rule.onAllNodesWithText("앱 옵션").onFirst().assertIsDisplayed()
        val optionsTop = rule.onNodeWithText("앱 옵션").fetchSemanticsNode().boundsInRoot.top
        val guideTop = rule.onNodeWithText("기능 설명").fetchSemanticsNode().boundsInRoot.top
        val privacyTop = rule.onNodeWithText("개인정보 처리방침").fetchSemanticsNode().boundsInRoot.top
        assertTrue("options, guide and privacy must appear in that order", optionsTop < guideTop && guideTop < privacyTop)
        rule.onNodeWithTag("option-wakelock-unlimited").performClick()
        rule.waitForIdle()
        val vm = (rule.activity.application as MoaApplication).workspaceViewModel
        assertEquals(true, vm.settings.unlimitedWakeLock)
        rule.onNodeWithTag("option-lang-en").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText("Options · User Guide · Privacy Policy").onFirst().assertIsDisplayed()
        rule.onNodeWithTag("option-lang-ko").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("option-wakelock-1h").performClick()
        rule.waitForIdle()
        assertEquals(false, vm.settings.unlimitedWakeLock)
        rule.onAllNodesWithText("왼쪽 위의 ~/ 아이콘", substring = true).onFirst().performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithText("휴지통에 놓으면", substring = true).onFirst().performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithText("개발자는 사용자 계정", substring = true).onFirst().performScrollTo().assertIsDisplayed()
        rule.onNodeWithContentDescription("옵션, 기능 설명 및 개인정보 처리방침 닫기").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("스니펫 추가").assertIsDisplayed()
    }

    @Test
    fun tmuxNotificationBridgeRequiresConfirmationWarningBeforeEnabling() {
        rule.waitForIdle()
        val vm = (rule.activity.application as MoaApplication).workspaceViewModel
        assertEquals(false, vm.settings.tmuxNotificationBridgeEnabled)
        rule.onNodeWithTag("privacy-policy-button").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("tmux 알림 브리지 실행 (beta)").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("option-tmux-bridge-on").performScrollTo().performClick()
        rule.waitForIdle()
        // "OSC 7501" also appears in the option description behind the dialog; this phrase is
        // unique to the confirmation warning.
        rule.onNodeWithText("pipe-pane", substring = true).assertIsDisplayed()
        assertEquals(false, vm.settings.tmuxNotificationBridgeEnabled)
        rule.onNodeWithText("취소").performClick()
        rule.waitForIdle()
        assertEquals(false, vm.settings.tmuxNotificationBridgeEnabled)
        rule.onNodeWithTag("option-tmux-bridge-on").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("예").performClick()
        rule.waitForIdle()
        assertEquals(true, vm.settings.tmuxNotificationBridgeEnabled)
        rule.onNodeWithTag("option-tmux-bridge-off").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(false, vm.settings.tmuxNotificationBridgeEnabled)
    }

    @Test
    fun selectingTerminalTabClearsPendingAgentAlertBlink() {
        rule.waitForIdle()
        val vm = (rule.activity.application as MoaApplication).workspaceViewModel
        val session = TerminalSession(
            id = "agent-alert-blink-test",
            host = HostConfig(
                name = "Aurora Lab",
                address = "127.0.0.1",
                port = 26379,
                username = "nova",
                password = ""
            ),
            title = "agent",
            command = "",
            emulator = TerminalEmulator(80, 24)
        )
        vm.workspaceTabs.add(session)
        session.triggerAgentAlert()
        assertTrue(session.agentAlertPending)

        vm.selectTab(session.id)
        assertFalse(session.agentAlertPending)

        vm.goHome()
        vm.closeWorkspaceTab(session)
    }

    @Test
    fun onlyBackgroundOrInactiveTerminalTabsPostAndroidNotifications() {
        rule.waitForIdle()
        val vm = (rule.activity.application as MoaApplication).workspaceViewModel
        assertTrue(vm.isActivityActive)
        fun session(id: String): TerminalSession = TerminalSession(
            id = id,
            host = HostConfig(
                name = "Aurora Lab",
                address = "127.0.0.1",
                port = 26379,
                username = "nova",
                password = ""
            ),
            title = id,
            command = "",
            emulator = TerminalEmulator(80, 24)
        )
        val visibleTab = session("visible-terminal")
        val otherTab = session("other-terminal")
        vm.workspaceTabs.add(visibleTab)
        vm.workspaceTabs.add(otherTab)
        vm.selectTab(visibleTab.id)

        assertFalse(vm.shouldPostAgentNotification(visibleTab))
        assertTrue(vm.shouldPostAgentNotification(otherTab))

        vm.setActivityActive(false)
        assertTrue(vm.shouldPostAgentNotification(visibleTab))

        vm.setActivityActive(true)
        vm.goHome()
        assertTrue(vm.shouldPostAgentNotification(visibleTab))

        vm.closeWorkspaceTab(visibleTab)
        vm.closeWorkspaceTab(otherTab)
    }

    @Test
    fun pausingActivityForMultitaskingStillAllowsAgentNotifications() {
        rule.waitForIdle()
        val vm = (rule.activity.application as MoaApplication).workspaceViewModel
        val session = TerminalSession(
            id = "paused-terminal",
            host = HostConfig(
                name = "Aurora Lab",
                address = "127.0.0.1",
                port = 26379,
                username = "nova",
                password = ""
            ),
            title = "paused",
            command = "",
            emulator = TerminalEmulator(80, 24)
        )
        vm.workspaceTabs.add(session)
        vm.selectTab(session.id)
        assertTrue(vm.isActivityActive)
        assertFalse(vm.shouldPostAgentNotification(session))

        // STARTED keeps the Activity visible but pauses it, as multi-window/pop-up focus loss does.
        rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        rule.waitForIdle()
        assertFalse(vm.isActivityActive)
        assertTrue(vm.shouldPostAgentNotification(session))

        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitForIdle()
        assertTrue(vm.isActivityActive)
        assertFalse(vm.shouldPostAgentNotification(session))

        vm.goHome()
        vm.closeWorkspaceTab(session)
    }

    @Test
    fun tailscaleHostCanBeSavedWithoutAPassword() {
        rule.waitForIdle()
        val vm = (rule.activity.application as MoaApplication).workspaceViewModel
        rule.onAllNodesWithText("호스트 추가").onFirst().performClick()
        rule.waitForIdle()
        val fields = rule.onAllNodes(hasSetTextAction())
        assertEquals(4, fields.fetchSemanticsNodes().size)
        fields[0].performTextInput("100.64.0.10")
        fields[1].performTextInput("ubuntu")
        // Leave field[3], the password, completely empty.
        rule.onNodeWithText("저장").performClick()
        rule.waitForIdle()
        val saved = vm.hosts.singleOrNull { it.address == "100.64.0.10" }
        assertEquals("ubuntu", saved?.username)
        assertEquals("", saved?.password)
        assertEquals(0, rule.onAllNodesWithText("호스트 IP 또는 도메인").fetchSemanticsNodes().size)
    }

    @Test
    @Config(sdk = [34], qualifiers = "ko-rKR-w800dp-h1280dp-port-xhdpi")
    fun portraitStackShowsBothHomePanelsAndTopBar() {
        rule.waitForIdle()
        rule.onNodeWithText("스니펫 추가").assertIsDisplayed()
        assertEquals(1, rule.onAllNodesWithText("스니펫 추가").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("접속할 Mac을 등록하세요").fetchSemanticsNodes().size)
        assertEquals(1, rule.onAllNodesWithText("호스트 추가").fetchSemanticsNodes().size)
        rule.onAllNodesWithContentDescription("스니펫과 호스트 설정").onFirst().assertIsDisplayed()
        rule.onAllNodesWithContentDescription("탭 추가").onFirst().assertIsDisplayed()
        saveScreenshot("15-portrait-workspace")
        rule.onAllNodesWithContentDescription("탭 추가").onFirst().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("탭 추가").assertIsDisplayed()
        rule.onNodeWithText("SFTP 탭 열기").assertIsDisplayed()
    }
}
