package com.moa.terminal

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.moa.terminal.data.AppLanguage
import com.moa.terminal.data.AppRepository
import com.moa.terminal.data.AppSettings
import com.moa.terminal.data.HostConfig
import com.moa.terminal.data.Snippet
import com.moa.terminal.data.TerminalDefaults
import com.moa.terminal.data.resolveAppLanguage
import com.moa.terminal.editor.EditorState
import com.moa.terminal.sftp.SftpController
import com.moa.terminal.sftp.joinRemote
import com.moa.terminal.sftp.parentRemote
import com.moa.terminal.sftp.validateRemoteName
import com.moa.terminal.ssh.ShellConnectionListener
import com.moa.terminal.ssh.SshShellSession
import com.moa.terminal.ssh.extractTailscaleCheckUrl
import com.moa.terminal.terminal.TerminalEmulator
import com.moa.terminal.terminal.AgentSignal
import com.moa.terminal.terminal.AgentSignalKind
import com.moa.terminal.terminal.AgentSignalSource
import com.moa.terminal.ui.AppLocale
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

enum class MainDestination(val label: String) {
    SNIPPETS("스니펫"),
    TERMINAL("터미널"),
    SFTP("SFTP"),
    HOSTS("호스트")
}

sealed interface WorkspaceTab {
    val id: String
    val title: String
}

enum class TabConnectionState { CONNECTING, CONNECTED, ERROR }

class TerminalSession(
    override val id: String,
    val host: HostConfig,
    title: String,
    val command: String,
    val emulator: TerminalEmulator
) : WorkspaceTab {
    override var title by mutableStateOf(title)
    var state by mutableStateOf(TabConnectionState.CONNECTING)
    var errorMessage by mutableStateOf<String?>(null)
    var closing: Boolean = false
    var commandSent: Boolean = false
    var connection: SshShellSession? = null
    var tmuxGesturesEnabled by mutableStateOf(command.contains("tmux", ignoreCase = true))
    var copyMode by mutableStateOf(false)
    // Main-thread state used only to turn terminal status reports into one alert per transition.
    var lastAgentState: AgentSignalKind? = null
    var lastAgentReason: String? = null
    var lastClaudeAlertKey: String? = null
    var lastClaudeAlertAt: Long = 0L
    /** True after an agent alert until the user selects this tab (or its system notification). */
    var agentAlertPending by mutableStateOf(false)
        private set

    fun triggerAgentAlert() {
        agentAlertPending = true
    }

    fun clearAgentAlert() {
        agentAlertPending = false
    }
}

class SftpTab(
    override val id: String,
    title: String,
    val controller: SftpController
) : WorkspaceTab {
    override var title by mutableStateOf(title)
}

sealed interface Overlay {
    data class Editor(val path: String, val name: String) : Overlay
    data class Image(val path: String, val name: String, val file: File) : Overlay
    data class Video(val path: String, val name: String, val file: File) : Overlay
}

class MoaViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = AppRepository(application)
    private val mainHandler = Handler(Looper.getMainLooper())

    val hosts = mutableStateListOf<HostConfig>().also { it.addAll(repository.loadHosts()) }
    val snippets = mutableStateListOf<Snippet>().also { it.addAll(repository.loadSnippets()) }
    var settings by mutableStateOf(repository.loadSettings())
        private set
    val resolvedLanguage: AppLanguage
        get() = resolveAppLanguage(settings.languageCode)

    var destination by mutableStateOf(MainDestination.SNIPPETS)
        private set
    val workspaceTabs = mutableStateListOf<WorkspaceTab>()

    fun renameWorkspaceTab(tab: WorkspaceTab, newTitle: String) {
        val clean = newTitle.trim().replace('\n', ' ').replace('\r', ' ').take(60)
        if (clean.isEmpty()) return
        when (tab) {
            is TerminalSession -> tab.title = clean
            is SftpTab -> tab.title = clean
        }
    }

    val tabs: List<TerminalSession>
        get() = workspaceTabs.filterIsInstance<TerminalSession>()
    var tabOrderRevision by mutableStateOf(0)
        private set
    var activeTabId by mutableStateOf<String?>(null)
        private set
    private var activityActive = false

    internal fun setActivityActive(active: Boolean) {
        activityActive = active
    }

    internal val isActivityActive: Boolean
        get() = activityActive

    /**
     * Suppress Android notifications only while HANTER is resumed and the alert belongs to the
     * terminal tab the user is looking at. Background, paused (multi-window) apps, and inactive
     * tabs still notify.
     */
    internal fun shouldPostAgentNotification(session: TerminalSession): Boolean =
        !activityActive || activeTabId != session.id

    /** Start the opt-in bridge when tmux is detected even if it was typed after connecting. */
    internal fun ensureTmuxNotifications(session: TerminalSession) {
        if (!settings.tmuxNotificationBridgeEnabled) return
        if (session.closing || session.state != TabConnectionState.CONNECTED) return
        session.connection?.configureTmuxNotifications(true)
    }

    var overlay by mutableStateOf<Overlay?>(null)
        private set
    var editor by mutableStateOf<EditorState?>(null)
        private set
    /** Original SFTP controller that opened the current editor buffer (prevents saving to another tab). */
    private var editorSftp: SftpController? = null

    private val eventChannel = Channel<String>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    private val fallbackSftp = SftpController(application, repository, viewModelScope) { text -> emitMessage(text) }

    val sftp: SftpController
        get() = (activeWorkspaceTab as? SftpTab)?.controller
            ?: workspaceTabs.filterIsInstance<SftpTab>().lastOrNull()?.controller
            ?: fallbackSftp

    val activeWorkspaceTab: WorkspaceTab?
        get() = workspaceTabs.firstOrNull { it.id == activeTabId }

    val sftpTabs: List<SftpTab>
        get() = workspaceTabs.filterIsInstance<SftpTab>()

    private fun allSftpControllers(): List<SftpController> =
        (listOf(fallbackSftp) + workspaceTabs.filterIsInstance<SftpTab>().map { it.controller }).distinct()

    init {
        AppLocale.language = resolvedLanguage
        configureSftp(fallbackSftp)
    }

    private fun configureSftp(controller: SftpController) {
        controller.onTailscaleAuthRequired = { url -> openTailscaleBrowser(url) }
        controller.onKeepAliveChanged = {
            mainHandler.post { syncKeepAlive() }
        }
        controller.onOpenText = { path, name, text ->
            editorSftp = controller
            editor = EditorState(path, name, text)
            overlay = Overlay.Editor(path, name)
        }
        controller.onOpenImage = { path, name, file -> overlay = Overlay.Image(path, name, file) }
        controller.onOpenVideo = { path, name, file -> overlay = Overlay.Video(path, name, file) }
    }

    fun emitMessage(text: String) {
        eventChannel.trySend(text)
    }

    fun navigate(target: MainDestination) {
        when (target) {
            MainDestination.SNIPPETS, MainDestination.HOSTS -> goHome()
            MainDestination.TERMINAL -> {
                val terminal = tabs.lastOrNull()
                if (terminal != null) selectTab(terminal.id) else goHome()
            }
            MainDestination.SFTP -> {
                if (sftpTabs.isEmpty()) openSftpTab() else selectTab(sftpTabs.last().id)
            }
        }
    }

    fun goHome() {
        activeTabId = null
        destination = MainDestination.SNIPPETS
    }

    fun openTerminalTab(host: HostConfig) {
        val title = uniqueTabTitle(host.name.ifBlank { host.address })
        val session = TerminalSession(
            id = UUID.randomUUID().toString(),
            host = host,
            title = title,
            command = "",
            emulator = TerminalEmulator(100, 30)
        )
        workspaceTabs.add(session)
        syncKeepAlive()
        activeTabId = session.id
        destination = MainDestination.TERMINAL
        connectSession(session)
    }

    fun openSftpTab(host: HostConfig? = null): SftpTab {
        val controller = SftpController(getApplication(), repository, viewModelScope) { text -> emitMessage(text) }
        configureSftp(controller)
        val index = workspaceTabs.count { it is SftpTab } + 1
        val tab = SftpTab(UUID.randomUUID().toString(), if (index == 1) "SFTP" else "SFTP $index", controller)
        workspaceTabs.add(tab)
        syncKeepAlive()
        activeTabId = tab.id
        destination = MainDestination.SFTP
        if (host != null) controller.selectHost(host) else controller.activate(hosts)
        return tab
    }

    // ---------------------------------------------------------------- hosts

    fun saveHost(updated: HostConfig) {
        val index = hosts.indexOfFirst { it.id == updated.id }
        if (index >= 0) {
            val old = hosts[index]
            hosts[index] = updated
            if (old.address != updated.address || old.port != updated.port) {
                repository.clearHostKeyPin(updated.id)
                emitMessage(AppLocale.strings.msgHostAddressChangedPinReset)
            }
        } else {
            hosts.add(updated)
        }
        val encryptedOk = repository.saveHosts(hosts, updatedHostId = updated.id)
        if (!encryptedOk && updated.password.isNotEmpty()) {
            val savedIdx = hosts.indexOfFirst { it.id == updated.id }
            if (savedIdx >= 0) {
                hosts[savedIdx] = hosts[savedIdx].copy(password = "")
            }
            emitMessage(AppLocale.strings.msgPasswordEncryptFailed)
        }
        allSftpControllers().forEach { it.updateHosts(hosts) }
    }

    fun deleteHost(id: String) {
        val target = hosts.firstOrNull { it.id == id } ?: return
        hosts.removeAll { it.id == id }
        repository.clearHostKeyPin(id)
        repository.saveHosts(hosts, updatedHostId = id)
        var changed = false
        for (i in snippets.indices) {
            val filtered = snippets[i].items.filterNot { it.hostId == id }
            if (filtered.size != snippets[i].items.size) {
                snippets[i] = snippets[i].copy(items = filtered)
                changed = true
            }
        }
        if (changed) repository.saveSnippets(snippets)
        allSftpControllers().forEach { controller ->
            controller.updateHosts(hosts)
            if (controller.hostId == id) controller.activate(hosts)
        }
        emitMessage(AppLocale.strings.msgHostDeleted(target.name))
    }

    fun hasStoredHostKey(hostId: String): Boolean = repository.hasHostKeyPin(hostId)

    fun clearStoredHostKey(hostId: String) {
        repository.clearHostKeyPin(hostId)
        emitMessage(AppLocale.strings.msgHostKeyCleared)
    }

    // ---------------------------------------------------------------- snippets

    fun saveSnippet(updated: Snippet) {
        val index = snippets.indexOfFirst { it.id == updated.id }
        if (index >= 0) snippets[index] = updated else snippets.add(updated)
        repository.saveSnippets(snippets)
    }

    fun deleteSnippet(id: String) {
        val target = snippets.firstOrNull { it.id == id } ?: return
        snippets.removeAll { it.id == id }
        repository.saveSnippets(snippets)
        emitMessage(AppLocale.strings.msgSnippetDeleted(target.name))
    }

    // ---------------------------------------------------------------- settings

    fun updateSettings(newSettings: AppSettings) {
        val prevBridgeEnabled = settings.tmuxNotificationBridgeEnabled
        settings = newSettings.copy(
            fontSizeSp = newSettings.fontSizeSp.coerceIn(
                TerminalDefaults.MIN_FONT_SIZE_SP,
                TerminalDefaults.MAX_FONT_SIZE_SP
            )
        )
        AppLocale.language = resolvedLanguage
        repository.saveSettings(settings)
        syncKeepAlive()
        if (prevBridgeEnabled != settings.tmuxNotificationBridgeEnabled) {
            tabs.forEach { tab ->
                val conn = tab.connection
                if (conn != null && tab.state == TabConnectionState.CONNECTED) {
                    if (settings.tmuxNotificationBridgeEnabled) {
                        conn.configureTmuxNotifications()
                    } else {
                        conn.disableTmuxNotifications()
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- terminals

    fun launchSnippet(snippet: Snippet) {
        val s = AppLocale.strings
        if (snippet.items.isEmpty()) {
            emitMessage(s.msgSnippetEmpty)
            return
        }
        var missing = 0
        var firstNew: TerminalSession? = null
        destination = MainDestination.TERMINAL
        for (item in snippet.items) {
            val host = hosts.firstOrNull { it.id == item.hostId }
            if (host == null) {
                missing++
                continue
            }
            val base = item.title.trim().ifBlank { host.name }
            val title = uniqueTabTitle(base)
            val session = TerminalSession(
                id = UUID.randomUUID().toString(),
                host = host,
                title = title,
                command = item.command.trim(),
                emulator = TerminalEmulator(100, 30)
            )
            workspaceTabs.add(session)
            syncKeepAlive()
            connectSession(session)
            if (firstNew == null) firstNew = session
        }
        firstNew?.let { activeTabId = it.id }
        if (missing > 0) emitMessage(s.msgSnippetSkippedHosts(missing))
        if (firstNew == null) {
            destination = MainDestination.SNIPPETS
            emitMessage(s.msgNoLaunchableTerminal)
        }
    }

    private fun uniqueTabTitle(base: String): String {
        if (workspaceTabs.none { it.title == base }) return base
        var n = 2
        while (workspaceTabs.any { it.title == "$base ($n)" }) n++
        return "$base ($n)"
    }

    private fun connectSession(session: TerminalSession) {
        lateinit var conn: SshShellSession
        var lastTailscaleCheckUrl: String? = null
        conn = SshShellSession(
            host = session.host,
            repository = repository,
            initialCols = session.emulator.cols,
            initialRows = session.emulator.rows,
            pixelWidth = 0,
            pixelHeight = 0,
            listener = object : ShellConnectionListener {
                override fun onConnected() {
                    mainHandler.post {
                        if (session.closing || !workspaceTabs.contains(session) || session.connection !== conn) return@post
                        session.state = TabConnectionState.CONNECTED
                        session.errorMessage = null
                        session.commandSent = session.command.isNotEmpty()
                        syncKeepAlive()
                        if (settings.tmuxNotificationBridgeEnabled) {
                            conn.configureTmuxNotifications()
                        }
                    }
                }

                override fun onAuthMessage(message: String) {
                    val url = extractTailscaleCheckUrl(message) ?: return
                    if (lastTailscaleCheckUrl == url) return
                    lastTailscaleCheckUrl = url
                    mainHandler.post {
                        if (session.closing || !workspaceTabs.contains(session) || session.connection !== conn) return@post
                        emitMessage(AppLocale.strings.msgTailscaleAuthRequired)
                        openTailscaleBrowser(url)
                    }
                }

                override fun onAgentSignal(signal: AgentSignal) {
                    mainHandler.post {
                        if (!session.closing && workspaceTabs.contains(session) && session.connection === conn) {
                            handleAgentSignal(session, signal)
                        }
                    }
                }

                override fun onError(message: String) {
                    mainHandler.post {
                        if (session.closing || !workspaceTabs.contains(session) || session.connection !== conn) return@post
                        session.state = TabConnectionState.ERROR
                        session.errorMessage = message
                        syncKeepAlive()
                    }
                }

                override fun onClosed(exitCode: Int, reason: String?) {
                    mainHandler.post {
                        if (session.closing || !workspaceTabs.contains(session) || session.connection !== conn) return@post
                        if (exitCode < 0) {
                            val s = AppLocale.strings
                            session.state = TabConnectionState.ERROR
                            session.errorMessage = s.unexpectedDisconnectMsg(reason ?: s.errSshUnexpectedDrop)
                            emitMessage(s.msgUnexpectedDisconnect)
                            syncKeepAlive()
                            return@post
                        }
                        removeExitedSession(session, exitCode, reason)
                    }
                }
            },
            onOutput = { chars, length -> session.emulator.feed(chars, length) },
            initialCommand = session.command.takeIf { it.isNotBlank() },
            diagnosticId = session.id.take(8)
        )
        session.connection = conn
        session.emulator.onReply = { reply -> conn.send(reply) }
        session.emulator.onAgentSignal = { signal ->
            mainHandler.post {
                if (!session.closing && workspaceTabs.contains(session) && session.connection === conn) {
                    handleAgentSignal(session, signal)
                }
            }
        }
        conn.start()
    }

    private fun handleAgentSignal(session: TerminalSession, signal: AgentSignal) {
        val s = AppLocale.strings
        if (signal.source == AgentSignalSource.ANTIGRAVITY) {
            val previous = session.lastAgentState
            session.lastAgentState = signal.kind
            if (signal.kind != AgentSignalKind.AGY_BLOCKED &&
                signal.kind != AgentSignalKind.AGY_DONE &&
                signal.kind != AgentSignalKind.AGY_ERROR
            ) return
            if (previous == signal.kind && session.lastAgentReason == signal.reason) return
            session.lastAgentReason = signal.reason
            val event = when (signal.kind) {
                AgentSignalKind.AGY_BLOCKED -> s.agentTitleBlocked
                AgentSignalKind.AGY_DONE -> s.agentTitleDone
                else -> s.agentTitleError
            }
            val fallback = when (signal.detailKind) {
                "permission" -> s.agentReasonPermission
                "question" -> s.agentReasonQuestion
                "auth" -> s.agentReasonAuth
                else -> when (signal.kind) {
                    AgentSignalKind.AGY_BLOCKED -> s.agentReasonBlocked
                    AgentSignalKind.AGY_DONE -> s.agentReasonDone
                    else -> s.agentReasonError
                }
            }
            if (shouldPostAgentNotification(session)) {
                AgentNotificationCenter.notify(
                    getApplication(), session.id, session.title,
                    "Antigravity · $event", signal.reason ?: fallback
                )
            }
            session.triggerAgentAlert()
            return
        }
        val event = when (signal.kind) {
            AgentSignalKind.CLAUDE_PERMISSION_REQUEST -> s.agentTitlePermissionRequest
            AgentSignalKind.CLAUDE_NOTIFICATION -> s.agentTitleNotification
            AgentSignalKind.CLAUDE_PRE_COMPACT -> s.agentTitlePreCompact
            AgentSignalKind.CLAUDE_STOP -> s.agentTitleStop
            else -> return
        }
        val key = "${signal.kind}:${signal.reason.orEmpty()}"
        val now = SystemClock.elapsedRealtime()
        if (session.lastClaudeAlertKey == key && now - session.lastClaudeAlertAt < 1_500L) return
        session.lastClaudeAlertKey = key
        session.lastClaudeAlertAt = now
        val fallback = when (signal.kind) {
            AgentSignalKind.CLAUDE_STOP -> s.agentReasonDone
            AgentSignalKind.CLAUDE_PRE_COMPACT -> s.agentTitlePreCompact
            else -> s.agentTitleNotification
        }
        if (shouldPostAgentNotification(session)) {
            AgentNotificationCenter.notify(
                getApplication(), session.id, session.title,
                "Claude Code · $event", signal.reason ?: fallback
            )
        }
        session.triggerAgentAlert()
    }

    private fun openTailscaleBrowser(url: String) {
        runCatching {
            val app = getApplication<Application>()
            val uri = Uri.parse(url)
            val chrome = Intent(Intent.ACTION_VIEW, uri)
                .setPackage("com.android.chrome")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val browser = if (app.packageManager.resolveActivity(
                    chrome, PackageManager.MATCH_DEFAULT_ONLY) != null
            ) chrome else Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(browser)
        }
    }

    fun retrySession(session: TerminalSession) {
        if (!workspaceTabs.contains(session) || session.state != TabConnectionState.ERROR) return
        session.closing = false
        session.errorMessage = null
        session.state = TabConnectionState.CONNECTING
        session.commandSent = false
        session.copyMode = false
        session.emulator.reset()
        syncKeepAlive()
        connectSession(session)
    }

    private fun removeExitedSession(session: TerminalSession, exitCode: Int, reason: String?) {
        val index = workspaceTabs.indexOf(session)
        if (index < 0) return
        AgentNotificationCenter.cancel(getApplication(), session.id)
        workspaceTabs.removeAt(index)
        syncKeepAlive()
        if (activeTabId == session.id) {
            activeTabId = (workspaceTabs.getOrNull(index) ?: workspaceTabs.getOrNull(index - 1))?.id
            destination = when (activeWorkspaceTab) {
                is SftpTab -> MainDestination.SFTP
                is TerminalSession -> MainDestination.TERMINAL
                null -> MainDestination.SNIPPETS
            }
        }
        val s = AppLocale.strings
        val text = if (reason != null) {
            s.msgSessionExitedWithReason(session.title, reason.lineSequence().first())
        } else {
            s.msgSessionExited(session.title, exitCode)
        }
        emitMessage(text)
        if (workspaceTabs.isEmpty()) {
            activeTabId = null
            destination = MainDestination.SNIPPETS
        }
    }

    fun closeTab(session: TerminalSession) {
        closeWorkspaceTab(session)
    }

    fun closeWorkspaceTab(tab: WorkspaceTab) {
        val index = workspaceTabs.indexOf(tab)
        if (index < 0) return
        AgentNotificationCenter.cancel(getApplication(), tab.id)
        when (tab) {
            is TerminalSession -> {
                tab.closing = true
                tab.connection?.disconnect()
            }
            is SftpTab -> {
                if (editorSftp === tab.controller) editorSftp = null
                tab.controller.clearAndClose()
            }
        }
        workspaceTabs.removeAt(index)
        syncKeepAlive()
        if (activeTabId == tab.id) {
            activeTabId = (workspaceTabs.getOrNull(index) ?: workspaceTabs.getOrNull(index - 1))?.id
            destination = when (activeWorkspaceTab) {
                is SftpTab -> MainDestination.SFTP
                is TerminalSession -> MainDestination.TERMINAL
                null -> MainDestination.SNIPPETS
            }
        }
        if (workspaceTabs.isEmpty()) {
            activeTabId = null
            destination = MainDestination.SNIPPETS
        }
    }

    fun closeAllTabs() {
        val copy = workspaceTabs.toList()
        copy.forEach { tab ->
            when (tab) {
                is TerminalSession -> { tab.closing = true; tab.connection?.disconnect() }
                is SftpTab -> {
                    if (editorSftp === tab.controller) editorSftp = null
                    tab.controller.clearAndClose()
                }
            }
        }
        workspaceTabs.clear()
        syncKeepAlive()
        activeTabId = null
        destination = MainDestination.SNIPPETS
        emitMessage(AppLocale.strings.msgAllTabsClosed)
    }

    fun selectTab(id: String) {
        val tab = workspaceTabs.firstOrNull { it.id == id } ?: return
        AgentNotificationCenter.cancel(getApplication(), tab.id)
        if (tab is TerminalSession) tab.clearAgentAlert()
        activeTabId = tab.id
        destination = when (tab) {
            is SftpTab -> MainDestination.SFTP
            is TerminalSession -> MainDestination.TERMINAL
        }
        if (tab is SftpTab) tab.controller.activate(hosts)
    }

    fun moveTab(id: String, toIndex: Int) {
        val from = workspaceTabs.indexOfFirst { it.id == id }
        if (from < 0 || workspaceTabs.isEmpty()) return
        val target = toIndex.coerceIn(0, workspaceTabs.lastIndex)
        if (from == target) return
        val tab = workspaceTabs.removeAt(from)
        workspaceTabs.add(target, tab)
        tabOrderRevision++
    }

    fun sendSessionRaw(session: TerminalSession, text: String) {
        val conn = session.connection ?: return
        conn.send(text)
    }

    // ---------------------------------------------------------------- editor & overlays

    fun saveEditor() {
        val state = editor ?: return
        if (state.saving) return
        val controller = editorSftp ?: sftp
        val submitted = state.value.text
        state.saving = true
        state.error = null
        viewModelScope.launch {
            val error = controller.saveTextFile(state.path, submitted)
            if (editor !== state) return@launch
            state.saving = false
            val s = AppLocale.strings
            if (error == null) {
                state.markSaved(submitted)
                emitMessage(s.editorMsgSaved(state.name))
            } else {
                state.error = error
                emitMessage(s.editorMsgSaveFailed(error))
            }
        }
    }

    fun saveEditorAs(newName: String) {
        val state = editor ?: return
        if (state.saving) return
        val s = AppLocale.strings
        val trimmed = newName.trim()
        try {
            validateRemoteName(trimmed)
        } catch (t: Throwable) {
            state.error = t.message ?: s.sftpMsgInvalidName
            return
        }
        val target = joinRemote(parentRemote(state.path), trimmed)
        if (target == state.path) {
            state.error = s.editorSaveAsSameNameError
            return
        }
        val controller = editorSftp ?: sftp
        val submitted = state.value.text
        state.saving = true
        state.error = null
        viewModelScope.launch {
            val error = controller.saveTextFile(target, submitted, allowOverwrite = false)
            if (editor !== state) return@launch
            state.saving = false
            val cur = AppLocale.strings
            if (error == null) {
                state.markSavedAs(target, trimmed, submitted)
                emitMessage(cur.editorMsgSavedAs(trimmed))
            } else {
                state.error = error
                emitMessage(cur.editorMsgSaveFailed(error))
            }
        }
    }

    fun discardEditorAndClose() {
        editor = null
        editorSftp = null
        overlay = null
    }

    fun closeViewer() {
        overlay = null
    }

    override fun onCleared() {
        super.onCleared()
        workspaceTabs.forEach { tab ->
            when (tab) {
                is TerminalSession -> {
                    tab.closing = true
                    tab.connection?.disconnect()
                }
                is SftpTab -> tab.controller.clearAndClose()
            }
        }
        fallbackSftp.clearAndClose()
        SshKeepAliveService.update(getApplication(), 0, 0)
        mainHandler.removeCallbacksAndMessages(null)
    }

    /**
     * Foreground service + WakeLock stay active while SSH tabs are CONNECTED/CONNECTING or
     * while SFTP tabs have an active connection/transfer (bounded to 1 hour unless extended
     * for a long SFTP transfer or unlimited WakeLock user option).
     */
    private fun syncKeepAlive() {
        val activeSshCount = workspaceTabs.count {
            it is TerminalSession && (it.state == TabConnectionState.CONNECTED || it.state == TabConnectionState.CONNECTING)
        }
        val activeSftpTabs = workspaceTabs.filterIsInstance<SftpTab>().filter { it.controller.needsKeepAlive }
        val activeSftpCount = activeSftpTabs.size
        val extendedMs = allSftpControllers().maxOfOrNull { it.estimatedLongTransferMs } ?: 0L
        SshKeepAliveService.update(
            context = getApplication(),
            sshCount = activeSshCount,
            sftpCount = activeSftpCount,
            unlimitedWakeLock = settings.unlimitedWakeLock,
            extendedTimeoutMs = extendedMs
        )
    }
}
