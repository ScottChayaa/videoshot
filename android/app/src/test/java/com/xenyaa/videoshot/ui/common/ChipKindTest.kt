package com.xenyaa.videoshot.ui.common

import com.xenyaa.videoshot.ui.icons.VsIcons
import org.junit.Assert.assertSame
import org.junit.Test

class ChipKindTest {
    @Test fun 地點用地圖針圖示() {
        assertSame(VsIcons.MapPin, ChipKind.PLACE.icon)
    }

    /** 標籤不分種類，一律是 `#`。 */
    @Test fun 標籤用井字號圖示() {
        assertSame(VsIcons.Hash, ChipKind.TAG.icon)
    }
}
