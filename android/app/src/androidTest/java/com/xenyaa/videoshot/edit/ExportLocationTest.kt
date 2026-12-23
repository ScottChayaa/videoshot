package com.xenyaa.videoshot.edit

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xenyaa.videoshot.core.timeline.ClipOrientation
import com.xenyaa.videoshot.core.timeline.ClipSource
import com.xenyaa.videoshot.core.timeline.SourceKind
import com.xenyaa.videoshot.core.timeline.newClipDraft
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 導出的影片不帶素材的拍攝位置：先做一支帶位置的小影片當素材，導出後讀不到位置才算過
 * 暫存檔都在 app 的 cacheDir，用完刪掉
 */
@RunWith(AndroidJUnit4::class)
class ExportLocationTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val input = File(context.cacheDir, "export-location-input.mp4")
    private val output = File(context.cacheDir, "export-location-output.mp4")

    @After
    fun cleanUp() {
        input.delete()
        output.delete()
    }

    @Test
    fun 導出的影片不帶素材的位置() = runBlocking {
        writeVideoWithLocation(input, latitude = 24.25f, longitude = 120.72f)
        assertNotNull("素材要先帶位置，不然這個測試證明不了什麼", locationOf(input))

        val source = ClipSource(
            id = 1, uri = Uri.fromFile(input).toString(), kind = SourceKind.VIDEO, takenAtMs = 0,
            durationMs = DURATION_MS, width = WIDTH, height = HEIGHT, rotation = 0,
        )
        Media3ClipExporter(context).export(newClipDraft(ClipOrientation.LANDSCAPE, listOf(source)), output) {}

        assertNull("導出的影片不該有位置", locationOf(output))
    }

    private fun locationOf(file: File): String? = MediaMetadataRetriever().run {
        try {
            setDataSource(file.absolutePath)
            extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION)
        } finally {
            release()
        }
    }

    /** 用 H.264 編碼器做一支灰色的 [DURATION_MS] 毫秒小影片，封裝時寫進位置 */
    private fun writeVideoWithLocation(file: File, latitude: Float, longitude: Float) {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 1_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        muxer.setLocation(latitude, longitude)
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val frames = (DURATION_MS * FPS / 1000).toInt()
            val info = MediaCodec.BufferInfo()
            var queued = 0
            var track = -1
            var done = false
            while (!done) {
                if (queued <= frames) {
                    val i = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (i >= 0) {
                        val buf = codec.getInputBuffer(i)!!
                        buf.clear()
                        val size = WIDTH * HEIGHT * 3 / 2
                        if (queued == frames) {
                            codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        } else {
                            buf.put(ByteArray(size) { 0x80.toByte() })
                            codec.queueInputBuffer(i, 0, size, queued * 1_000_000L / FPS, 0)
                        }
                        queued++
                    }
                }
                val o = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                    }
                    o >= 0 -> {
                        val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                        if (!isConfig && info.size > 0) muxer.writeSampleData(track, codec.getOutputBuffer(o)!!, info)
                        codec.releaseOutputBuffer(o, false)
                        done = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    }
                }
            }
            muxer.stop()
        } finally {
            codec.release()
            muxer.release()
        }
    }

    private companion object {
        const val WIDTH = 320
        const val HEIGHT = 240
        const val FPS = 30
        const val DURATION_MS = 1000L
        const val TIMEOUT_US = 10_000L
    }
}
