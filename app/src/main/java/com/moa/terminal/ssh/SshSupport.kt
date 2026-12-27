package com.moa.terminal.ssh

import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpException
import com.jcraft.jsch.UserInfo
import com.moa.terminal.data.AppRepository
import com.moa.terminal.data.HostConfig
import com.moa.terminal.sftp.InvalidRemoteNameException
import com.moa.terminal.sftp.NotTextFileException
import com.moa.terminal.sftp.RemoteFileExistsException
import com.moa.terminal.sftp.RemoteVideoPreviewException
import com.moa.terminal.sftp.SftpDisconnectedException
import com.moa.terminal.sftp.TextTooLargeException
import com.moa.terminal.ui.AppLocale
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Trust-on-first-use host key verification, persisted per saved host.
 * A changed key is rejected instead of being silently overwritten.
 */
class TofuHostKeyRepository(
    private val hostId: String,
    private val repository: AppRepository
) : HostKeyRepository {
    override fun check(host: String?, key: ByteArray?): Int {
        if (key == null) return HostKeyRepository.CHANGED
        val digest = MessageDigest.getInstance("SHA-256").digest(key)
        val fingerprint = digest.joinToString("") { "%02x".format(it) }
        return when (repository.checkAndPinHostKey(hostId, fingerprint)) {
            AppRepository.PinResult.MATCH, AppRepository.PinResult.NEWLY_PINNED -> HostKeyRepository.OK
            AppRepository.PinResult.CHANGED -> HostKeyRepository.CHANGED
        }
    }

    // Pinning happens atomically in check() because check() returns OK for a newly pinned key.
    override fun add(hostkey: HostKey?, ui: UserInfo?) = Unit
    override fun remove(host: String?, type: String?) = Unit
    override fun remove(host: String?, type: String?, key: ByteArray?) = Unit
    override fun getKnownHostsRepositoryID(): String = "Moa Terminal TOFU pin store"
    override fun getHostKey(): Array<HostKey> = emptyArray()
    override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
}

/** Tailscale SSH's browser re-authentication is waiting; the URL must be opened to complete it. */
class TailscaleAuthCheckException(val verificationUrl: String) :
    JSchException("TAILSCALE_CHECK_REQUIRED $verificationUrl")

private val tailscaleCheckUrl = Regex("""https://login\.tailscale\.com/a/[A-Za-z0-9_-]+""")

internal fun extractTailscaleCheckUrl(message: String): String? =
    tailscaleCheckUrl.find(message)?.value

/**
 * Opens a password-only SSH session. Public key and agent authentication are deliberately disabled.
 * Tailscale SSH is supported through its documented "+password" compatibility username and its
 * browser-check banner. The banner is forwarded immediately via [onAuthMessage].
 */
@Throws(JSchException::class)
fun openSshSession(
    host: HostConfig,
    repository: AppRepository,
    onAuthMessage: (String) -> Unit = {}
): Session {
    val address = host.address.trim()
    val username = host.username.trim()
    val tailFirst = isTailscaleAddress(address)
    val tailUsername = "${tailscaleBaseUsername(username)}+password"
    val tailPassword = host.password.ifEmpty { "tailscale" }
    if (tailFirst) {
        val messages = CopyOnWriteArrayList<String>()
        try {
            return connectSshSession(host, repository, tailUsername, tailPassword,
                TAILSCALE_AUTH_TIMEOUT_MS, messages, onAuthMessage)
        } catch (tailError: JSchException) {
            firstTailscaleUrl(messages)?.let { throw TailscaleAuthCheckException(it) }
            val normalMessages = CopyOnWriteArrayList<String>()
            try {
                return connectSshSession(host, repository, username, host.password,
                    NORMAL_AUTH_TIMEOUT_MS, normalMessages, onAuthMessage)
            } catch (normalError: JSchException) {
                firstTailscaleUrl(normalMessages)?.let { throw TailscaleAuthCheckException(it) }
                throw normalError
            }
        }
    }
    val normalMessages = CopyOnWriteArrayList<String>()
    try {
        return connectSshSession(host, repository, username, host.password,
            NORMAL_AUTH_TIMEOUT_MS, normalMessages, onAuthMessage)
    } catch (normalError: JSchException) {
        firstTailscaleUrl(normalMessages)?.let { throw TailscaleAuthCheckException(it) }
        val message = normalError.message?.lowercase(Locale.ROOT) ?: ""
        val worthTailscaleRetry = message.contains("auth fail") || message.contains("userauth") ||
            message.contains("timeout") || message.contains("timed out")
        if (!worthTailscaleRetry) throw normalError
        val tailMessages = CopyOnWriteArrayList<String>()
        return try {
            connectSshSession(host, repository, tailUsername, tailPassword,
                NORMAL_AUTH_TIMEOUT_MS, tailMessages, onAuthMessage)
        } catch (_: JSchException) {
            firstTailscaleUrl(tailMessages)?.let { throw TailscaleAuthCheckException(it) }
            throw normalError
        }
    }
}

private fun tailscaleBaseUsername(username: String): String = username.removeSuffix("+password")

private fun firstTailscaleUrl(messages: List<String>): String? =
    messages.asSequence().mapNotNull { extractTailscaleCheckUrl(it) }.firstOrNull()

private const val NORMAL_AUTH_TIMEOUT_MS = 20_000
private const val TAILSCALE_AUTH_TIMEOUT_MS = 60_000

/** Tailscale's stable IPv4 space is 100.64.0.0/10; MagicDNS names normally end in .ts.net. */
internal fun isTailscaleAddress(address: String): Boolean {
    val a = address.lowercase(Locale.ROOT)
    if (a.endsWith(".ts.net")) return true
    val parts = a.split('.')
    if (parts.size != 4) return false
    val octets = parts.map { it.toIntOrNull() ?: return false }
    return octets.all { it in 0..255 } && octets[0] == 100 && octets[1] in 64..127
}

@Throws(JSchException::class)
private fun connectSshSession(
    host: HostConfig,
    repository: AppRepository,
    username: String,
    password: String,
    timeoutMs: Int,
    capturedMessages: MutableList<String>,
    onAuthMessage: (String) -> Unit
): Session {
    val jsch = JSch()
    val session = jsch.getSession(username, host.address.trim(), host.port)
    session.setPassword(password)
    // Configure host key algorithms per-session to avoid global static mutation races.
    session.setConfig(
        "server_host_key",
        "ssh-ed25519,ecdsa-sha2-nistp256,ecdsa-sha2-nistp384,ecdsa-sha2-nistp521,rsa-sha2-512,rsa-sha2-256"
    )
    session.setConfig("StrictHostKeyChecking", "yes")
    session.setHostKeyRepository(TofuHostKeyRepository(host.id, repository))
    session.setConfig("PreferredAuthentications", "password,keyboard-interactive")
    session.setConfig("PubkeyAuthentication", "no")
    session.setServerAliveInterval(15_000)
    session.setServerAliveCountMax(3)
    session.setUserInfo(object : UserInfo {
        override fun getPassphrase(): String? = null
        override fun getPassword(): String? = null
        override fun promptPassword(message: String?): Boolean = false
        override fun promptPassphrase(message: String?): Boolean = false
        override fun promptYesNo(message: String?): Boolean = false
        override fun showMessage(message: String?) {
            val text = message ?: return
            capturedMessages.add(text)
            onAuthMessage(text)
        }
    })
    session.connect(timeoutMs)
    return session
}

fun friendlySshError(error: Throwable): String {
    val s = AppLocale.strings
    val raw = (error.message ?: error.javaClass.simpleName).trim()
    val lower = raw.lowercase(Locale.ROOT)
    return when {
        error is TailscaleAuthCheckException ->
            s.errTailscaleCheck(error.verificationUrl)

        lower.contains("hostkey has been changed") || lower.contains("host key has been changed") ||
            error.javaClass.simpleName.contains("ChangedHostKey", ignoreCase = true) ->
            s.errHostKeyChanged

        lower.contains("auth fail") || lower.contains("auth cancel") || lower.contains("userauth fail") ->
            s.errAuthFailed

        lower.contains("timeout") || lower.contains("timed out") ->
            s.errTimeout

        lower.contains("connection refused") ->
            s.errConnectionRefused

        lower.contains("no route to host") || lower.contains("unknownhost") || lower.contains("name or service not known") ->
            s.errHostNotFound

        lower.contains("network is unreachable") || lower.contains("connect timed out") ->
            s.errNetworkUnreachable

        lower.contains("algorithm negotiation fail") || lower.contains("kex") && lower.contains("fail") ->
            s.errAlgoNegotiation(raw)

        lower.contains("session is down") || lower.contains("channel is not opened") || lower.contains("broken pipe") ->
            s.errSessionClosed

        lower.contains("invalid privatekey") || lower.contains("keyexchange") ->
            s.errKeyExchange(raw)

        else -> s.errSshGeneric(raw)
    }
}

fun friendlySftpError(error: Throwable): String {
    val s = AppLocale.strings
    if (error is RemoteFileExistsException || error is InvalidRemoteNameException ||
        error is NotTextFileException || error is TextTooLargeException ||
        error is RemoteVideoPreviewException
    ) {
        return error.message ?: s.errSftpFailure
    }
    if (error is SftpDisconnectedException) {
        return s.errSftpDisconnected
    }
    if (error is SftpException) {
        return when (error.id) {
            2 -> s.errSftpNoSuchFile
            3 -> s.errSftpPermDenied
            4 -> s.errSftpFailure
            8 -> s.errSftpUnsupported
            else -> s.errSftpGeneric(error.message ?: error.id.toString())
        }
    }
    return friendlySshError(error)
}
