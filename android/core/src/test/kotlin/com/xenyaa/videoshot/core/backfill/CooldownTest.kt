package com.xenyaa.videoshot.core.backfill

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class CooldownTest {
    private val zone = ZoneId.of("Asia/Taipei")
    private fun at(text: String): Long = LocalDateTime.parse(text).atZone(zone).toEpochSecond()

    @Test
    fun 第一次停一小時() {
        val t = at("2026-12-17T10:00:00")
        assertEquals(t + 3_600, cooldownUntil(t, 1, zone))
    }

    @Test
    fun 第二次停四小時() {
        val t = at("2026-12-17T10:00:00")
        assertEquals(t + 14_400, cooldownUntil(t, 2, zone))
    }

    @Test
    fun 第三次起停到隔天零點() {
        val t = at("2026-12-17T10:00:00")
        assertEquals(at("2026-12-18T00:00:00"), cooldownUntil(t, 3, zone))
        assertEquals(at("2026-12-18T00:00:00"), cooldownUntil(t, 7, zone))
    }

    @Test
    fun 二十三點五十九分停到一分鐘後() {
        assertEquals(at("2026-12-18T00:00:00"), cooldownUntil(at("2026-12-17T23:59:00"), 3, zone))
    }
}
