package com.moa.terminal.ui

import android.content.Context
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.media.AudioManager
import android.media.MediaPlayer
import android.util.AttributeSet
import android.view.Surface
import android.view.TextureView
import android.widget.FrameLayout
import android.widget.MediaController

/**
 * A MediaPlayer rendered through TextureView instead of VideoView's SurfaceView.
 *
 * Inside Compose, a SurfaceView gets its own compositor layer behind the Activity window. The
 * opaque Compose background covered that layer on the Galaxy Tab A11: MediaPlayer and the hardware
 * decoder were running, the timeline advanced, but every frame stayed hidden (a silent black
 * screen). TextureView draws into the normal view hierarchy, so Compose, the loading card and
 * MediaController all share the same visible layer. The public callback surface mirrors what the
 * VideoPlayerScreen needs and the playback controls are the same Android MediaController.
 */
class TextureVideoPlayer @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs), TextureView.SurfaceTextureListener, MediaController.MediaPlayerControl {

    private val textureView = TextureView(context)
    private val controller = MediaController(context)
    private var player: MediaPlayer? = null
    private var videoSurface: Surface? = null
    private var surfaceReady = false
    private var prepared = false
    private var readyNotified = false
    private var videoWidth = 0
    private var videoHeight = 0

    var videoPath: String? = null
        private set
    var onPrepared: (() -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    init {
        setBackgroundColor(Color.BLACK)
        addView(textureView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        textureView.surfaceTextureListener = this
        textureView.setOnClickListener {
            if (controller.isShowing) controller.hide() else controller.show()
        }
        controller.setMediaPlayer(this)
        controller.setAnchorView(this)
    }

    fun setVideo(path: String) {
        if (path == videoPath && player != null) return
        releasePlayer()
        videoPath = path
        videoWidth = 0
        videoHeight = 0
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setDataSource(path)
            mp.setAudioStreamType(AudioManager.STREAM_MUSIC)
            mp.setOnVideoSizeChangedListener { _, width, height ->
                videoWidth = width
                videoHeight = height
                requestLayout()
            }
            mp.setOnPreparedListener { loaded ->
                if (player !== loaded) return@setOnPreparedListener
                prepared = true
                videoSurface?.let { target ->
                    if (surfaceReady) runCatching { loaded.setSurface(target) }
                }
                startWhenReady()
            }
            mp.setOnCompletionListener {
                if (player === it) controller.show()
            }
            mp.setOnErrorListener { failed, what, extra ->
                if (player === failed) {
                    onError?.invoke(AppLocale.strings.videoCodecError(what, extra))
                }
                true
            }
            videoSurface?.let { if (surfaceReady) mp.setSurface(it) }
            mp.prepareAsync()
        } catch (t: Throwable) {
            onError?.invoke(AppLocale.strings.videoOpenError(t.message ?: t.javaClass.simpleName))
        }
    }

    private fun startWhenReady() {
        val mp = player ?: return
        if (!prepared || !surfaceReady || readyNotified) return
        try {
            mp.start()
            readyNotified = true
            controller.show()
            onPrepared?.invoke()
        } catch (t: Throwable) {
            onError?.invoke(AppLocale.strings.videoStartError(t.message ?: t.javaClass.simpleName))
        }
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        videoSurface?.release()
        videoSurface = Surface(texture)
        surfaceReady = true
        val mp = player
        if (mp != null) {
            runCatching { mp.setSurface(videoSurface) }
            startWhenReady()
        }
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        controller.hide()
        val mp = player
        if (mp != null) {
            if (runCatching { mp.isPlaying }.getOrDefault(false)) {
                runCatching { mp.pause() }
                readyNotified = false
            }
            runCatching { mp.setSurface(null) }
        }
        surfaceReady = false
        videoSurface?.release()
        videoSurface = null
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val measuredWidth: Int
        val measuredHeight: Int
        if (videoWidth > 0 && videoHeight > 0 && width > 0 && height > 0) {
            val videoAspect = videoWidth.toFloat() / videoHeight.toFloat()
            if (width.toFloat() / height.toFloat() > videoAspect) {
                measuredHeight = height
                measuredWidth = (height * videoAspect).toInt()
            } else {
                measuredWidth = width
                measuredHeight = (width / videoAspect).toInt()
            }
        } else {
            measuredWidth = width
            measuredHeight = height
        }
        setMeasuredDimension(measuredWidth, measuredHeight)
        // TextureView is a real child in this FrameLayout. A custom onMeasure must measure that
        // child too: otherwise it stays 0x0, never creates a SurfaceTexture, and
        // onSurfaceTextureAvailable is never called (MediaPlayer prepares but waits forever).
        textureView.measure(
            MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY)
        )
    }

    fun release() {
        runCatching { controller.hide() }
        releasePlayer()
        videoSurface?.release()
        videoSurface = null
        surfaceReady = false
    }

    private fun releasePlayer() {
        readyNotified = false
        prepared = false
        val old = player
        player = null
        if (old != null) {
            runCatching { old.stop() }
            runCatching { old.reset() }
            runCatching { old.release() }
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        release()
    }

    override fun start() {
        if (player != null && prepared && surfaceReady) {
            runCatching { player?.start() }
        }
    }

    override fun pause() {
        runCatching { player?.pause() }
    }

    override fun getDuration(): Int = runCatching { player?.duration ?: 0 }.getOrDefault(0).coerceAtLeast(0)

    override fun getCurrentPosition(): Int = runCatching { player?.currentPosition ?: 0 }.getOrDefault(0).coerceAtLeast(0)

    override fun seekTo(pos: Int) {
        runCatching { player?.seekTo(pos) }
    }

    override fun isPlaying(): Boolean = runCatching { player?.isPlaying == true }.getOrDefault(false)

    override fun getBufferPercentage(): Int {
        val duration = duration
        return if (duration > 0) ((currentPosition.toLong() * 100L) / duration).toInt().coerceIn(0, 100) else 0
    }

    override fun canPause(): Boolean = true

    override fun canSeekBackward(): Boolean = true

    override fun canSeekForward(): Boolean = true

    override fun getAudioSessionId(): Int = runCatching { player?.audioSessionId ?: 0 }.getOrDefault(0)

}
