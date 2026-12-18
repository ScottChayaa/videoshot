package com.xenyaa.videoshot.hd

import com.xenyaa.videoshot.data.cache.entity.ThumbStateEntity
import com.xenyaa.videoshot.data.repo.FakeCacheRepo
import com.xenyaa.videoshot.data.repo.model.ShotRow
import com.xenyaa.videoshot.thumbs.FileThumbs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.coroutines.CoroutineContext

class HdCacheKeeperTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val hdRoot get() = File(tmp.root, "hd720")
    private val thumbs by lazy { FileThumbs(File(tmp.root, "thumbs"), Dispatchers.Unconfined, hdRoot = hdRoot) }
    private val cache = FakeCacheRepo()

    private fun shot(id: Long, video: String = "v1") = ShotRow(id, video, 1.0, "storyboard", 3, 0, "2026-01-01", null, null)

    /** 寫一張 720p 並記成「有」 */
    private suspend fun stored(id: Long, seenAt: Long?, bytes: Int = 10, video: String = "v1") {
        thumbs.writeHd(video, id, ByteArray(bytes))
        cache.setHd(ThumbStateEntity(id, video, 3, 0, "ok", 0, 0L, null), "ok", seenAt, bytes.toLong())
    }

    private fun keeper(newest: List<ShotRow> = emptyList(), limit: Long = 1_000_000, io: CoroutineDispatcher = Dispatchers.Unconfined) =
        HdCacheKeeper(cache, thumbs, newest = { newest }, nowSec = { 1_700_000_000L }, limitBytes = limit, io = io)

    @Test
    fun 檢查檔案在不在不佔呼叫端的執行緒() = runTest {
        stored(1, seenAt = 5)
        var dispatched = 0
        val io = object : CoroutineDispatcher() {
            override fun isDispatchNeeded(context: CoroutineContext) = true
            override fun dispatch(context: CoroutineContext, block: Runnable) { dispatched++; block.run() }
        }
        keeper(io = io).tidy()
        assertTrue(dispatched > 0)
    }

    @Test
    fun 檔案不見的改回沒有並扣掉大小() = runTest {
        stored(1, seenAt = 5)
        stored(2, seenAt = 5)
        thumbs.hdFileOf("v1", 1).delete()
        keeper().tidy()
        assertEquals("none", cache.thumbState(1)!!.hdState)
        assertEquals("ok", cache.thumbState(2)!!.hdState)
        assertEquals(10L, cache.hdBytesTotal())
    }

    @Test
    fun 清掉暫存檔() = runTest {
        stored(1, seenAt = 5)
        val half = File(hdRoot, "v1/2.webp.tmp").apply { writeBytes(byteArrayOf(1)) }
        keeper().tidy()
        assertFalse(half.exists())
        assertTrue(thumbs.hdFileOf("v1", 1).exists())
    }

    @Test
    fun 最新那批改修改時間() = runTest {
        stored(1, seenAt = 5)
        stored(2, seenAt = 5)
        thumbs.hdFileOf("v1", 2).setLastModified(1_000L)
        keeper(newest = listOf(shot(1))).tidy()
        assertEquals(1_700_000_000_000L, thumbs.hdFileOf("v1", 1).lastModified())
        assertEquals(1_000L, thumbs.hdFileOf("v1", 2).lastModified())
    }

    @Test
    fun 超過上限刪最久沒看過的_最新的不刪() = runTest {
        stored(1, seenAt = null)
        stored(2, seenAt = 10)
        stored(3, seenAt = 50)
        stored(4, seenAt = 90)
        keeper(newest = listOf(shot(1)), limit = 20).tidy()
        assertTrue(thumbs.hdFileOf("v1", 1).exists())
        assertFalse(thumbs.hdFileOf("v1", 2).exists())
        assertFalse(thumbs.hdFileOf("v1", 3).exists())
        assertTrue(thumbs.hdFileOf("v1", 4).exists())
        assertEquals(listOf("ok", "none", "none", "ok"), (1L..4L).map { cache.thumbState(it)!!.hdState })
        assertEquals(20L, cache.hdBytesTotal())
    }
}
