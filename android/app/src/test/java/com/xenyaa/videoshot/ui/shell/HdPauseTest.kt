package com.xenyaa.videoshot.ui.shell

import com.xenyaa.videoshot.core.timeline.ClipOrientation
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HdPauseTest {

    @Test
    fun 原片播放剪輯取圖時暫停_照片牆與Lightbox不暫停() {
        val home = NavState()
        assertFalse(hdPaused(home))
        assertFalse(hdPaused(home.push(Dest.Lightbox(0))))
        assertTrue(hdPaused(home.push(Dest.Lightbox(0)).push(Dest.Play("v1", 1))))
        assertTrue(hdPaused(home.select(Tab.CAPTURE)))
        assertFalse(hdPaused(home.select(Tab.CLIP)))
        assertTrue(hdPaused(home.select(Tab.CLIP).push(Dest.ClipEditor(ClipOrientation.LANDSCAPE))))
        assertTrue(hdPaused(home.select(Tab.CLIP).push(Dest.MediaPreview(1, video = false))))
        assertFalse(hdPaused(home.select(Tab.FOLDERS)))
        assertFalse(hdPaused(home.select(Tab.ACCOUNT)))
    }

    @Test
    fun 不在前景也暫停() {
        assertTrue(hdPaused(NavState(), resumed = false))
    }
}
