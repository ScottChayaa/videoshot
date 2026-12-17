package com.xenyaa.videoshot.core.hd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HdRulesTest {

    @Test
    fun 挑短邊不超過720的最高一級() {
        assertEquals("hd720", pickHdQuality(listOf("hd1080", "hd720", "large", "medium", "auto")))
        assertEquals("large", pickHdQuality(listOf("large", "medium", "small", "auto")))
        assertNull(pickHdQuality(listOf("auto")))
    }
}
