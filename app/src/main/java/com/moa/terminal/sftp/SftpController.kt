package com.moa.terminal.sftp

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.moa.terminal.SshKeepAliveService
import com.moa.terminal.data.AppRepository
import com.moa.terminal.data.HostConfig
import com.moa.terminal.ssh.friendlySftpError
import com.moa.terminal.ssh.extractTailscaleCheckUrl
import com.moa.terminal.ui.AppLocale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Owns the remote file browser UI state and serializes all SFTP channel access.
 * Features a 1-hour idle timeout that releases the socket while preserving the last folder path
 * for seamless automatic reconnection on the next action.
 */
class SftpController(
    private val context: Context,
    private val repository: AppRepository,
    private val scope: CoroutineScope,
    private val onMessage: (String) -> Unit
) {
    var hostId: String? by mutableStateOf(null)
        private set
    var path: String? by mutableStateOf(null)
        private set
    private var lastKnownPath: String? = null

    private var loadedEntries: List<RemoteEntry> by mutableStateOf(emptyList())

    var sortMode: SftpSort by mutableStateOf(SftpSort.default)
        private set

    /** Cached sorted view so Compose recompositions do not re-sort on every read. */
    val entries: List<RemoteEntry> by derivedStateOf { sortMode.sort(loadedEntries) }

    var connected: Boolean by mutableStateOf(false)
        private set
    var loading: Boolean by mutableStateOf(false)
        private set
    var busyText: String? by mutableStateOf(null)
        private set
    var progress: Float? by mutableStateOf(null)
        private set
    var error: String? by mutableStateOf(null)
        private set
    var pending: PendingTransfer? by mutableStateOf(null)
        private set

    /** True while a cancellable download (media preview or regular file download) is active. */
    var transferCancellable: Boolean by mutableStateOf(false)
        private set
    /** True after X was pressed while the worker is winding down and removing partial files. */
    var transferCancelling: Boolean by mutableStateOf(false)
        private set

    /** Non-zero when an active transfer is estimated to exceed 1 hour. */
    @Volatile
    var estimatedLongTransferMs: Long = 0L
        private set

    /** True if the SFTP tab currently needs the foreground service keep-alive. */
    val needsKeepAlive: Boolean
        get() = connected || loading || busyText != null

    var onKeepAliveChanged: (() -> Unit)? = null
    var onOpenText: ((path: String, name: String, text: String) -> Unit)? = null
    var onOpenImage: ((path: String, name: String, localFile: File) -> Unit)? = null
    var onOpenVideo: ((path: String, name: String, localFile: File) -> Unit)? = null
    /** Called on the main thread when Tailscale SSH asks for its browser approval URL. */
    var onTailscaleAuthRequired: ((String) -> Unit)? = null

    private var currentHost: HostConfig? = null
    private var client: SftpClient? = null
    private var generation = 0L
    private val mutex = Mutex()
    private var transferJob: Job? = null
    private var idleDisconnectJob: Job? = null
    private var lastNotifiedEstimateMs = 0L

    @Volatile
    private var transferCancelRequested = false

    private data class ConnectedResult(val client: SftpClient, val home: String, val entries: List<RemoteEntry>)
    private data class EnsuredClient(val client: SftpClient, val resolvedPath: String, val reconnected: Boolean)

    private fun connectWithTailscale(host: HostConfig, target: SftpClient) {
        var lastTailscaleCheckUrl: String? = null
        target.connect { message ->
            val url = extractTailscaleCheckUrl(message) ?: return@connect
            if (lastTailscaleCheckUrl == url) return@connect
            lastTailscaleCheckUrl = url
            scope.launch(Dispatchers.Main) {
                onMessage(AppLocale.strings.msgTailscaleAuthRequired)
                onTailscaleAuthRequired?.invoke(url)
            }
        }
    }

    private fun notifyKeepAlive() {
        onKeepAliveChanged?.invoke()
    }

    private fun scheduleIdleTimeout() {
        idleDisconnectJob?.cancel()
        if (!connected || loading || busyText != null) return
        val gen = generation
        idleDisconnectJob = scope.launch {
            delay(SshKeepAliveService.ONE_HOUR_MS)
            if (gen != generation) return@launch
            if (loading || busyText != null || !connected) return@launch
            val old = client
            client = null
            connected = false
            // Preserve path, lastKnownPath, and loadedEntries so the tab stays intact and
            // seamlessly reconnects to the exact same folder when the user interacts again.
            notifyKeepAlive()
            if (old != null) {
                withContext(Dispatchers.IO) {
                    mutex.withLock { runCatching { old.close() } }
                }
            }
        }
    }

    private fun cancelIdleTimeout() {
        idleDisconnectJob?.cancel()
        idleDisconnectJob = null
    }

    private fun updateLongTransferEstimate(startMs: Long, done: Long, total: Long) {
        if (total <= 0L) return
        val now = System.currentTimeMillis()
        val elapsedMs = (now - startMs).coerceAtLeast(1L)
        var targetMs = 0L
        if (total >= PROACTIVE_LARGE_FILE_BYTES) {
            targetMs = maxOf(targetMs, SshKeepAliveService.ONE_HOUR_MS + 30 * 60_000L)
        }
        if (elapsedMs >= 5_000L && done > 0L) {
            val remainingMs = ((total - done).toDouble() / done.toDouble() * elapsedMs.toDouble()).toLong()
            if (elapsedMs + remainingMs > SshKeepAliveService.ONE_HOUR_MS) {
                targetMs = maxOf(
                    targetMs,
                    (remainingMs + 15 * 60_000L).coerceIn(SshKeepAliveService.ONE_HOUR_MS, MAX_EXTENDED_TIMEOUT_MS)
                )
            }
        }
        if (targetMs > 0L) {
            val shouldNotify = lastNotifiedEstimateMs == 0L || (targetMs - lastNotifiedEstimateMs) >= FIVE_MINUTES_MS
            estimatedLongTransferMs = targetMs
            if (shouldNotify) {
                lastNotifiedEstimateMs = targetMs
                notifyKeepAlive()
            }
        }
    }

    private fun clearLongTransferEstimate() {
        if (estimatedLongTransferMs != 0L || lastNotifiedEstimateMs != 0L) {
            estimatedLongTransferMs = 0L
            lastNotifiedEstimateMs = 0L
            notifyKeepAlive()
        }
    }

    /** Must be called inside Dispatchers.IO + mutex.withLock. */
    private fun ensureConnectedClientLocked(host: HostConfig, preferredPath: String?): EnsuredClient {
        val existing = client
        if (existing != null && existing.isConnected) {
            val target = preferredPath ?: path ?: lastKnownPath ?: existing.homePath()
            return EnsuredClient(existing, normalizeRemotePath(target), reconnected = false)
        }
        runCatching { existing?.close() }
        val fresh = SftpClient(host, repository)
        try {
            connectWithTailscale(host, fresh)
            val candidate = preferredPath?.takeIf { it.isNotBlank() }?.let(::normalizeRemotePath)
            val resolved = if (candidate != null && runCatching { fresh.exists(candidate) }.getOrDefault(false)) {
                candidate
            } else {
                fresh.homePath()
            }
            return EnsuredClient(fresh, resolved, reconnected = true)
        } catch (t: Throwable) {
            runCatching { fresh.close() }
            throw t
        }
    }

    private fun applyEnsuredClient(ensured: EnsuredClient) {
        if (ensured.reconnected) {
            client = ensured.client
            connected = true
            if (path == null) {
                path = ensured.resolvedPath
                lastKnownPath = ensured.resolvedPath
            }
            notifyKeepAlive()
        }
    }

    fun updateHosts(hosts: List<HostConfig>) {
        val id = currentHost?.id ?: return
        currentHost = hosts.firstOrNull { it.id == id } ?: currentHost
    }

    fun activate(hosts: List<HostConfig>) {
        if (hosts.isEmpty()) {
            if (currentHost != null || client != null) clearAndClose()
            return
        }
        val existing = hosts.firstOrNull { it.id == currentHost?.id }
        if (existing == null) {
            selectHost(hosts.first())
        } else {
            currentHost = existing
            if (client == null && !loading && error == null && busyText == null) {
                reconnectPreservingFolder(existing)
            }
        }
    }

    private fun reconnectPreservingFolder(host: HostConfig) {
        val targetFolder = lastKnownPath ?: path
        if (targetFolder == null) {
            selectHost(host)
            return
        }
        cancelIdleTimeout()
        val gen = generation
        loading = true
        busyText = AppLocale.strings.sftpMsgBusyReconnecting
        notifyKeepAlive()
        scope.launch {
            try {
                val (ensured, list) = withContext(Dispatchers.IO) {
                    mutex.withLock {
                        val ens = ensureConnectedClientLocked(host, targetFolder)
                        ens to ens.client.list(ens.resolvedPath)
                    }
                }
                if (gen != generation) {
                    if (ensured.reconnected) {
                        withContext(Dispatchers.IO) { mutex.withLock { runCatching { ensured.client.close() } } }
                    }
                    return@launch
                }
                client = ensured.client
                connected = true
                path = ensured.resolvedPath
                lastKnownPath = ensured.resolvedPath
                loadedEntries = list
                error = null
            } catch (t: Throwable) {
                if (gen == generation) {
                    client = null
                    connected = false
                    error = friendlySftpError(t)
                }
            } finally {
                if (gen == generation) {
                    loading = false
                    busyText = null
                    progress = null
                    notifyKeepAlive()
                    scheduleIdleTimeout()
                }
            }
        }
    }

    fun selectHost(host: HostConfig?) {
        generation++
        cancelIdleTimeout()
        abandonTransferWork()
        clearLongTransferEstimate()
        val old = client
        client = null
        currentHost = host
        hostId = host?.id
        loadedEntries = emptyList()
        path = null
        lastKnownPath = null
        pending = null
        progress = null
        transferCancellable = false
        transferCancelling = false
        error = null
        connected = false
        loading = false
        busyText = null
        notifyKeepAlive()
        if (host == null) {
            scope.launch(Dispatchers.IO) {
                mutex.withLock { runCatching { old?.close() } }
            }
            return
        }
        val gen = generation
        loading = true
        busyText = AppLocale.strings.connectingSsh
        notifyKeepAlive()
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    mutex.withLock {
                        runCatching { old?.close() }
                        val c = SftpClient(host, repository)
                        try {
                            connectWithTailscale(host, c)
                            val home = c.homePath()
                            ConnectedResult(c, home, c.list(home))
                        } catch (t: Throwable) {
                            runCatching { c.close() }
                            throw t
                        }
                    }
                }
                if (gen != generation) {
                    withContext(Dispatchers.IO) { mutex.withLock { runCatching { result.client.close() } } }
                    return@launch
                }
                client = result.client
                connected = true
                path = result.home
                lastKnownPath = result.home
                loadedEntries = result.entries
                error = null
            } catch (t: Throwable) {
                if (gen == generation) {
                    client = null
                    connected = false
                    path = null
                    lastKnownPath = null
                    loadedEntries = emptyList()
                    error = friendlySftpError(t)
                }
            } finally {
                if (gen == generation) {
                    loading = false
                    busyText = null
                    progress = null
                    notifyKeepAlive()
                    scheduleIdleTimeout()
                }
            }
        }
    }

    fun refresh() {
        val host = currentHost ?: return
        val c = client
        val p = path ?: lastKnownPath
        if (c == null || !c.isConnected || p == null) {
            if (busyText == null && !loading) reconnectPreservingFolder(host)
            return
        }
        if (loading || busyText != null) return
        loadDirectory(p, updatePath = false)
    }

    fun navigateUp() {
        val p = path ?: return
        if (p == "/") return
        loadDirectory(parentRemote(p), updatePath = true)
    }

    fun navigateTo(target: String) {
        if (target == path && connected) return
        loadDirectory(target, updatePath = true)
    }

    fun openDirectory(entry: RemoteEntry) {
        if (entry.isDir) loadDirectory(entry.fullPath, updatePath = true)
    }

    private fun markDisconnected(c: SftpClient) {
        if (client === c) {
            connected = false
            client = null
            notifyKeepAlive()
        }
        cancelIdleTimeout()
        scope.launch(Dispatchers.IO) { mutex.withLock { runCatching { c.close() } } }
    }

    private fun loadDirectory(target: String, updatePath: Boolean) {
        val host = currentHost ?: return
        val dir = normalizeRemotePath(target)
        val gen = generation
        cancelIdleTimeout()
        loading = true
        error = null
        notifyKeepAlive()
        scope.launch {
            var activeClient: SftpClient? = null
            try {
                val (ensured, list) = withContext(Dispatchers.IO) {
                    mutex.withLock {
                        val ens = ensureConnectedClientLocked(host, dir)
                        activeClient = ens.client
                        ens to ens.client.list(ens.resolvedPath)
                    }
                }
                if (gen != generation) {
                    if (ensured.reconnected) {
                        withContext(Dispatchers.IO) { mutex.withLock { runCatching { ensured.client.close() } } }
                    }
                    return@launch
                }
                applyEnsuredClient(ensured)
                loadedEntries = list
                if (updatePath || path == null) {
                    path = ensured.resolvedPath
                    lastKnownPath = ensured.resolvedPath
                }
                connected = true
                error = null
            } catch (t: Throwable) {
                if (gen == generation) {
                    error = friendlySftpError(t)
                    val c = activeClient
                    if (t is SftpDisconnectedException || (c != null && !c.isConnected)) {
                        c?.let(::markDisconnected)
                    }
                }
            } finally {
                if (gen == generation) {
                    loading = false
                    if (busyText == AppLocale.strings.sftpMsgBusyReadingDir) busyText = null
                    notifyKeepAlive()
                    scheduleIdleTimeout()
                }
            }
        }
    }

    fun openEntry(entry: RemoteEntry) {
        if (entry.isDir) {
            openDirectory(entry)
            return
        }
        when (RemoteFileKinds.kindFor(entry.name)) {
            FileKind.IMAGE -> downloadPreview(entry, isVideo = false)
            FileKind.VIDEO -> downloadPreview(entry, isVideo = true)
            FileKind.UNKNOWN -> onMessage(AppLocale.strings.sftpMsgUnsupportedFormat)
            FileKind.TEXT -> openText(entry)
        }
    }

    private fun openText(entry: RemoteEntry) {
        val host = currentHost ?: return
        if (busyText != null) return
        val s = AppLocale.strings
        val gen = generation
        cancelIdleTimeout()
        busyText = s.sftpMsgLoadingText
        progress = null
        notifyKeepAlive()
        scope.launch {
            var activeClient: SftpClient? = null
            try {
                val (ensured, text) = withContext(Dispatchers.IO) {
                    mutex.withLock {
                        val ens = ensureConnectedClientLocked(host, path ?: lastKnownPath)
                        activeClient = ens.client
                        ens to ens.client.readText(entry.fullPath)
                    }
                }
                if (gen != generation) return@launch
                applyEnsuredClient(ensured)
                onOpenText?.invoke(entry.fullPath, entry.name, text)
            } catch (t: Throwable) {
                if (gen == generation) {
                    onMessage(friendlySftpError(t))
                    val c = activeClient
                    if (c != null && !c.isConnected) markDisconnected(c)
                }
            } finally {
                if (gen == generation) {
                    busyText = null
                    progress = null
                    notifyKeepAlive()
                    scheduleIdleTimeout()
                }
            }
        }
    }

    private fun downloadPreview(entry: RemoteEntry, isVideo: Boolean) {
        val host = currentHost ?: return
        if (busyText != null || transferCancellable) return
        val s = AppLocale.strings
        val ext = RemoteFileKinds.extensionOf(entry.name).ifBlank { "bin" }
        val hostDir = File(File(context.cacheDir, "previews"), host.id.replace(Regex("[^A-Za-z0-9_-]"), "_"))
        val cacheKey = sha256Short(entry.fullPath)
        val original = File(hostDir, "$cacheKey.$ext")

        val gen = generation
        cancelIdleTimeout()
        busyText = if (isVideo) s.sftpMsgDownloadingVideo else s.sftpMsgDownloadingImage
        progress = 0f
        transferCancellable = true
        transferCancelling = false
        transferCancelRequested = false
        notifyKeepAlive()
        var job: Job? = null
        val startMs = System.currentTimeMillis()
        job = scope.launch {
            var activeClient: SftpClient? = null
            try {
                val (ensured, file) = withContext(Dispatchers.IO) {
                    mutex.withLock {
                        if (transferCancelRequested || gen != generation) throw DownloadCancelledException()
                        val ens = ensureConnectedClientLocked(host, path ?: lastKnownPath)
                        activeClient = ens.client
                        hostDir.mkdirs()
                        fun reportProgress(done: Long, total: Long) {
                            updateLongTransferEstimate(startMs, done, total)
                            val value = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                            scope.launch(Dispatchers.Main) {
                                if (gen == generation && !transferCancelRequested) progress = value
                            }
                        }
                        val shouldCancel = { transferCancelRequested || gen != generation }
                        ens.client.download(entry.fullPath, original, { done, total -> reportProgress(done, total) }, shouldCancel)
                        original.setLastModified(maxOf(System.currentTimeMillis(), entry.modifiedMs))
                        if (isVideo && VideoPlaybackSupport.canDecode(original) == false) {
                            deleteCacheFile(original)
                            throw RemoteVideoPreviewException(s.videoUnsupportedDevice)
                        }
                        ens to original
                    }
                }
                if (gen != generation) {
                    deleteCacheFile(original)
                    return@launch
                }
                applyEnsuredClient(ensured)
                clearTransferState()
                if (isVideo) onOpenVideo?.invoke(entry.fullPath, entry.name, file) else onOpenImage?.invoke(entry.fullPath, entry.name, file)
            } catch (t: Throwable) {
                if (gen == generation) {
                    val cancelled = t is DownloadCancelledException || t is CancellationException || transferCancelRequested
                    deleteCacheFile(original)
                    if (cancelled) {
                        onMessage(AppLocale.strings.sftpMsgMediaCancelled)
                    } else {
                        onMessage(friendlySftpError(t))
                        val c = activeClient
                        if (c != null && !c.isConnected) markDisconnected(c)
                    }
                }
            } finally {
                clearLongTransferEstimate()
                if (gen == generation && transferJob === job) {
                    clearTransferState()
                    notifyKeepAlive()
                    scheduleIdleTimeout()
                }
            }
        }
        transferJob = job
    }

    /** Cancels an active media preview or regular file download and cleans up partial files. */
    fun cancelTransfer() {
        if (!transferCancellable || transferCancelling) return
        transferCancelling = true
        transferCancelRequested = true
        busyText = AppLocale.strings.sftpMsgCancellingTransfer
    }

    private fun deleteCacheFile(file: File) {
        runCatching { file.delete() }
        runCatching { File(file.parentFile, file.name + ".part").delete() }
    }

    private fun clearTransferState() {
        busyText = null
        progress = null
        transferCancellable = false
        transferCancelling = false
        transferJob = null
        transferCancelRequested = false
    }

    private fun abandonTransferWork() {
        transferCancelRequested = true
        transferJob?.cancel()
        transferJob = null
        transferCancellable = false
        transferCancelling = false
    }

    private fun sha256Short(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.take(14).joinToString("") { "%02x".format(it) }
    }

    private fun runFileOperation(
        label: String,
        successMessage: String?,
        onSuccessMain: (SftpClient) -> Unit = {},
        block: (SftpClient, String) -> Unit
    ) {
        val host = currentHost
        val targetDir = path ?: lastKnownPath
        if (host == null || targetDir == null) {
            onMessage(AppLocale.strings.sftpMsgNotConnected)
            return
        }
        if (busyText != null) {
            onMessage(AppLocale.strings.sftpMsgBusy)
            return
        }
        val gen = generation
        cancelIdleTimeout()
        busyText = label
        progress = null
        notifyKeepAlive()
        scope.launch {
            var activeClient: SftpClient? = null
            try {
                val (ensured, fresh) = withContext(Dispatchers.IO) {
                    mutex.withLock {
                        val ens = ensureConnectedClientLocked(host, targetDir)
                        activeClient = ens.client
                        block(ens.client, ens.resolvedPath)
                        ens to ens.client.list(ens.resolvedPath)
                    }
                }
                if (gen != generation) return@launch
                applyEnsuredClient(ensured)
                loadedEntries = fresh
                error = null
                connected = true
                onSuccessMain(ensured.client)
                if (successMessage != null) onMessage(successMessage)
            } catch (t: Throwable) {
                if (gen == generation) {
                    onMessage(friendlySftpError(t))
                    val c = activeClient
                    if (c != null && !c.isConnected) markDisconnected(c)
                }
            } finally {
                if (gen == generation) {
                    busyText = null
                    progress = null
                    notifyKeepAlive()
                    scheduleIdleTimeout()
                }
            }
        }
    }

    fun renameEntry(entry: RemoteEntry, newName: String) {
        val s = AppLocale.strings
        val target = newName.trim()
        try {
            validateRemoteName(target)
        } catch (t: Throwable) {
            onMessage(t.message ?: s.sftpMsgInvalidName)
            return
        }
        if (target == entry.name) return
        runFileOperation(s.sftpMsgBusyRenaming, s.sftpMsgRenamed) { c, _ -> c.rename(entry.fullPath, target) }
    }

    fun deleteEntry(entry: RemoteEntry) {
        val s = AppLocale.strings
        runFileOperation(s.sftpMsgBusyDeleting, s.sftpMsgDeleted(entry.name), onSuccessMain = {
            if (pending?.sourcePath == entry.fullPath) pending = null
        }) { c, _ -> c.deleteRecursive(entry.fullPath) }
    }

    fun createFolder(name: String) {
        val s = AppLocale.strings
        val target = name.trim()
        try {
            validateRemoteName(target)
        } catch (t: Throwable) {
            onMessage(t.message ?: s.sftpMsgInvalidName)
            return
        }
        runFileOperation(s.sftpMsgBusyCreatingFolder, s.sftpMsgFolderCreated) { c, dir -> c.mkdir(joinRemote(dir, target)) }
    }

    fun createFile(name: String) {
        val s = AppLocale.strings
        val target = name.trim()
        try {
            validateRemoteName(target)
        } catch (t: Throwable) {
            onMessage(t.message ?: s.sftpMsgInvalidName)
            return
        }
        runFileOperation(s.sftpMsgBusyCreatingFile, s.sftpMsgFileCreated(target)) { c, dir ->
            val full = joinRemote(dir, target)
            if (c.exists(full)) throw RemoteFileExistsException(s.sftpMsgFileExists)
            c.createEmptyFile(full)
        }
    }

    fun setPending(mode: PendingMode, entry: RemoteEntry) {
        val id = hostId ?: return
        pending = PendingTransfer(mode, id, entry.fullPath, entry.name, entry.isDir)
        onMessage(AppLocale.strings.sftpMsgPendingSet(entry.name, mode == PendingMode.COPY))
    }

    fun cancelPending() {
        pending = null
    }

    fun pastePending() {
        val s = AppLocale.strings
        val p = pending ?: return
        val host = currentHost
        val targetDir = path ?: lastKnownPath
        if (host == null || targetDir == null) {
            onMessage(s.sftpMsgNotConnected)
            return
        }
        if (busyText != null) {
            onMessage(s.sftpMsgBusy)
            return
        }
        val dest = joinRemote(targetDir, p.sourceName)
        if (p.hostId != hostId) {
            onMessage(s.sftpMsgOtherHostPaste)
            return
        }
        if (dest == p.sourcePath) {
            onMessage(s.sftpMsgSameLocationPaste)
            return
        }
        if (p.sourceIsDir && dest.startsWith(p.sourcePath.trimEnd('/') + "/")) {
            onMessage(s.sftpMsgSubfolderPaste)
            return
        }
        val gen = generation
        cancelIdleTimeout()
        busyText = if (p.mode == PendingMode.COPY) s.sftpMsgBusyCopying else s.sftpMsgBusyMoving
        progress = null
        notifyKeepAlive()
        scope.launch {
            var activeClient: SftpClient? = null
            try {
                val (ensured, fresh) = withContext(Dispatchers.IO) {
                    mutex.withLock {
                        val ens = ensureConnectedClientLocked(host, targetDir)
                        activeClient = ens.client
                        val c = ens.client
                        if (!c.exists(p.sourcePath)) {
                            throw IOException(s.sftpMsgSourceMissing)
                        }
                        if (c.exists(dest)) throw RemoteFileExistsException(s.sftpMsgTargetExists)
                        val tempDir = File(context.cacheDir, "sftp-copy-tmp")
                        when (p.mode) {
                            PendingMode.COPY -> c.copyRecursive(p.sourcePath, dest, tempDir)
                            PendingMode.MOVE -> c.moveRecursive(p.sourcePath, dest, tempDir)
                        }
                        ens to c.list(ens.resolvedPath)
                    }
                }
                if (gen != generation) return@launch
                applyEnsuredClient(ensured)
                loadedEntries = fresh
                pending = null
                error = null
                onMessage(s.sftpMsgPasteDone(p.sourceName, p.mode == PendingMode.COPY))
            } catch (t: Throwable) {
                if (gen == generation) {
                    onMessage(friendlySftpError(t))
                    val c = activeClient
                    if (c != null && !c.isConnected) markDisconnected(c)
                }
            } finally {
                if (gen == generation) {
                    busyText = null
                    progress = null
                    notifyKeepAlive()
                    scheduleIdleTimeout()
                }
            }
        }
    }

    fun copyPathToClipboard(entry: RemoteEntry) {
        val s = AppLocale.strings
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(s.sftpClipPathLabel, entry.fullPath))
            onMessage(s.sftpMsgCopiedPath(entry.fullPath))
        }.onFailure { onMessage(s.sftpMsgCopyPathFailed) }
    }

    fun selectSort(mode: SftpSort) {
        if (mode == sortMode) return
        sortMode = mode
    }

    fun cycleSortMode() {
        selectSort(sortMode.next())
    }

    fun clearError() {
        error = null
    }

    /** Saves an editor buffer, reconnecting seamlessly if the SFTP session timed out. */
    suspend fun saveTextFile(remotePath: String, text: String, allowOverwrite: Boolean = true): String? {
        val host = currentHost ?: return AppLocale.strings.sftpMsgSaveDisconnected
        val preferred = path ?: lastKnownPath
        cancelIdleTimeout()
        var activeClient: SftpClient? = null
        var ensuredResult: EnsuredClient? = null
        val err = withContext(Dispatchers.IO) {
            mutex.withLock {
                try {
                    val ens = ensureConnectedClientLocked(host, preferred)
                    ensuredResult = ens
                    activeClient = ens.client
                    ens.client.saveText(remotePath, text, allowOverwrite)
                    null
                } catch (t: Throwable) {
                    friendlySftpError(t)
                }
            }
        }
        ensuredResult?.let { applyEnsuredClient(it) }
        val c = activeClient
        if (err != null && c != null && !c.isConnected) markDisconnected(c)
        scheduleIdleTimeout()
        return err
    }

    fun uploadFromUri(uri: Uri) {
        val s = AppLocale.strings
        val host = currentHost
        val targetDir = path ?: lastKnownPath
        if (host == null || targetDir == null) {
            onMessage(s.sftpMsgNotConnected)
            return
        }
        if (busyText != null || transferCancellable) {
            onMessage(s.sftpMsgBusy)
            return
        }
        val name = queryDocumentName(uri)
        if (name.isNullOrBlank()) {
            onMessage(s.sftpMsgReadNameFailed)
            return
        }
        try {
            validateRemoteName(name)
        } catch (t: Throwable) {
            onMessage(t.message ?: s.sftpMsgInvalidUploadName)
            return
        }
        val total = queryDocumentSize(uri)
        val gen = generation
        cancelIdleTimeout()
        busyText = s.sftpMsgUploading(name)
        progress = if (total > 0L) 0f else null
        transferCancellable = true
        transferCancelling = false
        transferCancelRequested = false
        notifyKeepAlive()
        val startMs = System.currentTimeMillis()
        var job: Job? = null
        job = scope.launch {
            var activeClient: SftpClient? = null
            try {
                val (ensured, fresh) = withContext(Dispatchers.IO) {
                    mutex.withLock {
                        val ens = ensureConnectedClientLocked(host, targetDir)
                        activeClient = ens.client
                        val target = joinRemote(ens.resolvedPath, name)
                        val input = context.contentResolver.openInputStream(uri)
                            ?: throw IOException(s.sftpMsgCannotReadFile)
                        ens.client.upload(
                            target,
                            input,
                            total,
                            onProgress = { done, bytes ->
                                updateLongTransferEstimate(startMs, done, bytes)
                                val value = if (bytes > 0L) (done.toFloat() / bytes.toFloat()).coerceIn(0f, 1f) else null
                                scope.launch(Dispatchers.Main) {
                                    if (gen == generation && !transferCancelRequested) progress = value
                                }
                            },
                            shouldCancel = { transferCancelRequested || gen != generation }
                        )
                        ens to ens.client.list(ens.resolvedPath)
                    }
                }
                if (gen != generation) return@launch
                applyEnsuredClient(ensured)
                loadedEntries = fresh
                error = null
                connected = true
                onMessage(s.sftpMsgUploaded(name))
            } catch (t: Throwable) {
                if (gen == generation) {
                    val cancelled = t is DownloadCancelledException || t is CancellationException || transferCancelRequested
                    if (cancelled) {
                        onMessage(AppLocale.strings.errDownloadCancelled)
                    } else {
                        onMessage(friendlySftpError(t))
                        val c = activeClient
                        if (c != null && !c.isConnected) markDisconnected(c)
                    }
                }
            } finally {
                clearLongTransferEstimate()
                if (gen == generation && transferJob === job) {
                    clearTransferState()
                    notifyKeepAlive()
                    scheduleIdleTimeout()
                }
            }
        }
        transferJob = job
    }

    /** Downloads a remote file to a SAF URI with cancellation and partial-file deletion support. */
    fun downloadEntryToUri(entry: RemoteEntry, uri: Uri) {
        val s = AppLocale.strings
        val host = currentHost ?: run {
            onMessage(s.sftpMsgNotConnected)
            return
        }
        if (busyText != null || transferCancellable) {
            onMessage(s.sftpMsgBusy)
            return
        }
        if (entry.isDir) {
            onMessage(s.sftpMsgFolderDownloadUnsupported)
            return
        }
        val gen = generation
        cancelIdleTimeout()
        busyText = s.sftpMsgDownloadingFile(entry.name)
        progress = 0f
        transferCancellable = true
        transferCancelling = false
        transferCancelRequested = false
        notifyKeepAlive()
        val startMs = System.currentTimeMillis()
        var job: Job? = null
        job = scope.launch {
            var activeClient: SftpClient? = null
            try {
                val ensured = withContext(Dispatchers.IO) {
                    mutex.withLock {
                        if (transferCancelRequested || gen != generation) throw DownloadCancelledException()
                        val ens = ensureConnectedClientLocked(host, path ?: lastKnownPath)
                        activeClient = ens.client
                        val output = context.contentResolver.openOutputStream(uri, "w")
                            ?: throw IOException(s.sftpMsgCannotWriteDest)
                        output.use { destination ->
                            ens.client.downloadToStream(
                                entry.fullPath,
                                destination,
                                { done, total ->
                                    updateLongTransferEstimate(startMs, done, total)
                                    val value = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                                    scope.launch(Dispatchers.Main) {
                                        if (gen == generation && !transferCancelRequested) progress = value
                                    }
                                },
                                { transferCancelRequested || gen != generation }
                            )
                        }
                        ens
                    }
                }
                if (gen != generation) return@launch
                applyEnsuredClient(ensured)
                onMessage(s.sftpMsgDownloaded(entry.name))
            } catch (t: Throwable) {
                if (gen == generation) {
                    runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                    val cancelled = t is DownloadCancelledException || t is CancellationException || transferCancelRequested
                    if (cancelled) {
                        onMessage(AppLocale.strings.sftpMsgDownloadCancelled)
                    } else {
                        val reason = if (t is IOException && t !is SftpDisconnectedException) {
                            t.message ?: t.javaClass.simpleName
                        } else {
                            friendlySftpError(t)
                        }
                        onMessage(AppLocale.strings.sftpMsgSaveFailed(reason))
                        val c = activeClient
                        if (c != null && !c.isConnected) markDisconnected(c)
                    }
                }
            } finally {
                clearLongTransferEstimate()
                if (gen == generation && transferJob === job) {
                    clearTransferState()
                    notifyKeepAlive()
                    scheduleIdleTimeout()
                }
            }
        }
        transferJob = job
    }

    private fun queryDocumentName(uri: Uri): String? {
        val resolver = context.contentResolver
        val fromProvider = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        return fromProvider?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
    }

    private fun queryDocumentSize(uri: Uri): Long {
        val size = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else -1L
            } ?: -1L
        }.getOrDefault(-1L)
        if (size >= 0L) return size
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull()?.takeIf { it >= 0L } ?: -1L
    }

    fun clearAndClose() {
        generation++
        cancelIdleTimeout()
        abandonTransferWork()
        clearLongTransferEstimate()
        val old = client
        client = null
        currentHost = null
        hostId = null
        path = null
        lastKnownPath = null
        loadedEntries = emptyList()
        connected = false
        loading = false
        busyText = null
        progress = null
        error = null
        pending = null
        transferCancellable = false
        transferCancelling = false
        notifyKeepAlive()
        if (old != null) {
            Thread({ runCatching { old.close() } }, "moa-sftp-close").apply { isDaemon = true; start() }
        }
    }

    companion object {
        private const val PROACTIVE_LARGE_FILE_BYTES = 2_000_000_000L
        private const val MAX_EXTENDED_TIMEOUT_MS = 12 * 3_600_000L
        private const val FIVE_MINUTES_MS = 5 * 60_000L
    }
}
