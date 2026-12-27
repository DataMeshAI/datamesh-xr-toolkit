// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

package com.datamesh.xr.toolkit.commands

import com.datamesh.xr.toolkit.input.FarHit
import com.datamesh.xr.toolkit.input.FarPointer
import com.datamesh.xr.toolkit.input.FarPointerConfig
import com.datamesh.xr.toolkit.input.FarTarget
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.PalmUpConfig
import com.datamesh.xr.toolkit.input.PalmUpRecognizer
import com.datamesh.xr.toolkit.input.PanelMapping
import com.datamesh.xr.toolkit.input.PokeConfig
import com.datamesh.xr.toolkit.input.PokeStateMachine
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.input.RectM
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.HandConstraintConfig
import com.datamesh.xr.toolkit.solvers.HandConstraintSolver

/**
 * The hand menu's logic, pure so it is unit-tested: palm up ([PalmUpRecognizer]) shows the menu beside that palm
 * ([HandConstraintSolver], smoothed), and the OTHER hand's index fingertip pokes its buttons ([PokeStateMachine]).
 * Call [update] once per hand frame; draw the returned [HandMenuState] and run [HandMenuState.clicked].
 *
 * Optional far select ([farSelect], off by default): the OTHER hand's ray and pinch ([FarPointer]) select buttons from
 * a distance. Poke wins: while that hand's index tip is over the menu and within [pokeWinsWithinM] of its face (in
 * front of it or pushed in), far select is suspended and any far press is cancelled. Turn far select on only when
 * the menu's panel does not get the system's own ray and pinch input, or a button could fire twice (see
 * docs/far-interaction.md).
 *
 * All thresholds are configurable, since they need tuning on the target device.
 *
 * @param palmUp palm-up thresholds.
 * @param poke poke thresholds.
 * @param constraint where the menu sits beside the palm.
 * @param smoothingHalfLifeMs how quickly the menu follows the hand: after this long it has moved half of the way.
 * @param farSelect the far-pointer tuning to enable far select with, or null (the default) for poke only.
 * @param pokeWinsWithinM how close (metres) the poking fingertip, over the menu's face (or within 1 cm of its edges),
 *   must be to the face to suspend far select. The default is the poke's near distance plus 2 cm; keep it above
 *   [PokeConfig.nearDistanceM], or the poke glow is lost between the two.
 */
public class HandMenuEngine(
    palmUp: PalmUpConfig = PalmUpConfig(),
    poke: PokeConfig = PokeConfig(),
    private val constraint: HandConstraintConfig = HandConstraintConfig.DEFAULT,
    private val smoothingHalfLifeMs: Long = 60L,
    farSelect: FarPointerConfig? = null,
    private val pokeWinsWithinM: Float = 0.07f,
) {
    private val palm = PalmUpRecognizer(palmUp)
    private val pokes = PokeStateMachine(poke)
    private val far: FarPointer? = farSelect?.let { FarPointer(it) }
    private var pose: Pose3? = null

    /**
     * The hands that may raise the menu (both by default); see [PalmUpRecognizer.sides]. Limiting the menu to one hand
     * lowers the chance of clashing with the system's palm gesture on the other hand.
     */
    public var menuSides: Set<HandSide>
        get() = palm.sides
        set(value) { palm.sides = value }

    /**
     * Hides the menu while its hand pinches, and does not show it for a pinching hand, when above 0 (metres between
     * thumb and index tips; off by default); see [PalmUpRecognizer.pinchSuppressM]. Android XR's system gesture is a
     * palm toward the user plus a pinch.
     */
    public var pinchSuppressM: Float
        get() = palm.pinchSuppressM
        set(value) { palm.pinchSuppressM = value }
    private var lastMs = 0L
    // The hidden result for the last button count: immutable, so one instance serves every hidden frame.
    private var hidden = HandMenuState()

    /**
     * What to draw after an [update].
     *
     * @property shown whether the menu is up.
     * @property side the hand holding the menu.
     * @property pose the menu panel's centre in ActivitySpace, +Z facing the eye.
     * @property widthDp the panel's width ([HandMenuLayout.width]).
     * @property heightDp the panel's height ([HandMenuLayout.height]).
     * @property visuals each button's press visual, by index.
     * @property clicked the index of the button clicked on this update, if any.
     * @property farRay the far-select ray of the other hand while far select is on and active, else null.
     * @property farHit where [farRay] meets the menu, else null.
     */
    public data class HandMenuState(
        val shown: Boolean = false,
        val side: HandSide? = null,
        val pose: Pose3? = null,
        val widthDp: Float = 0f,
        val heightDp: Float = 0f,
        val visuals: List<PressVisual> = emptyList(),
        val clicked: Int? = null,
        val farRay: Ray3? = null,
        val farHit: FarHit? = null,
    )

    /**
     * Feeds one hand [frame] for a menu of [buttonCount] buttons ([enabled] asked by index), drawn at [metresPerDp].
     *
     * [metresPerDp] is the menu's real scale. The menu is laid out in dp ([HandMenuLayout]) but usually drawn smaller
     * than a card's dp (a 96 dp button at a card's 0.87 mm/dp would be 83 mm beside a palm); see [HandMenuScale].
     */
    public fun update(frame: HandsFrame, buttonCount: Int, enabled: (Int) -> Boolean, metresPerDp: Float): HandMenuState {
        val n = buttonCount.coerceAtMost(HandMenuLayout.MaxButtons)
        val up = palm.update(frame)
        val eye = frame.head?.position
        val side = up.side
        val palmPose = up.palm
        if (!up.shown || side == null || palmPose == null || eye == null || n == 0) {
            pose = null; pokes.reset(); far?.reset()
            if (hidden.visuals.size != n) hidden = HandMenuState(visuals = List(n) { PressVisual.IDLE })
            return hidden
        }
        val w = HandMenuLayout.width(n); val h = HandMenuLayout.height(n)
        val target = HandConstraintSolver.solve(palmPose, side, eye, w * metresPerDp, h * metresPerDp, constraint)
        val dt = (frame.timeMs - lastMs).coerceIn(0, 200)
        lastMs = frame.timeMs
        val p = HandConstraintSolver.smooth(pose, target, dt, smoothingHalfLifeMs).also { pose = it }
        val other = if (side == HandSide.LEFT) frame.right else frame.left
        val tip: Vec3? = other?.takeIf { it.tracked }?.get(HandJoint.INDEX_TIP)?.position?.let { p.inverseTransformPoint(it) }
        val buttons = PanelMapping(w, h, metresPerDp).buttons(HandMenuLayout.buttons(n), enabled)
        val result = pokes.update(tip, buttons, frame.timeMs)
        val far = far ?: return HandMenuState(true, side, p, w, h, result.visuals, result.clicked)
        val halfW = w * metresPerDp / 2; val halfH = h * metresPerDp / 2; val edge = PokeWinsEdgeM
        val pokeWins = tip != null && kotlin.math.abs(tip.z) < pokeWinsWithinM &&
            tip.x in -halfW - edge..halfW + edge && tip.y in -halfH - edge..halfH + edge
        if (pokeWins) {
            // Keep the pinch state current, but with no targets nothing can be pressed (and a press in progress ends).
            far.update(other, frame.head, emptyList(), frame.timeMs)
            return HandMenuState(true, side, p, w, h, result.visuals, result.clicked)
        }
        val r = far.update(other, frame.head, listOf(FarTarget(p, buttons, RectM(-halfW, -halfH, halfW, halfH))), frame.timeMs)
        return HandMenuState(true, side, p, w, h, r.targets[0].visuals, r.targets[0].clicked, r.ray, r.hit)
    }

    /** Hides the menu and forgets any dwell or press in progress. */
    public fun reset() { palm.reset(); pokes.reset(); far?.reset(); pose = null }

    /** Constants. */
    public companion object {
        /** How far outside the menu's edges a fingertip still counts as over it, for "poke wins", metres. */
        private const val PokeWinsEdgeM: Float = 0.01f

        /**
         * A suggested hand-menu size relative to a card's dp: 0.4 makes a 96 dp button about 33 mm at 0.87 mm/dp,
         * close to MRTK3's 32 mm hand-menu buttons. Tune on your device.
         */
        public const val HandMenuScale: Float = 0.4f
    }
}
