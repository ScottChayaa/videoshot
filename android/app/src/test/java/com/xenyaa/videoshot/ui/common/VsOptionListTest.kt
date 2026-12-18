package com.xenyaa.videoshot.ui.common

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.xenyaa.videoshot.ui.theme.VideoshotTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class VsOptionListTest {

    @get:Rule val compose = createComposeRule()

    private var clicked = 0
    private val removed = mutableListOf<String>()
    private val queries = mutableListOf<String>()
    private var done = 0

    private fun role(r: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, r)

    private fun row(selected: Boolean, single: Boolean = false) = compose.setContent {
        VideoshotTheme { VsOptionRow("礁溪", ChipKind.PLACE, selected, { clicked++ }, single = single) }
    }

    private fun box(selected: List<String>, query: String = "") = compose.setContent {
        VideoshotTheme {
            VsPickerSearchBox(
                selected = selected,
                kind = ChipKind.PLACE,
                query = query,
                onQuery = { queries += it },
                onRemove = { removed += it },
                placeholder = "搜尋地點",
                onDone = { done++ },
            )
        }
    }

    @Test fun 選項列整列可點_多選是核取方塊語意() {
        row(selected = true)
        compose.onNode(hasText("礁溪") and role(Role.Checkbox)).assertIsSelected()
        compose.onNodeWithText("礁溪").performClick()
        assertEquals(1, clicked)
    }

    @Test fun 沒選的選項列不帶選取狀態() {
        row(selected = false)
        compose.onNode(hasText("礁溪") and role(Role.Checkbox)).assertIsNotSelected()
    }

    @Test fun 單選列是圓鈕語意() {
        row(selected = true, single = true)
        compose.onNode(hasText("礁溪") and role(Role.RadioButton)).assertIsSelected()
    }

    @Test fun 選項列高度至少56dp() {
        row(selected = false)
        compose.onNode(hasText("礁溪") and role(Role.Checkbox)).assertHeightIsAtLeast(56.dp)
    }

    @Test fun 新增列寫出要新增的字() {
        compose.setContent { VideoshotTheme { VsCreateOptionRow("宜蘭", { clicked++ }) } }
        compose.onNodeWithText("新增「宜蘭」").assertHasClickAction().performClick()
        assertEquals(1, clicked)
    }

    @Test fun 搜尋框_已選的膠囊在框裡_點了移除() {
        box(listOf("美國", "廣西"))
        compose.onNodeWithContentDescription("移除地點 美國").performClick()
        assertEquals(listOf("美國"), removed)
    }

    @Test fun 搜尋框_沒有已選時顯示提示字() {
        box(emptyList())
        compose.onNodeWithText("搜尋地點").assertExists()
    }

    @Test fun 搜尋框_有已選時不顯示提示字() {
        box(listOf("美國"))
        compose.onNodeWithText("搜尋地點").assertDoesNotExist()
    }

    @Test fun 搜尋框_打字回報_鍵盤完成鍵呼叫onDone() {
        box(emptyList())
        compose.onNode(hasSetTextAction()).performTextInput("加勒")
        assertEquals(listOf("加勒"), queries)
        compose.onNode(hasSetTextAction()).performImeAction()
        assertEquals(1, done)
    }

    // 抽屜是另一個視窗，挑選器在抽屜外抓的鍵盤控制器收不到這個視窗的鍵盤；收鍵盤要由框自己做
    @Test fun 搜尋框_鍵盤完成鍵_呼叫onDone之後也收起鍵盤() {
        var hidden = 0
        val keyboard = object : SoftwareKeyboardController {
            override fun show() {}
            override fun hide() { hidden++ }
        }
        compose.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                VideoshotTheme {
                    VsPickerSearchBox(emptyList(), ChipKind.PLACE, "加勒", {}, {}, "搜尋地點", onDone = { done++ })
                }
            }
        }
        compose.onNode(hasSetTextAction()).performImeAction()
        assertEquals(1, done)
        assertEquals(1, hidden)
    }
}
