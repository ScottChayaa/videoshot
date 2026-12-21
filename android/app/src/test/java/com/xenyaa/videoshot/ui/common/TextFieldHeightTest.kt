package com.xenyaa.videoshot.ui.common

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.xenyaa.videoshot.ui.folders.FolderEditor
import com.xenyaa.videoshot.ui.folders.FolderNameDialog
import com.xenyaa.videoshot.ui.theme.VideoshotTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 全 app 的單行輸入框一樣高（48dp），字級一樣（17）：scott 看到大小不一，2026-12-21 統一 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class TextFieldHeightTest {
    @get:Rule val compose = createComposeRule()

    private val expected = 48.dp

    private fun assertHeight(actual: Dp) = assertEquals(expected.value, actual.value, 0.5f)

    @Test fun 一般輸入框48dp() {
        compose.setContent { VideoshotTheme { VsTextField("", {}, semanticLabel = "名稱") } }
        assertHeight(compose.onNodeWithContentDescription("名稱").getUnclippedBoundsInRoot().height)
    }

    @Test fun 一般輸入框顯示提示字時也是48dp() {
        compose.setContent { VideoshotTheme { VsTextField("", {}, placeholder = "例：礁溪", semanticLabel = "名稱") } }
        assertHeight(compose.onNodeWithContentDescription("名稱").getUnclippedBoundsInRoot().height)
    }

    @Test fun 頂欄搜尋框48dp() {
        compose.setContent { VideoshotTheme { VsSearchTopBar("", {}, "搜尋相簿", {}) } }
        assertHeight(compose.onNodeWithContentDescription("搜尋相簿").getUnclippedBoundsInRoot().height)
    }

    @Test fun 選單搜尋框48dp() {
        compose.setContent { VideoshotTheme { VsPickerSearchBox(emptyList(), ChipKind.TAG, "", {}, {}, "搜尋標籤") } }
        assertHeight(compose.onRoot().getUnclippedBoundsInRoot().height)
    }

    @Test fun 選單搜尋框有已選膠囊時也是48dp() {
        compose.setContent { VideoshotTheme { VsPickerSearchBox(listOf("米粉"), ChipKind.TAG, "", {}, {}, "搜尋標籤") } }
        assertHeight(compose.onRoot().getUnclippedBoundsInRoot().height)
    }

    @Test fun 相簿名稱輸入框48dp() {
        compose.setContent { VideoshotTheme { FolderNameDialog(FolderEditor(null, ""), {}, {}, {}) } }
        assertHeight(compose.onNodeWithContentDescription("相簿名稱").getUnclippedBoundsInRoot().height)
    }

    @Test fun 日期欄48dp() {
        compose.setContent { VideoshotTheme { VsDateField("錄影日期", "2026-12-21", {}) } }
        assertHeight(compose.onNodeWithContentDescription("錄影日期", substring = true).getUnclippedBoundsInRoot().height)
    }

    @Test fun 下拉欄48dp() {
        compose.setContent { VideoshotTheme { VsSelectField("公開狀態", "不公開", {}) } }
        assertHeight(compose.onNodeWithContentDescription("公開狀態", substring = true).getUnclippedBoundsInRoot().height)
    }
}
