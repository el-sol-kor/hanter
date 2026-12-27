package com.moa.terminal.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.moa.terminal.MainDestination
import com.moa.terminal.MoaViewModel
import com.moa.terminal.sftp.FileKind
import com.moa.terminal.sftp.PendingMode
import com.moa.terminal.sftp.RemoteEntry
import com.moa.terminal.sftp.RemoteFileKinds
import com.moa.terminal.sftp.SftpSort
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val sftpDateFormatter: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.getDefault())
}

@Composable
fun SftpScreen(vm: MoaViewModel, wide: Boolean) {
    val s = LocalStrings.current
    val sftp = vm.sftp
    LaunchedEffect(Unit) { sftp.activate(vm.hosts) }
    var hostMenu by remember { mutableStateOf(false) }
    var newFolderOpen by remember { mutableStateOf(false) }
    var newFileOpen by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<RemoteEntry?>(null) }
    var deleteTarget by remember { mutableStateOf<RemoteEntry?>(null) }
    var downloadTarget by remember { mutableStateOf<RemoteEntry?>(null) }
    val uploadPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) sftp.uploadFromUri(uri)
    }
    val downloadPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val target = downloadTarget
        downloadTarget = null
        if (uri != null && target != null) sftp.downloadEntryToUri(target, uri)
    }
    val horizontal = if (wide) 28.dp else 18.dp
    val showContent = sftp.connected || sftp.path != null

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = horizontal, end = 20.dp, top = 20.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "SFTP",
                color = MoaText,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                lineHeight = 24.sp,
                modifier = Modifier.weight(1f).testTag("sftp-title")
            )
            if (vm.hosts.isNotEmpty()) {
                Box {
                    val current = vm.hosts.firstOrNull { it.id == sftp.hostId } ?: vm.hosts.firstOrNull()
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MoaSurface,
                        border = BorderStroke(1.dp, MoaBorder),
                        modifier = Modifier.clip(RoundedCornerShape(14.dp)).testTag("sftp-host-selector").clickable { hostMenu = true }
                    ) {
                        Row(Modifier.height(36.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(if (sftp.connected) MoaTeal else MoaAmber))
                            Spacer(Modifier.width(8.dp))
                            Text(current?.address ?: s.sftpHostSelect, color = MoaText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 190.dp))
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Outlined.ArrowDropDown, contentDescription = s.sftpHostChangeCd, tint = MoaMuted, modifier = Modifier.size(20.dp))
                        }
                    }
                    DropdownMenu(expanded = hostMenu, onDismissRequest = { hostMenu = false }) {
                        vm.hosts.forEach { host ->
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Outlined.Dns, contentDescription = null, tint = if (host.id == sftp.hostId) MoaTeal else MoaMuted, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Column {
                                            Text(host.address, color = MoaText, fontWeight = FontWeight.Medium)
                                            Text("${host.username}@${host.address}:${host.port}", color = MoaMuted, fontSize = 11.sp)
                                        }
                                    }
                                },
                                onClick = {
                                    hostMenu = false
                                    if (host.id != sftp.hostId || !sftp.connected) sftp.selectHost(host)
                                }
                            )
                        }
                    }
                }
            }
        }

        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                vm.hosts.isEmpty() -> SftpNoHosts(onAddHost = { vm.navigate(MainDestination.HOSTS) })
                !showContent && (sftp.loading || sftp.busyText != null) -> SftpConnecting(sftp.busyText ?: s.connectingSsh)
                !showContent && sftp.error != null -> SftpConnectionError(sftp.error ?: "", onRetry = { sftp.refresh() })
                !showContent -> SftpConnecting(s.sftpPreparingConnection)
                else -> {
                    Column(Modifier.fillMaxSize()) {
                        SftpPathBar(
                            vm = vm,
                            path = sftp.path ?: "/",
                            horizontal = horizontal,
                            onNewFolder = { newFolderOpen = true },
                            onNewFile = { newFileOpen = true },
                            onUpload = { uploadPicker.launch(arrayOf("*/*")) }
                        )
                        sftp.pending?.let { pending ->
                            PendingBanner(vm, pending.mode, pending.sourceName, onPaste = { sftp.pastePending() }, onCancel = { sftp.cancelPending() })
                        }
                        sftp.error?.let { message ->
                            SftpErrorBanner(message = message, onDismiss = { sftp.clearError() }, onRetry = { sftp.refresh() })
                        }
                        Box(Modifier.fillMaxSize()) {
                            val itemsList = sftp.entries
                            if (itemsList.isEmpty()) {
                                Column(
                                    Modifier.align(Alignment.Center).padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = MoaFaint, modifier = Modifier.size(52.dp))
                                    Spacer(Modifier.height(10.dp))
                                    Text(s.sftpEmptyFolder, color = MoaMuted, fontWeight = FontWeight.SemiBold)
                                    Text(s.sftpEmptyFolderHint, color = MoaFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize().testTag("sftp-file-list"),
                                    contentPadding = PaddingValues(start = horizontal, end = maxOf(horizontal, 16.dp), top = 2.dp, bottom = 24.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    items(itemsList, key = { it.name }) { entry ->
                                        RemoteFileRow(
                                            entry = entry,
                                            onOpen = { sftp.openEntry(entry) },
                                            onRename = { renameTarget = entry },
                                            onCopy = { sftp.setPending(PendingMode.COPY, entry) },
                                            onMove = { sftp.setPending(PendingMode.MOVE, entry) },
                                            onCopyPath = { sftp.copyPathToClipboard(entry) },
                                            onDelete = { deleteTarget = entry },
                                            onDownload = {
                                                downloadTarget = entry
                                                downloadPicker.launch(entry.name)
                                            }
                                        )
                                    }
                                }
                            }
                            sftp.busyText?.let { busy ->
                                SftpBusyOverlay(
                                    label = busy,
                                    progress = sftp.progress,
                                    onCancel = if (sftp.transferCancellable) ({ sftp.cancelTransfer() }) else null,
                                    cancelEnabled = !sftp.transferCancelling
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (newFolderOpen) {
        SftpNameDialog(
            title = s.sftpNewFolderTitle,
            description = s.sftpNewFolderDesc(sftp.path ?: "/"),
            initial = "",
            placeholder = s.sftpNewFolderPlaceholder,
            confirmLabel = s.create,
            onDismiss = { newFolderOpen = false },
            onConfirm = { name ->
                newFolderOpen = false
                sftp.createFolder(name)
            }
        )
    }
    if (newFileOpen) {
        SftpNameDialog(
            title = s.sftpNewFileTitle,
            description = s.sftpNewFileDesc,
            initial = "",
            placeholder = s.sftpNewFilePlaceholder,
            confirmLabel = s.create,
            onDismiss = { newFileOpen = false },
            onConfirm = { name ->
                newFileOpen = false
                sftp.createFile(name)
            }
        )
    }
    renameTarget?.let { target ->
        SftpNameDialog(
            title = s.sftpRenameTitle,
            description = s.sftpRenameDesc(target.name),
            initial = target.name,
            placeholder = s.sftpRenamePlaceholder,
            confirmLabel = s.change,
            onDismiss = { renameTarget = null },
            onConfirm = { name ->
                renameTarget = null
                sftp.renameEntry(target, name)
            }
        )
    }
    deleteTarget?.let { target ->
        ConfirmDialog(
            title = s.sftpDeleteTitle,
            message = if (target.isDir && !target.isSymlink) s.sftpDeleteDirMsg(target.name) else s.sftpDeleteFileMsg(target.name),
            confirmLabel = s.delete,
            danger = true,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                val victim = target
                deleteTarget = null
                sftp.deleteEntry(victim)
            }
        )
    }
}

@Composable
private fun SftpNoHosts(onAddHost: () -> Unit) {
    val s = LocalStrings.current
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(26.dp), color = MoaSurface, border = BorderStroke(1.dp, MoaBorder), modifier = Modifier.widthIn(max = 540.dp)) {
            Column(Modifier.padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(70.dp).clip(RoundedCornerShape(22.dp)).background(MoaBlue.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = MoaBlue, modifier = Modifier.size(36.dp))
                }
                Spacer(Modifier.height(16.dp))
                Text(s.sftpNoHostsTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MoaText)
                Spacer(Modifier.height(8.dp))
                Text(
                    s.sftpNoHostsBody,
                    color = MoaMuted,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(20.dp))
                Button(onClick = onAddHost, shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = MoaTeal, contentColor = Color(0xFF0A0A0A))) {
                    Icon(Icons.Outlined.Dns, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(s.sftpRegisterHost, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SftpConnecting(label: String) {
    val s = LocalStrings.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = MoaTeal, strokeWidth = 3.dp, modifier = Modifier.size(38.dp))
            Spacer(Modifier.height(16.dp))
            Text(label, color = MoaText, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(s.sftpConnectingDesc, color = MoaMuted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SftpConnectionError(message: String, onRetry: () -> Unit) {
    val s = LocalStrings.current
    Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(24.dp), color = MoaSurface, border = BorderStroke(1.dp, MoaDanger.copy(alpha = 0.35f)), modifier = Modifier.widthIn(max = 560.dp)) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(MoaDanger.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.WifiOff, contentDescription = null, tint = MoaDanger, modifier = Modifier.size(29.dp))
                }
                Spacer(Modifier.height(14.dp))
                Text(s.sftpErrorTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MoaText)
                Spacer(Modifier.height(12.dp))
                Surface(shape = RoundedCornerShape(14.dp), color = MoaBg, border = BorderStroke(1.dp, MoaBorder), modifier = Modifier.fillMaxWidth()) {
                    Text(message, color = Color(0xFFA4FFB6), fontSize = 13.sp, lineHeight = 20.sp, modifier = Modifier.padding(14.dp))
                }
                Spacer(Modifier.height(16.dp))
                Button(onClick = onRetry, shape = RoundedCornerShape(13.dp), colors = ButtonDefaults.buttonColors(containerColor = MoaTeal, contentColor = Color(0xFF0A0A0A))) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.sftpReconnect, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SftpPathBar(
    vm: MoaViewModel,
    path: String,
    horizontal: androidx.compose.ui.unit.Dp,
    onNewFolder: () -> Unit,
    onNewFile: () -> Unit,
    onUpload: () -> Unit
) {
    val s = LocalStrings.current
    val sftp = vm.sftp
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = horizontal, end = 16.dp, top = 2.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MoaSurface,
            border = BorderStroke(1.dp, MoaBorder),
            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = path != "/", onClick = { sftp.navigateUp() })
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.ArrowUpward, contentDescription = s.sftpParentFolderCd, tint = if (path != "/") MoaText else MoaFaint, modifier = Modifier.size(20.dp))
            }
        }
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MoaPanel,
            border = BorderStroke(1.dp, MoaBorder),
            modifier = Modifier.weight(1f)
        ) {
            Row(
                modifier = Modifier.height(42.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val parts = path.split('/').filter { it.isNotEmpty() }
                Text(
                    "/",
                    color = MoaTealBright,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { sftp.navigateTo("/") }.padding(horizontal = 4.dp, vertical = 4.dp)
                )
                var accumulated = ""
                parts.forEach { part ->
                    accumulated += "/$part"
                    val target = accumulated
                    Text("/", color = MoaFaint, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                    Text(
                        part,
                        color = MoaText,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        maxLines = 1,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { sftp.navigateTo(target) }.padding(horizontal = 5.dp, vertical = 4.dp)
                    )
                }
            }
        }
        Box {
            var sortOpen by remember { mutableStateOf(false) }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MoaSurface,
                border = BorderStroke(1.dp, if (sortOpen) MoaTeal.copy(alpha = 0.55f) else MoaBorder),
                modifier = Modifier.height(42.dp).clip(RoundedCornerShape(12.dp)).testTag("sftp-sort-button").clickable { sortOpen = true }
            ) {
                Row(Modifier.padding(start = 10.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = s.sftpSortCd, tint = MoaTealBright, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(sftp.sortMode.localizedLabel(s), color = MoaText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1)
                    Spacer(Modifier.width(2.dp))
                    Icon(Icons.Outlined.ArrowDropDown, contentDescription = null, tint = MoaMuted, modifier = Modifier.size(19.dp))
                }
            }
            DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                SftpSort.values().forEach { mode ->
                    val selected = mode == sftp.sortMode
                    DropdownMenuItem(
                        text = {
                            Text(mode.localizedLabel(s), color = if (selected) MoaTealBright else MoaText, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                        },
                        leadingIcon = {
                            if (selected) Icon(Icons.Outlined.Check, contentDescription = null, tint = MoaTealBright, modifier = Modifier.size(18.dp))
                        },
                        onClick = {
                            sortOpen = false
                            sftp.selectSort(mode)
                        }
                    )
                }
            }
        }
        SftpIconButton(
            Icons.Outlined.Upload,
            s.sftpUploadCd,
            enabled = sftp.busyText == null && !sftp.loading,
            onClick = onUpload
        )
        SftpIconButton(Icons.Outlined.CreateNewFolder, s.sftpNewFolderCd, enabled = sftp.busyText == null && !sftp.loading, onClick = onNewFolder)
        SftpIconButton(Icons.Outlined.NoteAdd, s.sftpNewFileCd, enabled = sftp.busyText == null && !sftp.loading, onClick = onNewFile)
        SftpIconButton(Icons.Outlined.Refresh, s.sftpRefreshCd, enabled = sftp.busyText == null && !sftp.loading, onClick = { sftp.refresh() })
    }
}

@Composable
private fun SftpIconButton(icon: ImageVector, contentDescription: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MoaSurface,
        border = BorderStroke(1.dp, MoaBorder),
        modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDescription, tint = if (enabled) MoaText else MoaFaint, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun PendingBanner(vm: MoaViewModel, mode: PendingMode, name: String, onPaste: () -> Unit, onCancel: () -> Unit) {
    val s = LocalStrings.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MoaTealDark.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, MoaTeal.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)
    ) {
        Row(Modifier.padding(start = 13.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (mode == PendingMode.COPY) Icons.Outlined.ContentCopy else Icons.Outlined.DriveFileMove, contentDescription = null, tint = MoaTealBright, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(if (mode == PendingMode.COPY) s.sftpPendingCopy(name) else s.sftpPendingMove(name), color = MoaText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.sftpPendingHint, color = MoaMuted, fontSize = 11.sp)
            }
            Button(
                onClick = onPaste,
                enabled = vm.sftp.busyText == null,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MoaTeal, contentColor = Color(0xFF0A0A0A)),
                contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
            ) { Text(s.sftpPasteHere, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
            IconButton(onClick = onCancel, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.Close, contentDescription = s.sftpCancelPendingCd, tint = MoaMuted, modifier = Modifier.size(19.dp))
            }
        }
    }
}

@Composable
private fun SftpErrorBanner(message: String, onDismiss: () -> Unit, onRetry: () -> Unit) {
    val s = LocalStrings.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF0B1A10),
        border = BorderStroke(1.dp, MoaDanger.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)
    ) {
        Row(Modifier.padding(start = 13.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, color = Color(0xFFD9FFE2), fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = onRetry) { Text(s.retry, color = MoaTealBright, fontSize = 12.sp) }
            IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Outlined.Close, contentDescription = s.sftpDismissErrorCd, tint = MoaMuted, modifier = Modifier.size(17.dp))
            }
        }
    }
}

private data class EntryVisual(val icon: ImageVector, val tint: Color, val actionLabel: String)

private fun visualFor(entry: RemoteEntry, s: AppStrings): EntryVisual {
    if (entry.isDir) return EntryVisual(Icons.Outlined.Folder, MoaAmber, s.open)
    return when (RemoteFileKinds.kindFor(entry.name)) {
        FileKind.IMAGE -> EntryVisual(Icons.Outlined.Image, MoaViolet, s.sftpActionImageView)
        FileKind.VIDEO -> EntryVisual(Icons.Outlined.Movie, MoaRose, s.sftpActionVideoPlay)
        FileKind.UNKNOWN -> EntryVisual(Icons.Outlined.InsertDriveFile, MoaMuted, s.open)
        FileKind.TEXT -> {
            if (RemoteFileKinds.isPython(entry.name)) EntryVisual(Icons.Outlined.Code, MoaAmber, s.sftpActionEdit)
            else EntryVisual(Icons.Outlined.Description, MoaTeal, s.sftpActionEdit)
        }
    }
}

@Composable
private fun RemoteFileRow(
    entry: RemoteEntry,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onCopyPath: () -> Unit,
    onDelete: () -> Unit,
    onDownload: () -> Unit
) {
    val s = LocalStrings.current
    var menuOpen by remember { mutableStateOf(false) }
    val visual = visualFor(entry, s)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MoaSurface.copy(alpha = 0.68f),
        border = BorderStroke(1.dp, MoaBorder.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).testTag("sftp-row-${entry.name}").clickable(onClick = onOpen)
    ) {
        Row(Modifier.padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(visual.tint.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                Icon(visual.icon, contentDescription = null, tint = visual.tint, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.name,
                    color = MoaText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (entry.isSymlink) {
                    Spacer(Modifier.width(6.dp))
                    Text(s.sftpLinkBadge, color = MoaBlue, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(MoaBlue.copy(alpha = 0.12f)).padding(horizontal = 5.dp, vertical = 1.dp))
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                if (entry.isDir) "${s.sftpFolderLabel} · ${formatDate(entry.modifiedMs, s.sftpNoDateInfo)}"
                else "${formatSize(entry.size)} · ${formatDate(entry.modifiedMs, s.sftpNoDateInfo)}",
                color = MoaMuted,
                fontSize = 12.sp,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.End
            )
            Box {
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).clickable { menuOpen = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = s.sftpRowMenuCd(entry.name), tint = MoaMuted, modifier = Modifier.size(20.dp))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text(visual.actionLabel) }, leadingIcon = { Icon(if (RemoteFileKinds.kindFor(entry.name) == FileKind.TEXT && !entry.isDir) Icons.Outlined.Edit else visual.icon, contentDescription = null, modifier = Modifier.size(18.dp)) }, onClick = { menuOpen = false; onOpen() })
                    if (!entry.isDir) {
                        DropdownMenuItem(
                            text = { Text(s.sftpDownload) },
                            leadingIcon = { Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            onClick = { menuOpen = false; onDownload() }
                        )
                    }
                    HorizontalDivider(color = MoaBorder.copy(alpha = 0.5f))
                    DropdownMenuItem(text = { Text(s.sftpRename) }, leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) }, onClick = { menuOpen = false; onRename() })
                    DropdownMenuItem(text = { Text(s.sftpCopy) }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp)) }, onClick = { menuOpen = false; onCopy() })
                    DropdownMenuItem(text = { Text(s.sftpMove) }, leadingIcon = { Icon(Icons.Outlined.DriveFileMove, contentDescription = null, modifier = Modifier.size(18.dp)) }, onClick = { menuOpen = false; onMove() })
                    DropdownMenuItem(text = { Text(s.sftpCopyPath) }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp)) }, onClick = { menuOpen = false; onCopyPath() })
                    HorizontalDivider(color = MoaBorder.copy(alpha = 0.5f))
                    DropdownMenuItem(
                        text = { Text(s.delete, color = MoaDanger) },
                        leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MoaDanger, modifier = Modifier.size(18.dp)) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    }
}

@Composable
private fun SftpBusyOverlay(
    label: String,
    progress: Float?,
    onCancel: (() -> Unit)? = null,
    cancelEnabled: Boolean = true
) {
    val s = LocalStrings.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB3020403))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
        contentAlignment = Alignment.Center
    ) {
        Surface(shape = RoundedCornerShape(20.dp), color = MoaSurface, border = BorderStroke(1.dp, MoaBorder)) {
            Box(Modifier.widthIn(min = 300.dp, max = 400.dp)) {
                Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (progress != null) {
                        Text("${(progress * 100).toInt()}%", color = MoaTealBright, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(progress = { progress }, color = MoaTeal, trackColor = MoaSurfaceHigh, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)))
                    } else {
                        LinearProgressIndicator(color = MoaTeal, trackColor = MoaSurfaceHigh, modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)))
                    }
                    Spacer(Modifier.height(13.dp))
                    Text(label, color = MoaText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
                }
                if (onCancel != null) {
                    IconButton(
                        onClick = onCancel,
                        enabled = cancelEnabled,
                        modifier = Modifier.align(Alignment.TopEnd).size(44.dp).testTag("sftp-media-cancel")
                    ) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = s.sftpCancelTransferCd,
                            tint = if (cancelEnabled) MoaText else MoaFaint,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SftpNameDialog(
    title: String,
    description: String,
    initial: String,
    placeholder: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val s = LocalStrings.current
    var name by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = MoaSurface, border = BorderStroke(1.dp, MoaBorder)) {
            Column(Modifier.padding(20.dp)) {
                Text(title, color = MoaText, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Spacer(Modifier.height(6.dp))
                Text(description, color = MoaMuted, fontSize = 13.sp, lineHeight = 19.sp)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.replace("\n", "").take(255); error = null },
                    placeholder = { Text(placeholder, fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp)
                )
                error?.let {
                    Spacer(Modifier.height(7.dp))
                    Text(it, color = MoaDanger, fontSize = 12.sp)
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(s.cancel) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val trimmed = name.trim()
                            if (trimmed.isEmpty() || trimmed.contains('/')) error = s.sftpNameValidationError
                            else onConfirm(trimmed)
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MoaTeal, contentColor = Color(0xFF0A0A0A))
                    ) { Text(confirmLabel, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble() / 1024.0
    var index = 0
    while (value >= 1024.0 && index < units.lastIndex) {
        value /= 1024.0
        index++
    }
    return if (value >= 100) String.format(Locale.US, "%.0f %s", value, units[index])
    else String.format(Locale.US, "%.1f %s", value, units[index])
}

private fun formatDate(millis: Long, fallback: String): String {
    if (millis <= 0L) return fallback
    return try {
        sftpDateFormatter.get()?.format(Date(millis)) ?: ""
    } catch (_: Throwable) {
        ""
    }
}
