// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import com.datamesh.xr.toolkit.render.MutableXrUiData
import com.datamesh.xr.toolkit.spec.XrUiLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PumpDataTest {
    private val source = FakeDataSource(startMs = 1_000L)
    private val hours = (0L..(8 * 60)).map { 1_000L + it * 60_000L }   // every minute for eight hours

    @Test fun pumpBIsAlwaysInAlarmAndRising() {
        for (t in hours) {
            val now = source.temperature(Pump.B, t)
            assertTrue("$t: $now", now >= FakeDataSource.AlarmC)
            assertTrue("$t: not rising", now > source.temperature(Pump.B, t - FakeDataSource.TrendWindowMs))
            assertEquals(XrUiLevel.ALARM, source.sample(t).getValue(Pump.B.temp).level)
            assertEquals("rising", source.direction(Pump.B, t))
            assertEquals("${source.sample(t).getValue(Pump.B.temp).text} °C", source.sample(t).getValue(Pump.B.series).text)
        }
    }

    @Test fun pumpsAAndCRunNormally() {
        for (t in hours) for (pump in listOf(Pump.A, Pump.C)) {
            val c = source.temperature(pump, t)
            assertTrue("$pump at $t: $c", c in 60.0..65.0)
            assertEquals(XrUiLevel.NORMAL, source.sample(t).getValue(pump.temp).level)
            assertEquals("steady", source.direction(pump, t))
        }
    }

    @Test fun aPureFunctionOfTime() {
        val other = FakeDataSource(startMs = 1_000L)
        for (t in hours) assertEquals(source.sample(t), other.sample(t))
    }

    @Test fun everyIdIsSuppliedAsTextWithOneDecimal() {
        val data = MutableXrUiData()
        source.update(data, 90_000L)
        for (pump in Pump.entries) {
            assertTrue(data.has(pump.temp))
            assertTrue(data.has(pump.series))
            assertTrue(data.observe(pump.temp).value!!.text.matches(Regex("\\d+\\.\\d")))
        }
    }

    @Test fun theTrendIsThirtyMinutesOfPointsWithTheAlarmLine() {
        for (t in hours) {
            val trend = source.trend(Pump.B, t)
            val line = trend.lines.single()
            assertEquals(FakeDataSource.TrendPoints, line.size)
            assertEquals(t, line.last().timeMs)
            assertEquals(FakeDataSource.TrendWindowMs, line.last().timeMs - line.first().timeMs)
            assertTrue("in time order", line.zipWithNext().all { (a, b) -> a.timeMs < b.timeMs })
            assertTrue("rising", line.zipWithNext().all { (a, b) -> b.value >= a.value })
            assertEquals(FakeDataSource.AlarmC, trend.thresholds.single().value, 0.0)
            assertTrue(trend.description, trend.description.orEmpty().contains("rising"))
        }
    }

    @Test fun levels() {
        assertEquals(XrUiLevel.NORMAL, source.level(74.9))
        assertEquals(XrUiLevel.WARNING, source.level(75.0))
        assertEquals(XrUiLevel.ALARM, source.level(85.0))
    }
}
