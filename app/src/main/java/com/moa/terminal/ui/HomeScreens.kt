package com.moa.terminal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.moa.terminal.MainDestination
import com.moa.terminal.MoaViewModel
import com.moa.terminal.data.HostConfig
import com.moa.terminal.data.Snippet
import com.moa.terminal.data.SnippetItem
import java.util.UUID

@Composable
fun BrandMark(size: Dp = 42.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(Brush.linearGradient(listOf(MoaTeal, MoaBlue))),
        contentAlignment = Alignment.Center
    ) {
        Text(
            "~/",
            color = Color(0xFF0A0A0A),
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Black,
            fontSize = (size.value * 0.38f).sp
        )
    }
}

@Composable
fun ScreenTitle(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MoaText)
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MoaMuted)
        }
    }
}

// ============================================================================ SNIPPETS

@Composable
fun SnippetsScreen(vm: MoaViewModel, wide: Boolean) {
    val s = LocalStrings.current
    var editing by remember { mutableStateOf<Snippet?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Snippet?>(null) }
    val onAddSnippet = {
        if (vm.hosts.isEmpty()) {
            vm.emitMessage(s.msgRegisterHostFirst)
            vm.navigate(MainDestination.HOSTS)
        } else {
            creating = true
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = if (wide) 28.dp else 20.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!wide) {
                BrandMark(38.dp)
                Spacer(Modifier.width(12.dp))
            }
            ScreenTitle(
                s.snippetsTitle,
                s.snippetsSubtitle,
                Modifier.weight(1f)
            )
            Button(
                onClick = onAddSnippet,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MoaTeal, contentColor = Color(0xFF0A0A0A))
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(s.addSnippet, fontWeight = FontWeight.Bold)
            }
        }

        Box(Modifier.fillMaxSize()) {
            if (vm.snippets.isNotEmpty()) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 300.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = if (wide) 28.dp else 20.dp, end = 24.dp, top = 12.dp, bottom = 104.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    itemsIndexed(vm.snippets, key = { _, sn -> sn.id }) { index, snippet ->
                        SnippetCard(
                            snippet = snippet,
                            accent = SnippetAccents[index % SnippetAccents.size],
                            hostLabel = { id -> vm.hosts.firstOrNull { it.id == id }?.address },
                            onLaunch = { vm.launchSnippet(snippet) },
                            onEdit = { editing = snippet },
                            onDelete = { deleting = snippet }
                        )
                    }
                }
            }
        }
    }

    if (creating) {
        SnippetEditorDialog(
            original = null,
            hosts = vm.hosts,
            onDismiss = { creating = false },
            onSave = { snippet ->
                vm.saveSnippet(snippet)
                vm.emitMessage(s.msgSnippetSaved(snippet.name))
                creating = false
            }
        )
    }
    editing?.let { target ->
        SnippetEditorDialog(
            original = target,
            hosts = vm.hosts,
            onDismiss = { editing = null },
            onSave = { snippet ->
                vm.saveSnippet(snippet)
                vm.emitMessage(s.msgSnippetUpdated(snippet.name))
                editing = null
            }
        )
    }
    deleting?.let { target ->
        ConfirmDialog(
            title = s.deleteSnippetTitle,
            message = s.deleteSnippetMsg(target.name),
            confirmLabel = s.delete,
            danger = true,
            onConfirm = {
                vm.deleteSnippet(target.id)
                deleting = null
            },
            onDismiss = { deleting = null }
        )
    }
}

@Composable
private fun SnippetCard(
    snippet: Snippet,
    accent: Color,
    hostLabel: (String) -> String?,
    onLaunch: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val s = LocalStrings.current
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MoaSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).clickable(onClick = onLaunch)
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(4.dp).background(Brush.horizontalGradient(listOf(accent, accent.copy(alpha = 0.25f)))))
            Column(Modifier.padding(start = 18.dp, end = 8.dp, top = 14.dp, bottom = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Terminal, contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            snippet.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MoaText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            s.snippetTerminalsSummary(snippet.items.size),
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = s.snippetMenuCd, tint = MoaMuted)
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(s.edit) },
                                leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                onClick = { menuOpen = false; onEdit() }
                            )
                            DropdownMenuItem(
                                text = { Text(s.delete, color = MoaDanger) },
                                leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MoaDanger, modifier = Modifier.size(18.dp)) },
                                onClick = { menuOpen = false; onDelete() }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Column(Modifier.padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    snippet.items.take(4).forEach { item ->
                        val address = hostLabel(item.hostId)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(if (address == null) MoaDanger else accent))
                            Spacer(Modifier.width(9.dp))
                            Text(
                                item.title.trim().ifBlank { address ?: s.deletedHost },
                                color = if (address == null) MoaDanger else MoaText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (item.title.isNotBlank() && address != null) {
                                Spacer(Modifier.width(8.dp))
                                Text(address, color = MoaFaint, fontSize = 11.sp, maxLines = 1)
                            }
                        }
                        if (item.command.isNotBlank()) {
                            Text(
                                "$ ${item.command}",
                                color = MoaMuted,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 15.dp)
                            )
                        }
                    }
                    if (snippet.items.size > 4) {
                        Text(s.moreTerminals(snippet.items.size - 4), color = MoaMuted, fontSize = 12.sp, modifier = Modifier.padding(start = 15.dp))
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = accent, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(s.launchAllHint, color = accent, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun SnippetEditorDialog(
    original: Snippet?,
    hosts: List<HostConfig>,
    onDismiss: () -> Unit,
    onSave: (Snippet) -> Unit
) {
    val s = LocalStrings.current
    var name by remember { mutableStateOf(original?.name ?: "") }
    val items = remember {
        mutableStateListOf<SnippetItem>().also { list ->
            if (original != null) list.addAll(original.items)
            else hosts.firstOrNull()?.let { list.add(SnippetItem(hostId = it.id)) }
        }
    }
    var error by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 680.dp).padding(vertical = 12.dp),
            shape = RoundedCornerShape(24.dp),
            color = MoaSurface,
            border = BorderStroke(1.dp, MoaBorder)
        ) {
            Column(Modifier.padding(horizontal = 22.dp, vertical = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (original == null) s.newSnippetTitle else s.editSnippetTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MoaText)
                        Text(s.snippetEditorSubtitle, color = MoaMuted, fontSize = 13.sp)
                    }
                    TextButton(onClick = onDismiss) { Text(s.cancel) }
                }
                Spacer(Modifier.height(12.dp))
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(60); error = null },
                        label = { Text(s.snippetNameLabel) },
                        placeholder = { Text(s.snippetNamePlaceholder) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    )
                    Spacer(Modifier.height(14.dp))
                    items.forEachIndexed { index, item ->
                        SnippetItemEditor(
                            index = index,
                            item = item,
                            hosts = hosts,
                            canRemove = items.size > 1,
                            onChange = { items[index] = it; error = null },
                            onRemove = { items.removeAt(index) }
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    OutlinedButton(
                        onClick = { hosts.firstOrNull()?.let { items.add(SnippetItem(hostId = it.id)) } },
                        enabled = hosts.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.addTerminal)
                    }
                    error?.let {
                        Spacer(Modifier.height(10.dp))
                        Text(it, color = MoaDanger, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    Text(s.terminalCountLabel(items.size), color = MoaMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Button(
                        onClick = {
                            val trimmed = name.trim()
                            when {
                                trimmed.isEmpty() -> error = s.errSnippetNameRequired
                                items.isEmpty() -> error = s.errSnippetItemRequired
                                items.any { it.hostId.isBlank() || hosts.none { h -> h.id == it.hostId } } ->
                                    error = s.errSnippetInvalidHost
                                else -> onSave(
                                    Snippet(
                                        id = original?.id ?: UUID.randomUUID().toString(),
                                        name = trimmed,
                                        items = items.map { it.copy(title = it.title.trim(), command = it.command.trim()) }
                                    )
                                )
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MoaTeal, contentColor = Color(0xFF0A0A0A))
                    ) {
                        Text(s.save, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SnippetItemEditor(
    index: Int,
    item: SnippetItem,
    hosts: List<HostConfig>,
    canRemove: Boolean,
    onChange: (SnippetItem) -> Unit,
    onRemove: () -> Unit
) {
    val s = LocalStrings.current
    var hostMenu by remember { mutableStateOf(false) }
    val selected = hosts.firstOrNull { it.id == item.hostId }
    Surface(shape = RoundedCornerShape(18.dp), color = MoaSurfaceHigh.copy(alpha = 0.65f), border = BorderStroke(1.dp, MoaBorder)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(26.dp).clip(CircleShape).background(MoaTeal.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("${index + 1}", color = MoaTealBright, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                Spacer(Modifier.width(8.dp))
                Text(s.terminalIndex(index + 1), color = MoaText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                if (canRemove) {
                    IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Delete, contentDescription = s.removeTerminalCd, tint = MoaDanger, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(s.hostLabel, color = MoaMuted, fontSize = 12.sp)
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { hostMenu = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)
                ) {
                    Icon(Icons.Outlined.Dns, contentDescription = null, tint = MoaTeal, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(selected?.address ?: s.selectHost, color = MoaText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        if (selected != null) {
                            Text("${selected.username}@${selected.address}:${selected.port}", color = MoaMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Icon(Icons.Outlined.MoreVert, contentDescription = s.hostListCd, tint = MoaMuted, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = hostMenu, onDismissRequest = { hostMenu = false }) {
                    hosts.forEach { host ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(host.address, color = MoaText, fontWeight = FontWeight.Medium)
                                    Text("${host.username}@${host.address}:${host.port}", color = MoaMuted, fontSize = 11.sp)
                                }
                            },
                            onClick = {
                                hostMenu = false
                                onChange(item.copy(hostId = host.id))
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = item.title,
                    onValueChange = { onChange(item.copy(title = it.take(40))) },
                    label = { Text(s.tabTitleOptional) },
                    placeholder = { Text(s.tabTitlePlaceholder) },
                    singleLine = true,
                    modifier = Modifier.weight(0.85f),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    value = item.command,
                    onValueChange = { onChange(item.copy(command = it.take(300))) },
                    label = { Text(s.startCommandOptional) },
                    placeholder = { Text("tmux new -A -s work") },
                    singleLine = true,
                    modifier = Modifier.weight(1.15f),
                    shape = RoundedCornerShape(12.dp)
                )
            }
            Text(
                s.startCommandHint,
                color = MoaFaint,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(top = 5.dp)
            )
        }
    }
}

// ============================================================================ HOSTS

@Composable
fun HostsScreen(vm: MoaViewModel, wide: Boolean) {
    val s = LocalStrings.current
    var editing by remember { mutableStateOf<HostConfig?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<HostConfig?>(null) }
    var privacyOpen by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = if (wide) 28.dp else 20.dp, end = 24.dp, top = 20.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ScreenTitle(s.hostsTitle, s.hostsSubtitle, Modifier.weight(1f))
                Button(
                    onClick = { creating = true },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MoaTeal, contentColor = Color(0xFF0A0A0A))
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.addHost, fontWeight = FontWeight.Bold)
                }
            }
            if (vm.hosts.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = if (wide) 28.dp else 20.dp, end = 24.dp, top = 8.dp, bottom = 72.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(vm.hosts, key = { it.id }) { host ->
                        HostCard(host, onEdit = { editing = host }, onDelete = { deleting = host })
                    }
                }
            }
        }
        TextButton(
            onClick = { privacyOpen = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 4.dp).testTag("privacy-policy-button")
        ) {
            Text(s.optionsAndPrivacyButton, color = MoaFaint, fontSize = 12.sp)
        }
    }
    if (creating) {
        HostEditorDialog(
            original = null,
            vm = vm,
            onDismiss = { creating = false }
        )
    }
    editing?.let { target ->
        HostEditorDialog(
            original = target,
            vm = vm,
            onDismiss = { editing = null }
        )
    }
    deleting?.let { target ->
        ConfirmDialog(
            title = s.deleteHostTitle,
            message = s.deleteHostMsg(target.address),
            confirmLabel = s.delete,
            danger = true,
            onConfirm = {
                vm.deleteHost(target.id)
                deleting = null
            },
            onDismiss = { deleting = null }
        )
    }
    if (privacyOpen) PrivacyPolicyDialog(vm = vm, onDismiss = { privacyOpen = false })
}

@Composable
private fun HostCard(host: HostConfig, onEdit: () -> Unit, onDelete: () -> Unit) {
    val s = LocalStrings.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MoaSurface,
        border = BorderStroke(1.dp, MoaBorder),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(onClick = onEdit)
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(MoaBlue.copy(alpha = 0.13f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Dns, contentDescription = null, tint = MoaBlue, modifier = Modifier.size(25.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(host.address, color = MoaText, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Text("${host.username}@${host.address}:${host.port}", color = MoaMuted, fontSize = 13.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Outlined.Edit, contentDescription = s.editHostCd, tint = MoaMuted, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.Delete, contentDescription = s.deleteHostCd, tint = MoaMuted, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun HostEditorDialog(original: HostConfig?, vm: MoaViewModel, onDismiss: () -> Unit) {
    val s = LocalStrings.current
    var address by remember { mutableStateOf(original?.address ?: "") }
    var port by remember { mutableStateOf((original?.port ?: 22).toString()) }
    var username by remember { mutableStateOf(original?.username ?: "") }
    var password by remember { mutableStateOf(original?.password ?: "") }
    var showPassword by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var hasPin by remember(original?.id) { mutableStateOf(original != null && vm.hasStoredHostKey(original.id)) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 520.dp).padding(vertical = 12.dp),
            shape = RoundedCornerShape(24.dp),
            color = MoaSurface,
            border = BorderStroke(1.dp, MoaBorder)
        ) {
            Column(Modifier.padding(22.dp).verticalScroll(rememberScrollState())) {
                Text(if (original == null) s.addHost else s.editHostTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MoaText)
                Spacer(Modifier.height(4.dp))
                Text(s.hostEditorSubtitle, color = MoaMuted, fontSize = 13.sp)
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it.take(255); error = null },
                    label = { Text(s.hostIpOrDomain) },
                    placeholder = { Text(s.hostIpPlaceholder) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it.take(128); error = null },
                        label = { Text(s.usernameLabel) },
                        placeholder = { Text(s.usernamePlaceholder) },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { value -> port = value.filter { it.isDigit() }.take(5); error = null },
                        label = { Text(s.portLabel) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(0.75f),
                        shape = RoundedCornerShape(14.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it.take(512); error = null },
                    label = { Text(s.passwordLabel) },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showPassword) s.hidePasswordCd else s.showPasswordCd,
                                tint = MoaMuted
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )
                if (original != null && hasPin) {
                    Spacer(Modifier.height(12.dp))
                    Surface(shape = RoundedCornerShape(14.dp), color = MoaPanel, border = BorderStroke(1.dp, MoaBorder)) {
                        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Lock, contentDescription = null, tint = MoaSuccess, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(s.hostKeyPinnedLabel, color = MoaMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = {
                                vm.clearStoredHostKey(original.id)
                                hasPin = false
                            }) { Text(s.resetKey, color = MoaAmber, fontSize = 12.sp) }
                        }
                    }
                }
                error?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, color = MoaDanger, fontSize = 13.sp, lineHeight = 18.sp)
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    if (original != null) {
                        TextButton(
                            onClick = {
                                vm.deleteHost(original.id)
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text(s.deleteHostButton, color = MoaDanger) }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    TextButton(onClick = onDismiss) { Text(s.cancel) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val host = address.trim()
                            val user = username.trim()
                            val portNumber = port.toIntOrNull()
                            when {
                                host.isEmpty() -> error = s.errHostRequired
                                host.any { it.isWhitespace() } -> error = s.errHostWhitespace
                                user.isEmpty() -> error = s.errUsernameRequired
                                portNumber == null || portNumber !in 1..65535 -> error = s.errPortRange
                                else -> {
                                    vm.saveHost(
                                        HostConfig(
                                            id = original?.id ?: UUID.randomUUID().toString(),
                                            name = host,
                                            address = host,
                                            port = portNumber,
                                            username = user,
                                            password = password
                                        )
                                    )
                                    vm.emitMessage(if (original == null) s.msgHostAdded else s.msgHostSaved)
                                    onDismiss()
                                }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MoaTeal, contentColor = Color(0xFF0A0A0A))
                    ) {
                        Text(s.save, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    danger: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(24.dp), color = MoaSurface, border = BorderStroke(1.dp, MoaBorder)) {
            Column(Modifier.padding(22.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MoaText)
                Spacer(Modifier.height(10.dp))
                Text(message, color = MoaMuted, fontSize = 14.sp, lineHeight = 21.sp)
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(s.cancel) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = onConfirm,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (danger) MoaDanger else MoaTeal,
                            contentColor = Color(0xFF0A0A0A)
                        )
                    ) { Text(confirmLabel, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}
