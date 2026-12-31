// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.spec.XrUiSlot
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * What the [geometry probe][XrUiProbe] is given of the scene, for its cover check (`probe.cover`): the head pose the
 * view is placed from and the entities' fixes at the same moment, in ActivitySpace. Read once per check, on the
 * probe's thread: keep the fixes in a thread-safe map the locators write to.
 *
 * @property head the head pose the view is placed from: the one the app took ([XrUiHeadLatch]).
 * @property entities the fixes of the entities in the scene, by entity ID (an anchor's `entity` without the `entity:`
 *   prefix): every entity the app wants a card kept off, usually the ones its locators track.
 */
public class XrUiProbeScene(public val head: Pose3, entities: Map<String, EntityFix>) {
    /** The fixes, by entity ID; a copy of the map given. */
    public val entities: Map<String, EntityFix> = entities.toMap()

    override fun toString(): String = "XrUiProbeScene(head=$head, ${entities.size} entities)"
}

/**
 * The margins of the cover check ([XrUiPlacement.covers]). Starting points, not measured on a device: tune them on
 * yours. They are conservative margins, not an error budget: a fix is approximate, and the toolkit does not know by
 * how much.
 *
 * @property lockedMarginDeg how much wider an entity's box is taken on every side, seen from the eye, for a
 *   [FixConfidence.LOCKED] fix, degrees: room for its highlight.
 * @property approximateMarginDeg the same for a [FixConfidence.APPROXIMATE] fix, degrees.
 * @property defaultExtentM the size of an entity whose fix has no extent: a cube this large, metres (the default of
 *   `HighlightFrame.of` and `BesideAnchorConfig`).
 */
public class XrUiCoverConfig @JvmOverloads constructor(
    public val lockedMarginDeg: Double = 1.0,
    public val approximateMarginDeg: Double = 1.5,
    public val defaultExtentM: Float = 0.3f,
) {
    init {
        require(lockedMarginDeg >= 0 && approximateMarginDeg >= 0) { "margins must not be negative" }
        require(defaultExtentM > 0f) { "defaultExtentM must be positive: $defaultExtentM" }
    }

    override fun toString(): String =
        "XrUiCoverConfig(lockedMarginDeg=$lockedMarginDeg, approximateMarginDeg=$approximateMarginDeg, defaultExtentM=$defaultExtentM)"

    /** Constants. */
    public companion object {
        /** The default margins. */
        @JvmField
        public val DEFAULT: XrUiCoverConfig = XrUiCoverConfig()
    }
}

/**
 * A card that may cover an entity, by the rough check of [XrUiPlacement.covers].
 *
 * @property cardIndex the card's index in the view ([XrUiCardPose.index]).
 * @property entityId the entity's ID.
 * @property overlapHDeg how far the card's box and the entity's widened box overlap across, degrees.
 * @property overlapVDeg how far they overlap up and down, degrees.
 * @property confidence the fix's confidence ([FixConfidence.LOCKED] or [FixConfidence.APPROXIMATE]).
 */
public class XrUiCover internal constructor(
    public val cardIndex: Int,
    public val entityId: String,
    public val overlapHDeg: Double,
    public val overlapVDeg: Double,
    public val confidence: FixConfidence,
) {
    override fun toString(): String = "XrUiCover(card $cardIndex may cover $entityId, ${coverFmt(overlapHDeg)} x " +
        "${coverFmt(overlapVDeg)} deg, $confidence)"
}

/**
 * What [XrUiPlacement.covers] found.
 *
 * @property covers each card that may cover an entity: cards in document order, then entities by ID.
 * @property notes what was not checked, in English: lost entities, entities without an extent (a cube assumed), entities
 *   too large to check (the eye inside the box, or wider than the view budget), `world` cards.
 */
public class XrUiCoverReport internal constructor(
    public val covers: List<XrUiCover>,
    public val notes: List<String>,
) {
    override fun toString(): String = "XrUiCoverReport(${covers.size} covers)" + covers.joinToString("") { "\n  $it" } +
        notes.joinToString("") { "\n  note: $it" }
}

/** The geometry of [XrUiPlacement.covers]. It allocates nothing per corner or entity but the notes and covers. */
internal object XrUiCovers {
    /** Overlaps within this pass: the probe's angle slack, degrees. */
    const val TOLERANCE_DEG: Double = 0.05

    fun check(p: XrUiPlacement, entities: Map<String, EntityFix>, config: XrUiCoverConfig): XrUiCoverReport {
        val frame = p.head
        val inv = frame.rotation.inverse()
        val eye = frame.position
        val notes = ArrayList<String>()
        // Each entity's widened box, seen from the eye: yaw and pitch, min and max.
        val ids = entities.keys.sorted()
        val boxes = DoubleArray(ids.size * 4)
        val checked = BooleanArray(ids.size)
        val box = DoubleArray(4)
        val scratch = FloatArray(3)
        var noExtent: String? = null
        for ((k, id) in ids.withIndex()) {
            val fix = entities.getValue(id)
            val pose = fix.pose
            if (pose == null || !fix.found) {
                notes += "entity $id lost: not checked"
                continue
            }
            val e = fix.extentM
            val ex = e?.x ?: config.defaultExtentM
            val ey = e?.y ?: config.defaultExtentM
            val ez = e?.z ?: config.defaultExtentM
            if (e == null) {
                val size = noExtent ?: coverFmt(config.defaultExtentM.toDouble()).also { noExtent = it }
                notes += "entity $id: no extent, $size m assumed"
            }
            // The eye in the entity's own axes.
            val r = pose.rotation
            rotate(-r.x, -r.y, -r.z, r.w, eye.x - pose.position.x, eye.y - pose.position.y, eye.z - pose.position.z, scratch)
            if (abs(scratch[0]) <= ex / 2 && abs(scratch[1]) <= ey / 2 && abs(scratch[2]) <= ez / 2) {
                notes += "entity $id: the eye is inside its box: not checked"
                continue
            }
            if (!entityBox(pose, ex, ey, ez, inv, eye, box, scratch)) continue // behind the eye: not in view
            val margin = if (fix.confidence == FixConfidence.LOCKED) config.lockedMarginDeg else config.approximateMarginDeg
            if (box[1] - box[0] + 2 * margin > p.viewBudgetHDeg) {
                notes += "entity $id: wider than the view budget: not checked"
                continue
            }
            boxes[k * 4] = box[0] - margin; boxes[k * 4 + 1] = box[1] + margin
            boxes[k * 4 + 2] = box[2] - margin; boxes[k * 4 + 3] = box[3] + margin
            checked[k] = true
        }
        val covers = ArrayList<XrUiCover>()
        for (c in p.cards) {
            val pose = c.pose ?: continue
            if (!c.inView) continue
            cardBox(pose, c.widthM, c.heightM, inv, eye, box, scratch)
            for (k in ids.indices) {
                if (!checked[k]) continue
                val h = min(box[1], boxes[k * 4 + 1]) - max(box[0], boxes[k * 4])
                val v = min(box[3], boxes[k * 4 + 3]) - max(box[2], boxes[k * 4 + 2])
                if (h > TOLERANCE_DEG && v > TOLERANCE_DEG) covers += XrUiCover(c.index, ids[k], h, v, entities.getValue(ids[k]).confidence)
            }
        }
        if (p.cards.any { it.slot == XrUiSlot.WORLD }) notes += "world cards: cover not checked"
        return XrUiCoverReport(covers, notes)
    }

    /** The yaw and pitch extent of a [wM] x [hM] card at [pose] into [out] (yaw min, max, pitch min, max). */
    fun cardBox(pose: Pose3, wM: Float, hM: Float, inv: Quat, eye: Vec3, out: DoubleArray, scratch: FloatArray = FloatArray(3)) {
        reset(out)
        for (i in 0 until 4) {
            val x = if (i and 1 == 0) -wM / 2 else wM / 2
            val y = if (i and 2 == 0) -hM / 2 else hM / 2
            corner(pose, x, y, 0f, inv, eye, scratch)
            add(scratch, out)
        }
    }

    /**
     * The yaw and pitch extent of the corners of the box [ex] x [ey] x [ez] at [pose] that are in front of the eye,
     * into [out]; false when none is.
     */
    fun entityBox(pose: Pose3, ex: Float, ey: Float, ez: Float, inv: Quat, eye: Vec3, out: DoubleArray, scratch: FloatArray = FloatArray(3)): Boolean {
        reset(out)
        var any = false
        for (i in 0 until 8) {
            val x = if (i and 1 == 0) -ex / 2 else ex / 2
            val y = if (i and 2 == 0) -ey / 2 else ey / 2
            val z = if (i and 4 == 0) -ez / 2 else ez / 2
            corner(pose, x, y, z, inv, eye, scratch)
            if (scratch[2] >= 0f) continue
            add(scratch, out)
            any = true
        }
        return any
    }

    /** The point ([x], [y], [z]) of [pose], from the eye in the centre of view's axes ([inv]), into [out]. */
    private fun corner(pose: Pose3, x: Float, y: Float, z: Float, inv: Quat, eye: Vec3, out: FloatArray) {
        val r = pose.rotation
        rotate(r.x, r.y, r.z, r.w, x, y, z, out)
        val px = pose.position.x + out[0] - eye.x
        val py = pose.position.y + out[1] - eye.y
        val pz = pose.position.z + out[2] - eye.z
        rotate(inv.x, inv.y, inv.z, inv.w, px, py, pz, out)
    }

    /** ([vx], [vy], [vz]) turned by the unit quaternion ([qx], [qy], [qz], [qw]), into [out]. */
    private fun rotate(qx: Float, qy: Float, qz: Float, qw: Float, vx: Float, vy: Float, vz: Float, out: FloatArray) {
        // t = 2 q.xyz x v; v' = v + w t + q.xyz x t
        val tx = 2f * (qy * vz - qz * vy)
        val ty = 2f * (qz * vx - qx * vz)
        val tz = 2f * (qx * vy - qy * vx)
        out[0] = vx + qw * tx + (qy * tz - qz * ty)
        out[1] = vy + qw * ty + (qz * tx - qx * tz)
        out[2] = vz + qw * tz + (qx * ty - qy * tx)
    }

    private fun reset(out: DoubleArray) {
        out[0] = Double.MAX_VALUE; out[1] = -Double.MAX_VALUE; out[2] = Double.MAX_VALUE; out[3] = -Double.MAX_VALUE
    }

    /** Yaw right of -Z and pitch up from the level plane of the centre of view, degrees, as the probe measures. */
    private fun add(d: FloatArray, out: DoubleArray) {
        val x = d[0].toDouble(); val y = d[1].toDouble(); val z = d[2].toDouble()
        val yaw = Math.toDegrees(atan2(x, -z))
        val pitch = Math.toDegrees(atan2(y, sqrt(x * x + z * z)))
        out[0] = min(out[0], yaw); out[1] = max(out[1], yaw); out[2] = min(out[2], pitch); out[3] = max(out[3], pitch)
    }
}

/** Two decimals at most, trailing zeros dropped; without a Formatter, so the check stays light. */
internal fun coverFmt(v: Double): String {
    val r = Math.round(abs(v) * 100)
    val whole = r / 100
    val frac = (r % 100).toInt()
    val sign = if (v < 0 && r != 0L) "-" else ""
    return when {
        frac == 0 -> "$sign$whole"
        frac % 10 == 0 -> "$sign$whole.${frac / 10}"
        frac < 10 -> "$sign$whole.0$frac"
        else -> "$sign$whole.$frac"
    }
}
