// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import com.datamesh.xr.toolkit.kit.industrial.IndustrialPoint
import com.datamesh.xr.toolkit.kit.industrial.IndustrialThreshold
import com.datamesh.xr.toolkit.kit.industrial.IndustrialTrend
import com.datamesh.xr.toolkit.kit.industrial.MutableIndustrialTrendData
import com.datamesh.xr.toolkit.render.MutableXrUiData
import com.datamesh.xr.toolkit.render.XrUiDatum
import com.datamesh.xr.toolkit.spec.XrUiLevel
import java.util.Locale
import kotlin.math.sin

/** The three pumps of the scene. They are identical; only their data differs. */
enum class Pump(val id: String, val label: String) {
    A("pump-a", "Pump A"),
    B("pump-b", "Pump B"),
    C("pump-c", "Pump C");

    /** The data ID of its outlet temperature, for example `pump-b.temp`. */
    val temp: String get() = "$id.temp"

    /** The data ID of its temperature over the last 30 minutes, for example `pump-b.temp.series`. */
    val series: String get() = "$id.temp.series"
}

/**
 * Synthetic data for the example: the outlet temperature of three identical pumps. Pumps A and C run steadily at
 * about 62 °C; pump B has been rising for the last 30 minutes and is above the alarm level the whole time, so the
 * views' fixed text ("Pump B temperature high", the trend's fallback "Rising for 30 min") is always true.
 *
 * Everything is a pure function of a caller-supplied time in milliseconds ([sample]); nothing reads a clock, so tests
 * step time themselves. No value comes from, or stands for, a real machine.
 */
class FakeDataSource(private val startMs: Long = 0L) {
    /** The temperature of [pump] at [nowMs], in °C. */
    fun temperature(pump: Pump, nowMs: Long): Double {
        val minutes = (nowMs - startMs) / 60_000.0   // negative before the start: the trend looks back 30 minutes
        return when (pump) {
            Pump.A -> 61.8 + 0.2 * sin(minutes * 0.9)
            Pump.C -> 62.6 + 0.15 * sin(minutes * 0.7 + 1.3)
            // Rising steadily since 30 minutes before the start, from just above AlarmC: never below it, never falling.
            Pump.B -> RisingFromC + RisePerMinuteC * (minutes + 30.0)
        }
    }

    /** The status level of a temperature. */
    fun level(celsius: Double): XrUiLevel = when {
        celsius >= AlarmC -> XrUiLevel.ALARM
        celsius >= WarningC -> XrUiLevel.WARNING
        else -> XrUiLevel.NORMAL
    }

    /**
     * Every value at [nowMs], by data ID: each pump's temperature (one decimal, unit separate) and, under its series
     * ID, the current value as the industrial kit's trend labels it ("86.4 °C"). The series' points are in [trend].
     */
    fun sample(nowMs: Long): Map<String, XrUiDatum> {
        val out = LinkedHashMap<String, XrUiDatum>()
        for (pump in Pump.entries) {
            val t = temperature(pump, nowMs)
            out[pump.temp] = XrUiDatum(format(t), level(t))
            out[pump.series] = XrUiDatum("${format(t)} °C", level(t))
        }
        return out
    }

    /** How [pump]'s temperature moved over the last 30 minutes at [nowMs]: "rising", "falling" or "steady". */
    fun direction(pump: Pump, nowMs: Long): String {
        val rise = temperature(pump, nowMs) - temperature(pump, nowMs - TrendWindowMs)
        return when {
            rise > TrendStepC -> "rising"
            rise < -TrendStepC -> "falling"
            else -> "steady"
        }
    }

    /**
     * [pump]'s trend at [nowMs] for the industrial kit's `industrial.trend`: one point a minute over the last 30
     * minutes, the alarm level as its threshold line, and what TalkBack reads. Only these values are drawn: no fit.
     */
    fun trend(pump: Pump, nowMs: Long): IndustrialTrend {
        val points = (TrendPoints - 1 downTo 0).map { i ->
            val at = nowMs - i * TrendStepMs
            IndustrialPoint(at, Math.round(temperature(pump, at) * 10.0) / 10.0)
        }
        val now = format(temperature(pump, nowMs))
        return IndustrialTrend(
            lines = listOf(points),
            thresholds = listOf(IndustrialThreshold(AlarmC, "Alarm ${AlarmC.toInt()}")),
            description = "${pump.label} outlet temperature over 30 min, ${direction(pump, nowMs)}, $now °C now",
        )
    }

    /** Writes [sample] at [nowMs] into [data], and each pump's [trend] into [trends] when given. */
    fun update(data: MutableXrUiData, nowMs: Long, trends: MutableIndustrialTrendData? = null) {
        for ((id, value) in sample(nowMs)) data.set(id, value)
        if (trends != null) for (pump in Pump.entries) trends.set(pump.series, trend(pump, nowMs))
    }

    companion object {
        const val WarningC = 75.0
        const val AlarmC = 85.0
        const val TrendWindowMs = 30L * 60_000L

        /** The trend's points: one a minute, the last 30 minutes and now. */
        const val TrendPoints = 31
        const val TrendStepMs = 60_000L

        /** A change over [TrendWindowMs] smaller than this is "steady". */
        const val TrendStepC = 0.5

        /** Pump B's temperature 30 minutes before the start, and how fast it rises. */
        const val RisingFromC = 85.2
        const val RisePerMinuteC = 0.04

        /** How often the app samples the data. */
        const val UpdateMs = 1_000L

        private fun format(v: Double) = String.format(Locale.ROOT, "%.1f", v)
    }
}
