package com.moa.terminal.sftp

import com.moa.terminal.ui.AppStrings
import java.util.Locale

/**
 * SFTP browser ordering. The default is the newest modification time first, independent of
 * whether an item is a file or a directory. Other choices keep directories grouped first where
 * that is the familiar file-manager convention.
 */
enum class SftpSort(val label: String) {
    MODIFIED_NEWEST("최근 수정순"),
    MODIFIED_OLDEST("오래된 수정순"),
    NAME_ASC("이름 A→Z"),
    NAME_DESC("이름 Z→A");

    fun localizedLabel(strings: AppStrings): String = when (this) {
        MODIFIED_NEWEST -> strings.sftpSortNewest
        MODIFIED_OLDEST -> strings.sftpSortOldest
        NAME_ASC -> strings.sftpSortNameAsc
        NAME_DESC -> strings.sftpSortNameDesc
    }

    fun next(): SftpSort {
        val all = values()
        return all[(ordinal + 1) % all.size]
    }

    fun sort(entries: List<RemoteEntry>): List<RemoteEntry> = when (this) {
        MODIFIED_NEWEST -> entries.sortedWith(
            compareByDescending<RemoteEntry> { it.modifiedMs }
                .thenByDescending { it.isDir }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
        MODIFIED_OLDEST -> entries.sortedWith(
            compareBy<RemoteEntry> { it.modifiedMs }
                .thenByDescending { it.isDir }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
        NAME_ASC -> entries.sortedWith(
            compareByDescending<RemoteEntry> { it.isDir }
                .thenBy { it.name.lowercase(Locale.ROOT) }
                .thenBy { it.name }
        )
        NAME_DESC -> entries.sortedWith(
            compareByDescending<RemoteEntry> { it.isDir }
                .thenByDescending { it.name.lowercase(Locale.ROOT) }
                .thenByDescending { it.name }
        )
    }

    companion object {
        val default: SftpSort = MODIFIED_NEWEST
    }
}
