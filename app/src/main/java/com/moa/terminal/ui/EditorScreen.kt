package com.moa.terminal.ui

import android.graphics.Paint
import android.graphics.Typeface
import android.text.method.LinkMovementMethod
import android.view.KeyEvent as AndroidKeyEvent
import android.widget.TextView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Redo
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import com.moa.terminal.MoaViewModel
import com.moa.terminal.editor.EditorMove
import com.moa.terminal.editor.EditorState
import com.moa.terminal.editor.EditorViewport
import com.moa.terminal.sftp.validateRemoteName
import io.noties.markwon.Markwon
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.ext.tasklist.TaskListPlugin

@Composable
fun EditorScreen(vm: MoaViewModel) {
    val s = LocalStrings.current
    val editor = vm.editor ?: run {
        vm.closeViewer()
        return
    }
    var discardOpen by remember(editor.path) { mutableStateOf(false) }
    var saveChoiceOpen by remember(editor.path) { mutableStateOf(false) }
    var saveAsOpen by remember(editor.path) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    fun requestClose() {
        if (editor.saving) return
        if (editor.dirty) discardOpen = true else vm.discardEditorAndClose()
    }
    fun requestSaveChoice() {
        if (!editor.saving) saveChoiceOpen = true
    }
    LaunchedEffect(editor.saveChoiceRequest) {
        if (editor.saveChoiceRequest > 0 && !editor.saving) saveChoiceOpen = true
    }
    BackHandler(enabled = true) { requestClose() }

    Column(Modifier.fillMaxSize().background(MoaBg)) {
        Surface(color = MoaPanel, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { requestClose() }, modifier = Modifier.focusProperties { canFocus = false }) {
                    Icon(Icons.Outlined.ArrowBack, contentDescription = s.editorCloseCd, tint = MoaText)
                }
                Column(Modifier.weight(1f).padding(start = 2.dp, end = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            editor.name,
                            color = MoaText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (editor.dirty) {
                            Spacer(Modifier.width(7.dp))
                            Box(Modifier.size(7.dp).clip(RoundedCornerShape(4.dp)).background(MoaAmber))
                        }
                    }
                    Text(
                        editor.path + "  ·  " + when {
                            editor.saving -> s.saving
                            editor.dirty -> s.editorUnsaved
                            else -> s.saved
                        },
                        color = when {
                            editor.saving -> MoaAmber
                            editor.dirty -> MoaAmber
                            else -> MoaMuted
                        },
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { editor.undo() }, enabled = editor.undoAvailable, modifier = Modifier.focusProperties { canFocus = false }) {
                    Icon(Icons.Outlined.Undo, contentDescription = s.editorUndoCd, tint = if (editor.undoAvailable) MoaText else MoaFaint)
                }
                IconButton(onClick = { editor.redo() }, enabled = editor.redoAvailable, modifier = Modifier.focusProperties { canFocus = false }) {
                    Icon(Icons.Outlined.Redo, contentDescription = s.editorRedoCd, tint = if (editor.redoAvailable) MoaText else MoaFaint)
                }
                if (editor.isMarkdown) {
                    Surface(
                        shape = RoundedCornerShape(11.dp),
                        color = if (editor.preview) MoaTeal else MoaSurfaceHigh,
                        border = BorderStroke(1.dp, if (editor.preview) MoaTeal else MoaBorder),
                        modifier = Modifier.clip(RoundedCornerShape(11.dp)).focusProperties { canFocus = false }.clickable { editor.preview = !editor.preview }
                    ) {
                        Row(Modifier.height(36.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (editor.preview) Icons.Outlined.Edit else Icons.Outlined.Visibility,
                                contentDescription = null,
                                tint = if (editor.preview) Color(0xFF0A0A0A) else MoaTealBright,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(if (editor.preview) s.edit else s.editorPreview, color = if (editor.preview) Color(0xFF0A0A0A) else MoaTealBright, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                }
                Button(
                    onClick = { requestSaveChoice() },
                    enabled = !editor.saving,
                    shape = RoundedCornerShape(11.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MoaTeal,
                        contentColor = Color(0xFF0A0A0A),
                        disabledContainerColor = MoaSurfaceHigh,
                        disabledContentColor = MoaFaint
                    ),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("editor-save-button").focusProperties { canFocus = false }
                ) {
                    if (editor.saving) {
                        CircularProgressIndicator(color = Color(0xFF0A0A0A), strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(if (editor.saving) s.saving else s.save, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Spacer(Modifier.width(4.dp))
            }
        }

        if (editor.isMarkdown && !editor.preview) {
            Surface(color = MoaPanel.copy(alpha = 0.55f), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.clip(RoundedCornerShape(6.dp)).background(MoaTeal.copy(alpha = 0.14f)).padding(horizontal = 7.dp, vertical = 3.dp)) {
                        Text(s.editorMarkdownBadge, color = MoaTealBright, fontWeight = FontWeight.Bold, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                    }
                    Spacer(Modifier.width(9.dp))
                    Text(s.editorMarkdownHint, color = MoaMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        editor.error?.let { message ->
            Surface(color = Color(0xFF0B1A10), modifier = Modifier.fillMaxWidth()) {
                Text(s.editorSaveErrorPrefix(message), color = Color(0xFFD9FFE2), fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp))
            }
        }

        if (editor.isMarkdown && editor.preview) {
            MarkdownPreview(editor.value.text, Modifier.fillMaxWidth().weight(1f))
        } else {
            EditorTextArea(
                editor = editor,
                clipboard = clipboard,
                onSaveChoice = { requestSaveChoice() },
                onSaveAs = { if (!editor.saving) saveAsOpen = true },
                modifier = Modifier.fillMaxWidth().weight(1f)
            )
        }

        Surface(color = MoaPanel, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        editor.isPython -> s.editorStatusPython
                        editor.isMarkdown -> s.editorStatusMarkdown
                        editor.isCode -> s.editorStatusCode
                        else -> s.editorStatusText
                    },
                    color = MoaFaint,
                    fontSize = 11.sp
                )
                Spacer(Modifier.weight(1f))
                Text(s.editorCharLineCount(editor.value.text.length, editor.lineCount), color = MoaFaint, fontSize = 11.sp)
            }
        }
    }

    if (saveChoiceOpen) {
        EditorSaveChoiceDialog(
            name = editor.name,
            onDismiss = { saveChoiceOpen = false },
            onOverwrite = {
                saveChoiceOpen = false
                vm.saveEditor()
            },
            onSaveAs = {
                saveChoiceOpen = false
                saveAsOpen = true
            }
        )
    }

    if (saveAsOpen) {
        EditorSaveAsDialog(
            currentName = editor.name,
            currentPath = editor.path,
            onDismiss = { saveAsOpen = false },
            onConfirm = { newName ->
                saveAsOpen = false
                vm.saveEditorAs(newName)
            }
        )
    }

    if (discardOpen) {
        ConfirmDialog(
            title = s.editorDiscardTitle,
            message = s.editorDiscardMsg(editor.name),
            confirmLabel = s.editorDiscardConfirm,
            danger = true,
            onDismiss = { discardOpen = false },
            onConfirm = {
                discardOpen = false
                vm.discardEditorAndClose()
            }
        )
    }
}

@Composable
private fun EditorTextArea(
    editor: EditorState,
    clipboard: androidx.compose.ui.platform.ClipboardManager,
    onSaveChoice: () -> Unit,
    onSaveAs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val digits = editor.lineCount.toString().length
    val gutterWidth = (digits * 9 + 24).coerceIn(42, 96).dp
    val topPadding = 12.dp
    val bottomPadding = 32.dp
    val numberPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MoaFaint.toArgb()
            typeface = Typeface.MONOSPACE
            textSize = with(density) { 15.sp.toPx() }
            textAlign = Paint.Align.RIGHT
        }
    }
    val numberGap = with(density) { 8.dp.toPx() }

    BoxWithConstraints(modifier.background(MoaBg)) {
        val viewportHeight = maxHeight
        val viewportHeightPx = with(density) { viewportHeight.toPx() }
        val topPx = with(density) { topPadding.toPx() }
        val cullMarginPx = with(density) { 40.dp.toPx() }
        LaunchedEffect(editor.value.selection, editor.activeCursorOffset, textLayout, viewportHeight) {
            val layout = textLayout ?: return@LaunchedEffect
            val offset = editor.activeCursorOffset.coerceIn(0, layout.layoutInput.text.length)
            val cursor = layout.getCursorRect(offset)
            val margin = with(density) { 8.dp.toPx() }
            val target = EditorViewport.scrollTarget(
                currentScroll = scrollState.value,
                viewportHeight = viewportHeightPx,
                caretTop = topPx + cursor.top,
                caretBottom = topPx + cursor.bottom,
                margin = margin
            )
            if (target != null && target != scrollState.value) {
                scrollState.scrollTo(target)
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .heightIn(min = viewportHeight)
        ) {
            Canvas(Modifier.matchParentSize().testTag("editor-line-numbers")) {
                val gutterPx = with(density) { gutterWidth.toPx() }
                drawRect(color = MoaPanel, topLeft = Offset.Zero, size = Size(gutterPx, size.height))
                drawLine(
                    color = MoaBorder,
                    start = Offset(gutterPx - with(density) { 1.dp.toPx() / 2f }, 0f),
                    end = Offset(gutterPx - with(density) { 1.dp.toPx() / 2f }, size.height),
                    strokeWidth = with(density) { 1.dp.toPx() }
                )
                val layout = textLayout ?: return@Canvas
                val text = editor.value.text
                // O(N) incremental logical line counter with viewport culling.
                var logicalLine = 0
                val visibleTop = scrollState.value - cullMarginPx
                val visibleBottom = scrollState.value + viewportHeightPx + cullMarginPx
                for (line in 0 until layout.lineCount) {
                    val start = layout.getLineStart(line)
                    if (start == 0 || (start <= text.length && text[start - 1] == '\n')) {
                        logicalLine++
                        val baseline = topPx + layout.getLineBaseline(line)
                        if (baseline >= visibleTop && baseline <= visibleBottom) {
                            drawContext.canvas.nativeCanvas.drawText(
                                logicalLine.toString(),
                                gutterPx - numberGap,
                                baseline,
                                numberPaint
                            )
                        }
                    }
                }
            }
            BasicTextField(
                value = editor.value,
                onValueChange = { editor.onValueChange(it) },
                onTextLayout = { textLayout = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = gutterWidth + 10.dp, end = 12.dp, top = topPadding, bottom = bottomPadding)
                    .testTag("editor-text-field")
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val native = event.nativeKeyEvent
                        val ctrl = event.isCtrlPressed ||
                            (native.metaState and (
                                AndroidKeyEvent.META_CTRL_ON or
                                    AndroidKeyEvent.META_CTRL_LEFT_ON or
                                    AndroidKeyEvent.META_CTRL_RIGHT_ON
                                )) != 0
                        val shift = event.isShiftPressed
                        val direction = when (event.key) {
                            Key.DirectionLeft -> EditorMove.LEFT
                            Key.DirectionRight -> EditorMove.RIGHT
                            Key.DirectionUp -> EditorMove.UP
                            Key.DirectionDown -> EditorMove.DOWN
                            else -> null
                        }
                        when {
                            event.key == Key.Tab -> {
                                if (shift) editor.dedentCurrentLine() else editor.insertIndent()
                                true
                            }
                            ctrl && native.keyCode == AndroidKeyEvent.KEYCODE_C -> {
                                editor.copySelection()?.let { clipboard.setText(AnnotatedString(it)) }
                                true
                            }
                            ctrl && native.keyCode == AndroidKeyEvent.KEYCODE_X -> {
                                editor.cutSelection()?.let { clipboard.setText(AnnotatedString(it)) }
                                true
                            }
                            ctrl && native.keyCode == AndroidKeyEvent.KEYCODE_V -> {
                                clipboard.getText()?.text?.let { editor.pasteClipboardText(it) }
                                true
                            }
                            ctrl && native.keyCode == AndroidKeyEvent.KEYCODE_A -> {
                                editor.selectAll()
                                true
                            }
                            ctrl && native.keyCode == AndroidKeyEvent.KEYCODE_Z -> {
                                if (shift) editor.redo() else editor.undo()
                                true
                            }
                            ctrl && native.keyCode == AndroidKeyEvent.KEYCODE_Y -> {
                                editor.redo()
                                true
                            }
                            ctrl && native.keyCode == AndroidKeyEvent.KEYCODE_S -> {
                                if (shift) onSaveAs() else onSaveChoice()
                                true
                            }
                            event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                                if (!editor.saving) editor.insertNewline()
                                true
                            }
                            shift && direction != null -> {
                                editor.extendSelection(direction)
                                true
                            }
                            event.key == Key.DirectionLeft -> {
                                editor.moveHorizontally(EditorMove.LEFT)
                                true
                            }
                            event.key == Key.DirectionRight -> {
                                editor.moveHorizontally(EditorMove.RIGHT)
                                true
                            }
                            event.key == Key.DirectionUp -> {
                                editor.moveVertically(EditorMove.UP)
                                true
                            }
                            event.key == Key.DirectionDown -> {
                                editor.moveVertically(EditorMove.DOWN)
                                true
                            }
                            else -> false
                        }
                    },
                textStyle = TextStyle(
                    color = MoaText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 15.sp,
                    lineHeight = 24.sp,
                    letterSpacing = 0.sp
                ),
                cursorBrush = SolidColor(MoaTealBright),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Default,
                    autoCorrect = false
                )
            )
        }
    }
}

@Composable
private fun EditorSaveChoiceDialog(
    name: String,
    onDismiss: () -> Unit,
    onOverwrite: () -> Unit,
    onSaveAs: () -> Unit
) {
    val s = LocalStrings.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(24.dp), color = MoaSurface, border = BorderStroke(1.dp, MoaBorder), modifier = Modifier.widthIn(max = 520.dp)) {
            Column(Modifier.padding(22.dp)) {
                Text(s.editorSaveChoiceTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MoaText)
                Spacer(Modifier.height(9.dp))
                Text(s.editorSaveChoiceDesc(name), color = MoaMuted, fontSize = 14.sp, lineHeight = 21.sp)
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onOverwrite,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MoaTeal, contentColor = Color(0xFF0A0A0A)),
                    modifier = Modifier.fillMaxWidth().testTag("editor-overwrite")
                ) { Text(s.editorOverwrite, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onSaveAs,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MoaSurfaceHigh, contentColor = MoaText),
                    border = BorderStroke(1.dp, MoaBorder),
                    modifier = Modifier.fillMaxWidth().testTag("editor-save-as")
                ) { Text(s.editorSaveAs, fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(s.cancel) }
                }
            }
        }
    }
}

@Composable
private fun EditorSaveAsDialog(
    currentName: String,
    currentPath: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val s = LocalStrings.current
    var name by remember { mutableStateOf(currentName) }
    var error by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(24.dp), color = MoaSurface, border = BorderStroke(1.dp, MoaBorder), modifier = Modifier.widthIn(max = 520.dp)) {
            Column(Modifier.padding(22.dp)) {
                Text(s.editorSaveAs, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MoaText)
                Spacer(Modifier.height(8.dp))
                Text(s.editorSaveAsDesc(currentName), color = MoaMuted, fontSize = 13.sp, lineHeight = 20.sp)
                Spacer(Modifier.height(6.dp))
                Text(currentPath.substringBeforeLast('/', "").ifEmpty { "/" } + "/", color = MoaFaint, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.replace("\n", "").take(255); error = null },
                    singleLine = true,
                    placeholder = { Text(s.editorSaveAsPlaceholder, fontSize = 13.sp) },
                    modifier = Modifier.fillMaxWidth().testTag("editor-save-as-name"),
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
                            if (trimmed == currentName) {
                                error = s.editorSaveAsSameNameError
                            } else {
                                try {
                                    validateRemoteName(trimmed)
                                    onConfirm(trimmed)
                                } catch (t: Throwable) {
                                    error = t.message ?: s.sftpMsgInvalidName
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MoaTeal, contentColor = Color(0xFF0A0A0A)),
                        modifier = Modifier.testTag("editor-save-as-confirm")
                    ) { Text(s.editorSaveAsConfirm, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun MarkdownPreview(markdown: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val markwon = remember(context) {
        Markwon.builder(context)
            .usePlugin(StrikethroughPlugin.create())
            .usePlugin(TablePlugin.create(context))
            .usePlugin(TaskListPlugin.create(context))
            .build()
    }
    AndroidView(
        modifier = modifier.background(MoaBg),
        factory = { ctx ->
            TextView(ctx).apply {
                setBackgroundColor(0xFF020403.toInt())
                setTextColor(0xFFE2FFE9.toInt())
                setLinkTextColor(0xFF33FF66.toInt())
                textSize = 15f
                setLineSpacing(0f, 1.25f)
                setPadding((20 * ctx.resources.displayMetrics.density).toInt(), (16 * ctx.resources.displayMetrics.density).toInt(), (20 * ctx.resources.displayMetrics.density).toInt(), (40 * ctx.resources.displayMetrics.density).toInt())
                movementMethod = LinkMovementMethod.getInstance()
                setTextIsSelectable(true)
            }
        },
        update = { view -> markwon.setMarkdown(view, markdown) }
    )
}
