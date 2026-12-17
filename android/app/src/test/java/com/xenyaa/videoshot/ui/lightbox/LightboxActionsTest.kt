package com.xenyaa.videoshot.ui.lightbox

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class LightboxActionsTest {

    @get:Rule val compose = createComposeRule()

    private val loader = ThumbLoader(
        thumbs = object : Thumbs {
            override suspend fun thumbFor(shot: ShotRow) = ThumbSource.Placeholder
            override fun fileOf(key: ThumbKey) = File("/unused")
            override fun exists(key: ThumbKey) = false
            override suspend fun delete(key: ThumbKey) = Unit
            override suspend fun deleteVideo(videoId: String) = Unit
            override fun manualFileOf(videoId: String, shotId: Long) = java.io.File("/unused/$videoId/S$shotId.webp")
            override suspend fun adoptManual(videoId: String, shotId: Long, draftFile: java.io.File) = false
            override suspend fun deleteManual(videoId: String, shotId: Long) = Unit
            override suspend fun clearManual() = Unit
        },
        decodeFile = { null }, cover = { null },
    )

    private val shot = ShotRow(
        id = 7, videoId = "abc123", atSec = 95.6, source = "storyboard", frameIndex = 3, sbLevel = 3,
        eventDate = "2026-03-01", place = null, description = null,
    )

    private val clicked = mutableListOf<String>()

    private fun show() {
        clicked.clear()
        compose.setContent {
            VideoshotTheme {
                LightboxScreen(
                    items = listOf(shot),
                    hasMore = false,
                    startIndex = 0,
                    loader = loader,
                    onClose = {},
                    onLoadMore = {},
                    onIndexChange = {},
                    actions = LightboxActions(
                        onPlay = { clicked += "play" },
                        onAddToFolder = { clicked += "folder" },
                        onCapture = { _, jpeg, _ -> clicked += "capture:${jpeg != null}"; false },
                        onEdit = { _, field -> clicked += "edit:$field" },
                        onDelete = { clicked += "delete" },
                    ),
                )
            }
        }
    }

    /** 手冊 §三第四條:主要動作只有一個,而且是【原片播放】。 */
    @Test
    fun 主按鈕是原片播放() {
        show()
        compose.onNodeWithText("原片播放").assertIsDisplayed()
        compose.onNodeWithText("原片播放").performClick()
        assertEquals(listOf("play"), clicked)
    }

    @Test
    fun 四顆圖示鈕在外層() {
        show()
        compose.onNodeWithContentDescription("標籤").performClick()
        compose.onNodeWithContentDescription("描述").performClick()
        compose.onNodeWithContentDescription("加入相簿").performClick()
        compose.onNodeWithContentDescription("截圖").performClick()
        compose.waitForIdle()
        // 沒有 720p 截圖工作（hd＝null）時截圖拿到 null
        assertEquals(listOf("edit:TAGS", "edit:DESCRIPTION", "folder", "capture:false"), clicked)
    }

    /** 刪除不該跟瀏覽動作並排 —— 它在 `⋯` 裡；【詳細資料】已經拿掉（2026-11-14）。 */
    @Test
    fun 刪除收在更多選單裡() {
        show()
        compose.onNodeWithText("刪除").assertDoesNotExist()
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("刪除").assertIsDisplayed()
        compose.onNodeWithText("詳細資料").assertDoesNotExist()
    }

    /** 長按日期改時間、長按地點那一格改地點；短按不做事。 */
    @Test
    fun 長按日期與地點會回報() {
        show()
        compose.onNodeWithText("2026年3月1日").performClick()
        assertEquals(emptyList<String>(), clicked)
        compose.onNodeWithText("2026年3月1日").performTouchInput { longClick() }
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick) and !hasText("2026年3月1日")).performTouchInput { longClick() }
        assertEquals(listOf("edit:DATE", "edit:PLACE"), clicked)
    }

    /** 刪除要先確認,而且說得出 YouTube 原片不受影響。 */
    @Test
    fun 刪除會先問一次() {
        show()
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("刪除").performClick()
        compose.onNodeWithText("刪除這張照片？").assertIsDisplayed()
        compose.onNodeWithText("YouTube 原片不受影響").assertIsDisplayed()
        assertEquals(emptyList<String>(), clicked)
        compose.onNodeWithText("刪除").performClick()
        assertEquals(listOf("delete"), clicked)
    }

    @Test
    fun 確認框可以取消() {
        show()
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("刪除").performClick()
        compose.onNodeWithText("取消").performClick()
        assertEquals(emptyList<String>(), clicked)
    }
}
