package com.xenyaa.videoshot.ui.account

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.xenyaa.videoshot.ui.theme.AppTheme
import com.xenyaa.videoshot.ui.theme.VideoshotTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * hero 是色系的 hero1→hero2 漸層色塊（2026-12-21 換掉模糊照片背景）。
 * 量左上角的像素：漸層從左上角的 hero1 開始，跟頁面底色不同。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class AccountHeroTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    // 不用 captureToImage()：Robolectric 下等不到重繪（見 FocusRingTest），直接把 content view 畫進 bitmap
    private fun topLeftPixel(): Color {
        compose.waitForIdle()
        val view = compose.activity.findViewById<View>(android.R.id.content)
        val shot = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(shot)) }
        return shot.asImageBitmap().toPixelMap()[2, 2]
    }

    private fun near(a: Color, b: Color) =
        abs(a.red - b.red) < 0.04f && abs(a.green - b.green) < 0.04f && abs(a.blue - b.blue) < 0.04f

    @Test
    fun hero左上角是hero1色塊不是頁面底色() {
        var hero1 = Color.Unspecified
        var bg = Color.Unspecified
        compose.setContent {
            VideoshotTheme {
                hero1 = AppTheme.colors.hero1
                bg = AppTheme.colors.bg
                AccountScreen(state = AccountState(loading = false), onOpenSection = {}, onOpenStat = {})
            }
        }
        val pixel = topLeftPixel()
        assertTrue("左上角 $pixel 應接近 hero1 $hero1", near(pixel, hero1))
        assertTrue("左上角不該是頁面底色 $bg", !near(pixel, bg))
    }
}
