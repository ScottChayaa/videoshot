package com.xenyaa.videoshot.hd

import androidx.compose.ui.graphics.ImageBitmap
import com.xenyaa.videoshot.data.cache.entity.ThumbStateEntity
import com.xenyaa.videoshot.data.repo.FakeCacheRepo
import com.xenyaa.videoshot.data.repo.model.ShotRow
import com.xenyaa.videoshot.thumbs.FileThumbs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** ImageBitmap 要 Android 的 Bitmap，所以走 Robolectric */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class HdLoaderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val thumbs by lazy {
        FileThumbs(File(tmp.root, "thumbs"), Dispatchers.Unconfined, hdRoot = File(tmp.root, "hd720"))
    }
    private val cache = FakeCacheRepo()
    private var decode: (File) -> ImageBitmap? = { ImageBitmap(2, 2) }
    private val loader by lazy { HdLoader(thumbs, cache, { 5_000L }, Dispatchers.Unconfined) { decode(it) } }

    private fun shot(id: Long) = ShotRow(id, "v1", 10.0, "storyboard", 1, 2, "2026-01-01", null, null)

    private fun recordOk(id: Long, withFile: Boolean) = runBlocking {
        val bytes = if (withFile) thumbs.writeHd("v1", id, ByteArray(100)) else 100L
        cache.setHd(ThumbStateEntity(id, "v1", 2, 1, "ok", 0, 0, null), "ok", 1L, bytes)
    }

    @Test
    fun 硬碟有就讀並更新最後看過時間與修改時間() = runBlocking {
        recordOk(1, withFile = true)
        assertNotNull(loader.load(shot(1)))
        assertEquals(5_000L, cache.thumbState(1)!!.hdSeenAt)
        assertEquals(5_000_000L, thumbs.hdFileOf("v1", 1).lastModified())
        assertNotNull(loader.peek(1))
    }

    @Test
    fun 先讀進記憶體不算看過() = runBlocking {
        recordOk(1, withFile = true)
        val mtime = thumbs.hdFileOf("v1", 1).lastModified()
        loader.preload(shot(1))
        assertNotNull(loader.peek(1))
        assertEquals(1L, cache.thumbState(1)!!.hdSeenAt)
        assertEquals(mtime, thumbs.hdFileOf("v1", 1).lastModified())
    }

    @Test
    fun 先讀時沒有檔案什麼都不動() = runBlocking {
        recordOk(1, withFile = false)
        loader.preload(shot(1))
        assertNull(loader.peek(1))
        assertEquals("ok", cache.thumbState(1)!!.hdState)
    }

    @Test
    fun 檔案被清掉時改回沒有() = runBlocking {
        recordOk(1, withFile = false)
        assertNull(loader.load(shot(1)))
        val row = cache.thumbState(1)!!
        assertEquals("none", row.hdState)
        assertEquals(0L, row.hdBytes)
        assertNull(row.hdSeenAt)
    }

    @Test
    fun 壞檔刪掉並改回沒有() = runBlocking {
        recordOk(1, withFile = true)
        decode = { null }
        assertNull(loader.load(shot(1)))
        assertFalse(thumbs.hdFileOf("v1", 1).exists())
        assertEquals("none", cache.thumbState(1)!!.hdState)
    }

    @Test
    fun 記憶體只留五張() = runBlocking {
        for (id in 1L..6L) {
            recordOk(id, withFile = true)
            loader.load(shot(id))
        }
        assertNull(loader.peek(1))
        assertNotNull(loader.peek(2))
        assertNotNull(loader.peek(6))
    }
}
