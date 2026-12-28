package com.moa.terminal.ssh

import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.Session
import com.moa.terminal.data.AppRepository
import com.moa.terminal.data.HostConfig
import com.moa.terminal.ui.AppLocale
import com.moa.terminal.terminal.TmuxQueryPane
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.CodingErrorAction
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.Locale
import kotlin.concurrent.thread

interface ShellConnectionListener {
    fun onConnected()
    fun onError(message: String)
    fun onClosed(exitCode: Int, reason: String?)
    /** Non-fatal server banner (used for the Tailscale SSH browser approval link). */
    fun onAuthMessage(message: String) {}
}

/**
 * One interactive SSH shell attached to a remote PTY (xterm-256color).
 * Output is decoded incrementally so a Hangul UTF-8 sequence split across TCP packets is never broken.
 */
class SshShellSession(
    private val host: HostConfig,
    private val repository: AppRepository,
    initialCols: Int,
    initialRows: Int,
    pixelWidth: Int,
    pixelHeight: Int,
    private val listener: ShellConnectionListener,
    private val onOutput: (CharArray, Int) -> Unit,
    /** Snippet start command, queued on the connection thread itself (never via UI callbacks). */
    private val initialCommand: String? = null,
    private val diagnosticId: String = host.id.take(8)
) {
    private val stateLock = Any()
    private val writeLock = Any()
    /** Session named by a snippet such as "tmux attach -t work"; used only for read-only queries. */
    private val tmuxSessionHint: String? = Regex("""\btmux\b[^\r\n]*?\s-t\s*([A-Za-z0-9_.-]+)""")
        .find(initialCommand.orEmpty())?.groupValues?.getOrNull(1)
    private data class OutboundRequest(val description: String, val sentAtNanos: Long)
    @Volatile
    private var lastOutboundRequest: OutboundRequest? = null
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "moa-ssh-io-$diagnosticId").apply { isDaemon = true }
    }
    private val resizeScheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "moa-ssh-resize-$diagnosticId").apply { isDaemon = true }
    }
    private data class PendingResize(val cols: Int, val rows: Int, val widthPx: Int, val heightPx: Int)

    @Volatile
    private var resizeGeneration = 0L

    /** Increases only when the final, coalesced PTY size has actually been sent to the server. */
    @Volatile
    var ptyApplySerial: Long = 0L
        private set
    private var cols = initialCols.coerceAtLeast(2)
    private var rows = initialRows.coerceAtLeast(1)
    private var pixelWidth = pixelWidth.coerceAtLeast(0)
    private var pixelHeight = pixelHeight.coerceAtLeast(0)

    @Volatile
    private var session: Session? = null

    @Volatile
    private var channel: ChannelShell? = null

    @Volatile
    private var closing = false

    @Volatile
    private var established = false

    private var firstOutputSeen = false
    private var lastOutputNanos = 0L

    private var pendingStartupLine: ByteArray? = null
    private var startupWorkerRunning = false

    fun start() {
        thread(start = true, isDaemon = true, name = "moa-ssh-shell-${host.id.take(8)}") {
            runConnection()
        }
    }

    private fun runConnection() {
        var localSession: Session? = null
        var localChannel: ChannelShell? = null
        try {
            localSession = openSshSession(host, repository) { message -> listener.onAuthMessage(message) }
            localChannel = localSession.openChannel("shell") as ChannelShell
            val c: Int
            val r: Int
            val pw: Int
            val ph: Int
            synchronized(stateLock) {
                c = cols
                r = rows
                pw = pixelWidth
                ph = pixelHeight
                session = localSession
                channel = localChannel
            }
            localChannel.setPtyType("xterm-256color", c, r, pw, ph)
            localChannel.setPty(true)
            runCatching { localChannel.setEnv("LANG", "en_US.UTF-8") }
            runCatching { localChannel.setEnv("LC_CTYPE", "en_US.UTF-8") }
            val rawInput = localChannel.inputStream
            localChannel.connect(15_000)
            if (closing) {
                runCatching { localChannel.disconnect() }
                runCatching { localSession.disconnect() }
                return
            }
            established = true
            lastOutboundRequest = null
            initialCommand?.takeIf { it.isNotBlank() }?.let { sendStartupLine(it) }
            listener.onConnected()

            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE)
            val reader = InputStreamReader(rawInput, decoder)
            val buffer = CharArray(8192)
            while (!closing) {
                val n = try {
                    reader.read(buffer)
                } catch (e: IOException) {
                    if (closing) break else throw e
                }
                if (n < 0) break
                if (n > 0) {
                    onOutput(buffer, n)
                    synchronized(stateLock) {
                        firstOutputSeen = true
                        lastOutputNanos = System.nanoTime()
                    }
                }
            }
            if (closing) return
            var status = runCatching { localChannel.exitStatus }.getOrDefault(-1)
            var waited = 0
            while (status < 0 && waited < 500) {
                Thread.sleep(20)
                waited += 20
                status = runCatching { localChannel.exitStatus }.getOrDefault(-1)
            }
            established = false
            runCatching { localChannel.disconnect() }
            runCatching { localSession.disconnect() }
            if (status >= 0) {
                listener.onClosed(status, null)
            } else {
                listener.onError(unexpectedDropMessage())
            }
        } catch (t: Throwable) {
            val wasEstablished = established
            val manual = closing
            runCatching { localChannel?.disconnect() }
            runCatching { localSession?.disconnect() }
            established = false
            if (!manual) {
                val message = friendlySshError(t)
                listener.onError(
                    if (wasEstablished) AppLocale.strings.errSshUnexpectedDropWithDetail(message)
                    else message
                )
            }
        } finally {
            ioExecutor.shutdown()
        }
    }

    fun send(data: ByteArray) {
        if (data.isEmpty() || closing) return
        val payload = data.copyOf()
        try {
            ioExecutor.execute {
                val ch = channel
                val ready = established && !closing && ch != null
                if (!ready) return@execute
                synchronized(writeLock) {
                    try {
                        lastOutboundRequest = OutboundRequest(describeInput(payload), System.nanoTime())
                        val out = ch!!.outputStream
                        out.write(payload)
                        out.flush()
                    } catch (t: Throwable) {
                        if (!closing) listener.onError(AppLocale.strings.errSshSendFailed(friendlySshError(t)))
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
        }
    }

    fun send(text: String) = send(text.toByteArray(Charsets.UTF_8))

    /**
     * Ask the tmux server for the active window's real pane rectangles. Application output may
     * contain colored rules that look exactly like pane borders, so those can never identify a
     * tapped pane reliably. This uses a short-lived exec channel on the already authenticated
     * session and never writes into the interactive shell's input stream.
     */
    fun queryTmuxPanes(onResult: (List<TmuxQueryPane>?) -> Unit) {
        val localSession = session
        if (localSession == null || closing || !established) {
            onResult(null)
            return
        }
        thread(start = true, isDaemon = true, name = "moa-tmux-query-$diagnosticId") {
            var exec: ChannelExec? = null
            try {
                val format = "#{pane_left}|#{pane_top}|#{pane_width}|#{pane_height}|#{pane_active}"
                val targetCols: Int
                val targetRows: Int
                synchronized(stateLock) {
                    targetCols = cols
                    targetRows = rows
                }
                // An exec channel has no $TMUX_PANE, and the tmux server can still list half-dead
                // clients left by earlier app processes. Pick the attached client whose viewport
                // matches this SSH channel (nearest height; keyboard animations may differ by 1).
                val command = "PATH=\"\$PATH:/opt/homebrew/bin:/usr/local/bin:/opt/local/bin\"; export PATH; " +
                    (if (tmuxSessionHint != null) {
                        "c=\$(tmux list-clients -F '#{client_session}:#{client_window}' | awk -F: -v s='$tmuxSessionHint' '\$1==s{print;exit}'); "
                    } else {
                        "c=\$(tmux list-clients -F '#{client_width}|#{client_height}|#{client_session}:#{client_window}' | " +
                            "awk -v w=$targetCols -v h=$targetRows 'BEGIN{best=1e18}{dx=\$1-w;dy=\$2-h;d=dx*dx+dy*dy;if(d<best){best=d;c=\$3}}END{print c}'); "
                    }) +
                    "tmux list-panes -t \"\$c\" -F '$format'"
                exec = localSession.openChannel("exec") as ChannelExec
                exec.setCommand(command)
                val input = exec.inputStream
                exec.connect(2_500)
                val lines = input.bufferedReader(Charsets.UTF_8).use { it.readLines() }
                val panes = lines.mapNotNull { line ->
                    val f = line.trim().split('|')
                    if (f.size != 5) return@mapNotNull null
                    TmuxQueryPane(
                        left = f[0].toIntOrNull() ?: return@mapNotNull null,
                        top = f[1].toIntOrNull() ?: return@mapNotNull null,
                        width = f[2].toIntOrNull() ?: return@mapNotNull null,
                        height = f[3].toIntOrNull() ?: return@mapNotNull null,
                        active = f[4].trim() == "1"
                    ).takeIf { it.width > 0 && it.height > 0 }
                }.sortedWith(compareBy({ it.top }, { it.left }))
                onResult(panes.takeIf { it.isNotEmpty() && it.any { p -> p.active } })
            } catch (_: Throwable) {
                onResult(null)
            } finally {
                runCatching { exec?.disconnect() }
            }
        }
    }

    fun sendByte(value: Int) = send(byteArrayOf(value.toByte()))

    fun sendStartupLine(command: String) {
        val line = command.trim().trimEnd('\r', '\n')
        if (line.isEmpty()) return
        val bytes = (line + "\r").toByteArray(Charsets.UTF_8)
        var startWorker = false
        synchronized(stateLock) {
            if (!established || closing) return
            pendingStartupLine = bytes
            if (!startupWorkerRunning) {
                startupWorkerRunning = true
                startWorker = true
            }
        }
        if (startWorker) thread(start = true, isDaemon = true, name = "moa-start-command-wait") { deliverStartupLine() }
    }

    private fun deliverStartupLine() {
        val started = System.nanoTime()
        var failures = 0
        try {
            while (true) {
                Thread.sleep(40)
                var data: ByteArray? = null
                synchronized(stateLock) {
                    if (!established || closing || pendingStartupLine == null) return
                    val now = System.nanoTime()
                    val quietAfterFirstOutput = firstOutputSeen && now - lastOutputNanos >= 180_000_000L
                    val noPromptFallback = now - started >= 2_500_000_000L
                    if (quietAfterFirstOutput || noPromptFallback) data = pendingStartupLine
                }
                val bytes = data ?: continue
                val ch = channel ?: break
                val written = synchronized(writeLock) {
                    try {
                        val out = ch.outputStream
                        out.write(bytes)
                        out.flush()
                        true
                    } catch (_: Throwable) {
                        false
                    }
                }
                if (written) {
                    synchronized(stateLock) {
                        if (pendingStartupLine === bytes) pendingStartupLine = null
                    }
                    return
                }
                failures++
                if (failures >= 20) break
                Thread.sleep(100)
            }
        } catch (_: InterruptedException) {
        } finally {
            synchronized(stateLock) { startupWorkerRunning = false }
        }
    }

    fun resize(newCols: Int, newRows: Int, widthPx: Int, heightPx: Int) {
        val c = newCols.coerceAtLeast(2)
        val r = newRows.coerceAtLeast(1)
        val ch: ChannelShell?
        val shouldSend: Boolean
        val previousSize: Pair<Int, Int>
        val generation: Long
        synchronized(stateLock) {
            if (cols == c && rows == r && pixelWidth == widthPx && pixelHeight == heightPx) return
            previousSize = cols to rows
            cols = c
            rows = r
            pixelWidth = widthPx.coerceAtLeast(0)
            pixelHeight = heightPx.coerceAtLeast(0)
            ch = channel
            shouldSend = established && ch != null && !closing
            generation = ++resizeGeneration
        }
        if (shouldSend) {
            val settled = PendingResize(c, r, widthPx.coerceAtLeast(0), heightPx.coerceAtLeast(0))
            try {
                // Resize animations emit dozens of intermediate sizes; only the final geometry
                // may reach tmux. This also guarantees queued SIGWINCH storms cannot interrupt
                // an interactive tmux command that is sent after this request settles.
                resizeScheduler.schedule({
                    if (generation != resizeGeneration) return@schedule
                    try {
                        ioExecutor.execute {
                            if (generation != resizeGeneration || closing || !established) return@execute
                            val liveChannel = channel ?: return@execute
                            synchronized(writeLock) {
                                try {
                                    lastOutboundRequest = OutboundRequest(
                                        "window-change (PTY ${previousSize.first}×${previousSize.second} → ${c}×${r})",
                                        System.nanoTime()
                                    )
                                    liveChannel.setPtySize(settled.cols, settled.rows, settled.widthPx, settled.heightPx)
                                    ptyApplySerial++
                                } catch (_: Throwable) {
                                }
                            }
                        }
                    } catch (_: RejectedExecutionException) {
                    }
                }, RESIZE_SETTLE_MS, TimeUnit.MILLISECONDS)
            } catch (_: RejectedExecutionException) {
            }
        }
    }

    fun disconnect() {
        closing = true
        resizeGeneration++
        resizeScheduler.shutdownNow()
        ioExecutor.shutdownNow()
        val s: Session?
        val ch: ChannelShell?
        synchronized(stateLock) {
            s = session
            ch = channel
        }
        thread(start = true, isDaemon = true, name = "moa-ssh-close") {
            runCatching { ch?.disconnect() }
            runCatching { s?.disconnect() }
        }
    }

    private fun unexpectedDropMessage(): String {
        val s = AppLocale.strings
        val last = lastOutboundRequest ?: return s.errSshUnexpectedDrop
        val elapsedMs = ((System.nanoTime() - last.sentAtNanos) / 1_000_000L).coerceAtLeast(0L)
        return s.errSshUnexpectedDrop + "\n\n" + s.errSshDroppedAfter(last.description, elapsedMs)
    }

    private fun describeInput(payload: ByteArray): String {
        val text = String(payload, Charsets.UTF_8)
        val shown = StringBuilder()
        for (ch in text) {
            when (ch) {
                '\r' -> shown.append("\\r")
                '\n' -> shown.append("\\n")
                '\t' -> shown.append("\\t")
                '\u001b' -> shown.append("\\e")
                else -> if (ch.code >= 0x20 && ch.code != 0x7f) shown.append(ch)
                else shown.append("\\x").append(String.format(Locale.US, "%02x", ch.code and 0x7f))
            }
            if (shown.length >= 120) break
        }
        if (shown.length >= 120) shown.append("…")
        return "terminal input \"$shown\""
    }

    private companion object {
        const val RESIZE_SETTLE_MS = 140L
    }

}
