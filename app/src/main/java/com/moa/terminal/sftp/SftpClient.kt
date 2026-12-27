package com.moa.terminal.sftp

import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpException
import com.jcraft.jsch.SftpProgressMonitor
import com.moa.terminal.data.AppRepository
import com.moa.terminal.data.HostConfig
import com.moa.terminal.ssh.openSshSession
import com.moa.terminal.ui.AppLocale
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Locale
import kotlin.random.Random

data class RemoteEntry(
    val name: String,
    val fullPath: String,
    val isDir: Boolean,
    val isSymlink: Boolean,
    val size: Long,
    val modifiedMs: Long
)

enum class PendingMode { COPY, MOVE }

data class PendingTransfer(
    val mode: PendingMode,
    val hostId: String,
    val sourcePath: String,
    val sourceName: String,
    val sourceIsDir: Boolean
)

class NotTextFileException(message: String) : Exception(message)
class TextTooLargeException(message: String) : Exception(message)
class RemoteFileExistsException(message: String) : Exception(message)
class InvalidRemoteNameException(message: String) : Exception(message)
class SftpDisconnectedException : IOException(AppLocale.strings.errSftpDisconnected)
class DownloadCancelledException : IOException(AppLocale.strings.errDownloadCancelled)
class RemoteVideoPreviewException(message: String) : IOException(message)

fun normalizeRemotePath(path: String): String {
    val absolute = if (path.startsWith('/')) path else "/$path"
    val stack = ArrayList<String>()
    for (part in absolute.split('/')) {
        when (part) {
            "", "." -> Unit
            ".." -> if (stack.isNotEmpty()) stack.removeAt(stack.size - 1)
            else -> stack.add(part)
        }
    }
    return "/" + stack.joinToString("/")
}

fun joinRemote(dir: String, name: String): String =
    if (dir == "/" || dir.isEmpty()) "/$name" else "${dir.trimEnd('/')}/$name"

fun parentRemote(path: String): String {
    val norm = normalizeRemotePath(path)
    if (norm == "/") return "/"
    val idx = norm.lastIndexOf('/')
    return if (idx <= 0) "/" else norm.substring(0, idx)
}

fun validateRemoteName(name: String) {
    val s = AppLocale.strings
    if (name.isEmpty() || name == "." || name == ".." || name.contains('/') || name.contains('\u0000')) {
        throw InvalidRemoteNameException(s.errInvalidRemoteName)
    }
    if (name.toByteArray(Charsets.UTF_8).size > 255) {
        throw InvalidRemoteNameException(s.errRemoteNameTooLong)
    }
}

enum class FileKind { TEXT, IMAGE, VIDEO, UNKNOWN }

object RemoteFileKinds {
    private val textExtensions = setOf(
        "md", "markdown", "mdx", "txt", "text", "rst", "adoc", "py", "pyw", "pyi", "ipynb",
        "js", "mjs", "cjs", "ts", "tsx", "jsx", "json", "jsonc", "yaml", "yml", "toml", "ini", "conf", "cfg",
        "sh", "zsh", "bash", "fish", "ksh", "html", "htm", "xhtml", "css", "scss", "sass", "less", "xml",
        "svg", "csv", "tsv", "sql", "kt", "kts", "java", "c", "h", "cc", "cpp", "hpp", "rs", "go", "rb", "php",
        "swift", "dart", "lua", "pl", "r", "m", "mm", "gradle", "properties", "lock", "log", "env", "vim",
        "zshrc", "bashrc", "profile", "gitignore", "dockerignore", "editorconfig", "makefile", "dockerfile",
        "srt", "vtt", "tex", "bib", "graphql", "gql", "proto", "tf", "hcl", "njk", "ejs", "twig"
    )
    private val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "ico", "heic", "heif", "avif")
    private val videoExtensions = setOf("mp4", "m4v", "mov", "webm", "mkv", "3gp", "3g2", "ts", "mts", "m2ts")
    private val codeExtensions = setOf(
        "py", "pyw", "pyi", "pyx", "ipynb",
        "js", "mjs", "cjs", "ts", "tsx", "jsx", "json", "jsonc", "yaml", "yml", "toml",
        "sh", "zsh", "bash", "fish", "ksh", "html", "htm", "xhtml", "css", "scss", "sass", "less",
        "xml", "sql", "kt", "kts", "java", "c", "h", "cc", "cpp", "hpp", "cxx", "rs", "go", "rb",
        "php", "swift", "dart", "lua", "pl", "r", "m", "mm", "gradle", "properties", "vim",
        "graphql", "gql", "proto", "tf", "hcl", "njk", "ejs", "twig"
    )
    private val codeNames = setOf("makefile", "dockerfile", "cmakelists.txt", ".zshrc", ".bashrc", ".profile")
    private val knownBinaryExtensions = setOf(
        "pdf", "zip", "gz", "tgz", "bz2", "xz", "7z", "rar", "tar", "dmg", "pkg", "app", "exe", "dll", "so",
        "dylib", "bin", "class", "jar", "apk", "aab", "ipa", "o", "a", "obj", "pyc", "pyo", "woff", "woff2",
        "ttf", "otf", "eot", "mp3", "wav", "flac", "ogg", "opus", "aac", "m4a", "aiff", "wma", "psd", "ai",
        "sketch", "fig", "db", "sqlite", "sqlite3", "icns", "iso", "img", "vmdk", "vdi"
    )

    fun extensionOf(name: String): String {
        val idx = name.lastIndexOf('.')
        return if (idx <= 0 || idx == name.length - 1) "" else name.substring(idx + 1).lowercase(Locale.ROOT)
    }

    fun kindFor(name: String): FileKind {
        val lower = name.lowercase(Locale.ROOT)
        val ext = extensionOf(name)
        if (ext in imageExtensions) return FileKind.IMAGE
        if (ext in videoExtensions && lower != "typescript.ts") return FileKind.VIDEO
        if (ext in knownBinaryExtensions) return FileKind.UNKNOWN
        if (ext in textExtensions) return FileKind.TEXT
        if (lower in textExtensions) return FileKind.TEXT
        return FileKind.TEXT
    }

    fun isMarkdown(name: String): Boolean = extensionOf(name) in setOf("md", "markdown", "mdx", "mdown", "mkd")
    fun isPython(name: String): Boolean = extensionOf(name) in setOf("py", "pyw", "pyi")
    fun isCode(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return extensionOf(name) in codeExtensions || lower in codeNames
    }
}

/**
 * Blocking SFTP client. Every method must be called from a background thread and serialized by
 * the caller. Uses only SFTP protocol operations (never executes remote shell commands).
 */
class SftpClient(
    private val host: HostConfig,
    private val repository: AppRepository
) : Closeable {
    private var session: Session? = null
    private var sftp: ChannelSftp? = null

    val isConnected: Boolean
        get() = session?.isConnected == true && sftp?.isConnected == true

    @Throws(Exception::class)
    fun connect(onAuthMessage: (String) -> Unit = {}) {
        close()
        val s = openSshSession(host, repository, onAuthMessage)
        try {
            val ch = s.openChannel("sftp") as ChannelSftp
            ch.connect(15_000)
            session = s
            sftp = ch
        } catch (t: Throwable) {
            runCatching { s.disconnect() }
            throw t
        }
    }

    private fun ch(): ChannelSftp {
        val c = sftp
        if (c == null || !c.isConnected || session?.isConnected != true) throw SftpDisconnectedException()
        return c
    }

    fun homePath(): String {
        val c = ch()
        return try {
            normalizeRemotePath(c.realpath("."))
        } catch (_: Throwable) {
            try {
                normalizeRemotePath(c.pwd())
            } catch (_: Throwable) {
                "/"
            }
        }
    }

    fun list(path: String): List<RemoteEntry> {
        val c = ch()
        val dir = normalizeRemotePath(path)
        val vector = c.ls(dir)
        val entries = ArrayList<RemoteEntry>(vector.size)
        for (item in vector) {
            val entry = item as ChannelSftp.LsEntry
            val name = entry.filename
            if (name == "." || name == "..") continue
            val attrs = entry.attrs
            val full = joinRemote(dir, name)
            val symlink = attrs.isLink
            var isDirectory = attrs.isDir
            if (symlink && !isDirectory) {
                isDirectory = runCatching { c.stat(full).isDir }.getOrDefault(false)
            }
            entries.add(
                RemoteEntry(
                    name = name,
                    fullPath = full,
                    isDir = isDirectory,
                    isSymlink = symlink,
                    size = attrs.size,
                    modifiedMs = attrs.mTime.toLong() * 1000L
                )
            )
        }
        entries.sortWith(compareByDescending<RemoteEntry> { it.isDir }.thenBy { it.name.lowercase(Locale.ROOT) })
        return entries
    }

    fun exists(path: String): Boolean {
        val c = ch()
        return try {
            c.lstat(path)
            true
        } catch (e: SftpException) {
            if (e.id == ChannelSftp.SSH_FX_NO_SUCH_FILE) false else throw e
        }
    }

    fun readText(path: String): String {
        val s = AppLocale.strings
        val c = ch()
        val bytes = ByteArrayOutputStream()
        c.get(path).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (bytes.size() + n > MAX_TEXT_BYTES) {
                    throw TextTooLargeException(s.errTextTooLarge(MAX_TEXT_BYTES / 1_000_000.0))
                }
                bytes.write(buf, 0, n)
            }
        }
        var data = bytes.toByteArray()
        if (data.any { it == 0.toByte() }) throw NotTextFileException(s.errBinaryFile)
        if (data.size >= 3 && data[0] == 0xEF.toByte() && data[1] == 0xBB.toByte() && data[2] == 0xBF.toByte()) {
            data = data.copyOfRange(3, data.size)
        }
        val controls = data.count { b ->
            val v = b.toInt() and 0xFF
            v < 0x20 && v != 0x09 && v != 0x0A && v != 0x0D && v != 0x0C && v != 0x08
        }
        if (data.isNotEmpty() && controls.toDouble() / data.size > 0.02) {
            throw NotTextFileException(s.errBinaryFile)
        }
        val decoded = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(data)).toString()
        } catch (_: CharacterCodingException) {
            throw NotTextFileException(s.errNotUtf8)
        }
        return decoded.replace("\r\n", "\n").replace('\r', '\n')
    }

    /**
     * Atomically saves UTF-8 text. If [path] is a symbolic link, resolves its target first so the
     * symlink itself is preserved rather than replaced by a regular file.
     */
    fun saveText(path: String, text: String, allowOverwrite: Boolean = true) {
        val s = AppLocale.strings
        val c = ch()
        val normalized = normalizeRemotePath(path)
        val data = text.toByteArray(Charsets.UTF_8)

        val lstat = runCatching { c.lstat(normalized) }.getOrNull()
        val targetPath = if (lstat != null && lstat.isLink) {
            if (!allowOverwrite) throw RemoteFileExistsException(s.sftpMsgFileExists)
            val resolved = runCatching { normalizeRemotePath(c.realpath(normalized)) }.getOrNull()
            if (resolved != null && resolved != normalized) {
                resolved
            } else {
                // Could not resolve symlink target; write through the link directly to avoid replacing it.
                c.put(ByteArrayInputStream(data), normalized, ChannelSftp.OVERWRITE)
                return
            }
        } else {
            normalized
        }

        val dir = parentRemote(targetPath)
        val nonce = System.currentTimeMillis().toString(36) + Random.nextInt(0x1000, 0xFFFF).toString(16)
        val tmp = joinRemote(dir, ".moa-upload-$nonce.tmp")
        val backup = joinRemote(dir, ".moa-backup-$nonce.tmp")
        var originalPermissions: Int? = null
        val existed = exists(targetPath)
        if (existed && !allowOverwrite) {
            throw RemoteFileExistsException(s.sftpMsgFileExists)
        }
        if (existed) {
            originalPermissions = runCatching { c.stat(targetPath).permissions }.getOrNull()
        }
        try {
            c.put(ByteArrayInputStream(data), tmp, ChannelSftp.OVERWRITE)
        } catch (t: Throwable) {
            runCatching { c.rm(tmp) }
            throw t
        }
        try {
            if (existed) {
                c.rename(targetPath, backup)
                try {
                    c.rename(tmp, targetPath)
                } catch (t: Throwable) {
                    runCatching { c.rename(backup, targetPath) }
                    throw t
                }
                runCatching { c.rm(backup) }
            } else {
                c.rename(tmp, targetPath)
            }
            originalPermissions?.let { perms -> runCatching { c.chmod(perms, targetPath) } }
        } catch (t: Throwable) {
            runCatching { c.rm(tmp) }
            throw t
        }
    }

    fun rename(path: String, newName: String) {
        validateRemoteName(newName)
        val c = ch()
        val src = normalizeRemotePath(path)
        val dst = joinRemote(parentRemote(src), newName)
        if (src == dst) return
        if (exists(dst)) throw RemoteFileExistsException(AppLocale.strings.sftpMsgFileExists)
        c.rename(src, dst)
    }

    fun deleteRecursive(path: String) {
        val c = ch()
        val attrs = c.lstat(path)
        if (attrs.isDir && !attrs.isLink) {
            val children = c.ls(path)
            for (item in children) {
                val entry = item as ChannelSftp.LsEntry
                if (entry.filename == "." || entry.filename == "..") continue
                deleteRecursive(joinRemote(path, entry.filename))
            }
            c.rmdir(path)
        } else {
            c.rm(path)
        }
    }

    fun mkdir(path: String) {
        ch().mkdir(path)
    }

    fun createEmptyFile(path: String) {
        ch().put(ByteArrayInputStream(ByteArray(0)), path, ChannelSftp.OVERWRITE)
    }

    fun copyRecursive(source: String, destination: String, tempDir: File) {
        val c = ch()
        val attrs = c.stat(source)
        if (attrs.isDir) {
            c.mkdir(destination)
            val children = c.ls(source)
            for (item in children) {
                val entry = item as ChannelSftp.LsEntry
                if (entry.filename == "." || entry.filename == "..") continue
                copyRecursive(joinRemote(source, entry.filename), joinRemote(destination, entry.filename), tempDir)
            }
        } else {
            if (!tempDir.exists()) tempDir.mkdirs()
            val temp = File.createTempFile("moa-copy-", ".tmp", tempDir)
            try {
                c.get(source, temp.absolutePath)
                c.put(temp.absolutePath, destination, ChannelSftp.OVERWRITE)
                runCatching { c.chmod(attrs.permissions, destination) }
            } finally {
                temp.delete()
            }
        }
    }

    fun moveRecursive(source: String, destination: String, tempDir: File) {
        try {
            ch().rename(source, destination)
        } catch (_: SftpException) {
            copyRecursive(source, destination, tempDir)
            deleteRecursive(source)
        }
    }

    fun download(path: String, destination: File, onProgress: (Long, Long) -> Unit) {
        download(path, destination, onProgress) { false }
    }

    fun download(
        path: String,
        destination: File,
        onProgress: (Long, Long) -> Unit,
        shouldCancel: () -> Boolean
    ) {
        val c = ch()
        val total = runCatching { c.stat(path).size }.getOrDefault(0L)
        destination.parentFile?.mkdirs()
        val temp = File(destination.parentFile, destination.name + ".part")
        try {
            if (shouldCancel()) throw DownloadCancelledException()
            c.get(path).use { input ->
                FileOutputStream(temp).use { output ->
                    copyDownload(input, output, total, onProgress, shouldCancel)
                }
            }
            if (destination.exists()) destination.delete()
            if (!temp.renameTo(destination)) {
                temp.copyTo(destination, overwrite = true)
                temp.delete()
            }
        } catch (t: Throwable) {
            runCatching { temp.delete() }
            throw t
        }
    }

    fun downloadToStream(
        path: String,
        output: OutputStream,
        onProgress: (Long, Long) -> Unit,
        shouldCancel: () -> Boolean = { false }
    ) {
        val c = ch()
        val total = runCatching { c.stat(path).size }.getOrDefault(0L)
        if (shouldCancel()) throw DownloadCancelledException()
        c.get(path).use { input ->
            copyDownload(input, output, total, onProgress, shouldCancel)
        }
    }

    private fun copyDownload(
        input: InputStream,
        output: OutputStream,
        total: Long,
        onProgress: (Long, Long) -> Unit,
        shouldCancel: () -> Boolean
    ) {
        val buf = ByteArray(64 * 1024)
        var done = 0L
        var lastReport = 0L
        while (true) {
            if (shouldCancel()) throw DownloadCancelledException()
            val n = input.read(buf)
            if (n < 0) break
            output.write(buf, 0, n)
            done += n
            val now = System.currentTimeMillis()
            if (now - lastReport >= 80) {
                lastReport = now
                onProgress(done, total)
            }
        }
        output.flush()
        onProgress(done, if (total > 0) total else done)
    }

    fun upload(
        remotePath: String,
        input: InputStream,
        totalBytes: Long,
        onProgress: (Long, Long) -> Unit,
        shouldCancel: () -> Boolean = { false }
    ) {
        val c = ch()
        val normalized = normalizeRemotePath(remotePath)
        if (exists(normalized)) {
            throw RemoteFileExistsException(AppLocale.strings.errUploadExists)
        }
        val dir = parentRemote(normalized)
        val nonce = System.currentTimeMillis().toString(36) + Random.nextInt(0x1000, 0xFFFF).toString(16)
        val tmp = joinRemote(dir, ".moa-upload-$nonce.tmp")
        var uploaded = 0L
        var lastReport = 0L
        val monitor = object : SftpProgressMonitor {
            override fun init(op: Int, src: String?, dest: String?, max: Long) = Unit
            override fun count(count: Long): Boolean {
                if (shouldCancel()) return false
                uploaded = count
                val now = System.currentTimeMillis()
                if (now - lastReport >= 80) {
                    lastReport = now
                    onProgress(count, totalBytes)
                }
                return true
            }
            override fun end() = Unit
        }
        try {
            input.use { source ->
                c.put(source, tmp, monitor, ChannelSftp.OVERWRITE)
            }
            if (shouldCancel()) throw DownloadCancelledException()
            onProgress(uploaded, totalBytes)
            c.rename(tmp, normalized)
            runCatching { c.chmod(420, normalized) }
        } catch (t: Throwable) {
            runCatching { c.rm(tmp) }
            throw t
        }
    }

    override fun close() {
        runCatching { sftp?.disconnect() }
        runCatching { session?.disconnect() }
        sftp = null
        session = null
    }

    companion object {
        const val MAX_TEXT_BYTES = 1_500_000
    }
}
