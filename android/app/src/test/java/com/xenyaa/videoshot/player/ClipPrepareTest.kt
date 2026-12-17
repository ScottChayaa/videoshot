package com.xenyaa.videoshot.player

import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipPrepareTest {

    @Test
    fun 緩衝好就停住並回傳秒數() = runTest(StandardTestDispatcher()) {
        val p = FakeClipPlayer()
        assertEquals(30.0, p.seekAndHold(30.0, durationSec = 600)!!, 0.0)
        assertTrue(p.calls.contains("cue:30.0"))
        assertEquals("hold:30.0", p.calls.last())
    }

    @Test
    fun 收藏秒數超過總長停在片尾() = runTest(StandardTestDispatcher()) {
        val p = FakeClipPlayer()
        assertEquals(300.0, p.seekAndHold(500.0, durationSec = 300)!!, 0.0)
    }

    @Test
    fun 十五秒沒緩衝好回null() = runTest(StandardTestDispatcher()) {
        val p = FakeClipPlayer().apply { readyAfterCue = false }
        val r = async { p.seekAndHold(30.0, durationSec = 600) }
        advanceTimeBy(HD_LOAD_TIMEOUT_MS + 1)
        runCurrent()
        assertTrue(r.isCompleted)
        assertNull(r.await())
        assertFalse(p.calls.any { it.startsWith("hold") })
    }
}
