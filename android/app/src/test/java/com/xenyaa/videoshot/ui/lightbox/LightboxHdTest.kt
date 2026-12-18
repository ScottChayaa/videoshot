package com.xenyaa.videoshot.ui.lightbox

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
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

    private var blockedNotices = 0

    private fun show(hd: FakeLightboxHd, items: List<ShotRow> = shots, startIndex: Int = 0) {
        compose.setContent {
            VideoshotTheme {
                LightboxScreen(
                    items = items,
                    hasMore = false,
                    startIndex = startIndex,
                    loader = loader,
                    onClose = {},
                    onLoadMore = {},
                    onIndexChange = {},
                    actions = LightboxActions(),
                    hd = hd,
                    onHdBlocked = { blockedNotices++ },
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun 正在看的那張被擋跳一次提示() {
        val hd = FakeLightboxHd()
        show(hd)
        hd.blocked.tryEmit(1)
        compose.waitForIdle()
        hd.blocked.tryEmit(1)
        compose.waitForIdle()
        assertEquals(1, blockedNotices)
    }

    @Test
    fun 換過的被擋回呼也收得到() {
        val hd = FakeLightboxHd()
        var first = 0
        var second = 0
        val callback = mutableStateOf<() -> Unit>({ first++ })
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
                    onHdBlocked = callback.value,
                )
            }
        }
        compose.waitForIdle()
        callback.value = { second++ }
        compose.waitForIdle()
        hd.blocked.tryEmit(1)
        compose.waitForIdle()
        assertEquals(0, first)
        assertEquals(1, second)
    }

    @Test
    fun 被擋的是滑走的那張不跳也不用掉() {
        val hd = FakeLightboxHd()
        show(hd)
        hd.blocked.tryEmit(2)
        compose.waitForIdle()
        assertEquals(0, blockedNotices)
        hd.blocked.tryEmit(1)
        compose.waitForIdle()
        assertEquals(1, blockedNotices)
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
    fun 拖動時不放下手上的截圖() {
        val hd = FakeLightboxHd()
        show(hd)
        compose.onNodeWithContentDescription("收藏的大圖").performTouchInput {
            down(center)
            moveBy(Offset(0f, -100f))
            moveBy(Offset(0f, -100f))
        }
        compose.waitForIdle()
        // 同一支影片的下一張停下時接著截，不用重載；停到別支影片才由截圖工作放下
        assertEquals(listOf(1L), hd.viewed.map { it?.id })
    }

    @Test
    fun 滑動途中下一張已經是720p() {
        val hd = FakeLightboxHd().apply {
            disk[1] = ImageBitmap(64, 36)
            disk[2] = ImageBitmap(64, 36)
        }
        show(hd)
        compose.onNodeWithContentDescription("收藏的大圖").performTouchInput {
            down(center)
            moveBy(Offset(0f, -150f))
            moveBy(Offset(0f, -150f))
        }
        compose.waitForIdle()
        compose.onAllNodesWithContentDescription("720p 大圖").assertCountEquals(2)
    }

    @Test
    fun 前後各一張先讀進記憶體但不算看過() {
        val three = listOf(shot(1), shot(2), shot(3))
        val hd = FakeLightboxHd().apply {
            disk[1] = ImageBitmap(64, 36)
            disk[3] = ImageBitmap(64, 36)
        }
        show(hd, three, startIndex = 1)
        assertEquals(setOf(1L, 3L), hd.memory.keys)
        // 最後看過時間只記停下來看的那張
        assertFalse(hd.seen.any { it == 1L || it == 3L })
    }

    @Test
    fun 停下時告訴背景前後各2張() {
        val five = (1L..5L).map { shot(it) }
        val hd = FakeLightboxHd()
        show(hd, five, startIndex = 2)
        assertEquals(listOf(2L, 4L, 1L, 5L), hd.nearby.last())
    }

    @Test
    fun 關掉時前後張清空() {
        val hd = FakeLightboxHd()
        var open by mutableStateOf(true)
        compose.setContent {
            VideoshotTheme {
                if (open) {
                    LightboxScreen(
                        items = shots, hasMore = false, startIndex = 0, loader = loader,
                        onClose = {}, onLoadMore = {}, onIndexChange = {}, actions = LightboxActions(), hd = hd,
                    )
                }
            }
        }
        compose.waitForIdle()
        assertEquals(listOf(2L), hd.nearby.last())
        open = false
        compose.waitForIdle()
        assertEquals(emptyList<Long>(), hd.nearby.last())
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
