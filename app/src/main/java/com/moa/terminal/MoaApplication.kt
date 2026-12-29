package com.moa.terminal

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import java.io.File

/**
 * Owns the interactive workspace for the whole process.
 *
 * A foreground service keeps the process alive, but Android may still destroy the stopped
 * Activity. An Activity-scoped ViewModel then lost every tab/terminal while the SSH sockets were
 * still alive. Keeping the ViewModel here lets a new Activity (launcher, notification, recents)
 * attach to the exact same tabs and terminal emulators.
 */
class MoaApplication : Application() {
    val workspaceViewModel: MoaViewModel by lazy(LazyThreadSafetyMode.NONE) {
        ViewModelProvider.AndroidViewModelFactory.getInstance(this).create(MoaViewModel::class.java)
    }

    override fun onCreate() {
        super.onCreate()
        AgentNotificationCenter.ensureChannel(this)
        // Clean up any leftover preview cache files from previously terminated sessions.
        Thread({
            runCatching {
                val previewDir = File(cacheDir, "previews")
                if (previewDir.exists()) previewDir.deleteRecursively()
            }
        }, "hanter-cache-cleanup").apply { isDaemon = true; start() }
    }
}
