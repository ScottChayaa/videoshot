package com.xenyaa.videoshot.ui.lightbox

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import com.xenyaa.videoshot.data.repo.model.ShotRow
import com.xenyaa.videoshot.thumbs.ThumbKey
import com.xenyaa.videoshot.thumbs.ThumbSource
import com.xenyaa.videoshot.thumbs.Thumbs
import com.xenyaa.videoshot.ui.theme.VideoshotTheme
import com.xenyaa.videoshot.ui.thumb.ThumbLoader
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Lightbox 的縮放（規格第六節「縮放」）
 * 都用直的圖：直的放大後上下都超出大圖區，才有上下可以拖；
 * 橫的放大 2.5 倍還放得進直的大圖區，上滑本來就會換張，測不出「放大後滑不走」
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class LightboxZoomTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val loader = ThumbLoader(
        thumbs = object : Thumbs {
            override suspend fun thumbFor(shot: ShotRow) = ThumbSource.LocalFile(File("/a.webp"))
            override fun fileOf(key: ThumbKey) = File("/unused")
            override fun exists(key: ThumbKey) = false
            override suspend fun delete(key: ThumbKey) = Unit
            override suspend fun deleteVideo(videoId: String) = Unit
            override fun manualFileOf(videoId: String, shotId: Long) = File("/unused/$videoId/S$shotId.webp")
            override suspend fun adoptManual(videoId: String, shotId: Long, draftFile: File) = false
            override suspend fun deleteManual(videoId: String, shotId: Long) = Unit
            override suspend fun clearManual() = Unit
        },
        decodeFile = { ImageBitmap(101, 180) }, cover = { null },
    )

    private val rows = (1..3).map {
        ShotRow(
            id = it.toLong(), videoId = "v$it", atSec = 10.0, source = "storyboard",
            frameIndex = it, sbLevel = 3, eventDate = "2026-03-01", place = null, description = "片段$it",
        )
    }

    private var lastIndex = -1

    /** [withHd]：三張都有直的 720p */
    private fun show(startIndex: Int = 0, withHd: Boolean = true) {
        val hd = if (withHd) FakeLightboxHd().apply { rows.forEach { disk[it.id] = ImageBitmap(720, 1280) } } else null
        compose.setContent {
            VideoshotTheme {
                LightboxScreen(
                    items = rows, hasMore = false, startIndex = startIndex, loader = loader,
                    onClose = {}, onLoadMore = {}, onIndexChange = { lastIndex = it },
                    actions = LightboxActions(), hd = hd,
                )
            }
        }
        compose.waitForIdle()
    }

    private fun doubleTap() {
        compose.onNodeWithContentDescription("收藏的大圖").performTouchInput { doubleClick() }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    private fun swipe(up: Boolean) {
        compose.onNodeWithContentDescription("收藏的大圖").performTouchInput { if (up) swipeUp() else swipeDown() }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    @Test
    fun 原大小往上滑照樣換張() {
        show()
        swipe(up = true)
        assertEquals(1, lastIndex)
    }

    @Test
    fun 放大後往上滑不換張() {
        show()
        doubleTap()
        swipe(up = true)
        assertEquals(0, lastIndex)
    }

    @Test
    fun 放大後拖到邊緣再滑會換張_滑回來是原大小() {
        show(startIndex = 1)
        doubleTap()
        swipe(up = true)
        assertEquals("第一次只拖到下緣", 1, lastIndex)
        swipe(up = true)
        assertEquals("在邊緣再滑才換張", 2, lastIndex)
        swipe(up = false)
        assertEquals(1, lastIndex)
        swipe(up = false)
        assertEquals("滑回來的那張已經是原大小，一滑就換", 0, lastIndex)
    }

    /** 刪除是就地拔掉那一列、Lightbox 不關：同一頁換成下一張，縮放不能跟著留下來 */
    @Test
    fun 放大中刪掉這張_下一張是原大小() {
        val hd = FakeLightboxHd().apply { rows.forEach { disk[it.id] = ImageBitmap(720, 1280) } }
        compose.setContent {
            var items by remember { mutableStateOf(rows) }
            VideoshotTheme {
                LightboxScreen(
                    items = items, hasMore = false, startIndex = 0, loader = loader,
                    onClose = {}, onLoadMore = {}, onIndexChange = { lastIndex = it },
                    actions = LightboxActions(onDelete = { shot -> items = items.filterNot { it.id == shot.id } }),
                    hd = hd,
                )
            }
        }
        compose.waitForIdle()
        doubleTap()
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("刪除").performClick()
        compose.onNodeWithText("刪除").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("片段2").assertExists()
        swipe(up = true)
        assertEquals("下一張是原大小，一滑就換", 1, lastIndex)
    }

    @Test
    fun 小圖點兩下再點兩下會還原() {
        show(withHd = false)
        doubleTap()
        doubleTap()
        swipe(up = true)
        assertEquals(1, lastIndex)
    }

    @Test
    fun 有720p點兩下再點兩下會還原() {
        show()
        doubleTap()
        doubleTap()
        swipe(up = true)
        assertEquals(1, lastIndex)
    }
}
