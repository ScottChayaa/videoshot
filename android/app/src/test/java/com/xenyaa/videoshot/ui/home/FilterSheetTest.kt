package com.xenyaa.videoshot.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.xenyaa.videoshot.data.repo.model.FilterOption
import com.xenyaa.videoshot.ui.theme.VideoshotTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class FilterSheetTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun place(name: String) = FilterOption(name, true, emptyList())
    private fun tag(name: String) = FilterOption(name, false, emptyList())

    private val toggled = mutableListOf<FilterOption>()
    private val queries = mutableListOf<Pair<Boolean, String>>()
    private var cleared = 0
    private var committed = 0
    private var dismissed = 0
    private var retried = 0

    private fun show(
        options: List<FilterOption> = listOf(place("礁溪"), place("墾丁"), tag("溫泉"), tag("露營")),
        draft: FilterDraft = FilterDraft(emptySet(), emptySet()),
        status: FilterOptionsStatus = FilterOptionsStatus.READY,
    ) {
        compose.setContent {
            VideoshotTheme {
                FilterSheet(
                    options = options,
                    draft = draft,
                    onToggle = { toggled += it },
                    onQuery = { isPlace, text -> queries += isPlace to text },
                    onClear = { cleared++ },
                    onCommit = { committed++ },
                    onDismiss = { dismissed++ },
                    status = status,
                    onRetry = { retried++ },
                )
            }
        }
    }

    private fun row(name: String) = compose.onNode(
        hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox),
    )

    private fun openSection(label: String) = compose.onNodeWithContentDescription("篩選$label", substring = true).performClick()

    @Test fun 第一層只有地點與標籤兩列_沒有套用鈕() {
        show()
        compose.onNodeWithText("地點").assertIsDisplayed()
        compose.onNodeWithText("標籤").assertIsDisplayed()
        compose.onNodeWithText("套用").assertDoesNotExist()
        compose.onNodeWithText("礁溪").assertDoesNotExist()
    }

    @Test fun 欄位列沒選時寫全部_有選時列出已選() {
        show(draft = FilterDraft(setOf("礁溪"), emptySet()))
        compose.onNodeWithText("礁溪").assertIsDisplayed()
        compose.onNodeWithText("全部").assertIsDisplayed()
    }

    @Test fun 欄位列選超過兩個時收成加N() {
        show(draft = FilterDraft(emptySet(), setOf("溫泉", "露營", "夜市", "老街", "海鮮")))
        compose.onNodeWithText("＋3").assertIsDisplayed()
    }

    @Test fun 欄位列遇到長名稱高度不超過兩行() {
        show(draft = FilterDraft(setOf("加勒比海無人島", "佛羅里達", "女兒國縣城"), emptySet()))
        val height = compose.onNodeWithContentDescription("篩選地點", substring = true).getUnclippedBoundsInRoot().height
        assertTrue("欄位列高 $height", height <= 96.dp)
    }

    /** 長輩常把字級調到 2 倍 */
    @Test fun 欄位列兩個很長的名稱再加一個_加N還看得到_高度不超過兩行() {
        RuntimeEnvironment.setFontScale(2f)
        val long = "加勒比海無人島加勒比海無人島"
        show(draft = FilterDraft(setOf("${long}甲", "${long}乙", "丙"), emptySet()))
        compose.onNodeWithText("＋1").assertIsDisplayed()
        val height = compose.onNodeWithContentDescription("篩選地點", substring = true).getUnclippedBoundsInRoot().height
        assertTrue("欄位列高 $height", height <= 96.dp)
    }

    @Test fun 點欄位列進入選單_列出候選與搜尋框() {
        show()
        openSection("地點")
        row("礁溪").assertIsDisplayed()
        row("墾丁").assertIsDisplayed()
        compose.onNodeWithText("搜尋地點").assertExists()
        compose.onNodeWithText("溫泉").assertDoesNotExist()
    }

    @Test fun 選單裡點一列呼叫onToggle() {
        show()
        openSection("地點")
        row("墾丁").performClick()
        assertEquals(listOf(place("墾丁")), toggled)
    }

    @Test fun 已勾選的列帶選取狀態_也出現在搜尋框裡() {
        show(draft = FilterDraft(setOf("礁溪"), emptySet()))
        openSection("地點")
        row("礁溪").assertIsSelected()
        compose.onNodeWithContentDescription("移除地點 礁溪").performClick()
        assertEquals(listOf(place("礁溪")), toggled)
    }

    @Test fun 搜尋框打字回報是哪一區() {
        show()
        openSection("標籤")
        compose.onNode(hasSetTextAction()).performTextInput("溫")
        assertEquals(listOf(false to "溫"), queries)
    }

    @Test fun 搜尋沒有符合時寫找不到() {
        show(draft = FilterDraft(emptySet(), emptySet(), mapOf(true to "xyz", false to "")))
        openSection("地點")
        compose.onNodeWithText("找不到「xyz」").assertIsDisplayed()
    }

    @Test fun 這段時間沒有候選時寫沒有() {
        show(options = listOf(tag("溫泉")))
        openSection("地點")
        compose.onNodeWithText("這段時間沒有地點").assertIsDisplayed()
    }

    @Test fun 按完成回到第一層並呼叫onCommit() {
        show()
        openSection("地點")
        compose.onNodeWithText("完成").performClick()
        assertEquals(1, committed)
        assertEquals(0, dismissed)
        compose.onNodeWithText("標籤").assertIsDisplayed()
    }

    @Test fun 按標題列返回鈕回到第一層並呼叫onCommit() {
        show()
        openSection("標籤")
        compose.onNodeWithContentDescription("返回").performClick()
        assertEquals(1, committed)
        compose.onNodeWithText("地點").assertIsDisplayed()
    }

    @Test fun 有勾選時清除可以按_按了呼叫onClear() {
        show(draft = FilterDraft(setOf("礁溪"), emptySet()))
        compose.onNodeWithText("清除").assertIsEnabled().performClick()
        assertEquals(1, cleared)
    }

    @Test fun 沒有勾選時清除不能按() {
        show()
        compose.onNodeWithText("清除").assertIsNotEnabled()
    }

    @Test fun 候選讀取中_已勾選的照樣列出_後面接骨架() {
        show(options = emptyList(), draft = FilterDraft(setOf("礁溪"), emptySet()), status = FilterOptionsStatus.LOADING)
        openSection("地點")
        row("礁溪").assertIsDisplayed()
        compose.onNodeWithContentDescription("讀取中", substring = true).assertExists()
        compose.onNodeWithText("這段時間沒有地點").assertDoesNotExist()
    }

    @Test fun 候選讀取失敗顯示重試_點了呼叫onRetry() {
        show(status = FilterOptionsStatus.FAILED)
        openSection("地點")
        compose.onNodeWithText("讀取失敗").assertIsDisplayed()
        compose.onNodeWithText("重試").performClick()
        assertEquals(1, retried)
    }
}
