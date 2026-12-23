package com.xenyaa.videoshot.ui.clip

import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import org.junit.Assert.assertTrue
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
        libraryTags: List<String> = emptyList(),
    ) {
        compose.setContent {
            VideoshotTheme {
                ExportSheet(
                    orientation, durationMs, defaultTitle, onStart = onStart, onDismiss = onDismiss,
                    suggestions = suggestions,
                    libraryTags = libraryTags,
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

    /** 導出抽屜裡的「標籤」欄位（點了開選擇器） */
    private fun tagField() = compose.onNodeWithContentDescription("標籤：", substring = true)

    private fun openTagPicker() {
        tagField().performScrollTo().performClick()
    }

    /** 選擇器裡的一列 */
    private fun row(name: String) = compose.onNode(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))

    /** 選擇器裡所有列的名稱，由上到下 */
    private fun rowNames(): List<String> = compose
        .onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
        .fetchSemanticsNodes()
        .map { node -> node.config[SemanticsProperties.Text].joinToString("") { it.text } }

    @Test
    fun 標籤欄位沒選時顯示提示字_點了開選擇器_建議預設沒選() {
        show(suggestions = twoSuggestions)

        compose.onNodeWithText("選擇或新增標籤").assertIsDisplayed()
        openTagPicker()

        compose.onNodeWithText("搜尋或新增標籤").assertIsDisplayed()
        row("礁溪").assertIsNotSelected()
        row("重訓").assertIsNotSelected()
    }

    @Test
    fun 選擇器裡建議在前圖庫標籤在後且同名不重複() {
        show(
            suggestions = ExportSuggestions(
                listOf(
                    TagSuggestion("礁溪", SuggestionKind.PLACE),
                    TagSuggestion("重訓", SuggestionKind.TAG),
                    TagSuggestion("DJI", SuggestionKind.TAG),
                ),
                emptyMap(),
            ),
            libraryTags = listOf("溫泉", "重訓", "dji", "夜市"),
        )

        openTagPicker()

        // 不分大小寫去重、保留先出現的寫法
        assertEquals(listOf("礁溪", "重訓", "DJI", "溫泉", "夜市"), rowNames())
    }

    @Test
    fun 選擇器勾兩個按確定_欄位顯示_開始帶出說明與選的標籤() {
        val started = mutableListOf<ExportForm>()
        show(suggestions = twoSuggestions, onStart = { started += it })

        openTagPicker()
        row("重訓").performClick()
        row("礁溪").performClick()
        compose.onNodeWithText("確定").performClick()

        compose.onNodeWithText("搜尋或新增標籤").assertDoesNotExist()
        compose.onNodeWithText("選擇或新增標籤").assertDoesNotExist()
        compose.onNodeWithText("礁溪").assertIsDisplayed()
        compose.onNodeWithText("重訓").assertIsDisplayed()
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
    fun 標籤少時欄位全列_沒有加N() {
        show(suggestions = twoSuggestions, libraryTags = listOf("溫泉"))

        openTagPicker()
        row("礁溪").performClick()
        row("重訓").performClick()
        row("溫泉").performClick()
        compose.onNodeWithText("確定").performClick()

        listOf("礁溪", "重訓", "溫泉").forEach { compose.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed() }
        compose.onNodeWithText("＋", substring = true, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun 標籤多時欄位放滿兩行_放不下的寫加N() {
        val tags = (1..30).map { "標籤$it" }
        compose.setContent {
            VideoshotTheme {
                ExportTags(tags = tags, onClick = {}, locationPermissionNeeded = false, onRequestLocation = {})
            }
        }

        val shown = tags.count { runCatching { compose.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed() }.isSuccess }
        // 不是固定只列 2 個：放得下的都列；N＝沒列出的數量
        assertTrue("只列了 $shown 個", shown > 2)
        assertTrue("30 個不該兩行就放得下", shown < tags.size)
        compose.onNodeWithText("＋${tags.size - shown}", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun 選擇器按清除清空已選() {
        val started = mutableListOf<ExportForm>()
        show(suggestions = twoSuggestions, onStart = { started += it })

        openTagPicker()
        row("重訓").performClick()
        compose.onNodeWithText("確定").performClick()
        openTagPicker()
        compose.onNodeWithText("清除").performClick()

        compose.onNodeWithText("選擇或新增標籤").assertIsDisplayed()
        start()
        assertEquals(emptyList<String>(), started.single().tags)
    }

    @Test
    fun 建議還在讀時欄位能點_選擇器只有圖庫標籤() {
        show(suggestions = null, libraryTags = listOf("溫泉"))

        openTagPicker()

        assertEquals(listOf("溫泉"), rowNames())
    }

    @Test
    fun 標籤欄位下方的小字() {
        show()

        compose.onNodeWithText("選的標籤也會以 #標籤 附在『說明』欄位底部").assertExists()
    }

    @Test
    fun 沒有位置權限顯示允許() {
        var asked = 0
        show(locationPermissionNeeded = true, onRequestLocation = { asked++ })

        compose.onNodeWithText("請允許讀取照片權限，將會自動補上建議地點").assertIsDisplayed()
        compose.onNodeWithText("允許").performClick()

        assertEquals(1, asked)
    }

    @Test
    fun 允許那一行在欄位下的小字之後() {
        show(locationPermissionNeeded = true)

        val hintBottom = compose.onNodeWithText("選的標籤也會以 #標籤 附在『說明』欄位底部").getUnclippedBoundsInRoot().bottom
        val permissionTop = compose.onNodeWithText("請允許讀取照片權限，將會自動補上建議地點").getUnclippedBoundsInRoot().top
        assertTrue("權限那一行要在小字下面：$permissionTop < $hintBottom", permissionTop >= hintBottom)
    }

    @Test
    fun 有位置權限不顯示允許() {
        show(locationPermissionNeeded = false)

        compose.onNodeWithText("請允許讀取照片權限，將會自動補上建議地點").assertDoesNotExist()
    }

    @Test
    fun 權限從無到有這一行消失() {
        var needed by mutableStateOf(true)
        compose.setContent {
            VideoshotTheme {
                ExportSheet(
                    ClipOrientation.PORTRAIT, 48_000, "videoshot 2026/10/18", onStart = {}, onDismiss = {},
                    suggestions = twoSuggestions,
                    libraryTags = emptyList(),
                    locationPermissionNeeded = needed,
                    onRequestLocation = {},
                )
            }
        }
        compose.onNodeWithText("請允許讀取照片權限，將會自動補上建議地點").assertIsDisplayed()

        needed = false

        compose.onNodeWithText("請允許讀取照片權限，將會自動補上建議地點").assertDoesNotExist()
    }

    /**
     * 開著抽屜、還沒有位置權限、手上是 [before]；按【允許】後權限拿到，照呼叫端的順序：
     * 先清成 null 重讀，讀回來是 [after]（null＝還在讀）
     */
    private fun grantLocation(before: ExportSuggestions?, after: ExportSuggestions?) {
        var needed by mutableStateOf(true)
        var suggestions by mutableStateOf(before)
        compose.setContent {
            VideoshotTheme {
                ExportSheet(
                    ClipOrientation.PORTRAIT, 48_000, "videoshot 2026/10/18", onStart = {}, onDismiss = {},
                    suggestions = suggestions,
                    libraryTags = emptyList(),
                    locationPermissionNeeded = needed,
                    onRequestLocation = {},
                )
            }
        }
        compose.onNodeWithText("允許").performClick()
        needed = false
        compose.waitForIdle()
        suggestions = null
        compose.waitForIdle()
        suggestions = after
        compose.waitForIdle()
    }

    private val noPlace = ExportSuggestions(listOf(TagSuggestion("夏天", SuggestionKind.TAG)), emptyMap())

    @Test
    fun 按允許後重讀中顯示讀取中() {
        grantLocation(before = noPlace, after = null)

        compose.onNodeWithText("正在讀取照片位置…").assertIsDisplayed()
        compose.onNodeWithText("請允許讀取照片權限，將會自動補上建議地點").assertDoesNotExist()
    }

    @Test
    fun 按允許後權限剛到_建議還是沒讀位置的那份也算讀取中() {
        var needed by mutableStateOf(true)
        compose.setContent {
            VideoshotTheme {
                ExportSheet(
                    ClipOrientation.PORTRAIT, 48_000, "videoshot 2026/10/18", onStart = {}, onDismiss = {},
                    suggestions = noPlace,
                    libraryTags = emptyList(),
                    locationPermissionNeeded = needed,
                    onRequestLocation = {},
                )
            }
        }
        compose.onNodeWithText("允許").performClick()
        needed = false

        compose.onNodeWithText("正在讀取照片位置…").assertIsDisplayed()
    }

    @Test
    fun 建議還在讀時就按允許_舊的建議在權限到之前讀完_也算讀取中() {
        var needed by mutableStateOf(true)
        var suggestions by mutableStateOf<ExportSuggestions?>(null)
        compose.setContent {
            VideoshotTheme {
                ExportSheet(
                    ClipOrientation.PORTRAIT, 48_000, "videoshot 2026/10/18", onStart = {}, onDismiss = {},
                    suggestions = suggestions,
                    libraryTags = emptyList(),
                    locationPermissionNeeded = needed,
                    onRequestLocation = {},
                )
            }
        }
        compose.onNodeWithText("允許").performClick()
        suggestions = noPlace
        compose.waitForIdle()
        needed = false

        compose.onNodeWithText("正在讀取照片位置…").assertIsDisplayed()
    }

    @Test
    fun 按允許後讀到地點_顯示地點建議數() {
        val withPlaces = ExportSuggestions(
            listOf(
                TagSuggestion("神岡區", SuggestionKind.PLACE),
                TagSuggestion("礁溪", SuggestionKind.PLACE),
                TagSuggestion("夏天", SuggestionKind.TAG),
            ),
            emptyMap(),
        )
        grantLocation(before = noPlace, after = withPlaces)

        compose.onNodeWithText("找到 2 個地點建議，點上方欄位勾選").assertIsDisplayed()
        compose.onNodeWithText("正在讀取照片位置…").assertDoesNotExist()
        // 不自動勾選：欄位還是提示字
        tagField().assertExists()
        compose.onNodeWithText("選擇或新增標籤").assertExists()
    }

    @Test
    fun 按允許後沒有地點_顯示沒有拍攝位置() {
        grantLocation(before = noPlace, after = ExportSuggestions(listOf(TagSuggestion("夏天", SuggestionKind.TAG)), emptyMap()))

        compose.onNodeWithText("這些素材沒有拍攝位置").assertIsDisplayed()
    }

    @Test
    fun 一開始就有權限_不顯示讀取結果() {
        show(suggestions = null)

        compose.onNodeWithText("正在讀取照片位置…").assertDoesNotExist()
        compose.onNodeWithText("這些素材沒有拍攝位置").assertDoesNotExist()
    }
}
