// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** An interaction sound. Each is a short tone synthesised at runtime by [XrSoundSynth]: the toolkit ships no audio files. */
public enum class XrSound {
    /** A pointer started hovering a control: a soft, high blip. */
    HOVER,

    /** A control latched down: a short, low click. */
    PRESS,

    /** A pressed control came back up: a short click, higher than [PRESS]. */
    RELEASE,

    /** A toggle turned on: two rising tones. */
    TOGGLE_ON,

    /** A toggle turned off: two falling tones. */
    TOGGLE_OFF,
}

/**
 * Synthesises the [XrSound]s as 16-bit mono PCM. Deterministic and pure, so players can cache the samples and tests can
 * check them. Every sound starts and ends at silence (short attack, exponential decay, a fade at the end), so it does not
 * click when it starts or stops.
 */
public object XrSoundSynth {
    /** The sample rate the default players use, Hz. */
    public const val DefaultSampleRate: Int = 48_000

    /** One tone: a sine gliding from [fromHz] to [toHz] over [ms], at [level] (0..1) with a decay [decayMs]. */
    private class Tone(val fromHz: Double, val toHz: Double, val ms: Double, val level: Double, val decayMs: Double)

    private fun recipe(sound: XrSound): List<Tone> = when (sound) {
        XrSound.HOVER -> listOf(Tone(1_320.0, 1_400.0, 30.0, 0.22, 12.0))
        XrSound.PRESS -> listOf(Tone(900.0, 600.0, 40.0, 0.55, 12.0))
        XrSound.RELEASE -> listOf(Tone(1_100.0, 1_250.0, 35.0, 0.4, 10.0))
        XrSound.TOGGLE_ON -> listOf(Tone(880.0, 880.0, 55.0, 0.4, 25.0), Tone(1_320.0, 1_320.0, 70.0, 0.4, 30.0))
        XrSound.TOGGLE_OFF -> listOf(Tone(1_320.0, 1_320.0, 55.0, 0.4, 25.0), Tone(880.0, 880.0, 70.0, 0.4, 30.0))
    }

    /** The length of [sound], ms. */
    public fun durationMs(sound: XrSound): Int = recipe(sound).sumOf { it.ms }.toInt()

    /** [sound] as signed 16-bit mono samples at [sampleRate] Hz. */
    public fun pcm(sound: XrSound, sampleRate: Int = DefaultSampleRate): ShortArray {
        val tones = recipe(sound)
        val out = ShortArray(tones.sumOf { (it.ms * sampleRate / 1000).toInt() })
        var i = 0
        for (tone in tones) {
            val n = (tone.ms * sampleRate / 1000).toInt()
            val attack = min(n / 4, sampleRate / 500) // 2 ms
            val fade = min(n / 4, sampleRate / 333) // 3 ms
            var phase = 0.0
            for (k in 0 until n) {
                val f = tone.fromHz + (tone.toHz - tone.fromHz) * k / n
                phase += 2 * PI * f / sampleRate
                val tMs = k * 1000.0 / sampleRate
                var env = tone.level * exp(-tMs / tone.decayMs)
                if (k < attack) env *= k.toDouble() / attack
                if (k >= n - fade) env *= (n - 1 - k).toDouble() / fade
                out[i++] = (sin(phase) * env * Short.MAX_VALUE).toInt().toShort()
            }
        }
        return out
    }
}
