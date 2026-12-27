package com.moa.terminal

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContent
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moa.terminal.ui.AddTabDialog
import com.moa.terminal.ui.EditorScreen
import com.moa.terminal.ui.ImageViewerScreen
import com.moa.terminal.ui.LocalStrings
import com.moa.terminal.ui.MoaBg
import com.moa.terminal.ui.MoaMuted
import com.moa.terminal.ui.MoaSurfaceHigh
import com.moa.terminal.ui.MoaTealBright
import com.moa.terminal.ui.MoaText
import com.moa.terminal.ui.RenameTabDialog
import com.moa.terminal.ui.SftpScreen
import com.moa.terminal.ui.TerminalScreen
import com.moa.terminal.ui.TerminalTabDragState
import com.moa.terminal.ui.VideoPlayerScreen
import com.moa.terminal.ui.WorkspaceHomeScreen
import com.moa.terminal.ui.WorkspaceTabDragOverlay
import com.moa.terminal.ui.WorkspaceTopBar
import com.moa.terminal.ui.stringsFor

@Composable
fun MoaApp(vm: MoaViewModel = viewModel()) {
    val snackbarHostState = remember { SnackbarHostState() }
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val strings = stringsFor(vm.resolvedLanguage)

    LaunchedEffect(Unit) {
        vm.events.collect { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message = message, withDismissAction = true)
        }
    }

    CompositionLocalProvider(LocalStrings provides strings) {
        Box(Modifier.fillMaxSize().background(MoaBg)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MoaBg)
                    .windowInsetsPadding(WindowInsets.safeContent)
            ) {
                when (val overlay = vm.overlay) {
                    null -> MainWorkspace(vm, imeVisible)
                    is Overlay.Editor -> EditorScreen(vm)
                    is Overlay.Image -> ImageViewerScreen(vm, overlay)
                    is Overlay.Video -> VideoPlayerScreen(vm, overlay)
                }
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 10.dp)
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = RoundedCornerShape(15.dp),
                    containerColor = MoaSurfaceHigh,
                    contentColor = MoaText,
                    actionColor = MoaTealBright,
                    dismissActionContentColor = MoaMuted,
                    modifier = Modifier.padding(0.dp)
                )
            }
        }
    }
}

@Composable
private fun MainWorkspace(vm: MoaViewModel, imeVisible: Boolean) {
    val drag = remember { TerminalTabDragState() }
    val context = LocalContext.current
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    var askedNotificationPermission by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(vm.workspaceTabs.isNotEmpty()) {
        if (vm.workspaceTabs.isNotEmpty() && !askedNotificationPermission &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askedNotificationPermission = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    var addTabOpen by remember { mutableStateOf(false) }
    var renameTargetId by remember { mutableStateOf<String?>(null) }
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize().onGloballyPositioned { drag.containerOrigin = it.positionInWindow() }) {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.height(with(density) { topBarHeightPx.toDp() }))
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val wide = maxWidth >= 840.dp
                when (val active = vm.activeWorkspaceTab) {
                    null -> WorkspaceHomeScreen(vm)
                    is TerminalSession -> TerminalScreen(vm, wide, imeVisible)
                    is SftpTab -> SftpScreen(vm, wide)
                }
            }
        }
        Popup(
            alignment = Alignment.TopStart,
            offset = IntOffset.Zero,
            properties = PopupProperties(focusable = false, dismissOnClickOutside = false, dismissOnBackPress = false)
        ) {
            Box(Modifier.fillMaxWidth().onSizeChanged { topBarHeightPx = it.height }) {
                WorkspaceTopBar(
                    vm,
                    drag,
                    onAddTab = { addTabOpen = true },
                    onRenameTab = { renameTargetId = it.id }
                )
            }
        }
        if (drag.dragging) {
            WorkspaceTabDragOverlay(drag, vm.workspaceTabs.firstOrNull { it.id == drag.draggedId })
        }
        if (addTabOpen) AddTabDialog(vm, onDismiss = { addTabOpen = false })
        val renameTarget = renameTargetId?.let { id -> vm.workspaceTabs.firstOrNull { it.id == id } }
        if (renameTarget != null) {
            RenameTabDialog(
                initialTitle = renameTarget.title,
                onDismiss = { renameTargetId = null },
                onConfirm = { newTitle ->
                    vm.renameWorkspaceTab(renameTarget, newTitle)
                    renameTargetId = null
                }
            )
        }
    }
}
