package com.xenyaa.videoshot.thumbs

import com.xenyaa.videoshot.data.repo.model.ShotRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** 縮圖從哪裡拿：自己的檔、頂著用的那一格、lost、沙漏（規格第四節、第十一節） */
class FileThumbsTest {

    @get:Rule val tmp = TemporaryFolder()
    private lateinit var root: File

    @Before fun setUp() { root = tmp.newFolder("thumbs") }

    private fun thumbs(useOf: suspend (Long) -> ThumbUse? = { null }) = FileThumbs(root, Dispatchers.Unconfined, useOf)

    private fun write(path: String, bytes: ByteArray = byteArrayOf(1)): File =
        File(root, path).apply { parentFile!!.mkdirs(); writeBytes(bytes) }

    private fun manual(id: Long) = ShotRow(
        id = id, videoId = "v1", atSec = 85.0, source = "manual", frameIndex = null, sbLevel = null,
        eventDate = "2026-01-01", place = null, description = null,
    )

    private fun storyboard(id: Long, level: Int, frame: Int) = manual(id).copy(source = "storyboard", sbLevel = level, frameIndex = frame)

    @Test fun 手動補圖有S檔就用它() = runTest {
        val file = write("v1/S7.webp")
        assertEquals(ThumbSource.LocalFile(file), thumbs().thumbFor(manual(7)))
    }

    @Test fun 同一秒兩張手動補圖各自一個檔() = runTest {
        val a = tmp.newFile("a.webp").apply { writeBytes(byteArrayOf(1)) }
        val b = tmp.newFile("b.webp").apply { writeBytes(byteArrayOf(2)) }
        val t = thumbs()
        assertTrue(t.adoptManual("v1", 7, a))
        assertTrue(t.adoptManual("v1", 8, b))
        assertEquals(listOf<Byte>(1), t.manualFileOf("v1", 7).readBytes().toList())
        assertEquals(listOf<Byte>(2), t.manualFileOf("v1", 8).readBytes().toList())
        assertFalse("草稿檔搬走了", a.exists())
    }

    @Test fun 草稿檔不在時搬不了() = runTest {
        assertFalse(thumbs().adoptManual("v1", 7, File(tmp.root, "不存在.webp")))
    }

    @Test fun 手動補圖沒有S檔用頂著的那一格() = runTest {
        val file = write("v1/L2/40.webp")
        assertEquals(ThumbSource.LocalFile(file), thumbs { ThumbUse(2, 40, lost = false) }.thumbFor(manual(7)))
    }

    @Test fun 手動補圖什麼都沒有是沙漏() = runTest {
        assertEquals(ThumbSource.Pending, thumbs().thumbFor(manual(7)))
        assertEquals(ThumbSource.Pending, thumbs { ThumbUse(2, 40, lost = false) }.thumbFor(manual(7)))
    }

    @Test fun 判定lost的是預留圖() = runTest {
        assertEquals(ThumbSource.Placeholder, thumbs { ThumbUse(null, null, lost = true) }.thumbFor(manual(7)))
        assertEquals(ThumbSource.Placeholder, thumbs { ThumbUse(3, 5, lost = true) }.thumbFor(storyboard(1, 3, 5)))
    }

    @Test fun storyboard自己的檔不在時用頂著的那一格() = runTest {
        val borrowed = write("v1/L2/9.webp")
        assertEquals(ThumbSource.LocalFile(borrowed), thumbs { ThumbUse(2, 9, lost = false) }.thumbFor(storyboard(1, 3, 5)))
        val own = write("v1/L3/5.webp")
        assertEquals(ThumbSource.LocalFile(own), thumbs { ThumbUse(2, 9, lost = false) }.thumbFor(storyboard(1, 3, 5)))
    }

    @Test fun 識別碼推導出的相對路徑() {
        assertEquals(File(root, "v1/L3/42.webp"), thumbs().fileOf(ThumbKey("v1", 3, 42)))
        assertEquals(File(root, "v1/S7.webp"), thumbs().manualFileOf("v1", 7))
    }

    @Test fun 欄位不全的storyboard照片給預留圖而不是當機() = runTest {
        assertEquals(ThumbSource.Placeholder, thumbs().thumbFor(storyboard(1, 3, 5).copy(frameIndex = null)))
    }

    @Test fun 刪手動補圖只刪那一張的S檔() = runTest {
        write("v1/S7.webp"); val other = write("v1/S8.webp")
        thumbs().deleteManual("v1", 7)
        assertFalse(File(root, "v1/S7.webp").exists())
        assertTrue(other.exists())
    }

    @Test fun clearManual只刪S檔() = runTest {
        write("v1/S7.webp"); val kept = write("v1/L3/5.webp"); write("v2/S9.webp")
        thumbs().clearManual()
        assertEquals(listOf(kept), root.walk().filter { it.isFile }.toList())
    }
}
