// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

/**
 * Tuning for [FlickScroller]. Starting points to tune on a device.
 *
 * @property velocityWindowMs drag samples newer than this (before the release) set the release velocity, ms.
 * @property decayHalfLifeMs after a release the speed halves every this many milliseconds.
 * @property minFlickVelocity a release slower than this (px per second) does not glide.
 * @property maxFlickVelocity release speeds are capped here, px per second.
 * @property stopVelocity a glide ends when it slows below this, px per second.
 * @property maxOverscroll how far past either end a drag may pull (with resistance), px. 0 clamps at the ends.
 * @property overscrollReturnMs how quickly an overscroll springs back: half the gap closes every this many ms.
 */
public data class FlickConfig(
    val velocityWindowMs: Long = 100L,
    val decayHalfLifeMs: Float = 120f,
    val minFlickVelocity: Float = 150f,
    val maxFlickVelocity: Float = 8_000f,
    val stopVelocity: Float = 20f,
    val maxOverscroll: Float = 80f,
    val overscrollReturnMs: Float = 60f,
)

/**
 * Drag-and-flick scrolling as plain state on a caller's clock, for content scrolled by a hand that has no touch screen
 * (a poke dragging along a list, a far pinch dragging it). Feed the drag with [press], [drag] and [release]; then call
 * [step] every frame: it returns how far to scroll this frame (px, positive = content moves up, toward its end) while
 * the content keeps gliding with exponentially decaying speed.
 *
 * Overscroll: the caller says how far it can still scroll each way ([step]'s `canScrollBack` / `canScrollForward`,
 * from `LazyListState`). A drag past an end is followed with resistance up to [FlickConfig.maxOverscroll] and springs
 * back on release; a glide stops at the end.
 *
 * @property config the tuning.
 */
public class FlickScroller(public var config: FlickConfig = FlickConfig()) {
    private val samples = ArrayDeque<Pair<Long, Float>>()
    private var lastPosition = 0f
    private var pending = 0f
    private var lastStepMs: Long? = null

    /** Whether a drag is in progress. */
    public var dragging: Boolean = false
        private set

    /** The glide speed after the last [step], px per second (positive = toward the end). */
    public var velocity: Float = 0f
        private set

    /** How far the content is pulled past an end, px (negative = past the start, positive = past the end). */
    public var overscroll: Float = 0f
        private set

    /** Whether the content still moves on its own (a glide or a spring back). */
    public val moving: Boolean get() = !dragging && (velocity != 0f || overscroll != 0f)

    /** A drag starts at [position] (px along the scroll axis, growing toward the end of the content) at [timeMs]. */
    public fun press(position: Float, timeMs: Long) {
        dragging = true; velocity = 0f; pending = 0f
        samples.clear(); samples.addLast(timeMs to position); lastPosition = position
    }

    /** The drag moved to [position] at [timeMs]. Moving the pointer toward the start scrolls toward the end. */
    public fun drag(position: Float, timeMs: Long) {
        if (!dragging) { press(position, timeMs); return }
        pending += lastPosition - position
        lastPosition = position
        samples.addLast(timeMs to position)
        while (samples.size > 2 && timeMs - samples.first().first > config.velocityWindowMs * 2) samples.removeFirst()
    }

    /** The drag ends at [timeMs]; the content glides on at the drag's recent speed. */
    public fun release(timeMs: Long) {
        if (!dragging) return
        dragging = false
        velocity = releaseVelocity(timeMs)
        if (abs(velocity) < config.minFlickVelocity) velocity = 0f
        samples.clear()
    }

    /** Stops any glide at once (for example when the content is touched again or replaced). */
    public fun stop() { velocity = 0f; overscroll = 0f; pending = 0f; dragging = false; samples.clear() }

    /**
     * Advances to [timeMs] and returns how far to scroll the content now, px. [canScrollBack] / [canScrollForward]:
     * whether the content can still scroll toward its start / end.
     */
    public fun step(timeMs: Long, canScrollBack: Boolean = true, canScrollForward: Boolean = true): Float {
        val dt = ((timeMs - (lastStepMs ?: timeMs)).coerceIn(0L, 100L)) / 1000f
        lastStepMs = timeMs
        var out = 0f
        if (dragging) {
            val d = pending; pending = 0f
            val blocked = (d > 0f && !canScrollForward) || (d < 0f && !canScrollBack) || overscroll != 0f
            if (blocked && config.maxOverscroll > 0f) {
                // Past an end: follow with resistance that grows toward the limit; pulling back unwinds first.
                val back = (overscroll > 0f && d < 0f) || (overscroll < 0f && d > 0f)
                val k = if (back) 1f else 1f - abs(overscroll) / config.maxOverscroll
                val next = (overscroll + d * k.coerceIn(0f, 1f)).coerceIn(-config.maxOverscroll, config.maxOverscroll)
                val crossed = overscroll != 0f && next != 0f && (next > 0f) != (overscroll > 0f)
                overscroll = if (crossed) 0f else next
            } else if (!blocked) out = d
            return out
        }
        if (overscroll != 0f) {
            val keep = exp(-ln(2f) * dt * 1000f / config.overscrollReturnMs)
            overscroll *= keep
            if (abs(overscroll) < 0.5f) overscroll = 0f
            velocity = 0f
            return 0f
        }
        if (velocity == 0f) return 0f
        if ((velocity > 0f && !canScrollForward) || (velocity < 0f && !canScrollBack)) { velocity = 0f; return 0f }
        // Exact integral of v(t) = v0 * 2^(-t / halfLife) over the step.
        val lambda = ln(2f) / (config.decayHalfLifeMs / 1000f)
        val keep = exp(-lambda * dt)
        out = velocity * (1f - keep) / lambda
        velocity *= keep
        if (abs(velocity) < config.stopVelocity) velocity = 0f
        return out
    }

    /** The scroll speed implied by the drag samples within [FlickConfig.velocityWindowMs] before [timeMs], px/s. */
    private fun releaseVelocity(timeMs: Long): Float {
        val recent = samples.filter { timeMs - it.first <= config.velocityWindowMs }
        if (recent.size < 2) return 0f
        // Least-squares slope of position over time; scrolling runs opposite to the pointer.
        val n = recent.size
        val mt = recent.sumOf { it.first.toDouble() } / n
        val mp = recent.sumOf { it.second.toDouble() } / n
        var num = 0.0; var den = 0.0
        for ((t, p) in recent) { num += (t - mt) * (p - mp); den += (t - mt) * (t - mt) }
        if (den <= 0.0) return 0f
        val v = (-num / den * 1000.0).toFloat()
        return v.coerceIn(-config.maxFlickVelocity, config.maxFlickVelocity)
    }
}
