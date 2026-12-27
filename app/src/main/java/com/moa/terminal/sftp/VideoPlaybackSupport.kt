package com.moa.terminal.sftp

import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File

/**
 * Asks Android's own decoder registry whether this exact local container track fits a decoder.
 * Returns null when the platform cannot inspect the file, so callers can still let MediaPlayer
 * try instead of rejecting an unknown-but-playable clip.
 */
object VideoPlaybackSupport {
    fun canDecode(file: File): Boolean? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("video/")) continue
                return MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(format) != null
            }
            null
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { extractor.release() }
        }
    }
}
