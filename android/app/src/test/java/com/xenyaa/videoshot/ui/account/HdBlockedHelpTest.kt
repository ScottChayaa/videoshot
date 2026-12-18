package com.xenyaa.videoshot.ui.account

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.xenyaa.videoshot.ui.theme.VideoshotTheme
import java.time.LocalDate
import java.time.ZoneId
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
class HdBlockedHelpTest {

    @get:Rule val compose = createComposeRule()

    private val tonight = LocalDate.now().atTime(23, 59).atZone(ZoneId.systemDefault()).toEpochSecond()
    private var dismissed = 0

    private fun sheet(untilSec: Long, nowSec: Long = untilSec - 3_600) {
        compose.setContent {
            VideoshotTheme { HdBlockedHelpSheet(untilSec = untilSec, nowSec = nowSec, onDismiss = { dismissed++ }) }
        }
    }

    @Test
    fun 寫出下次重試時間() {
        sheet(tonight)
        compose.onNodeWithText("下次重試：今天 23:59", substring = true).assertIsDisplayed()
    }

    @Test
    fun 冷卻已經過了寫馬上會再試() {
        sheet(tonight, nowSec = tonight)
        compose.onNodeWithText("馬上會再試", substring = true).assertIsDisplayed()
        compose.onNodeWithText("下次重試", substring = true).assertDoesNotExist()
    }

    @Test
    fun 不教使用者去YouTube驗證() {
        sheet(tonight)
        compose.onNodeWithText("驗證", substring = true).assertDoesNotExist()
    }

    @Test
    fun 按知道了關掉() {
        sheet(tonight)
        compose.onNodeWithText("知道了").performClick()
        assertEquals(1, dismissed)
    }
}
