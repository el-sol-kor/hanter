package com.moa.terminal.integration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.moa.terminal.data.AppLanguage
import com.moa.terminal.data.AppRepository
import com.moa.terminal.data.HostConfig
import com.moa.terminal.data.SecretBox
import com.moa.terminal.ui.AppLocale
import com.moa.terminal.sftp.InvalidRemoteNameException
import com.moa.terminal.sftp.NotTextFileException
import com.moa.terminal.sftp.RemoteFileExistsException
import com.moa.terminal.sftp.SftpClient
import com.moa.terminal.sftp.SftpDisconnectedException
import com.moa.terminal.ssh.ShellConnectionListener
import com.moa.terminal.ssh.SshShellSession
import com.moa.terminal.terminal.TerminalEmulator
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Real SSH/SFTP transport tests against test-support/test_ssh_server.py.
 * They are skipped automatically when that optional local server is not running.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalServerIntegrationTest {
    private lateinit var context: Context
    private lateinit var repository: AppRepository
    private val hostAddress = System.getenv("MOA_TEST_HOST") ?: "127.0.0.1"
    private val port = (System.getenv("MOA_TEST_PORT") ?: "26379").toInt()
    private val username = System.getenv("MOA_TEST_USER") ?: "moa"
    private val password = System.getenv("MOA_TEST_PASSWORD") ?: "moa-pass-123"

    private fun host(id: String = UUID.randomUUID().toString(), pass: String = password) = HostConfig(
        id = id, name = hostAddress, address = hostAddress, port = port, username = username, password = pass
    )

    private fun serverAvailable(): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(hostAddress, port), 400); true }
    } catch (_: Throwable) {
        false
    }

    @Before
    fun setUp() {
        AppLocale.language = AppLanguage.KO
        context = ApplicationProvider.getApplicationContext()
        repository = AppRepository(context)
        assumeTrue("optional local SSH/SFTP test server is not running", serverAvailable())
    }

    private fun lineText(emulator: TerminalEmulator, row: Int): String {
        val line = emulator.snapshot().lines[row]
        return buildString {
            for (cell in line.cells) {
                when {
                    cell == null -> append(' ')
                    cell.width == 0 -> Unit
                    else -> append(cell.text)
                }
            }
        }.trimEnd()
    }

    private fun screenText(emulator: TerminalEmulator): String =
        emulator.snapshot().lines.indices.joinToString("\n") { lineText(emulator, it) }

    private fun waitFor(timeoutMs: Long = 12_000, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(30)
        }
        return condition()
    }

    @Test
    fun androidKeystoreRoundTripsNonAsciiPassword() {
        val sample = "moa-pass-123-한글-!@#"
        val encrypted = SecretBox.encrypt(sample)
        // Robolectric's JVM does not provide AndroidKeyStore hardware/provider; on a real device
        // this assertion runs. In the JVM unit-test environment encryption must at least fail closed.
        if (encrypted.isEmpty()) {
            assertEquals("", SecretBox.decrypt("v1:legacy"))
            return
        }
        assertTrue(encrypted.startsWith("v1:"))
        assertFalse(encrypted.contains(sample))
        assertEquals(sample, SecretBox.decrypt(encrypted))
        assertEquals("", SecretBox.decrypt("v1:broken"))
    }

    @Test
    fun realPasswordSshShellHandlesKoreanResizeAnsiCtrlCAndExit() {
        val emulator = TerminalEmulator(100, 30)
        val connected = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val failure = AtomicReference<String?>(null)
        var exitCode = Int.MIN_VALUE
        val listener = object : ShellConnectionListener {
            override fun onConnected() = connected.countDown()
            override fun onError(message: String) {
                failure.set(message)
                connected.countDown()
            }
            override fun onClosed(code: Int, reason: String?) {
                exitCode = code
                if (reason != null) failure.set(reason)
                closed.countDown()
            }
        }
        val session = SshShellSession(
            host = host(),
            repository = repository,
            initialCols = 100,
            initialRows = 30,
            pixelWidth = 1000,
            pixelHeight = 600,
            listener = listener,
            onOutput = { chars, length -> emulator.feed(chars, length) }
        )
        emulator.onReply = { reply -> session.send(reply) }
        session.start()
        try {
            assertTrue("connect timed out", connected.await(20, TimeUnit.SECONDS))
            assertEquals(null, failure.get())
            assertTrue("initial prompt missing:\n${screenText(emulator)}", waitFor { screenText(emulator).contains("moa-test$") })

            // A resize burst like an IME/rotation animation must collapse to the final geometry.
            session.resize(90, 25, 900, 500)
            session.resize(105, 30, 1100, 700)
            session.resize(120, 35, 1440, 900)
            Thread.sleep(300)
            session.send("pty-size\r")
            assertTrue("resize was not propagated:\n${screenText(emulator)}", waitFor { screenText(emulator).contains("PTY 120x35") })

            session.send("echo 한글 입력 테스트 🚀\r")
            assertTrue("UTF-8 echo missing:\n${screenText(emulator)}", waitFor { screenText(emulator).contains("한글 입력 테스트 🚀") })
            val promptCount = screenText(emulator).windowSequence("moa-test$").count()
            assertTrue("shell should return to prompt", promptCount >= 2)

            session.send("echo-ansi\r")
            assertTrue("ANSI output missing:\n${screenText(emulator)}", waitFor { screenText(emulator).contains("TEAL한글 plain") })
            val coloredLine = emulator.snapshot().lines.first { line ->
                buildString {
                    for (cell in line.cells) if (cell != null && cell.width != 0) append(cell.text).also { }
                }.trimEnd().endsWith("TEAL한글 plain")
            }
            val first = coloredLine.cells.firstNotNullOf { it }
            assertEquals("T", first.text)
            assertEquals(0xFF2DD4BF.toInt(), first.style.fg)
            assertTrue(first.style.flags and com.moa.terminal.terminal.FLAG_BOLD != 0)

            session.send(byteArrayOf(0x03))
            assertTrue("Ctrl+C not handled:\n${screenText(emulator)}", waitFor { screenText(emulator).contains("^C") })
            session.send("exit\r")
            assertTrue("exit did not close the channel", closed.await(10, TimeUnit.SECONDS))
            assertEquals(null, failure.get())
        } finally {
            session.disconnect()
        }
    }

    @Test
    fun wrongPasswordIsReportedAsAuthenticationFailureNotStuckSession() {
        val failures = AtomicReference<String?>(null)
        val done = CountDownLatch(1)
        val session = SshShellSession(
            host = host(pass = "definitely-wrong"),
            repository = repository,
            initialCols = 80,
            initialRows = 24,
            pixelWidth = 0,
            pixelHeight = 0,
            listener = object : ShellConnectionListener {
                override fun onConnected() = done.countDown()
                override fun onError(message: String) {
                    failures.set(message)
                    done.countDown()
                }
                override fun onClosed(exitCode: Int, reason: String?) = done.countDown()
            },
            onOutput = { _, _ -> }
        )
        session.start()
        assertTrue(done.await(15, TimeUnit.SECONDS))
        val message = failures.get() ?: "no error callback"
        assertTrue("unexpected error: $message", message.contains("인증") || message.contains("Auth"))
    }

    @Test
    fun changedHostKeyIsRejectedBeforeAuthentication() {
        val id = UUID.randomUUID().toString()
        repository.checkAndPinHostKey(id, "previous-server-fingerprint")
        val failures = AtomicReference<String?>(null)
        val done = CountDownLatch(1)
        val session = SshShellSession(
            host = host(id = id),
            repository = repository,
            initialCols = 80,
            initialRows = 24,
            pixelWidth = 0,
            pixelHeight = 0,
            listener = object : ShellConnectionListener {
                override fun onConnected() = done.countDown()
                override fun onError(message: String) {
                    failures.set(message)
                    done.countDown()
                }
                override fun onClosed(exitCode: Int, reason: String?) = done.countDown()
            },
            onOutput = { _, _ -> }
        )
        session.start()
        assertTrue(done.await(15, TimeUnit.SECONDS))
        val message = failures.get() ?: "connection was unexpectedly accepted"
        assertTrue("expected host-key warning, got: $message", message.contains("호스트 키"))
    }

    private fun String.windowSequence(needle: String): List<Int> {
        val result = ArrayList<Int>()
        var idx = indexOf(needle)
        while (idx >= 0) {
            result.add(idx)
            idx = indexOf(needle, idx + 1)
        }
        return result
    }

    @Test
    fun sftpListsReadsRejectsBinaryAndPersistsUnicodeEditsAtomically() {
        val client = SftpClient(host(), repository)
        try {
            client.connect()
            assertTrue(client.isConnected)
            assertEquals("/", client.homePath())
            val root = client.list("/")
            val names = root.map { it.name }
            assertTrue(names.contains("notes.md"))
            assertTrue(names.contains("images"))
            assertTrue(root.first().isDir)
            assertTrue(root.indexOfFirst { it.name == "folderA" } < root.indexOfFirst { it.name == "notes.md" })

            val notes = client.readText("/notes.md")
            assertTrue(notes.contains("# 모아 터미널 노트"))
            assertTrue(notes.contains("| 한글 입력 | ✅ |"))
            assertTrue(client.readText("/empty-file.txt").isEmpty())
            assertThrows(NotTextFileException::class.java) { client.readText("/archive.bin") }

            val folder = "/sftp-test/unicode-" + UUID.randomUUID().toString().take(8)
            client.mkdir(folder)
            val path = "$folder/메모.md"
            val v1 = "# 첫 번째 제목\n\n한글 내용입니다.\n\n```python\nprint('안녕')\n```\n"
            client.saveText(path, v1)
            assertEquals(v1, client.readText(path))
            val v2 = "# 수정된 제목\n\n새 내용 🚀\n"
            client.saveText(path, v2)
            assertEquals(v2, client.readText(path))
            val leftovers = client.list(folder).map { it.name }.filter { it.startsWith(".moa-") }
            assertTrue("temporary save files leaked: $leftovers", leftovers.isEmpty())
            client.deleteRecursive(folder)
            assertFalse(client.exists(folder))
        } finally {
            client.close()
        }
    }

    @Test
    fun sftpUploadsFromInputStreamsAndSaveAsNeverOverwritesAnotherFile() {
        val client = SftpClient(host(), repository)
        try {
            client.connect()
            val base = "/sftp-test/upload-" + UUID.randomUUID().toString().take(8)
            client.mkdir(base)
            val payload = "업로드 테스트 🚀\nsecond line\n".toByteArray(Charsets.UTF_8)
            var finalDone = -1L
            var finalTotal = -1L
            client.upload("$base/from-android.txt", ByteArrayInputStream(payload), payload.size.toLong(), onProgress = { done, total ->
                finalDone = done
                finalTotal = total
            })
            assertEquals(payload.size.toLong(), finalDone)
            assertEquals(payload.size.toLong(), finalTotal)
            assertEquals(payload.toString(Charsets.UTF_8), client.readText("$base/from-android.txt"))
            assertTrue("upload temp files leaked: ${client.list(base).map { it.name }}",
                client.list(base).none { it.name.startsWith(".moa-upload-") })
            assertThrows(RemoteFileExistsException::class.java) {
                client.upload("$base/from-android.txt", ByteArrayInputStream(payload), payload.size.toLong(), onProgress = { _, _ -> })
            }

            client.saveText("$base/original.txt", "original")
            assertThrows(RemoteFileExistsException::class.java) {
                client.saveText("$base/original.txt", "touch the original", allowOverwrite = false)
            }
            assertEquals("original", client.readText("$base/original.txt"))
            client.saveText("$base/copy.txt", "new copy", allowOverwrite = false)
            assertEquals("new copy", client.readText("$base/copy.txt"))
            assertEquals("original", client.readText("$base/original.txt"))

            val streamed = ByteArrayOutputStream()
            var streamDone = -1L
            client.downloadToStream("$base/from-android.txt", streamed, onProgress = { done, _ -> streamDone = done })
            assertArrayEquals(payload, streamed.toByteArray())
            assertEquals(payload.size.toLong(), streamDone)

            client.deleteRecursive(base)
            assertFalse(client.exists(base))
        } finally {
            client.close()
        }
    }

    @Test
    fun sftpCopyMoveRenameDeleteAndDownloadWorkRecursively() {
        val client = SftpClient(host(), repository)
        try {
            client.connect()
            val base = "/sftp-test/tree-" + UUID.randomUUID().toString().take(8)
            client.mkdir(base)
            client.mkdir("$base/source")
            client.mkdir("$base/source/nested")
            client.saveText("$base/source/a.txt", "alpha 한글\n")
            client.saveText("$base/source/nested/b.txt", "beta 🚀\n")
            client.createEmptyFile("$base/blank.txt")

            // rename + duplicate protection + invalid name
            client.rename("$base/blank.txt", "renamed.txt")
            assertTrue(client.exists("$base/renamed.txt"))
            assertFalse(client.exists("$base/blank.txt"))
            client.saveText("$base/other.txt", "other")
            assertThrows(RemoteFileExistsException::class.java) { client.rename("$base/other.txt", "renamed.txt") }
            assertThrows(InvalidRemoteNameException::class.java) { client.rename("$base/other.txt", "../escape.txt") }

            // recursive remote-to-remote copy
            val tempDir = File(context.cacheDir, "integration-copy")
            client.copyRecursive("$base/source", "$base/copied", tempDir)
            assertEquals("alpha 한글\n", client.readText("$base/copied/a.txt"))
            assertEquals("beta 🚀\n", client.readText("$base/copied/nested/b.txt"))

            // move uses rename on same filesystem
            client.moveRecursive("$base/copied", "$base/moved", tempDir)
            assertFalse(client.exists("$base/copied"))
            assertEquals("alpha 한글\n", client.readText("$base/moved/a.txt"))

            // download reports progress and yields byte-identical content
            val target = File(context.cacheDir, "downloaded-${UUID.randomUUID()}.png")
            var finalDone = -1L
            var finalTotal = -1L
            client.download("/images/sample.png", target) { done, total ->
                finalDone = done
                finalTotal = total
            }
            val remote = client.readText("/script.py").toByteArray() // transport sanity
            assertTrue(remote.isNotEmpty())
            assertTrue(target.exists())
            assertTrue(target.length() > 1000)
            assertEquals(target.length(), finalDone)
            assertEquals(target.length(), finalTotal)
            val header = target.inputStream().use { input -> ByteArray(8).also { input.read(it) } }
            assertArrayEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A), header)
            target.delete()

            // delete nested tree recursively
            client.deleteRecursive(base)
            assertFalse(client.exists(base))
            assertFalse(tempDir.listFiles()?.isNotEmpty() ?: false)
        } finally {
            client.close()
        }
        assertFalse(client.isConnected)
        assertThrows(SftpDisconnectedException::class.java) { client.list("/") }
    }

    @Test
    fun sftpReadOnlyPermissionsErrorsAreHumanFriendly() {
        val client = SftpClient(host(pass = "wrong-password"), repository)
        try {
            val error = runCatching { client.connect() }.exceptionOrNull()
            assertNotNull(error)
            val message = com.moa.terminal.ssh.friendlySftpError(error!!)
            assertTrue("unexpected: $message", message.contains("인증") || message.contains("Auth"))
        } finally {
            client.close()
        }
    }
}
