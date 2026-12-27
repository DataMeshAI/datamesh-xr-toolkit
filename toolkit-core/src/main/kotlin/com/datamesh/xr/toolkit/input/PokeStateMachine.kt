// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.RectDp
import com.datamesh.xr.toolkit.math.Vec3

/*
 * Poke: a fingertip pressing buttons on a flat panel. Coordinates are the panel's LOCAL frame in metres: origin at the
 * panel's centre, x right, y up, the panel's face is z = 0 and +z points out of the face toward the user. Get there
 * with panelPose.inverseTransformPoint(indexTip) when the panel pose's +Z faces the user (SceneCore's convention).
 */

/**
 * A rectangle in a panel's local frame, metres, y up.
 *
 * @property left the left edge.
 * @property bottom the bottom edge.
 * @property right the right edge.
 * @property top the top edge.
 */
public data class RectM(val left: Float, val bottom: Float, val right: Float, val top: Float) {
    /** Whether the point ([x], [y]) lies inside or on the edge of this rectangle. */
    public fun contains(x: Float, y: Float): Boolean = x in left..right && y in bottom..top
}

/**
 * One button for [PokeStateMachine].
 *
 * @property rect the button's face in the panel's local frame.
 * @property enabled whether it may be clicked.
 */
public data class PokeButton(val rect: RectM, val enabled: Boolean = true)

/**
 * Maps a panel's dp layout (Compose: origin top-left, x right, y DOWN) to its local frame in metres (origin at the
 * centre, x right, y UP). For a panel [widthDp] x [heightDp] shown at [metresPerDp]:
 *
 *     x_m = (x_dp - widthDp / 2) * metresPerDp,   y_m = (heightDp / 2 - y_dp) * metresPerDp
 *
 * @property widthDp the panel's width in dp.
 * @property heightDp the panel's height in dp.
 * @property metresPerDp how many metres one dp covers at the panel's scale.
 */
public data class PanelMapping(val widthDp: Float, val heightDp: Float, val metresPerDp: Float) {
    /** A dp point of the layout in the panel's local frame (on the face, z = 0). */
    public fun toLocal(xDp: Float, yDp: Float): Vec3 = Vec3((xDp - widthDp / 2) * metresPerDp, (heightDp / 2 - yDp) * metresPerDp, 0f)

    /** A dp rectangle of the layout in the panel's local frame. */
    public fun toLocal(r: RectDp): RectM {
        val tl = toLocal(r.left, r.top); val br = toLocal(r.right, r.bottom)
        return RectM(tl.x, br.y, br.x, tl.y)
    }

    /** Poke buttons from layout rectangles; [enabled] is asked by index. */
    public fun buttons(rects: List<RectDp>, enabled: (Int) -> Boolean = { true }): List<PokeButton> =
        rects.mapIndexed { i, r -> PokeButton(toLocal(r), enabled(i)) }
}

/**
 * Tuning for [PokeStateMachine], after MRTK3 PressableButton's defaults scaled for Android XR. Tune on your device.
 *
 * @property nearDistanceM a fingertip this close in front of a button's face makes it glow (NEAR).
 * @property startPushM the face's rest position: the push starts once the tip passes it going in.
 * @property pressTravelM the full push depth; depth = (startPushM - z) / pressTravelM, clamped to 0..1.
 * @property pressThreshold depth at which the button latches PRESSED.
 * @property releaseThreshold a PRESSED button clicks when the depth falls back below this.
 * @property debounceMs after a click, no new press latches for this long.
 */
public data class PokeConfig(
    val nearDistanceM: Float = 0.05f,
    val startPushM: Float = 0f,
    val pressTravelM: Float = 0.012f,
    val pressThreshold: Float = 0.6f,
    val releaseThreshold: Float = 0.3f,
    val debounceMs: Long = 250L,
)

/**
 * The result of one [PokeStateMachine.update].
 *
 * @property visuals what each button should draw, by index.
 * @property clicked the index of the button clicked on this update, if any.
 */
public data class PokeResult(val visuals: List<PressVisual>, val clicked: Int? = null)

/**
 * The poke state machine for one panel (use one instance per panel). Each update takes the poking fingertip (for a hand
 * menu, the INDEX_TIP of the hand NOT holding the menu) in the panel's local frame, or null when there is none, and the
 * panel's buttons.
 *
 * Semantics, adapted from MRTK3's PressableButton:
 *  - NEAR while the tip is over a button's face and within [PokeConfig.nearDistanceM] in front; proximity = 1 - z / near.
 *  - Front press only: the tip must be seen over the button in front of its face before it pushes in. A tip that
 *    arrives over a button already behind the face (from the side, from behind, or sliding over from a pushed-in
 *    neighbour) does nothing until it comes back out in front.
 *  - PRESSED latches at depth >= [PokeConfig.pressThreshold]; the click fires on RELEASE, when the depth falls below
 *    [PokeConfig.releaseThreshold], once per press, only for an enabled button, and not within
 *    [PokeConfig.debounceMs] of the previous click.
 *  - Leaving the button's rectangle while pushed in, losing the fingertip, or a changed button list cancels the press:
 *    no click.
 *
 * A disabled button stays IDLE.
 *
 * @param config the thresholds.
 */
public class PokeStateMachine(private val config: PokeConfig = PokeConfig()) {
    private var buttons: List<PokeButton> = emptyList()
    private var active: Int? = null
    private var armed = false
    private var latched = false
    private var lastClickMs: Long? = null
    // The all-idle result for the current buttons: immutable, so one instance serves every idle frame.
    private var idleResult = PokeResult(emptyList())

    /** Feeds the fingertip [tip] (panel-local metres, or null), the panel's [buttons] and the time [timeMs]. */
    public fun update(tip: Vec3?, buttons: List<PokeButton>, timeMs: Long): PokeResult {
        if (buttons != this.buttons) {
            this.buttons = buttons; cancel()
            if (idleResult.visuals.size != buttons.size) idleResult = PokeResult(List(buttons.size) { PressVisual.IDLE })
        }
        val idle = idleResult.visuals
        if (tip == null) { cancel(); return idleResult }
        var hit: Int? = null
        for (i in buttons.indices) if (buttons[i].rect.contains(tip.x, tip.y)) { hit = i; break }
        if (hit != active) { cancel(); active = hit }
        if (hit == null || !buttons[hit].enabled) { armed = false; return idleResult }

        val z = tip.z
        if (z > config.startPushM) armed = true
        if (!armed) return idleResult
        val depth = ((config.startPushM - z) / config.pressTravelM).coerceIn(0f, 1f)
        var clicked: Int? = null
        if (!latched && depth >= config.pressThreshold && !debouncing(timeMs)) latched = true
        else if (latched && depth < config.releaseThreshold) { latched = false; clicked = hit; lastClickMs = timeMs }

        val visual = when {
            latched -> PressVisual(PressPhase.PRESSED, 1f, depth)
            z <= config.nearDistanceM -> PressVisual(PressPhase.NEAR, (1f - z.coerceAtLeast(0f) / config.nearDistanceM).coerceIn(0f, 1f), depth)
            else -> PressVisual.IDLE
        }
        return PokeResult(idle.toMutableList().also { it[hit] = visual }, clicked)
    }

    /** Drops any press in progress (no click), for example when the panel hides. */
    public fun reset() { cancel() }

    private fun debouncing(timeMs: Long) = lastClickMs?.let { timeMs - it < config.debounceMs } == true

    private fun cancel() { active = null; armed = false; latched = false }
}
