package com.xenyaa.videoshot.ui.account

import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.performClick
import com.xenyaa.videoshot.backfill.BackfillProgress
import com.xenyaa.videoshot.core.format.formatBytes
import com.xenyaa.videoshot.hd.HdBackgroundStatus
import java.time.LocalDate
import java.time.ZoneId
import com.xenyaa.videoshot.ui.theme.VideoshotTheme
import androidx.compose.ui.unit.dp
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
class ThumbsUsageScreenTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun 縮圖每列張數_標出目前的值_點了回報選到的張數() {
        var picked: Int? = null
        compose.setContent {
            VideoshotTheme {
                ThumbsUsageScreen(
                    usageBytes = 1024,
                    thumbColumns = 3,
                    onSelectThumbColumns = { picked = it },
                    backfillProgress = BackfillProgress(done = 0, total = 0, lostCount = 0),
                    backfillActionError = null,
                    onBack = {},
                    onRetryLost = {},
                    onDeleteLost = {},
                )
            }
        }
        compose.onNodeWithText("3 張").assertIsSelected()
        compose.onNodeWithText("4 張（預設）").assertIsNotSelected()
        compose.onNodeWithText("2 張").performClick()
        assertEquals(2, picked)
    }

    @Test
    fun 顯示回填進度_有網路就補所以沒有行動網路按鈕() {
        compose.setContent {
            VideoshotTheme {
                ThumbsUsageScreen(
                    usageBytes = 1024,
                    thumbColumns = 4,
                    onSelectThumbColumns = {},
                    backfillProgress = BackfillProgress(done = 320, total = 1200, lostCount = 0),
                    backfillActionError = null,
                    onBack = {},
                    onRetryLost = {},
                    onDeleteLost = {},
                )
            }
        }
        compose.onNodeWithText("縮圖回填中 320 / 1200").assertIsDisplayed()
        compose.onNodeWithText("用行動網路繼續").assertDoesNotExist()
    }

    @Test
    fun 有無法取回的張數時顯示兩顆按鈕_點擊會呼叫callback() {
        var retried = false
        var deleted = false
        compose.setContent {
            VideoshotTheme {
                ThumbsUsageScreen(
                    usageBytes = 1024,
                    thumbColumns = 4,
                    onSelectThumbColumns = {},
                    backfillProgress = BackfillProgress(done = 100, total = 100, lostCount = 12),
                    backfillActionError = null,
                    onBack = {},
                    onRetryLost = { retried = true },
                    onDeleteLost = { deleted = true },
                )
            }
        }
        compose.onNodeWithText("無法取回 12 張").assertIsDisplayed()
        compose.onNodeWithText("稍後重試").performClick()
        assert(retried)
        compose.onNodeWithText("刪除這些收藏").performClick()
        // 「刪除這些收藏」先跳確認框，onDeleteLost 要等確認框裡的【刪除】按下去才觸發。
        compose.onNodeWithText("刪除這些收藏？").assertIsDisplayed()
        assert(!deleted)
        compose.onNodeWithText("刪除").performClick()
        assert(deleted)
    }

    @Test
    fun 沒有無法取回的張數時不顯示這兩顆按鈕() {
        compose.setContent {
            VideoshotTheme {
                ThumbsUsageScreen(
                    usageBytes = 1024,
                    thumbColumns = 4,
                    onSelectThumbColumns = {},
                    backfillProgress = BackfillProgress(done = 100, total = 100, lostCount = 0),
                    backfillActionError = null,
                    onBack = {},
                    onRetryLost = {},
                    onDeleteLost = {},
                )
            }
        }
        compose.onNodeWithText("稍後重試").assertDoesNotExist()
    }

    /**
     * `BackfillProgress.total` 是 ok ＋ missing，而 ok 會一直累積（取圖精靈裁成功的每一張也
     * 算一列 ok），所以 total > 0 在一般裝置上永遠成立——條件必須是「還有沒做完的」，否則
     * 「縮圖回填中 N / N」會永久掛在畫面上（最終審查 Important 發現）。
     */
    @Test
    fun 回填做完就不再顯示進度() {
        compose.setContent {
            VideoshotTheme {
                ThumbsUsageScreen(
                    usageBytes = 1024,
                    thumbColumns = 4,
                    onSelectThumbColumns = {},
                    backfillProgress = BackfillProgress(done = 1200, total = 1200, lostCount = 0),
                    backfillActionError = null,
                    onBack = {},
                    onRetryLost = {},
                    onDeleteLost = {},
                )
            }
        }
        compose.onNodeWithText("縮圖回填中 1200 / 1200").assertDoesNotExist()
    }

    @Test
    fun 回填中顯示細進度條() {
        compose.setContent {
            VideoshotTheme {
                ThumbsUsageScreen(
                    usageBytes = 1024,
                    thumbColumns = 4,
                    onSelectThumbColumns = {},
                    backfillProgress = BackfillProgress(done = 320, total = 1200, lostCount = 0),
                    backfillActionError = null,
                    onBack = {}, onRetryLost = {}, onDeleteLost = {},
                )
            }
        }
        compose.onNodeWithTag("backfillProgressBar").assertIsDisplayed().assertHeightIsEqualTo(4.dp)
    }

    @Test
    fun 回填做完時沒有進度條() {
        compose.setContent {
            VideoshotTheme {
                ThumbsUsageScreen(
                    usageBytes = 1024,
                    thumbColumns = 4,
                    onSelectThumbColumns = {},
                    backfillProgress = BackfillProgress(done = 1200, total = 1200, lostCount = 0),
                    backfillActionError = null,
                    onBack = {}, onRetryLost = {}, onDeleteLost = {},
                )
            }
        }
        compose.onNodeWithTag("backfillProgressBar").assertDoesNotExist()
    }

    @Test
    fun 回填中又有無法取回時進度與兩顆按鈕並存_錯誤訊息照樣顯示() {
        compose.setContent {
            VideoshotTheme {
                ThumbsUsageScreen(
                    usageBytes = 1024,
                    thumbColumns = 4,
                    onSelectThumbColumns = {},
                    backfillProgress = BackfillProgress(done = 5, total = 20, lostCount = 3),
                    backfillActionError = "排程失敗",
                    onBack = {}, onRetryLost = {}, onDeleteLost = {},
                )
            }
        }
        compose.onNodeWithText("縮圖回填中 5 / 20").assertIsDisplayed()
        compose.onNodeWithText("稍後重試").assertIsDisplayed()
        compose.onNodeWithText("刪除這些收藏").assertIsDisplayed()
        compose.onNodeWithText("排程失敗").assertIsDisplayed()
    }

    private fun usage(hdUsageBytes: Long = 0L, hdStatus: HdBackgroundStatus = HdBackgroundStatus.Running) {
        compose.setContent { Screen(hdUsageBytes, hdStatus) }
    }

    @Composable
    private fun Screen(hdUsageBytes: Long = 0L, hdStatus: HdBackgroundStatus = HdBackgroundStatus.Running) {
        VideoshotTheme {
            ThumbsUsageScreen(
                usageBytes = 1024,
                hdUsageBytes = hdUsageBytes,
                hdStatus = hdStatus,
                thumbColumns = 4,
                onSelectThumbColumns = {},
                backfillProgress = BackfillProgress(done = 0, total = 0, lostCount = 0),
                backfillActionError = null,
                onBack = {},
                onRetryLost = {},
                onDeleteLost = {},
            )
        }
    }

    @Test
    fun 用量分小圖與720p兩行() {
        usage(hdUsageBytes = 5L * 1024 * 1024)
        compose.onNodeWithText("小圖").assertIsDisplayed()
        compose.onNodeWithText(formatBytes(1024)).assertIsDisplayed()
        compose.onNodeWithText("720p 大圖").assertIsDisplayed()
        compose.onNodeWithText(formatBytes(5L * 1024 * 1024)).assertIsDisplayed()
        compose.onNodeWithText("小圖沒有容量上限；720p 大圖最多 2 GB，超過時刪最久沒看過的").assertIsDisplayed()
    }

    @Test
    fun 冷卻到今天顯示幾點後繼續與沙漏() {
        val until = LocalDate.now().atTime(23, 59).atZone(ZoneId.systemDefault()).toEpochSecond()
        usage(hdStatus = HdBackgroundStatus.Paused(until))
        compose.onNodeWithText("YouTube 暫時限制連線，23:59 後繼續").assertIsDisplayed()
        compose.onNodeWithTag(HD_PAUSED_ICON_TAG, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun 點暫停那一行打開說明() {
        val until = LocalDate.now().atTime(23, 59).atZone(ZoneId.systemDefault()).toEpochSecond()
        usage(hdStatus = HdBackgroundStatus.Paused(until))
        compose.onNodeWithText("YouTube 暫時限制連線，23:59 後繼續").performClick()
        compose.onNodeWithText("下次重試：今天 23:59", substring = true).assertIsDisplayed()
    }

    @Test
    fun 暫停那一行唸得出能點而且夠大() {
        usage(hdStatus = HdBackgroundStatus.Paused(tonight()))
        compose.onNodeWithText("YouTube 暫時限制連線，23:59 後繼續")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(SemanticsMatcher("點擊說明是「查看說明」") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "查看說明" })
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun 轉螢幕後說明還開著() {
        val restore = StateRestorationTester(compose)
        restore.setContent { Screen(hdStatus = HdBackgroundStatus.Paused(tonight())) }
        compose.onNodeWithText("YouTube 暫時限制連線，23:59 後繼續").performClick()
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("下次重試：今天 23:59", substring = true).assertIsDisplayed()
    }

    private fun tonight() = LocalDate.now().atTime(23, 59).atZone(ZoneId.systemDefault()).toEpochSecond()

    @Test
    fun 到上限那一行不能點() {
        usage(hdStatus = HdBackgroundStatus.DailyLimit)
        compose.onNodeWithText("今天已補滿 100 支影片，明天繼續").assertHasNoClickAction()
    }

    @Test
    fun 冷卻到明天加上明天() {
        val until = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toEpochSecond()
        usage(hdStatus = HdBackgroundStatus.Paused(until))
        compose.onNodeWithText("YouTube 暫時限制連線，明天 00:00 後繼續").assertIsDisplayed()
    }

    @Test
    fun 今天到上限顯示() {
        usage(hdStatus = HdBackgroundStatus.DailyLimit)
        compose.onNodeWithText("今天已補滿 100 支影片，明天繼續").assertIsDisplayed()
    }

    @Test
    fun 正常時兩行都不出現() {
        usage()
        compose.onNodeWithText("背景補圖已暫停", substring = true).assertDoesNotExist()
        compose.onNodeWithText("今天已補滿 100 支影片，明天繼續").assertDoesNotExist()
    }
}
