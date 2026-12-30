// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.anchors.AnchorTracking
import com.datamesh.xr.toolkit.anchors.WorldAnchors
import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.EntityLocator
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * An [EntityLocator] that a person drives: they point at the entity and confirm, with [TapToPlace], and the spot is
 * anchored in the world. For a site without markers or a twin, an emulator, or a fallback when another locator loses
 * the entity.
 *
 * A spot placed by eye is never more than [FixConfidence.APPROXIMATE]. While its anchor tracks, or tracking is paused
 * (the pose is held), the fix is approximate; when the anchor stops, the entity is lost. A fix carries the extent given
 * to [start].
 *
 * Flow: [start] an entity, [aim] every frame with the pointer's ray, then [confirm] (or [cancel]). Call [update] every
 * frame to follow the anchors. One entity is placed at a time; placing one again moves it. Not thread-safe: call from
 * one thread (the collectors of [locate] may be anywhere).
 *
 * @param anchors makes the anchors and runs the hit tests.
 * @param config the tap-to-place thresholds.
 * @param lockConfig how a placed spot follows its anchor.
 */
public class ManualLocator(
    private val anchors: WorldAnchors,
    private val config: TapToPlaceConfig = TapToPlaceConfig(),
    private val lockConfig: WorldLockConfig = WorldLockConfig(),
) : EntityLocator {
    override val kind: String = "manual"

    private class Placed(val tap: TapToPlace, var extentM: Vec3?)

    private val placed = HashMap<String, Placed>()
    private val fixes = MutableStateFlow<Map<String, EntityFix>>(emptyMap())
    private var current: String? = null

    /** The entity being placed, or null. */
    public val placing: String? get() = current

    /** The pose being previewed while placing, else null. */
    public val preview: Pose3? get() = current?.let { placed[it]?.tap }?.takeIf { it.phase == TapToPlace.Phase.PLACING }?.pose

    /** Starts placing [entity] of roughly [extentM] (metres, or null). Cancels the placing of another entity. */
    public fun start(entity: String, extentM: Vec3? = null) {
        if (current != entity) cancel()
        val p = placed.getOrPut(entity) { Placed(TapToPlace(anchors, config, lockConfig), extentM) }
        p.extentM = extentM
        p.tap.start()
        current = entity
    }

    /** While placing: moves the preview to where [ray] points and returns it; otherwise null. */
    public fun aim(ray: Ray3): Pose3? {
        val p = current?.let { placed[it] } ?: return null
        return p.tap.aim(ray)
    }

    /**
     * While placing: anchors the entity at the preview and publishes an approximate fix. Returns false (still placing)
     * when there is no preview yet or no anchor can be made now.
     */
    public fun confirm(nowMs: Long): Boolean {
        val entity = current ?: return false
        val p = placed.getValue(entity)
        if (!p.tap.confirm(nowMs)) return false
        current = null
        publish(entity, p, nowMs)
        return true
    }

    /** While placing: drops the preview; a spot placed before stays. */
    public fun cancel() {
        val entity = current ?: return
        current = null
        val p = placed[entity] ?: return
        p.tap.cancel()
        if (p.tap.phase == TapToPlace.Phase.IDLE) placed.remove(entity)
    }

    /** Re-reads every placed anchor and publishes the fixes that changed. Call every frame. */
    public fun update(nowMs: Long) {
        for ((entity, p) in placed) {
            if (p.tap.phase == TapToPlace.Phase.IDLE) continue
            p.tap.update(nowMs)
            publish(entity, p, nowMs)
        }
    }

    /** Releases the anchor of [entity]: it is lost from now on. */
    public fun clear(entity: String, nowMs: Long) {
        if (current == entity) current = null
        placed.remove(entity)?.tap?.clear()
        set(entity, EntityFix.lost(nowMs))
    }

    override fun locate(entity: String): Flow<EntityFix> = fixes.map { it[entity] ?: Unknown }.distinctUntilChanged()

    private fun publish(entity: String, p: Placed, nowMs: Long) {
        val tap = p.tap
        // The placed spot: while placing again, the old anchor's pose stays the entity's.
        val pose = tap.lock.pose
        val confidence = when {
            pose == null -> FixConfidence.LOST
            tap.lock.tracking == AnchorTracking.STOPPED -> FixConfidence.LOST
            else -> FixConfidence.APPROXIMATE // TRACKING, or PAUSED with the pose held: placed by eye either way
        }
        val old = fixes.value[entity] ?: Unknown
        val newPose = if (confidence == FixConfidence.LOST) null else pose
        // Lost stays lost (whatever the extent): no new fix every frame before the first placement.
        if (newPose == null && !old.found) return
        if (old.pose == newPose && old.confidence == confidence && old.extentM == p.extentM) return
        set(entity, if (newPose == null) EntityFix.lost(nowMs) else EntityFix(newPose, p.extentM, confidence, nowMs))
    }

    private fun set(entity: String, fix: EntityFix) {
        fixes.value = fixes.value + (entity to fix)
    }

    private companion object {
        val Unknown = EntityFix.lost(0L)
    }
}
