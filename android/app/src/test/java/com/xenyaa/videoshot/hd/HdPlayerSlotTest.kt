package com.xenyaa.videoshot.hd

import com.xenyaa.videoshot.player.ClipPlayer
import com.xenyaa.videoshot.player.FakeClipPlayer
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HdPlayerSlotTest {

    /** 扮演 HdPlayerHost：wanted 變 true 就建一個新的播放器給它，變 false 就收回。 */
    private fun TestScope.slotWithHost(created: MutableList<ClipPlayer>): HdPlayerSlot {
        val slot = HdPlayerSlot(backgroundScope)
        backgroundScope.launch {
            slot.wanted.collect { want ->
                if (want) slot.attach(FakeClipPlayer().also { created += it }) else slot.attach(null)
            }
        }
        return slot
    }

    @Test
    fun 要用時建播放器() = runTest(StandardTestDispatcher()) {
        val created = mutableListOf<ClipPlayer>()
        val slot = slotWithHost(created)
        runCurrent()
        assertFalse(slot.wanted.value)
        var got: ClipPlayer? = null
        slot.use { p -> assertTrue(slot.wanted.value); got = p }
        assertSame(created.single(), got)
    }

    @Test
    fun 閒置20秒才釋放() = runTest(StandardTestDispatcher()) {
        val slot = slotWithHost(mutableListOf())
        slot.use { }
        advanceTimeBy(HD_PLAYER_IDLE_MS - 1)
        runCurrent()
        assertTrue(slot.wanted.value)
        advanceTimeBy(2)
        runCurrent()
        assertFalse(slot.wanted.value)
    }

    @Test
    fun 閒置期間再用不重建() = runTest(StandardTestDispatcher()) {
        val created = mutableListOf<ClipPlayer>()
        val slot = slotWithHost(created)
        val first = slot.use { it }
        advanceTimeBy(HD_PLAYER_IDLE_MS / 2)
        runCurrent()
        val second = slot.use { it }
        assertSame(first, second)
        assertEquals(1, created.size)
        assertTrue(slot.wanted.value)
    }

    @Test
    fun 釋放的那一幀又有人要用_拿到還在的播放器() = runTest(StandardTestDispatcher()) {
        // 不掛宿主：扮演畫面還沒重畫、WebView 還在的那一幀。wanted 從 false 馬上又變 true，
        // Compose 只看得到 true，不會重建也不會再給一次播放器
        val slot = HdPlayerSlot(backgroundScope)
        val p = FakeClipPlayer()
        slot.attach(p)
        slot.use { }
        advanceTimeBy(HD_PLAYER_IDLE_MS + 1)
        runCurrent()
        assertSame(p, withTimeoutOrNull(1_000) { slot.use { it } })
    }
}
