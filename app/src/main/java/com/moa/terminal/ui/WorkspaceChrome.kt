package com.moa.terminal.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.moa.terminal.MoaViewModel
import com.moa.terminal.SftpTab
import com.moa.terminal.TabConnectionState
import com.moa.terminal.TerminalSession
import com.moa.terminal.WorkspaceTab
import com.moa.terminal.data.HostConfig
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt

/**
 * New top workspace chrome: ~/ at the far left opens the combined snippets+hosts home,
 * all live tabs (SSH terminals and SFTP) expand in the middle, and + is pinned to the right.
 */
@Composable
internal fun WorkspaceTopBar(
    vm: MoaViewModel,
    drag: TerminalTabDragState,
    onAddTab: () -> Unit,
    onRenameTab: (WorkspaceTab) -> Unit
) {
    val s = LocalStrings.current
    val revision = vm.tabOrderRevision
    val tabs = vm.workspaceTabs.toList()
    LaunchedEffect(tabs.map { it.id }) { drag.retainTabBounds(tabs.map { it.id }.toSet()) }
    Surface(color = MoaPanel, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .semantics { contentDescription = s.workspaceHomeCd }
                        .clickable { vm.goHome() }
                ) {
                    BrandMark(32.dp)
                }
                key(revision) {
                    WorkspaceTabStrip(
                        tabs = tabs,
                        activeId = vm.activeTabId,
                        drag = drag,
                        onSelect = { vm.selectTab(it) },
                        onClose = { vm.closeWorkspaceTab(it) },
                        onMove = { id, index -> vm.moveTab(id, index) },
                        onRename = onRenameTab,
                        modifier = Modifier.weight(1f).padding(horizontal = 2.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MoaTealDark)
                        .semantics { contentDescription = s.addTabTitle }
                        .clickable(onClick = onAddTab)
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, tint = MoaTealBright, modifier = Modifier.size(20.dp).align(Alignment.Center))
                }
            }
            HorizontalDivider(color = MoaBorder, thickness = 1.dp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkspaceTabStrip(
    tabs: List<WorkspaceTab>,
    activeId: String?,
    drag: TerminalTabDragState,
    onSelect: (String) -> Unit,
    onClose: (WorkspaceTab) -> Unit,
    onMove: (String, Int) -> Unit,
    onRename: (WorkspaceTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestTabs by rememberUpdatedState(tabs)
    val latestOnClose by rememberUpdatedState(onClose)
    val latestOnMove by rememberUpdatedState(onMove)
    val latestOnRename by rememberUpdatedState(onRename)
    val haptic = LocalHapticFeedback.current
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        tabs.forEach { tab ->
            key(tab.id) {
                val selected = tab.id == activeId
                val isDragged = drag.draggedId == tab.id
                val isDropTarget = drag.hoverTargetId == tab.id
                val coordsRef = remember(tab.id) { arrayOfNulls<LayoutCoordinates>(1) }
                val accent = workspaceTabAccent(tab)
                val alertPending = (tab as? TerminalSession)?.agentAlertPending == true
                val alertPulse = remember(tab.id) { Animatable(0f) }
                LaunchedEffect(tab.id, alertPending) {
                    alertPulse.snapTo(0f)
                    if (!alertPending) return@LaunchedEffect
                    while (isActive) {
                        alertPulse.animateTo(
                            1f,
                            animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing)
                        )
                        alertPulse.animateTo(
                            0f,
                            animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing)
                        )
                    }
                }
                val alertLevel = if (alertPending) alertPulse.value else 0f
                val baseColor = when {
                    isDropTarget -> MoaTeal.copy(alpha = 0.18f)
                    selected -> MoaSurfaceHigh
                    else -> MoaSurface
                }
                val baseBorderColor = when {
                    isDropTarget -> MoaTealBright
                    selected -> accent.copy(alpha = 0.85f)
                    else -> MoaBorder
                }
                val tabColor = if (alertPending && !isDropTarget) {
                    lerp(baseColor, MoaTeal, 0.10f * alertLevel)
                } else {
                    baseColor
                }
                val tabBorderColor = if (alertPending && !isDropTarget) {
                    lerp(baseBorderColor, MoaTealBright, 0.65f * alertLevel)
                } else {
                    baseBorderColor
                }
                Surface(
                    modifier = Modifier
                        .height(32.dp)
                        .onGloballyPositioned { coordinates ->
                            coordsRef[0] = coordinates
                            drag.updateTabBounds(tab.id, coordinates.boundsInWindow())
                        }
                        .graphicsLayer { alpha = if (isDragged) 0.22f else 1f }
                        .zIndex(if (isDropTarget) 1f else 0f)
                        .clip(RoundedCornerShape(10.dp))
                        .pointerInput(tab.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { local ->
                                    val bounds = drag.tabBounds[tab.id]
                                    if (bounds != null) {
                                        val finger = coordsRef[0]?.localToWindow(local) ?: bounds.center
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        drag.begin(tab.id, finger)
                                    }
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    drag.drag(dragAmount)
                                },
                                onDragEnd = {
                                    val id = drag.draggedId
                                    val delete = drag.overTrash
                                    val rename = drag.overRename
                                    val targetId = drag.hoverTargetId
                                    drag.reset()
                                    if (id != null) {
                                        if (delete) {
                                            latestTabs.firstOrNull { it.id == id }?.let { latestOnClose(it) }
                                        } else if (rename) {
                                            latestTabs.firstOrNull { it.id == id }?.let { latestOnRename(it) }
                                        } else if (targetId != null) {
                                            val targetIndex = latestTabs.indexOfFirst { it.id == targetId }
                                            if (targetIndex >= 0) latestOnMove(id, targetIndex)
                                        }
                                    }
                                },
                                onDragCancel = { drag.reset() }
                            )
                        }
                        .clickable { if (!drag.dragging) onSelect(tab.id) }
                        .testTag("workspace-tab-${tab.id}"),
                    shape = RoundedCornerShape(10.dp),
                    color = tabColor,
                    border = BorderStroke(if (isDropTarget) 2.dp else 1.dp, tabBorderColor)
                ) {
                    Row(Modifier.padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            tab.title,
                            color = if (selected) MoaText else MoaMuted,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            fontFamily = if (tab is SftpTab) FontFamily.Monospace else FontFamily.Default,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 140.dp)
                        )
                        if ((tab is TerminalSession && tab.state == TabConnectionState.CONNECTING) ||
                            (tab is SftpTab && (tab.controller.loading || tab.controller.busyText != null))
                        ) {
                            Spacer(Modifier.width(4.dp))
                            CircularProgressIndicator(modifier = Modifier.size(10.dp), color = MoaAmber, strokeWidth = 1.5.dp)
                        }
                    }
                }
            }
        }
    }
}

private fun workspaceTabAccent(tab: WorkspaceTab): Color = when (tab) {
    is TerminalSession -> when (tab.state) {
        TabConnectionState.CONNECTED -> MoaTeal
        TabConnectionState.CONNECTING -> MoaAmber
        TabConnectionState.ERROR -> MoaDanger
    }
    is SftpTab -> when {
        tab.controller.error != null -> MoaDanger
        tab.controller.connected -> MoaTeal
        tab.controller.loading || tab.controller.busyText != null -> MoaAmber
        else -> MoaFaint
    }
}

/** One-screen home opened by the ~/ button: snippets and host settings are both present. */
@Composable
fun WorkspaceHomeScreen(vm: MoaViewModel) {
    BoxWithConstraints(Modifier.fillMaxSize().background(MoaBg)) {
        val sideBySide = maxWidth >= 840.dp
        if (sideBySide) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxHeight().weight(1f)) { SnippetsScreen(vm, wide = true) }
                Box(Modifier.width(1.dp).fillMaxHeight().background(MoaBorder))
                Box(Modifier.fillMaxHeight().weight(1f)) { HostsScreen(vm, wide = true) }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().weight(1f)) { SnippetsScreen(vm, wide = true) }
                HorizontalDivider(color = MoaBorder, thickness = 1.dp)
                Box(Modifier.fillMaxWidth().weight(1f)) { HostsScreen(vm, wide = true) }
            }
        }
    }
}

/** + chooser: the left column opens a terminal on a host, the right column opens SFTP on a host. */
@Composable
fun AddTabDialog(vm: MoaViewModel, onDismiss: () -> Unit) {
    val s = LocalStrings.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(0.94f).padding(vertical = 18.dp),
            shape = RoundedCornerShape(24.dp),
            color = MoaSurface,
            border = BorderStroke(1.dp, MoaBorder)
        ) {
            Column(Modifier.padding(20.dp).heightIn(max = 600.dp).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.addTabTitle, color = MoaText, fontWeight = FontWeight.Bold, fontSize = 21.sp)
                        Text(s.addTabSubtitle, color = MoaMuted, fontSize = 12.sp)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = s.addTabCloseCd, tint = MoaMuted)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    AddTabHostColumn(
                        title = s.newTerminalTab,
                        icon = Icons.Outlined.Terminal,
                        tint = MoaTeal,
                        tagPrefix = "add-tab-host",
                        hosts = vm.hosts,
                        modifier = Modifier.weight(1f)
                    ) {
                        onDismiss()
                        vm.openTerminalTab(it)
                    }
                    AddTabHostColumn(
                        title = s.openSftpTab,
                        icon = Icons.Outlined.FolderOpen,
                        tint = MoaTealBright,
                        tagPrefix = "add-tab-sftp-host",
                        hosts = vm.hosts,
                        modifier = Modifier.weight(1f)
                    ) {
                        onDismiss()
                        vm.openSftpTab(it)
                    }
                }
                if (vm.hosts.isEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(s.noHostsAddTabHint, color = MoaMuted, fontSize = 13.sp, lineHeight = 19.sp)
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = { onDismiss(); vm.goHome() }) { Text(s.openSnippetsHosts, color = MoaTealBright) }
                }
            }
        }
    }
}

@Composable
private fun AddTabHostColumn(
    title: String,
    icon: ImageVector,
    tint: Color,
    tagPrefix: String,
    hosts: List<HostConfig>,
    modifier: Modifier = Modifier,
    onPick: (HostConfig) -> Unit
) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text(title, color = tint, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(6.dp))
        hosts.forEach { host ->
            Surface(
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(14.dp))
                    .testTag("$tagPrefix-${host.id}")
                    .clickable { onPick(host) },
                shape = RoundedCornerShape(14.dp),
                color = MoaSurfaceHigh,
                border = BorderStroke(1.dp, MoaBorder)
            ) {
                Row(Modifier.padding(horizontal = 11.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(host.name.ifBlank { host.address }, color = MoaText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${host.username}@${host.address}:${host.port}", color = MoaMuted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
internal fun RenameTabDialog(
    initialTitle: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val s = LocalStrings.current
    var text by remember(initialTitle) { mutableStateOf(initialTitle) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MoaSurface,
            border = BorderStroke(1.dp, MoaBorder),
            modifier = Modifier.widthIn(max = 460.dp)
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(s.tabRenameDialogTitle, color = MoaText, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Spacer(Modifier.height(6.dp))
                Text(s.tabRenameDialogDesc, color = MoaMuted, fontSize = 13.sp, lineHeight = 19.sp)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.replace("\n", " ").replace("\r", " ").take(60) },
                    placeholder = { Text(s.tabRenamePlaceholder, fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp)
                )
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(s.cancel) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onConfirm(text) },
                        enabled = text.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MoaTeal, contentColor = Color(0xFF0A0A0A))
                    ) { Text(s.change, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
internal fun WorkspaceTabDragOverlay(drag: TerminalTabDragState, dragged: WorkspaceTab?) {
    val s = LocalStrings.current
    val density = LocalDensity.current
    val active = drag.overTrash
    val renameActive = drag.overRename
    Box(Modifier.fillMaxSize().zIndex(20f)) {
        Box(Modifier.fillMaxSize().background(Color(0xCC010302)))
        Row(
            modifier = Modifier.align(Alignment.Center),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(168.dp)
                    .onGloballyPositioned { drag.updateTrashBounds(it.boundsInWindow()) },
                contentAlignment = Alignment.Center
            ) {
                TabDropTarget(
                    active = active,
                    icon = Icons.Outlined.Delete,
                    contentDescription = s.trashCd,
                    label = if (active) s.trashReleaseToClose else s.trashDropToClose
                )
            }
            Box(
                Modifier
                    .size(168.dp)
                    .onGloballyPositioned { drag.updateRenameBounds(it.boundsInWindow()) },
                contentAlignment = Alignment.Center
            ) {
                TabDropTarget(
                    active = renameActive,
                    icon = Icons.Outlined.Edit,
                    contentDescription = s.tabRenameDialogTitle,
                    label = if (renameActive) s.tabRenameRelease else s.tabRenameTarget
                )
            }
        }
        Text(
            when {
                active -> s.trashHintRelease
                renameActive -> s.tabRenameHintRelease
                else -> s.trashHintReorder
            },
            color = if (active || renameActive) MoaTealBright else MoaText,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.Center).offset(y = 112.dp).padding(horizontal = 12.dp)
        )
        if (dragged != null) {
            val bounds = drag.draggedBounds
            val widthPx = bounds?.width ?: with(density) { 128.dp.toPx() }
            val heightPx = bounds?.height ?: with(density) { 32.dp.toPx() }
            val localPointer = drag.pointer - drag.containerOrigin
            val accent = workspaceTabAccent(dragged)
            Surface(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (localPointer.x - widthPx / 2f).roundToInt(),
                            (localPointer.y - heightPx / 2f).roundToInt()
                        )
                    }
                    .width(with(density) { widthPx.toDp() })
                    .height(with(density) { heightPx.toDp() })
                    .zIndex(2f)
                    .graphicsLayer { alpha = 0.97f },
                shape = RoundedCornerShape(12.dp),
                color = if (active) Color(0xFF12351D) else MoaSurfaceHigh,
                border = BorderStroke(1.5.dp, if (active) MoaTealBright else accent),
                shadowElevation = 12.dp
            ) {
                Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (active) MoaTealBright else accent))
                    Spacer(Modifier.width(7.dp))
                    Text(dragged.title, color = MoaText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun TabDropTarget(
    active: Boolean,
    icon: ImageVector,
    contentDescription: String,
    label: String
) {
    Surface(
        modifier = Modifier.size(132.dp).graphicsLayer {
            val scale = if (active) 1.08f else 1f
            scaleX = scale
            scaleY = scale
        },
        shape = RoundedCornerShape(34.dp),
        color = if (active) MoaTeal else Color(0xFF07160C),
        border = BorderStroke(2.dp, if (active) MoaTealBright else MoaTeal.copy(alpha = 0.75f)),
        shadowElevation = 14.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                icon,
                contentDescription = contentDescription,
                tint = if (active) MoaOnAccent else MoaTeal,
                modifier = Modifier.size(44.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                label,
                color = if (active) MoaOnAccent else MoaTealBright,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }
    }
}
