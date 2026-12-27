package com.moa.terminal.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.media.ExifInterface
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.moa.terminal.MoaViewModel
import com.moa.terminal.Overlay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@Composable
fun ImageViewerScreen(vm: MoaViewModel, overlay: Overlay.Image) {
    val s = LocalStrings.current
    BackHandler(enabled = true) { vm.closeViewer() }
    var bitmap by remember(overlay.file) { mutableStateOf<Bitmap?>(null) }
    var error by remember(overlay.file) { mutableStateOf<String?>(null) }
    var loading by remember(overlay.file) { mutableStateOf(true) }
    var scale by remember(overlay.file) { mutableFloatStateOf(1f) }
    var offset by remember(overlay.file) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(overlay.file) {
        loading = true
        error = null
        try {
            val decoded = withContext(Dispatchers.IO) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(overlay.file.absolutePath, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
                var sample = 1
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                while (maxDim / sample > 3600) sample *= 2
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val raw = BitmapFactory.decodeFile(overlay.file.absolutePath, opts) ?: return@withContext null
                applyExifOrientation(overlay.file, raw)
            }
            if (decoded == null) {
                error = s.imageDecodeError
            } else {
                bitmap = decoded
            }
        } catch (t: Throwable) {
            error = s.imageDisplayError(t.message ?: t.javaClass.simpleName)
        } finally {
            loading = false
        }
    }

    // Delete temporary preview cache immediately when leaving the viewer.
    DisposableEffect(overlay.file) {
        val fileToClean = overlay.file
        onDispose {
            bitmap = null
            deleteTempPreviewAsync(fileToClean)
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF020403))) {
        Surface(color = MoaPanel, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.closeViewer() }) {
                    Icon(Icons.Outlined.ArrowBack, contentDescription = s.imageCloseCd, tint = MoaText)
                }
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(overlay.name, color = MoaText, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val info = bitmap?.let { "${it.width} × ${it.height}px" } ?: s.imageLabel
                    Text("$info  ·  ${overlay.path}", color = MoaMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (scale > 1.01f || offset != Offset.Zero) {
                    IconButton(onClick = { scale = 1f; offset = Offset.Zero }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = s.imageZoomResetCd, tint = MoaTealBright)
                    }
                }
                Surface(shape = RoundedCornerShape(8.dp), color = MoaSurfaceHigh, border = BorderStroke(1.dp, MoaBorder)) {
                    Text(
                        if (scale > 1.01f) String.format(Locale.US, "%.1f×", scale) else s.imagePinchHint,
                        color = MoaMuted,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
            }
        }
        Box(
            modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds()
                .onSizeChanged { containerSize = it }
                .transformable(
                    state = rememberTransformableState { zoomChange, panChange, _ ->
                        val newScale = (scale * zoomChange).coerceIn(1f, 8f)
                        scale = newScale
                        if (newScale <= 1f) {
                            offset = Offset.Zero
                        } else {
                            val maxX = containerSize.width * (newScale - 1f) / 2f
                            val maxY = containerSize.height * (newScale - 1f) / 2f
                            offset = Offset(
                                (offset.x + panChange.x).coerceIn(-maxX, maxX),
                                (offset.y + panChange.y).coerceIn(-maxY, maxY)
                            )
                        }
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            val bmp = bitmap
            when {
                loading -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = MoaTeal)
                    Spacer(Modifier.height(14.dp))
                    Text(s.imageLoading, color = MoaMuted, fontSize = 13.sp)
                }
                error != null -> Column(Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(s.imageLoadErrorTitle, color = MoaText, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(error ?: "", color = MoaMuted, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 20.sp)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { vm.closeViewer() }, shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = MoaTeal, contentColor = Color(0xFF0A0A0A))) {
                        Text(s.backToFileList, fontWeight = FontWeight.Bold)
                    }
                }
                bmp != null -> Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = overlay.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
                )
            }
        }
        if (bitmap != null) {
            Row(Modifier.fillMaxWidth().background(MoaPanel).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(s.imageFooterHint, color = MoaMuted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                Text(overlay.file.let { formatPreviewBytes(it.length()) }, color = MoaFaint, fontSize = 11.sp)
            }
        }
    }
}

@Composable
fun VideoPlayerScreen(vm: MoaViewModel, overlay: Overlay.Video) {
    val s = LocalStrings.current
    BackHandler(enabled = true) { vm.closeViewer() }
    val context = LocalContext.current
    var error by remember(overlay.file) { mutableStateOf<String?>(null) }
    var prepared by remember(overlay.file) { mutableStateOf(false) }
    var videoView by remember(overlay.file) { mutableStateOf<TextureVideoPlayer?>(null) }
    val activity = remember(context) { context.findActivity() }

    // Release player and immediately delete the temporary video cache file on close.
    DisposableEffect(overlay.file) {
        val fileToClean = overlay.file
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            runCatching { videoView?.release() }
            deleteTempPreviewAsync(fileToClean)
        }
    }

    Column(Modifier.fillMaxSize().background(AndroidColor.BLACK.toComposeColor())) {
        Surface(color = MoaPanel, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.closeViewer() }) {
                    Icon(Icons.Outlined.ArrowBack, contentDescription = s.videoCloseCd, tint = MoaText)
                }
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(overlay.name, color = MoaText, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.videoSubtitle, color = MoaMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.padding(end = 10.dp).clipToBounds()) {
                    Text("${formatPreviewBytes(overlay.file.length())}  ·  ${s.videoCacheLabel}", color = MoaFaint, fontSize = 11.sp)
                }
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black), contentAlignment = Alignment.Center) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    TextureVideoPlayer(ctx).apply {
                        onPrepared = { prepared = true }
                        onError = { message ->
                            error = message
                            prepared = true
                        }
                        setVideo(overlay.file.absolutePath)
                        videoView = this
                    }
                },
                update = { view ->
                    videoView = view
                    if (view.videoPath != overlay.file.absolutePath) view.setVideo(overlay.file.absolutePath)
                }
            )
            if (!prepared && error == null) {
                Column(Modifier.background(Color(0xAA000000), RoundedCornerShape(18.dp)).padding(horizontal = 26.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = MoaTeal)
                    Spacer(Modifier.height(12.dp))
                    Text(s.videoPreparing, color = MoaText, fontSize = 13.sp)
                }
            }
            error?.let { message ->
                Surface(
                    modifier = Modifier.padding(24.dp).fillMaxWidth(0.9f),
                    shape = RoundedCornerShape(22.dp),
                    color = MoaSurface,
                    border = BorderStroke(1.dp, MoaDanger.copy(alpha = 0.4f))
                ) {
                    Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(s.videoPlayErrorTitle, color = MoaText, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Spacer(Modifier.height(8.dp))
                        Text(message, color = MoaMuted, fontSize = 13.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = { vm.closeViewer() }, shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = MoaTeal, contentColor = Color(0xFF0A0A0A))) {
                            Text(s.backToFileList, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private fun applyExifOrientation(file: File, bitmap: Bitmap): Bitmap {
    val orientation = runCatching {
        ExifInterface(file.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f)
            matrix.postScale(-1f, 1f)
        }
        else -> return bitmap
    }
    return try {
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed !== bitmap) bitmap.recycle()
        transformed
    } catch (_: Throwable) {
        bitmap
    }
}

private fun deleteTempPreviewAsync(file: File) {
    Thread({
        runCatching { file.delete() }
        runCatching { File(file.parentFile, file.name + ".part").delete() }
    }, "hanter-preview-delete").apply { isDaemon = true; start() }
}

private fun formatPreviewBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble() / 1024.0
    var idx = 0
    while (value >= 1024.0 && idx < units.lastIndex) {
        value /= 1024.0
        idx++
    }
    return String.format(Locale.US, if (value >= 100) "%.0f %s" else "%.1f %s", value, units[idx])
}

private fun Int.toComposeColor(): Color = Color(this)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
