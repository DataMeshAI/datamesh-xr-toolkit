// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.entity

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * How far to trust an [EntityFix].
 *
 * Whatever the confidence, an overlay drawn from a fix only shows roughly where the entity is: the toolkit makes no
 * precision claim, and a [LOCKED] fix is no measurement.
 */
public enum class FixConfidence {
    /** The locator tracks the entity (for example a marker in view): draw solid. */
    LOCKED,

    /** The position is a rough one (placed by hand, estimated, or held from a while ago): draw dashed, with a caption. */
    APPROXIMATE,

    /** The entity is not found now: draw nothing. */
    LOST,
}

/**
 * Where a locator thinks an entity is.
 *
 * A plain class, not a data class, so fields can be added later. Two fixes are equal when all their values are.
 *
 * @property pose the entity's pose in ActivitySpace (metres), its centre; null when it is not found now. The pose's
 *   rotation turns the entity's own axes, along which [extentM] is measured.
 * @property extentM the entity's rough size along its own x, y and z axes (metres), or null when unknown. Used to size a
 *   highlight and to keep a card beside it from covering it.
 * @property confidence how far to trust [pose]. Always [FixConfidence.LOST] when [pose] is null.
 * @property timeMs when the locator made this fix, on the caller's clock (milliseconds).
 */
public class EntityFix(
    public val pose: Pose3?,
    public val extentM: Vec3?,
    public val confidence: FixConfidence,
    public val timeMs: Long,
) {
    init {
        require(pose != null || confidence == FixConfidence.LOST) { "a fix without a pose must be LOST, got $confidence" }
        if (extentM != null) require(extentM.x >= 0f && extentM.y >= 0f && extentM.z >= 0f) { "extentM must not be negative: $extentM" }
    }

    /** Whether there is something to draw: a pose that is not [FixConfidence.LOST]. */
    public val found: Boolean get() = pose != null && confidence != FixConfidence.LOST

    override fun equals(other: Any?): Boolean =
        other is EntityFix && pose == other.pose && extentM == other.extentM && confidence == other.confidence && timeMs == other.timeMs

    override fun hashCode(): Int = ((pose.hashCode() * 31 + extentM.hashCode()) * 31 + confidence.hashCode()) * 31 + timeMs.hashCode()

    override fun toString(): String = "EntityFix(pose=$pose, extentM=$extentM, confidence=$confidence, timeMs=$timeMs)"

    /** Factory helpers. */
    public companion object {
        /** A fix that found nothing at [timeMs]. */
        public fun lost(timeMs: Long): EntityFix = EntityFix(null, null, FixConfidence.LOST, timeMs)
    }
}

/**
 * Finds an entity in the room: which one of several identical machines is meant, and where it is. The app or a
 * connector implements this (a marker or code it can read, visual recognition, the pose from a digital twin); the
 * toolkit only defines the interface and ships two simple locators, [FixedPoseLocator] and the solvers module's
 * `ManualLocator`, which a person places by hand.
 *
 * Entities are opaque IDs (the `entity` of a UI description's anchor): the toolkit never interprets them.
 *
 * Poses are in ActivitySpace, in metres, like every other pose in the toolkit. The Godot plugin's port uses the
 * XROrigin3D's local space (see the conformance spec).
 */
public interface EntityLocator {
    /** What kind of locator this is, for logs and audit only (for example "marker", "visual", "twin", "manual"). */
    public val kind: String

    /**
     * The fixes for [entity], newest last. The flow never ends on its own; an entity that is not found emits a
     * [FixConfidence.LOST] fix rather than nothing. Collect it on the caller's dispatcher.
     */
    public fun locate(entity: String): Flow<EntityFix>
}

/**
 * An [EntityLocator] whose fixes the caller sets: for samples, tests, an emulator, or an app that knows its entities'
 * poses already (a scene node in a game). An entity never set (or [remove]d) is [EntityFix.lost] at time 0.
 *
 * Thread-safe: [set] and [remove] may be called from any thread.
 *
 * @param fixes the starting fixes, by entity.
 * @property kind for logs; "fixed" by default.
 */
public class FixedPoseLocator(fixes: Map<String, EntityFix> = emptyMap(), override val kind: String = "fixed") : EntityLocator {
    private val state = MutableStateFlow(fixes.toMap())

    /** The current fix of [entity]. */
    public fun fix(entity: String): EntityFix = state.value[entity] ?: Unknown

    /** Sets the fix of [entity]; collectors of [locate] see it. */
    public fun set(entity: String, fix: EntityFix) {
        while (true) {
            val old = state.value
            if (state.compareAndSet(old, old + (entity to fix))) return
        }
    }

    /** Forgets [entity]: it is [EntityFix.lost] from now on. */
    public fun remove(entity: String) {
        while (true) {
            val old = state.value
            if (state.compareAndSet(old, old - entity)) return
        }
    }

    override fun locate(entity: String): Flow<EntityFix> = state.map { it[entity] ?: Unknown }.distinctUntilChanged()

    private companion object {
        val Unknown = EntityFix.lost(0L)
    }
}
