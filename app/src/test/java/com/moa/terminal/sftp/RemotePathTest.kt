package com.moa.terminal.sftp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RemotePathTest {
    @Test
    fun normalizeResolvesDotSegmentsAndKeepsRoot() {
        assertEquals("/Users/moa/Projects", normalizeRemotePath("/Users/moa/./work/../Projects/"))
        assertEquals("/", normalizeRemotePath("/../../.."))
        assertEquals("/etc/hosts", normalizeRemotePath("etc/hosts"))
    }

    @Test
    fun joinAndParentHandleRoot() {
        assertEquals("/notes.md", joinRemote("/", "notes.md"))
        assertEquals("/Users/moa/notes.md", joinRemote("/Users/moa/", "notes.md"))
        assertEquals("/Users/moa", parentRemote("/Users/moa/notes.md"))
        assertEquals("/", parentRemote("/notes.md"))
        assertEquals("/", parentRemote("/"))
    }

    @Test
    fun validationRejectsTraversalAndSeparators() {
        validateRemoteName("한글 문서.md")
        validateRemoteName(".env")
        for (bad in listOf("", ".", "..", "a/b", "nul\u0000name")) {
            assertThrows(InvalidRemoteNameException::class.java) { validateRemoteName(bad) }
        }
    }

    @Test
    fun fileKindsRouteToTextImageVideoAndUnsupportedBinary() {
        assertEquals(FileKind.TEXT, RemoteFileKinds.kindFor("README.md"))
        assertEquals(FileKind.TEXT, RemoteFileKinds.kindFor("train.py"))
        assertEquals(FileKind.IMAGE, RemoteFileKinds.kindFor("photo.JPG"))
        assertEquals(FileKind.VIDEO, RemoteFileKinds.kindFor("demo.mp4"))
        assertEquals(FileKind.UNKNOWN, RemoteFileKinds.kindFor("archive.zip"))
        assertTrue(RemoteFileKinds.isMarkdown("notes.md"))
        assertTrue(RemoteFileKinds.isMarkdown("README.MARKDOWN"))
        assertFalse(RemoteFileKinds.isMarkdown("main.py"))
        assertTrue(RemoteFileKinds.isPython("main.py"))
        assertTrue(RemoteFileKinds.isPython("types.pyi"))
    }
}
