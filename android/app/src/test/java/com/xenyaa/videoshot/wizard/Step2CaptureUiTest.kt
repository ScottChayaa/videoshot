package com.xenyaa.videoshot.wizard

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.xenyaa.videoshot.wizard.frames.FakeFrameSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 截不到時畫面要說什麼（規格第五節、手冊 §四第二步第 92 行）。
 * 重點是**廣告與黑畫面不能講成同一句話** —— 兩者的處置不同。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class Step2CaptureUiTest {

    @get:Rule val compose = createComposeRule()

    private val source = FakeFrameSource.of(frameCount = 4, intervalSec = 10.0)

    private fun show(
        error: CaptureError?,
        onDismissCaptureError: () -> Unit = {},
    ) {
        compose.setContent {
            Step2GridScreen(
                state = Step2State(plan = source.plan, converging = false),
                bitmapFor = { source.bitmapOf(it) },
                haptics = FakeHaptics(),
                onToggle = {},
                onTakenTap = {},
                onPlayFrame = {},
                onSelectAll = {},
                onTakeShot = {},
                onShowAll = {},
                onNext = {},
                captureError = error,
                onDismissCaptureError = onDismissCaptureError,
            )
        }
    }

    private fun showCell(
        onRemove: (Int) -> Unit = {},
        onToggle: (Int) -> Unit = {},
    ) {
        val plan = source.plan
        val cell = plan.frameCount
        compose.setContent {
            Step2GridScreen(
                state = Step2State(
                    plan = plan,
                    converging = false,
                    ready = setOf(cell),
                    manual = listOf(ManualCell(cell, 20.0, java.io.File("/tmp/a.webp"))),
                ),
                bitmapFor = { null },
                haptics = FakeHaptics(),
                onToggle = onToggle,
                onTakenTap = {},
                onPlayFrame = {},
                onSelectAll = {},
                onTakeShot = {},
                onShowAll = {},
                onNext = {},
                onRemoveManual = onRemove,
            )
        }
    }

    @Test
    fun 截圖格沒有微調鈕() {
        // 圖與秒數同一瞬間取的，給了微調鈕就是給錯誤的承諾（規格第五節）
        showCell()
        compose.onAllNodesWithContentDescription("往前 1 秒").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("往後 1 秒").assertCountEquals(0)
    }

    @Test
    fun 黑畫面時顯示這一格截不到而且不提供從相簿選() {
        show(CaptureError.BLACK_FRAME)
        compose.onNodeWithText("這一格截不到", substring = true).assertIsDisplayed()
        compose.onAllNodesWithText("從相簿選").assertCountEquals(0)
    }

    @Test
    fun 解不出圖與黑畫面同一種處置() {
        show(CaptureError.NOT_DECODABLE)
        compose.onNodeWithText("這一格截不到", substring = true).assertIsDisplayed()
    }

    @Test
    fun 廣告播放中的說法不一樣() {
        show(CaptureError.AD_PLAYING)
        compose.onNodeWithText("廣告", substring = true).assertIsDisplayed()
    }

    @Test
    fun 存檔失敗說明儲存空間() {
        show(CaptureError.SAVE_FAILED)
        compose.onNodeWithText("儲存空間", substring = true).assertIsDisplayed()
    }

    @Test
    fun 沒有錯誤時不顯示提示() {
        show(null)
        compose.onAllNodesWithText("這一格截不到", substring = true).assertCountEquals(0)
    }

    @Test
    fun 可以關掉提示() {
        var dismissed = false
        show(CaptureError.BLACK_FRAME, onDismissCaptureError = { dismissed = true })
        compose.onNodeWithContentDescription("關閉").performClick()
        assertTrue(dismissed)
    }

    /**
     * 右上角的移除 ✕ 是整格的手足、實際範圍避開中心；點中心一律是勾選，不會誤刪
     * （原本是給 ±1 秒微調鈕的回歸測試，最終審查 I-2；微調鈕拿掉後由移除鈕承接同一條規則）。
     */
    private fun assertCentreTapToggles() {
        val toggled = mutableListOf<Int>()
        val removed = mutableListOf<Int>()
        showCell(onRemove = { removed += it }, onToggle = { toggled += it })
        compose.onNodeWithContentDescription("第 5 格 00:20").performClick()
        assertEquals(listOf(source.plan.frameCount), toggled)
        assertEquals("點中心不該觸發移除", emptyList<Int>(), removed)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h640dp")
    fun 截圖格點中心是勾選_320寬() = assertCentreTapToggles()

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h800dp")
    fun 截圖格點中心是勾選_360寬() = assertCentreTapToggles()

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h891dp")
    fun 截圖格點中心是勾選_411寬() = assertCentreTapToggles()

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h800dp")
    fun 移除鈕點得到而且不順便勾選() {
        val toggled = mutableListOf<Int>()
        val removed = mutableListOf<Int>()
        showCell(onRemove = { removed += it }, onToggle = { toggled += it })
        compose.onNodeWithContentDescription("移除這張截圖").performClick()
        assertEquals(listOf(source.plan.frameCount), removed)
        assertEquals(emptyList<Int>(), toggled)
    }
}
