package com.xenyaa.videoshot.ui.clip

import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.xenyaa.videoshot.core.clipinfo.SuggestionKind
import com.xenyaa.videoshot.core.clipinfo.TagSuggestion
import com.xenyaa.videoshot.core.timeline.ClipOrientation
import com.xenyaa.videoshot.data.repo.model.UploadPrivacy
import com.xenyaa.videoshot.ui.theme.VideoshotTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class ExportSheetTest {
    @get:Rule val compose = createComposeRule()

    private fun show(
        orientation: ClipOrientation = ClipOrientation.PORTRAIT,
        durationMs: Long = 48_000,
        defaultTitle: String = "videoshot 2026/10/18",
        onStart: (ExportForm) -> Unit = {},
        onDismiss: () -> Unit = {},
        defaultRecordingDate: String? = "2026-10-18",
        suggestions: ExportSuggestions? = ExportSuggestions(emptyList(), emptyMap()),
        locationPermissionNeeded: Boolean = false,
        onRequestLocation: () -> Unit = {},
    ) {
        compose.setContent {
            VideoshotTheme {
                ExportSheet(
                    orientation, durationMs, defaultTitle, onStart = onStart, onDismiss = onDismiss,
                    suggestions = suggestions,
                    locationPermissionNeeded = locationPermissionNeeded,
                    onRequestLocation = onRequestLocation,
                    defaultRecordingDate = defaultRecordingDate,
                )
            }
        }
    }

    /** 抽屜內容可以捲動：【開始】可能在畫面外，先捲過去再按。 */
    private fun start() {
        compose.onNodeWithText("開始").performScrollTo().performClick()
    }

    /** 打開公開狀態的下拉選單，選 [label]。 */
    private fun pickPrivacy(label: String) {
        compose.onNodeWithContentDescription("公開狀態：", substring = true).performScrollTo().performClick()
        compose.onNodeWithText(label).performClick()
    }

    @Test
    fun 抽屜顯示摘要標題與公開狀態預設非公開() {
        show()

        compose.onNodeWithText("導出").assertIsDisplayed()
        compose.onNodeWithText("0:48・直式・會成為 Shorts").assertIsDisplayed()
        compose.onNodeWithText("標題").assertIsDisplayed()
        compose.onNodeWithText("videoshot 2026/10/18").assertIsDisplayed()
        compose.onNodeWithContentDescription("錄影日期：2026年10月18日").assertIsDisplayed()
        compose.onNodeWithContentDescription("公開狀態：非公開").assertIsDisplayed()
        // 下拉選單還沒打開：其他選項不在畫面上
        compose.onNodeWithText("私人").assertDoesNotExist()
        compose.onNodeWithText("私人影片無法在 app 裡取圖").assertDoesNotExist()
        compose.onNodeWithText("以「非公開」上傳到你的 YouTube").assertDoesNotExist()
        compose.onNodeWithText("開始").assertIsEnabled()
    }

    @Test
    fun 選私人出現提醒並回傳私人() {
        val started = mutableListOf<Pair<String, UploadPrivacy>>()
        show(onStart = { started += it.title to it.privacy })

        pickPrivacy("私人")
        compose.onNodeWithContentDescription("公開狀態：私人").assertIsDisplayed()
        compose.onNodeWithText("私人影片無法在 app 裡取圖").assertIsDisplayed()
        start()

        assertEquals(listOf("videoshot 2026/10/18" to UploadPrivacy.PRIVATE), started)
    }

    @Test
    fun 選公開回傳公開() {
        val started = mutableListOf<UploadPrivacy>()
        show(onStart = { started += it.privacy })

        pickPrivacy("公開")
        compose.onNodeWithText("私人影片無法在 app 裡取圖").assertDoesNotExist()
        start()

        assertEquals(listOf(UploadPrivacy.PUBLIC), started)
    }

    @Test
    fun 橫式摘要只寫橫式影片() {
        show(orientation = ClipOrientation.LANDSCAPE, durationMs = 80_000)

        compose.onNodeWithText("1:20・橫式影片").assertIsDisplayed()
    }

    @Test
    fun 超過上限紅字且開始停用() {
        var started = false
        show(durationMs = 228_000, onStart = { started = true })

        compose.onNodeWithText("3:48・直式・超過上限 48 秒，請先刪掉一些段落").assertIsDisplayed()
        compose.onNodeWithText("開始").assertIsNotEnabled()
        start()
        assertEquals(false, started)
    }

    @Test
    fun 標題清空時開始停用() {
        show()

        compose.onNodeWithContentDescription("標題").performTextClearance()
        compose.onNodeWithText("開始").assertIsNotEnabled()

        // 只有空白也算空
        compose.onNodeWithContentDescription("標題").performTextInput("   ")
        compose.onNodeWithText("開始").assertIsNotEnabled()
    }

    @Test
    fun 開始回傳修剪過空白的標題() {
        val started = mutableListOf<String>()
        show(onStart = { started += it.title })

        compose.onNodeWithContentDescription("標題").performTextReplacement("  我的片  ")
        start()

        assertEquals(listOf("我的片"), started)
    }

    @Test
    fun 沒改標題直接開始回傳預設標題() {
        val started = mutableListOf<String>()
        show(onStart = { started += it.title })

        start()

        assertEquals(listOf("videoshot 2026/10/18"), started)
    }

    @Test
    fun 下拉清單標出目前選的那項() {
        show()

        compose.onNodeWithContentDescription("公開狀態：非公開").performScrollTo().performClick()
        compose.onNode(hasText("非公開") and isSelected()).assertIsDisplayed()
        compose.onNode(hasText("公開") and isSelected().not()).assertIsDisplayed()
        compose.onNode(hasText("私人") and isSelected().not()).assertIsDisplayed()
    }

    @Test
    fun 開始回傳錄影日期() {
        val started = mutableListOf<String?>()
        show(onStart = { started += it.recordingDate })

        start()

        assertEquals(listOf<String?>("2026-10-18"), started)
    }

    @Test
    fun 沒有預設錄影日期就不顯示也不回傳() {
        val started = mutableListOf<String?>()
        show(defaultRecordingDate = null, onStart = { started += it.recordingDate })

        compose.onNodeWithContentDescription("錄影日期：", substring = true).assertDoesNotExist()
        start()

        assertEquals(listOf<String?>(null), started)
    }

    @Test
    fun 點服務條款開YouTube服務條款() {
        show()

        compose.onNodeWithText("上傳即表示同意 YouTube 服務條款").performScrollTo().performClick()

        // 抽屜是另一個視窗，自己帶連結處理器（換不掉）：改看實際送出去的 Intent
        val intent = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("https://www.youtube.com/t/terms", intent.dataString)
    }

    private val twoSuggestions = ExportSuggestions(
        tags = listOf(TagSuggestion("礁溪", SuggestionKind.PLACE), TagSuggestion("重訓", SuggestionKind.TAG)),
        placeBySource = emptyMap(),
    )

    @Test
    fun 只有標題有必填記號() {
        show(suggestions = twoSuggestions)

        compose.onAllNodesWithContentDescription("必填").assertCountEquals(1)
    }

    @Test
    fun 建議預設沒選() {
        show(suggestions = twoSuggestions)

        compose.onNodeWithText("礁溪").assertIsNotSelected()
        compose.onNodeWithText("重訓").assertIsNotSelected()
    }

    @Test
    fun 開始帶出說明與選的標籤() {
        val started = mutableListOf<ExportForm>()
        show(suggestions = twoSuggestions, onStart = { started += it })

        // 依畫面上的順序，不是點的順序
        compose.onNodeWithText("重訓").performClick()
        compose.onNodeWithText("礁溪").performClick()
        compose.onNodeWithContentDescription("說明").performTextInput("好玩")
        start()

        assertEquals(
            listOf(
                ExportForm(
                    title = "videoshot 2026/10/18",
                    description = "好玩",
                    tags = listOf("礁溪", "重訓"),
                    privacy = UploadPrivacy.UNLISTED,
                    recordingDate = "2026-10-18",
                ),
            ),
            started,
        )
    }

    @Test
    fun 再點一下取消選取() {
        val started = mutableListOf<ExportForm>()
        show(suggestions = twoSuggestions, onStart = { started += it })

        compose.onNodeWithText("重訓").performClick()
        compose.onNodeWithText("重訓").performClick()
        compose.onNodeWithText("重訓").assertIsNotSelected()
        start()

        assertEquals(emptyList<String>(), started.single().tags)
    }

    @Test
    fun 新增標籤() {
        val started = mutableListOf<ExportForm>()
        show(suggestions = twoSuggestions, onStart = { started += it })

        compose.onNodeWithText("重訓").performClick()
        val input = compose.onNodeWithContentDescription("新增標籤")
        input.performTextInput("  溫泉 ")
        input.performImeAction()

        compose.onNodeWithText("溫泉").assertIsSelected()
        // 欄位清空：畫面上只剩小標籤這一個「溫泉」
        compose.onAllNodesWithText("溫泉").assertCountEquals(1)
        start()

        assertEquals(listOf("重訓", "溫泉"), started.single().tags)
    }

    @Test
    fun 新增空白不加() {
        val started = mutableListOf<ExportForm>()
        show(suggestions = twoSuggestions, onStart = { started += it })

        val input = compose.onNodeWithContentDescription("新增標籤")
        input.performTextInput("   ")
        input.performImeAction()
        start()

        assertEquals(emptyList<String>(), started.single().tags)
    }

    @Test
    fun 新增已存在的標籤只是選取() {
        val started = mutableListOf<ExportForm>()
        show(suggestions = twoSuggestions, onStart = { started += it })

        val input = compose.onNodeWithContentDescription("新增標籤")
        input.performTextInput("重訓")
        input.performImeAction()

        compose.onAllNodesWithText("重訓").assertCountEquals(1)
        compose.onNodeWithText("重訓").assertIsSelected()
        start()

        assertEquals(listOf("重訓"), started.single().tags)
    }

    @Test
    fun 新增大小寫不同的既有標籤用既有的寫法() {
        val started = mutableListOf<ExportForm>()
        show(
            suggestions = ExportSuggestions(listOf(TagSuggestion("DJI", SuggestionKind.TAG)), emptyMap()),
            onStart = { started += it },
        )

        val input = compose.onNodeWithContentDescription("新增標籤")
        input.performTextInput("dji")
        input.performImeAction()

        compose.onNodeWithText("dji").assertDoesNotExist()
        compose.onNodeWithText("DJI").assertIsSelected()
        start()

        assertEquals(listOf("DJI"), started.single().tags)
    }

    @Test
    fun 載入中有骨架() {
        show(suggestions = null)

        compose.onNodeWithTag("exportTagsSkeleton").assertExists()
        compose.onNodeWithContentDescription("新增標籤").assertExists()
    }

    @Test
    fun 沒有位置權限顯示允許() {
        var asked = 0
        show(locationPermissionNeeded = true, onRequestLocation = { asked++ })

        compose.onNodeWithText("允許讀取照片位置，就能建議拍攝地點").assertIsDisplayed()
        compose.onNodeWithText("允許").performClick()

        assertEquals(1, asked)
    }

    @Test
    fun 有位置權限不顯示允許() {
        show(locationPermissionNeeded = false)

        compose.onNodeWithText("允許讀取照片位置，就能建議拍攝地點").assertDoesNotExist()
    }

    @Test
    fun 權限從無到有這一行消失() {
        var needed by mutableStateOf(true)
        compose.setContent {
            VideoshotTheme {
                ExportSheet(
                    ClipOrientation.PORTRAIT, 48_000, "videoshot 2026/10/18", onStart = {}, onDismiss = {},
                    suggestions = twoSuggestions,
                    locationPermissionNeeded = needed,
                    onRequestLocation = {},
                )
            }
        }
        compose.onNodeWithText("允許讀取照片位置，就能建議拍攝地點").assertIsDisplayed()

        needed = false

        compose.onNodeWithText("允許讀取照片位置，就能建議拍攝地點").assertDoesNotExist()
    }
}
