package com.xenyaa.videoshot.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xenyaa.videoshot.data.cache.CacheDatabase
import com.xenyaa.videoshot.data.cache.entity.DraftEntity
import com.xenyaa.videoshot.data.cache.entity.ThumbStateEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CacheDbTest {

    private lateinit var db: CacheDatabase

    @Before fun setUp() { db = inMemoryCacheDb() }
    @After fun tearDown() { db.close() }

    private fun state(frameIndex: Int, state: String = "missing") =
        ThumbStateEntity(frameIndex + 1L, "v1", 3, frameIndex, state, 0, 0L, null)

    @Test
    fun 同一張照片只會有一列() = runTest {
        db.thumbStateDao().upsert(state(0))
        db.thumbStateDao().upsert(state(0, state = "ok"))
        assertEquals(1, db.thumbStateDao().countOfVideo("v1"))
        assertEquals("ok", db.thumbStateDao().byShot(1)!!.state)
    }

    @Test
    fun 同一格的不同照片各自一列() = runTest {
        db.thumbStateDao().upsert(state(0))
        db.thumbStateDao().upsert(ThumbStateEntity(99, "v1", 3, 0, "missing", 0, 0L, null))
        assertEquals(2, db.thumbStateDao().countOfVideo("v1"))
    }

    @Test
    fun 只撈指定照片的列() = runTest {
        db.thumbStateDao().upsert(ThumbStateEntity(1, "v1", 3, 0, "missing", 0, 0L, null))
        db.thumbStateDao().upsert(ThumbStateEntity(2, "v1", 3, 1, "ok", 0, 0L, null))
        db.thumbStateDao().upsert(ThumbStateEntity(3, "v1", 3, 2, "lost", 6, 0L, "retries_exhausted"))

        assertEquals(listOf(1L, 3L), db.thumbStateDao().byShots(listOf(1L, 3L, 99L)).map { it.shotId }.sorted())
    }

    @Test
    fun 草稿只留最近一支() = runTest {
        db.draftDao().put(DraftEntity("v1", 2, """{"picked":[1,2]}""", 1L))
        db.draftDao().put(DraftEntity("v2", 3, """{"picked":[9]}""", 2L))
        val current = db.draftDao().current()
        assertEquals("v2", current!!.videoId)
        assertEquals(1, db.draftDao().count())
    }

    @Test
    fun 草稿刪得掉() = runTest {
        db.draftDao().put(DraftEntity("v1", 1, "{}", 1L))
        db.draftDao().clear()
        assertNull(db.draftDao().current())
    }
}

@RunWith(AndroidJUnit4::class)
class CacheRepoTest {

    private lateinit var db: CacheDatabase
    private lateinit var repo: com.xenyaa.videoshot.data.repo.CacheRepo

    @Before fun setUp() {
        db = inMemoryCacheDb()
        repo = com.xenyaa.videoshot.data.repo.RoomCacheRepo(db, kotlinx.coroutines.Dispatchers.IO)
    }

    @After fun tearDown() { db.close() }

    @Test
    fun 批次寫入縮圖狀態並照照片撈回來() = runTest {
        repo.putThumbStates(
            listOf(
                ThumbStateEntity(1L, "v1", 3, 0, "missing", 0, 100L, null),
                ThumbStateEntity(2L, "v1", 3, 1, "missing", 0, 900L, null),
                ThumbStateEntity(3L, "v1", 3, 2, "ok", 0, 0L, null),
            )
        )
        assertEquals(listOf(0, 2), repo.thumbStates((1L..1200L).filter { it != 2L }).mapNotNull { it.frameIndex }.sorted()) // 超過一批 500 張
        assertEquals("ok", repo.thumbState(3L)!!.state)
    }

    @Test
    fun 回填寫回舊列不蓋掉720p狀態() = runTest {
        val row = ThumbStateEntity(1L, "v1", 3, 0, "missing", 0, 100L, null)
        repo.putThumbStates(listOf(row))
        repo.setHd(row, "ok", 100L, 64_000L)
        // 回填手上拿的是截圖寫入之前讀到的舊列
        repo.putThumbStates(listOf(row.copy(state = "lost", lostReason = "retries_exhausted")))
        val got = repo.thumbState(1L)!!
        assertEquals("lost", got.state)
        assertEquals("ok", got.hdState)
        assertEquals(64_000L, got.hdBytes)
        assertEquals(100L, got.hdSeenAt)
    }

    @Test
    fun 沒有那一列時setHd插入base() = runTest {
        repo.setHd(ThumbStateEntity(7L, "v2", 2, 5, "missing", 0, 50L, null), "unplayable", null, 0L)
        val got = repo.thumbState(7L)!!
        assertEquals("v2", got.videoId)
        assertEquals(5, got.frameIndex)
        assertEquals("missing", got.state)
        assertEquals("unplayable", got.hdState)
    }

    @Test
    fun 同支影片不能播改回沒有() = runTest {
        val base = ThumbStateEntity(1L, "v1", 3, 0, "ok", 0, 0L, null)
        repo.putThumbStates(listOf(base, base.copy(shotId = 2L), base.copy(shotId = 3L), base.copy(shotId = 4L, videoId = "v9")))
        repo.setHd(base, "unplayable", null, 0L)
        repo.setHd(base.copy(shotId = 2L), "unplayable", null, 0L)
        repo.setHd(base.copy(shotId = 3L), "skip", null, 0L)
        repo.setHd(base.copy(shotId = 4L, videoId = "v9"), "unplayable", null, 0L)
        repo.hdUnplayableToNone("v1")
        assertEquals(listOf("none", "none", "skip", "unplayable"), (1L..4L).map { repo.thumbState(it)!!.hdState })
    }

    @Test
    fun 更新最後看過時間() = runTest {
        val row = ThumbStateEntity(1L, "v1", 3, 0, "ok", 0, 0L, null)
        repo.putThumbStates(listOf(row))
        repo.setHd(row, "ok", 10L, 5L)
        repo.touchHdSeen(1L, 99L)
        assertEquals(99L, repo.thumbState(1L)!!.hdSeenAt)
    }

    @Test
    fun hdOkRows只回有720p的() = runTest {
        val base = ThumbStateEntity(1L, "v1", 3, 0, "ok", 0, 0L, null)
        repo.setHd(base, "ok", 40L, 7L)
        repo.setHd(base.copy(shotId = 2L), "none", null, 0L)
        repo.setHd(base.copy(shotId = 3L, videoId = "v2"), "skip", null, 0L)
        assertEquals(listOf(com.xenyaa.videoshot.core.hd.HdCacheRow(1L, "v1", 40L, 7L)), repo.hdOkRows())
    }

    @Test
    fun hdBytesTotal加總有720p的() = runTest {
        val base = ThumbStateEntity(1L, "v1", 3, 0, "ok", 0, 0L, null)
        assertEquals(0L, repo.hdBytesTotal())
        repo.setHd(base, "ok", null, 100L)
        repo.setHd(base.copy(shotId = 2L), "ok", 5L, 23L)
        repo.setHd(base.copy(shotId = 3L), "none", null, 999L)
        assertEquals(123L, repo.hdBytesTotal())
    }

    @Test
    fun 刪掉一支影片的縮圖狀態() = runTest {
        repo.putThumbStates(listOf(ThumbStateEntity(1L, "v1", 3, 0, "missing", 0, 0L, null)))
        repo.forgetVideoThumbs("v1")
        assertNull(repo.thumbState(1L))
    }

    @Test
    fun 草稿存取與清除() = runTest {
        repo.saveDraft(DraftEntity("v1", 2, """{"picked":[1]}""", 1L))
        assertEquals(2, repo.currentDraft()!!.step)
        repo.clearDraft()
        assertNull(repo.currentDraft())
    }

    @Test
    fun 還原備份後整個清空() = runTest {
        repo.putThumbStates(listOf(ThumbStateEntity(1L, "v1", 3, 0, "missing", 0, 0L, null)))
        repo.saveDraft(DraftEntity("v1", 1, "{}", 1L))
        repo.clearAll()
        assertNull(repo.thumbState(1L))
        assertNull(repo.currentDraft())
    }

    @Test
    fun 依狀態計數() = runTest {
        repo.putThumbStates(
            listOf(
                ThumbStateEntity(1L, "v1", 3, 0, "ok", 0, 0L, null),
                ThumbStateEntity(2L, "v1", 3, 1, "missing", 0, 0L, null),
                ThumbStateEntity(3L, "v1", 3, 2, "lost", 6, 0L, "retries_exhausted"),
            )
        )
        assertEquals(1, repo.countByState("ok"))
        assertEquals(1, repo.countByState("missing"))
        assertEquals(1, repo.countByState("lost"))
        assertEquals(0, repo.countByState("不存在的狀態"))
    }

    @Test
    fun 列出全部lost的格子() = runTest {
        repo.putThumbStates(
            listOf(
                ThumbStateEntity(1L, "v1", 3, 0, "lost", 6, 0L, "retries_exhausted"),
                ThumbStateEntity(100L, "v2", 2, 0, "lost", 1, 0L, "video_unavailable"),
                ThumbStateEntity(2L, "v1", 3, 1, "ok", 0, 0L, null),
            )
        )
        val lost = repo.lostThumbs()
        assertEquals(2, lost.size)
        assertTrue(lost.all { it.state == "lost" })
    }

    @Test
    fun 稍後重試把lost重設成missing並清掉次數與原因() = runTest {
        repo.putThumbStates(listOf(ThumbStateEntity(1L, "v1", 3, 0, "lost", 6, 0L, "retries_exhausted")))
        repo.resetLostToMissing(now = 500L)
        val reset = repo.thumbState(1L)!!
        assertEquals("missing", reset.state)
        assertEquals(0, reset.attempts)
        assertEquals(500L, reset.nextTryAt)
        assertNull(reset.lostReason)
    }
}
