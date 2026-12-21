package com.xenyaa.videoshot.ui.account

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.xenyaa.videoshot.core.similarity.FilterStrength
import com.xenyaa.videoshot.ui.theme.AppTheme
import com.xenyaa.videoshot.ui.theme.VideoshotTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * 帳號子畫面的頂列下面接著設定群組：頂列的底線跟群組的上框線不能疊成一條粗線（2026-12-21 scott），
 * 要跟其他頁的頂列一樣只有一條 1dp 的線。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class AccountSettingHeaderLineTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun 頂列下面只有一條1dp的線() {
        var border = Color.Unspecified
        compose.setContent {
            VideoshotTheme {
                border = AppTheme.colors.border
                CaptureSettingScreen(current = FilterStrength.MEDIUM, onBack = {}, onSelect = {})
            }
        }
        compose.waitForIdle()
        val view = compose.activity.findViewById<View>(android.R.id.content)
        val shot = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(shot)) }
        val pixels = shot.asImageBitmap().toPixelMap()

        // 右邊緣往下掃（避開標題字），第一段框線色的連續像素就是頂列下面的線
        val x = pixels.width - 4
        fun isBorder(c: Color) = abs(c.red - border.red) < 0.02f && abs(c.green - border.green) < 0.02f && abs(c.blue - border.blue) < 0.02f
        val start = (0 until pixels.height).first { isBorder(pixels[x, it]) }
        val run = (start until pixels.height).takeWhile { isBorder(pixels[x, it]) }.size
        val oneDp = view.resources.displayMetrics.density.toInt()
        assertEquals("頂列下面的線應該是 1dp（$oneDp px）", oneDp, run)
    }
}
