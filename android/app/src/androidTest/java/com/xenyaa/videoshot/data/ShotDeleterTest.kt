package com.xenyaa.videoshot.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.xenyaa.videoshot.data.cache.CacheDatabase
import com.xenyaa.videoshot.data.library.LibraryDatabase
import com.xenyaa.videoshot.data.library.entity.ShotFolderEntity
import com.xenyaa.videoshot.data.library.entity.VideoEntity
import com.xenyaa.videoshot.data.cache.entity.ThumbStateEntity
import com.xenyaa.videoshot.data.repo.RoomCacheRepo
import com.xenyaa.videoshot.data.repo.RoomLibraryRepo
import com.xenyaa.videoshot.data.repo.model.NewShot
import com.xenyaa.videoshot.thumbs.FileThumbs
import com.xenyaa.videoshot.thumbs.ThumbKey
import com.xenyaa.videoshot.thumbs.Thumbs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ShotDeleterTest {

    private lateinit var libraryDb: LibraryDatabase
    private lateinit var cacheDb: CacheDatabase
    private lateinit var thumbsRoot: File
    private lateinit var hdRoot: File
    private lateinit var deleter: ShotDeleter
    private lateinit var library: RoomLibraryRepo
    private lateinit var cache: RoomCacheRepo

    private val video = VideoEntity("v1", "片名", "頻道", "2026-02-02T10:00:00Z", 600, "public", null, 1L)

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        libraryDb = inMemoryLibraryDb()
        cacheDb = Room.inMemoryDatabaseBuilder(context, CacheDatabase::class.java)
            .setDriver(BundledSQLiteDriver()).build()
        thumbsRoot = File(context.cacheDir, "thumbs-test-${System.nanoTime()}")
        hdRoot = File(context.cacheDir, "hd720-test-${System.nanoTime()}")
        library = RoomLibraryRepo(libraryDb, Dispatchers.IO)
        cache = RoomCacheRepo(cacheDb, Dispatchers.IO)
        val thumbs = FileThumbs(thumbsRoot, Dispatchers.IO, hdRoot = hdRoot)
        deleter = ShotDeleter(library, thumbs, cache, Dispatchers.IO, hdThumbs = thumbs)
    }

    @After fun tearDown() {
        libraryDb.close()
        cacheDb.close()
        thumbsRoot.deleteRecursively()
        hdRoot.deleteRecursively()
    }

    private fun pick(frameIndex: Int) = NewShot(
        atSec = frameIndex.toDouble(), source = "storyboard", frameIndex = frameIndex, sbLevel = 3,
        eventDate = "2026-02-02", place = null, description = null,
        tagNames = listOf("露營"),
    )

    private fun writeThumb(frameIndex: Int): File =
        File(thumbsRoot, ThumbKey("v1", 3, frameIndex).let { "${it.videoId}/L${it.level}/${it.frameIndex}.webp" })
            .also { it.parentFile?.mkdirs(); it.writeBytes(byteArrayOf(1, 2, 3)) }

    /** 案例 23：刪除 shot → 它在所有資料夾中的關聯一併消失。 */
    @Test
    fun 刪一張會一起清掉標籤與資料夾關聯() = runTest {
        val ids = library.commitPicks(video, listOf(pick(0), pick(1)))
        val folder = library.createFolder(null, "露營")
        libraryDb.folderDao().link(ShotFolderEntity(ids[0], folder, 1L))

        deleter.delete(ids[0])

        assertNull(library.shotById(ids[0]))
        assertEquals(0, libraryDb.tagDao().linkCountOfShot(ids[0]))
        assertEquals(0, libraryDb.folderDao().linkCountOfShot(ids[0]))
        // 另一張不受影響
        assertEquals(1, libraryDb.tagDao().linkCountOfShot(ids[1]))
    }

    /** 那一格可能正被別張照片頂著用（截圖、或層級換過的照片），單張刪不刪 L 檔，整支刪光才連目錄一起刪 */
    @Test
    fun 刪一張時別張頂著用的縮圖格留著() = runTest {
        val manual = NewShot(
            atSec = 0.5, source = "manual", frameIndex = null, sbLevel = null,
            eventDate = "2026-02-02", place = null, description = null,
        )
        val ids = library.commitPicks(video, listOf(pick(0), pick(1), manual))
        val borrowed = writeThumb(0)
        cache.putThumbStates(listOf(ThumbStateEntity(ids[2], "v1", 3, 0, "ok", 0, 0L, null)))

        deleter.delete(ids[0])

        assertTrue("截圖正頂著用這一格，不能刪", borrowed.exists())
        assertEquals("ok", cache.thumbState(ids[2])?.state)
    }

    /** 不清 thumb_state 的話，回填作業會把剛刪掉的那一格又抓回來。 */
    @Test
    fun thumb_state_一起清掉() = runTest {
        val ids = library.commitPicks(video, listOf(pick(0), pick(1)))
        cache.putThumbStates(
            listOf(
                ThumbStateEntity(ids[0], "v1", 3, 0, "missing", 0, 0, null),
                ThumbStateEntity(ids[1], "v1", 3, 1, "ok", 0, 0, null),
            )
        )
        deleter.delete(ids[0])
        assertNull(cache.thumbState(ids[0]))
        assertEquals("ok", cache.thumbState(ids[1])?.state)
    }

    /** 規格第六節：最後一張被刪掉時，video 列跟著走。 */
    @Test
    fun 最後一張刪掉時影片列與整個縮圖目錄一起消失() = runTest {
        val ids = library.commitPicks(video, listOf(pick(0)))
        writeThumb(0)
        cache.putThumbStates(listOf(ThumbStateEntity(ids[0], "v1", 3, 0, "ok", 0, 0, null)))

        deleter.delete(ids.single())

        assertNull(libraryDb.videoDao().byId("v1"))
        assertFalse(File(thumbsRoot, "v1").exists())
        assertEquals(0, cacheDb.thumbStateDao().countOfVideo("v1"))
    }

    @Test
    fun 刪手動補圖連S檔一起刪() = runTest {
        val manual = NewShot(
            atSec = 7.0, source = "manual", frameIndex = null, sbLevel = null,
            eventDate = "2026-02-02", place = null, description = null,
        )
        val ids = library.commitPicks(video, listOf(pick(0), manual))
        val storyboardFile = writeThumb(0)
        val manualFile = File(thumbsRoot, "v1/S${ids[1]}.webp").also { it.writeBytes(byteArrayOf(1, 2, 3)) }
        cache.putThumbStates(listOf(ThumbStateEntity(ids[1], "v1", 3, 0, "ok", 0, 0L, null)))

        deleter.delete(ids[1])

        assertFalse(manualFile.exists())
        // 頂著用的那一格是別張照片自己的檔，不刪
        assertTrue(storyboardFile.exists())
        assertNull(cache.thumbState(ids[1]))
    }

    @Test
    fun 刪一張連它的720p一起刪_同支其他張的720p留著() = runTest {
        val ids = library.commitPicks(video, listOf(pick(0), pick(1)))
        val hd = FileThumbs(thumbsRoot, Dispatchers.IO, hdRoot = hdRoot)
        hd.writeHd("v1", ids[0], byteArrayOf(1))
        hd.writeHd("v1", ids[1], byteArrayOf(1))

        deleter.delete(ids[0])

        assertFalse(File(hdRoot, "v1/${ids[0]}.webp").exists())
        assertTrue(File(hdRoot, "v1/${ids[1]}.webp").exists())
    }

    @Test
    fun 刪不存在的_id_不會爆() = runTest {
        deleter.delete(9999L)
    }

    /**
     * 見階段 7 全盤覆查第 2 點：KDoc 說「檔案或 cache 清失敗只是留下垃圾，圖庫仍然一致」，
     * 但改之前這段沒接例外，清檔失敗會直接把整個 delete() 炸掉，DB 那半邊看起來也像失敗了。
     * 這裡故意讓縮圖檔清除失敗，驗證 DB 的刪除照樣算數、delete() 本身不會往外丟例外。
     */
    @Test
    fun 縮圖清除失敗不影響_DB_已經刪除的部分() = runTest {
        val ids = library.commitPicks(video, listOf(pick(0)))
        val failingThumbs = object : Thumbs {
            override suspend fun thumbFor(shot: com.xenyaa.videoshot.data.repo.model.ShotRow) =
                throw UnsupportedOperationException("測試不用到")
            override fun fileOf(key: ThumbKey) = File("/unused")
            override fun exists(key: ThumbKey) = false
            override suspend fun delete(key: ThumbKey): Unit = throw java.io.IOException("模擬刪檔失敗")
            override suspend fun deleteVideo(videoId: String): Unit = throw java.io.IOException("模擬刪檔失敗")
            override fun manualFileOf(videoId: String, shotId: Long) = java.io.File("/unused/$videoId/S$shotId.webp")
            override suspend fun adoptManual(videoId: String, shotId: Long, draftFile: java.io.File) = false
            override suspend fun deleteManual(videoId: String, shotId: Long) = Unit
            override suspend fun clearManual() = Unit
        }
        val failingDeleter = ShotDeleter(library, failingThumbs, cache, Dispatchers.IO)

        failingDeleter.delete(ids.single())

        assertNull(library.shotById(ids.single()))
    }

    /** 詳情頁【刪除整支收藏】：一次砍光這支影片的所有痕跡。 */
    @Test
    fun deleteVideo一次砍光整支影片與縮圖目錄() = runTest {
        val ids = library.commitPicks(video, listOf(pick(0), pick(1)))
        val folder = library.createFolder(null, "露營")
        libraryDb.folderDao().link(ShotFolderEntity(ids[0], folder, 1L))
        writeThumb(0)
        writeThumb(1)
        cache.putThumbStates(
            listOf(
                ThumbStateEntity(ids[0], "v1", 3, 0, "ok", 0, 0, null),
                ThumbStateEntity(ids[1], "v1", 3, 1, "ok", 0, 0, null),
            )
        )

        deleter.deleteVideo("v1")

        assertNull(library.shotById(ids[0]))
        assertNull(library.shotById(ids[1]))
        assertNull(libraryDb.videoDao().byId("v1"))
        assertEquals(0, libraryDb.folderDao().linkCountOfShot(ids[0]))
        assertFalse(File(thumbsRoot, "v1").exists())
        assertEquals(0, cacheDb.thumbStateDao().countOfVideo("v1"))
    }

    @Test
    fun deleteVideo刪不存在的影片不會爆() = runTest {
        deleter.deleteVideo("不存在")
    }
}
