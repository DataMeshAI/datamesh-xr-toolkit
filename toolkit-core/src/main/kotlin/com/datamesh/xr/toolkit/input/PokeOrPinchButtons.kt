// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Tuning for the pinch half of [PokeOrPinchButtons]. The defaults are starting points; tune them on your device.
 *
 * @property pinch the pinch thresholds.
 * @property aimMarginM a fingertip or pinch point within this distance outside a button's rectangle still aims at it,
 *   metres.
 * @property aimDepthM and only within this distance in front of or behind the panel's face, metres.
 * @property aimGraceMs a pinch that starts this soon after the hand last aimed at a button still presses it (the
 *   pinch point often moves off the button as the fingers close), milliseconds.
 */
public data class NearPinchConfig(
    val pinch: PinchConfig = PinchConfig(),
    val aimMarginM: Float = 0.02f,
    val aimDepthM: Float = 0.06f,
    val aimGraceMs: Long = 200,
)

/**
 * The result of one [PokeOrPinchButtons.update].
 *
 * @property visuals what each button should draw, by index.
 * @property clicked the index of the button clicked on this update, if any.
 * @property pressed the index of the button held down (by a poke or a pinch), if any.
 * @property aimed the index of the button the hand aims at for a pinch, if any.
 */
public data class PokeOrPinchResult(val visuals: List<PressVisual>, val clicked: Int?, val pressed: Int?, val aimed: Int?)

/**
 * Buttons on a flat panel pressed either by a fingertip poke (exactly [PokeStateMachine]) or by a pinch made at a
 * button: the pinch presses the button the hand aims at (its fingertip or pinch point over the button, grown by
 * [NearPinchConfig.aimMarginM], within [NearPinchConfig.aimDepthM] of the face) and clicks it on release. A pinch
 * that starts within [NearPinchConfig.aimGraceMs] of the last aim still counts. While a pinch is held, the poke does
 * not see the fingertip; a pinch does not start a press while a poke holds a button.
 *
 * Use one per panel, for one hand. An opt-in alternative to a plain [PokeStateMachine]; the hand menu does not use it.
 * The rules are the conformance spec (version 1) in `conformance/README.md`.
 *
 * @param poke the poke thresholds.
 * @param nearPinch the pinch thresholds.
 */
public class PokeOrPinchButtons(poke: PokeConfig = PokeConfig(), private val nearPinch: NearPinchConfig = NearPinchConfig()) {
    private val pokes = PokeStateMachine(poke)
    private val pinch = PinchRecognizer(nearPinch.pinch)
    private var buttons: List<PokeButton> = emptyList()
    private var pinchPressed: Int? = null
    private var pokePressed = false
    private var lastAim: Int? = null
    private var lastAimMs = 0L

    /**
     * Feeds [hand] (the poking and pinching hand, or null), the [panel] pose (+Z out of the face toward the user, as for
     * [PokeStateMachine]), its [buttons] in the panel's local frame and the time [timeMs].
     */
    public fun update(hand: HandFrame?, panel: Pose3, buttons: List<PokeButton>, timeMs: Long): PokeOrPinchResult {
        if (buttons != this.buttons) { this.buttons = buttons; pinchPressed = null }
        val thumb = hand?.get(HandJoint.THUMB_TIP)?.position
        val index = hand?.get(HandJoint.INDEX_TIP)?.position
        var clicked: Int? = null
        val aimed: Int?
        val poke: PokeResult
        if (hand == null || !hand.tracked || thumb == null || index == null) {
            pinchPressed = null
            poke = pokes.update(null, buttons, timeMs)
            aimed = null
        } else {
            val tip = panel.inverseTransformPoint(index)
            val point = panel.inverseTransformPoint((thumb + index) * 0.5f)
            val wasPinching = pinch.pinching
            val pinching = pinch.update(hand)
            aimed = aim(buttons, tip, point)
            if (!pinching && aimed != null) { lastAim = aimed; lastAimMs = timeMs }
            if (pinching && !wasPinching && pinchPressed == null && !pokePressed) {
                val recent = lastAim?.takeIf { timeMs - lastAimMs <= nearPinch.aimGraceMs && it < buttons.size && buttons[it].enabled }
                pinchPressed = aimed ?: recent
            }
            val held = pinchPressed
            if (!pinching && held != null) {
                clicked = held.takeIf { buttons[it].enabled }
                pinchPressed = null
            }
            poke = pokes.update(if (pinching || pinchPressed != null) null else tip, buttons, timeMs)
        }
        var pokeAt: Int? = null
        for (i in poke.visuals.indices) if (poke.visuals[i].phase == PressPhase.PRESSED) { pokeAt = i; break }
        pokePressed = pokeAt != null
        val held = pinchPressed
        val visuals = if (held == null) poke.visuals
        else poke.visuals.toMutableList().also { it[held] = PressVisual(PressPhase.PRESSED, 1f, 0f) }
        val pressed = held ?: pokeAt
        return PokeOrPinchResult(visuals, poke.clicked ?: clicked, pressed, aimed)
    }

    /** Drops any press in progress (no click) and the last aim, for example when the panel hides. */
    public fun reset() { pokes.reset(); pinchPressed = null; pokePressed = false; lastAim = null }

    /** The enabled button nearest to the fingertip [tip] or the pinch point [point] among those they aim at. */
    private fun aim(buttons: List<PokeButton>, tip: Vec3, point: Vec3): Int? {
        val m = nearPinch.aimMarginM
        var best: Int? = null
        var bestD = Float.MAX_VALUE
        for (i in buttons.indices) {
            val b = buttons[i]
            if (!b.enabled) continue
            val r = b.rect
            val cx = (r.left + r.right) / 2f; val cy = (r.bottom + r.top) / 2f
            for (k in 0..1) {
                val p = if (k == 0) tip else point
                val inside = p.x in r.left - m..r.right + m && p.y in r.bottom - m..r.top + m && abs(p.z) <= nearPinch.aimDepthM
                if (!inside) continue
                val d = distance(p, cx, cy)
                if (d < bestD) { bestD = d; best = i }
            }
        }
        return best
    }

    /** [p] to the point (cx, cy, 0): `p.distanceTo(Vec3(cx, cy, 0f))` without the temporary vector. */
    private fun distance(p: Vec3, cx: Float, cy: Float): Float {
        val dx = p.x - cx; val dy = p.y - cy; val dz = p.z - 0f
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}
