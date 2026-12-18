package com.xenyaa.videoshot.wizard

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.xenyaa.videoshot.core.details.Common
import com.xenyaa.videoshot.core.details.DetailsPatch
import com.xenyaa.videoshot.ui.theme.VideoshotTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class Step3PickersTest {
    @get:Rule val compose = createComposeRule()

    private val confirmed = mutableListOf<DetailsPatch>()
    private var dismissed = 0

    private fun place(field: Common<String?>, suggestions: List<String> = emptyList()) = compose.setContent {
        VideoshotTheme { PlacePickerSheet(field, 2, suggestions, { confirmed += it }, { dismissed++ }) }
    }

    private fun tags(field: Common<List<String>>, suggestions: List<String> = emptyList()) = compose.setContent {
        VideoshotTheme { TagPickerSheet(field, 2, suggestions, { confirmed += it }, { dismissed++ }) }
    }

    private fun description(field: Common<String?>) = compose.setContent {
        VideoshotTheme { DescriptionPickerSheet(field, 2, { confirmed += it }, { dismissed++ }) }
    }

    private fun row(name: String, role: Role) = compose.onNode(
        hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, role),
    )

    private fun input() = compose.onNode(hasSetTextAction())

    // ---- 地點 ----

    @Test fun 地點_共同值是已選的那一列_也在搜尋框裡() {
        place(Common.One("冬山河"), suggestions = listOf("冬山河", "羅東"))
        row("冬山河", Role.RadioButton).assertIsSelected()
        row("羅東", Role.RadioButton).assertIsNotSelected()
        compose.onNodeWithContentDescription("移除地點 冬山河").assertExists()
    }

    @Test fun 地點_點另一列就換掉_確定送新值() {
        place(Common.One("冬山河"), suggestions = listOf("冬山河", "羅東"))
        row("羅東", Role.RadioButton).performClick()
        row("冬山河", Role.RadioButton).assertIsNotSelected()
        compose.onNodeWithText("確定").performClick()
        assertEquals(listOf(DetailsPatch(place = "羅東")), confirmed)
    }

    @Test fun 地點_沒動過按確定什麼都不送() {
        place(Common.One("冬山河"))
        compose.onNodeWithText("確定").performClick()
        assertTrue(confirmed.isEmpty())
        assertEquals(1, dismissed)
    }

    @Test fun 地點_多個值時沒選_確定不能按() {
        place(Common.Mixed)
        compose.onNodeWithText("〈多個值〉").assertIsDisplayed()
        compose.onNodeWithText("確定").assertIsNotEnabled()
    }

    @Test fun 地點_打新名字出現新增列_點了選它_前後空白去掉() {
        place(Common.One(null), suggestions = listOf("冬山河"))
        input().performTextInput("  宜蘭 ")
        compose.onNodeWithText("新增「宜蘭」").performClick()
        row("宜蘭", Role.RadioButton).assertIsSelected()
        compose.onNodeWithText("確定").assertIsEnabled().performClick()
        assertEquals(listOf(DetailsPatch(place = "宜蘭")), confirmed)
    }

    @Test fun 地點_鍵盤完成鍵不會用打到一半的字建新地點() {
        place(Common.One("冬山河"), suggestions = listOf("冬山河"))
        input().performTextInput("礁")
        input().performImeAction()
        compose.onNodeWithContentDescription("移除地點 冬山河").assertExists() // 原本的還在，沒有被「礁」蓋掉
        compose.onNodeWithText("新增「礁」").assertIsDisplayed()
        compose.onNodeWithText("確定").performClick()
        assertTrue(confirmed.isEmpty())
    }

    @Test fun 標籤_有名叫create的標籤時打cre不會閃退() {
        tags(Common.One(emptyList()), suggestions = listOf("create"))
        input().performTextInput("cre")
        compose.onNodeWithText("新增「cre」").assertIsDisplayed()
        row("create", Role.Checkbox).assertIsDisplayed()
    }

    @Test fun 地點_打的字跟既有的只差大小寫或空白_不出現新增列() {
        place(Common.One(null), suggestions = listOf("Coser"))
        input().performTextInput("coser ")
        compose.onNodeWithText("新增", substring = true).assertDoesNotExist()
        row("Coser", Role.RadioButton).assertIsDisplayed()
        input().performImeAction() // 完成鍵選既有的那個，不建一個大小寫不同的
        compose.onNodeWithText("確定").performClick()
        assertEquals(listOf(DetailsPatch(place = "Coser")), confirmed)
    }

    @Test fun 地點_只打空白不過濾也不出現新增列() {
        place(Common.One(null), suggestions = listOf("冬山河", "羅東"))
        input().performTextInput("   ")
        row("冬山河", Role.RadioButton).assertIsDisplayed()
        row("羅東", Role.RadioButton).assertIsDisplayed()
        compose.onNodeWithText("新增", substring = true).assertDoesNotExist()
    }

    @Test fun 地點_移除搜尋框裡的膠囊後確定不能按() {
        place(Common.One("冬山河"))
        compose.onNodeWithContentDescription("移除地點 冬山河").performClick()
        compose.onNodeWithText("確定").assertIsNotEnabled()
    }

    @Test fun 地點_清除送空字串() {
        place(Common.Mixed)
        compose.onNodeWithText("清除").performClick()
        assertEquals(listOf(DetailsPatch(place = "")), confirmed)
    }

    @Test fun 地點_本來就都沒有時清除不能按() {
        place(Common.One(null))
        compose.onNodeWithText("清除").assertIsNotEnabled()
    }

    // ---- 標籤 ----

    @Test fun 標籤_點列加入或拿掉_確定是整組取代() {
        tags(Common.One(listOf("露營")), suggestions = listOf("露營", "溫泉", "夜市"))
        row("溫泉", Role.Checkbox).performClick()
        row("露營", Role.Checkbox).performClick()
        row("夜市", Role.Checkbox).performClick()
        compose.onNodeWithText("確定").performClick()
        assertEquals(listOf(DetailsPatch(tags = listOf("夜市", "溫泉"))), confirmed)
    }

    @Test fun 標籤_新增列與鍵盤完成鍵都會加入() {
        tags(Common.One(emptyList()))
        input().performTextInput("玩水")
        compose.onNodeWithText("新增「玩水」").performClick()
        input().performTextInput("夜潛")
        input().performImeAction()
        compose.onNodeWithText("確定").performClick()
        assertEquals(listOf(DetailsPatch(tags = listOf("夜潛", "玩水"))), confirmed)
    }

    @Test fun 標籤_新加的標籤出現在清單最前面且已勾選() {
        tags(Common.One(emptyList()), suggestions = listOf("阿明"))
        input().performTextInput("玩水")
        input().performImeAction()
        row("玩水", Role.Checkbox).assertIsSelected()
        row("阿明", Role.Checkbox).assertIsNotSelected()
    }

    @Test fun 標籤_打的字跟既有的只差大小寫_不出現新增列() {
        tags(Common.One(emptyList()), suggestions = listOf("Coser"))
        input().performTextInput("coser")
        compose.onNodeWithText("新增", substring = true).assertDoesNotExist()
        row("Coser", Role.Checkbox).assertIsDisplayed()
    }

    @Test fun 標籤_全部移除後確定不能按() {
        tags(Common.One(listOf("露營")))
        compose.onNodeWithText("確定").assertIsEnabled()
        compose.onNodeWithContentDescription("移除標籤 露營").performClick()
        compose.onNodeWithText("確定").assertIsNotEnabled()
    }

    @Test fun 標籤_多個值時沒加標籤_確定不能按() {
        tags(Common.Mixed)
        compose.onNodeWithText("〈多個值〉").assertIsDisplayed()
        compose.onNodeWithText("確定").assertIsNotEnabled()
    }

    @Test fun 標籤_沒動過按確定什麼都不送() {
        tags(Common.One(listOf("露營")))
        compose.onNodeWithText("確定").performClick()
        assertTrue(confirmed.isEmpty())
        assertEquals(1, dismissed)
    }

    @Test fun 標籤_清除送空清單() {
        tags(Common.Mixed)
        compose.onNodeWithText("清除").performClick()
        assertEquals(listOf(DetailsPatch(tags = emptyList())), confirmed)
    }

    // ---- 描述 ----

    @Test fun 描述_改了按確定送出() {
        description(Common.One(null))
        compose.onNodeWithContentDescription("描述").performTextInput("第一次下水")
        compose.onNodeWithText("確定").performClick()
        assertEquals(listOf(DetailsPatch(description = "第一次下水")), confirmed)
    }

    @Test fun 描述_清空後確定不能按() {
        description(Common.One("舊的"))
        compose.onNodeWithText("確定").assertIsEnabled()
        compose.onNodeWithContentDescription("描述").performTextReplacement("")
        compose.onNodeWithText("確定").assertIsNotEnabled()
    }

    @Test fun 描述_沒打字或只打空白時確定不能按() {
        description(Common.Mixed)
        compose.onNodeWithText("確定").assertIsNotEnabled()
        compose.onNodeWithContentDescription("描述").performTextInput("  ")
        compose.onNodeWithText("確定").assertIsNotEnabled()
    }

    @Test fun 描述_沒動過按確定什麼都不送() {
        description(Common.One("舊的"))
        compose.onNodeWithText("確定").performClick()
        assertTrue(confirmed.isEmpty())
        assertEquals(1, dismissed)
    }

    @Test fun 標題寫出要套用到幾張() {
        description(Common.One(null))
        compose.onNodeWithText("套用到已勾選的 2 張", substring = true).assertIsDisplayed()
    }
}
