package com.xenyaa.videoshot.ui.lightbox

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import com.xenyaa.videoshot.data.repo.model.ShotRow
import com.xenyaa.videoshot.thumbs.ThumbKey
import com.xenyaa.videoshot.thumbs.ThumbSource
import com.xenyaa.videoshot.thumbs.Thumbs
import com.xenyaa.videoshot.ui.theme.VideoshotTheme
import com.xenyaa.videoshot.ui.thumb.ThumbLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class LightboxHdTest {

    @get:Rule val compose = createComposeRule()

    private val loader = ThumbLoader(
        thumbs = object : Thumbs {
            override suspend fun thumbFor(shot: ShotRow) = ThumbSource.LocalFile(File("/fake/${shot.id}"))
            override fun fileOf(key: ThumbKey) = File("/unused")
            override fun exists(key: ThumbKey) = false
            override suspend fun delete(key: ThumbKey) = Unit
            override suspend fun deleteVideo(videoId: String) = Unit
            override fun manualFileOf(videoId: String, shotId: Long) = File("/unused/$videoId/S$shotId.webp")
            override suspend fun adoptManual(videoId: String, shotId: Long, draftFile: File) = false
            override suspend fun deleteManual(videoId: String, shotId: Long) = Unit
            override suspend fun clearManual() = Unit
        },
        decodeFile = { ImageBitmap(32, 18) }, cover = { null },
    )

    private fun shot(id: Long) = ShotRow(id, "v$id", 10.0, "storyboard", 1, 2, "2026-03-0$id", null, null)

    private val shots = listOf(shot(1), shot(2))

    private fun show(hd: FakeLightboxHd) {
        compose.setContent {
            VideoshotTheme {
                LightboxScreen(
                    items = shots,
                    hasMore = false,
                    startIndex = 0,
                    loader = loader,
                    onClose = {},
                    onLoadMore = {},
                    onIndexChange = {},
                    actions = LightboxActions(),
                    hd = hd,
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun 有720p時疊在小圖上面() {
        val hd = FakeLightboxHd().apply { disk[1] = ImageBitmap(64, 36) }
        show(hd)
        compose.onNodeWithContentDescription("720p 大圖").assertExists()
        assertFalse(hd.viewed.any { it?.id == 1L })
    }

    @Test
    fun 沒有720p就請截圖工作截停下的那張() {
        val hd = FakeLightboxHd()
        show(hd)
        assertEquals(1L, hd.viewed.last()?.id)
        compose.onNodeWithContentDescription("720p 大圖").assertDoesNotExist()
    }

    @Test
    fun 拖動時告訴截圖工作不看了() {
        val hd = FakeLightboxHd()
        show(hd)
        compose.onNodeWithContentDescription("收藏的大圖").performTouchInput {
            down(center)
            moveBy(Offset(0f, -100f))
            moveBy(Offset(0f, -100f))
        }
        compose.waitForIdle()
        assertNull(hd.viewed.last())
    }

    @Test
    fun 寫好通知來了就換上720p() {
        val hd = FakeLightboxHd()
        show(hd)
        compose.onNodeWithContentDescription("720p 大圖").assertDoesNotExist()
        hd.disk[1] = ImageBitmap(64, 36)
        hd.written.tryEmit(1)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("720p 大圖").assertExists()
    }
}
