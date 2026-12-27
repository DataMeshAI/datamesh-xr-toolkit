// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.feedback

/**
 * How long the heard chip ([XrHeardChip]) shows: it fades in, holds, then fades out. Pure, so it is tested without a
 * frame clock. The defaults are starting points.
 *
 * @property fadeInMs fade-in time, ms.
 * @property holdMs time at full opacity, ms.
 * @property fadeOutMs fade-out time, ms.
 */
public data class HeardChipTiming(
    val fadeInMs: Long = 120,
    val holdMs: Long = 1_500,
    val fadeOutMs: Long = 400,
) {
    /** The whole time the chip is on screen, ms. */
    public val totalMs: Long get() = fadeInMs + holdMs + fadeOutMs

    /** The chip's opacity, 0..1, [elapsedMs] after the command fired (0 before it and after [totalMs]). */
    public fun alphaAt(elapsedMs: Long): Float = when {
        elapsedMs < 0 || elapsedMs >= totalMs -> 0f
        elapsedMs < fadeInMs -> elapsedMs.toFloat() / fadeInMs
        elapsedMs < fadeInMs + holdMs -> 1f
        else -> 1f - (elapsedMs - fadeInMs - holdMs).toFloat() / fadeOutMs.coerceAtLeast(1)
    }

    /** Whether the chip is on screen [elapsedMs] after the command fired. */
    public fun isVisible(elapsedMs: Long): Boolean = elapsedMs in 0 until totalMs
}
