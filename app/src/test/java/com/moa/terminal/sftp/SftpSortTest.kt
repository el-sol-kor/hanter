package com.moa.terminal.sftp

import org.junit.Assert.assertEquals
import org.junit.Test

class SftpSortTest {
    private fun entry(name: String, dir: Boolean = false, modifiedMs: Long) = RemoteEntry(
        name = name,
        fullPath = "/$name",
        isDir = dir,
        isSymlink = false,
        size = if (dir) 0 else 10,
        modifiedMs = modifiedMs
    )

    private val entries = listOf(
        entry("zeta.txt", modifiedMs = 1_000),
        entry("folder-old", dir = true, modifiedMs = 2_000),
        entry("alpha.txt", modifiedMs = 5_000),
        entry("middle.txt", modifiedMs = 3_000)
    )

    @Test
    fun defaultPutsNewestModifiedItemFirstRegardlessOfType() {
        assertEquals(SftpSort.MODIFIED_NEWEST, SftpSort.default)
        assertEquals(
            listOf("alpha.txt", "middle.txt", "folder-old", "zeta.txt"),
            SftpSort.default.sort(entries).map { it.name }
        )
    }

    @Test
    fun oldestModifiedModeIsTheAscendingMirror() {
        assertEquals(
            listOf("zeta.txt", "folder-old", "middle.txt", "alpha.txt"),
            SftpSort.MODIFIED_OLDEST.sort(entries).map { it.name }
        )
    }

    @Test
    fun modifiedTiePutsDirectoryFirstThenUsesCaseInsensitiveName() {
        val tied = listOf(
            entry("b.txt", modifiedMs = 9_000),
            entry("A.txt", modifiedMs = 9_000),
            entry("docs", dir = true, modifiedMs = 9_000)
        )
        assertEquals(listOf("docs", "A.txt", "b.txt"), SftpSort.MODIFIED_NEWEST.sort(tied).map { it.name })
    }

    @Test
    fun nameModesKeepDirectoriesFirstAndIgnoreCaseForAlphabeticalOrder() {
        val named = entries + entry("Beta", dir = true, modifiedMs = 100)
        assertEquals(
            listOf("Beta", "folder-old", "alpha.txt", "middle.txt", "zeta.txt"),
            SftpSort.NAME_ASC.sort(named).map { it.name }
        )
        assertEquals(
            listOf("folder-old", "Beta", "zeta.txt", "middle.txt", "alpha.txt"),
            SftpSort.NAME_DESC.sort(named).map { it.name }
        )
    }

    @Test
    fun nextCyclesThroughEveryChoiceAndReturnsToDefault() {
        assertEquals(SftpSort.MODIFIED_OLDEST, SftpSort.default.next())
        assertEquals(SftpSort.NAME_ASC, SftpSort.MODIFIED_OLDEST.next())
        assertEquals(SftpSort.NAME_DESC, SftpSort.NAME_ASC.next())
        assertEquals(SftpSort.MODIFIED_NEWEST, SftpSort.NAME_DESC.next())
    }
}
