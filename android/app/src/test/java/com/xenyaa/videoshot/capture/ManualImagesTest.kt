package com.xenyaa.videoshot.capture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ManualImagesTest {

    private val dir: File
        get() = File(
            ApplicationProvider.getApplicationContext<Context>().filesDir,
            "drafts/v1/manual",
        )

    private fun bitmap(w: Int, h: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

    @Test
    fun 橫式的圖縮成320x180() {
        val webp = encodeManualWebp(bitmap(1920, 1080))
        assertNotNull(webp)
        val decoded = BitmapFactory.decodeByteArray(webp, 0, webp!!.size)
        assertEquals(320, decoded.width)
        assertEquals(180, decoded.height)
    }

    @Test
    fun 直式的圖照比例縮成180x320_不壓扁() {
        val webp = encodeManualWebp(bitmap(1080, 1920))
        val decoded = BitmapFactory.decodeByteArray(webp, 0, webp!!.size)
        assertEquals(180, decoded.width)
        assertEquals(320, decoded.height)
    }

    @Test
    fun 其他比例也是長邊320_短邊照比例() {
        assertEquals(320 to 240, manualSize(4000, 3000))
        assertEquals(180 to 320, manualSize(360, 640))
        assertEquals(320 to 320, manualSize(500, 500))
        assertEquals(320 to 1, manualSize(10_000, 1))
    }

    @Test
    fun 存檔會建目錄而且副檔名是webp() {
        val store = ManualImageStore(dir)
        val file = store.save(byteArrayOf(1, 2, 3))
        assertTrue(file.path, file.exists())
        assertTrue(file.name, file.name.endsWith(".webp"))
        assertEquals(dir.canonicalPath, file.parentFile!!.canonicalPath)
    }

    @Test
    fun 每次存檔都是新檔名() {
        val store = ManualImageStore(dir)
        val a = store.save(byteArrayOf(1))
        val b = store.save(byteArrayOf(2))
        assertTrue("$a 與 $b 撞名了", a.name != b.name)
    }

    @Test
    fun clear會把整個目錄刪掉() {
        val store = ManualImageStore(dir)
        store.save(byteArrayOf(1))
        store.clear()
        assertFalse(dir.exists())
    }
}
