// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.datamesh.xr.toolkit.spec.XrUiLayout
import kotlin.math.max
import kotlin.math.sqrt

/**
 * The buttons of one card, for presses that go down on the card's panel but on no control: in its hit margin
 * ([XrUiHost.cardHitMarginDeg]) or in the card's own padding round its controls:
 * each button registers where it is and what a press on it does; [pick] finds the one a press in the margin belongs
 * to, if any. One per card panel, so a press in one card's margin never reaches another card. Main thread only.
 */
internal class MarginTargets {
    /** A press on a button that began in the margin: [up] with `kept` false when it was cancelled. */
    interface Press {
        /** The pointer was lifted; [kept] is false when the press was cancelled. */
        fun up(kept: Boolean)

        /** The pointer moved beyond the button's bounds plus its slop: the press is over, though not lifted yet. */
        fun cancel() {}
    }

    /** A button: its [bounds] and [slopPx] in the card panel's root pixels (set when laid out), and its [press]. */
    class Target(val press: () -> Press?) {
        var bounds: Rect = Rect.Zero
        var slopPx: Float = 0f
    }

    private val targets = ArrayList<Target>()

    fun add(t: Target) { targets += t }
    fun remove(t: Target) { targets -= t }

    /**
     * The button a press going down at [p] belongs to: the only one within its slop of [p], with the next nearest at
     * least half a slop farther. Null when none is, or more than one.
     */
    fun pick(p: Offset): Target? {
        // A press on a button is the button's own.
        for (i in targets.indices) if (!targets[i].bounds.isEmpty && targets[i].bounds.contains(p)) return null
        var best: Target? = null
        var bestD = Float.MAX_VALUE
        var secondD = Float.MAX_VALUE
        var within = 0
        for (i in targets.indices) {
            val t = targets[i]
            if (t.bounds.isEmpty) continue
            val d = distance(t.bounds, p)
            if (d <= t.slopPx) within++
            if (d < bestD) { secondD = bestD; bestD = d; best = t } else if (d < secondD) secondD = d
        }
        val b = best ?: return null
        if (within != 1 || bestD > b.slopPx) return null
        return if (secondD - bestD >= b.slopPx / 2f) b else null
    }

    companion object {
        /** The distance from [p] to [r], 0 inside it. */
        fun distance(r: Rect, p: Offset): Float {
            val dx = max(max(r.left - p.x, p.x - r.right), 0f)
            val dy = max(max(r.top - p.y, p.y - r.bottom), 0f)
            return sqrt(dx * dx + dy * dy)
        }
    }
}

/** The margin targets of the card being drawn, or null outside a card panel with a margin. */
internal val LocalMarginTargets = staticCompositionLocalOf<MarginTargets?> { null }

/**
 * Registers this button with the card's [MarginTargets] (when there are any): its bounds and [XrUiHost.pressSlopDeg]
 * in the panel's root pixels, and [press] for a press that goes down in the margin. Nothing without margin targets.
 */
@Composable
internal fun Modifier.marginTarget(host: XrUiHost, press: () -> MarginTargets.Press?): Modifier {
    val targets = LocalMarginTargets.current ?: return this
    val target = remember(targets) { MarginTargets.Target(press) }
    DisposableEffect(targets, target) {
        targets.add(target)
        onDispose { targets.remove(target) }
    }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    return this.onGloballyPositioned { c ->
        val b = c.boundsInRoot()
        target.bounds = b
        // The slop is in the button's own dp; the card is scaled into its panel, so measure it in root pixels.
        val scale = if (c.size.width > 0) b.width / c.size.width else 1f
        target.slopPx = (host.pressSlopDeg / XrUiLayout.DEG_PER_DP).toFloat() * density * scale
    }
}

/**
 * Presses that go down on the card's panel but on no control (in the hit margin, or the card's padding): each goes to
 * the button [targets] picks for it, and is cancelled when the pointer moves beyond that button's bounds plus its
 * slop; a press nobody picks does nothing. A press a control took is left to it.
 */
internal fun Modifier.marginPresses(targets: MarginTargets): Modifier = pointerInput(targets) {
    awaitPointerEventScope {
        while (true) {
            val changes = awaitPointerEvent(PointerEventPass.Final).changes
            var down: PointerInputChange? = null
            for (i in changes.indices) if (changes[i].pressed && !changes[i].previousPressed && !changes[i].isConsumed) { down = changes[i]; break }
            val d = down ?: continue
            val target = targets.pick(d.position) ?: continue
            val press = target.press() ?: continue
            // The press set state (a held button's): let the composition see it on the next frame, as a control's
            // own press does.
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            d.consume()
            val id = d.id
            var kept = true
            while (true) {
                val next = awaitPointerEvent(PointerEventPass.Final).changes
                var c: PointerInputChange? = null
                for (i in next.indices) if (next[i].id == id) { c = next[i]; break }
                if (c == null) { press.up(false); break }
                if (!c.pressed) { press.up(kept && !c.isConsumed); break }
                if (kept && MarginTargets.distance(target.bounds, c.position) > target.slopPx) { kept = false; press.cancel() }
                c.consume()
            }
        }
    }
}
