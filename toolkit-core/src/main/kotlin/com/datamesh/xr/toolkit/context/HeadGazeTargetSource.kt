// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.context

import com.datamesh.xr.toolkit.input.DwellConfig
import com.datamesh.xr.toolkit.input.FarHit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A [GazeTargetSource] from head gaze: which entity the head's forward ray is on, from the hit the app already has
 * each frame ([com.datamesh.xr.toolkit.input.DwellResult.hit] from `HeadGazeDwell`, or `FarPointer.hitTest` with
 * `HeadGazeDwell.ray(head)`). Head gaze is approximate: it is where the head points, not where the eyes look.
 *
 * Entities are given as a list aligned with the hit test's targets ([FarHit.entityIn]): a null entry, or a target past
 * the end of the list, is no entity (a menu, a panel). An entity's target needs `bounds`, or the hit test only reports
 * its buttons.
 *
 * Hysteresis, from [DwellConfig.graceMs]: a new entity (or none) replaces the target only after the look has stayed on
 * it for [DwellConfig.graceMs]. A glance across an entity, head jitter on the edge between two entities, or a short gap
 * in tracking does not change the target. Leaving every entity sets it to null after the same time.
 *
 * [update] allocates nothing. Call it from one thread (the frame loop); collectors of [target] may be anywhere.
 *
 * @param config the dwell thresholds; only [DwellConfig.graceMs] is used here. Starting points to tune on a device.
 */
public class HeadGazeTargetSource(private val config: DwellConfig = DwellConfig()) : GazeTargetSource {
    /** Always "head". */
    override val kind: String = "head"

    private val state = MutableStateFlow<String?>(null)

    override val target: StateFlow<String?> = state.asStateFlow()

    // The entity the look moved to (null for none) and since when, in primitives: no boxing per frame.
    private var pending: String? = null
    private var pendingSinceMs = 0L
    private var hasPending = false

    /**
     * Feeds this frame's [hit] (null when the ray is on nothing or there is no head pose), the [entities] aligned with
     * the targets of the hit test, and the time. Returns the target after this update.
     */
    public fun update(hit: FarHit?, entities: List<String?>, timeMs: Long): String? {
        val on = hit?.entityIn(entities)
        val current = state.value
        if (on == current) {
            hasPending = false
            return current
        }
        if (!hasPending || on != pending) {
            pending = on
            pendingSinceMs = timeMs
            hasPending = true
        }
        if (timeMs - pendingSinceMs < config.graceMs) return current
        hasPending = false
        state.value = on
        return on
    }

    /** Sets the target to null at once and drops a pending change, for example when the entities hide. */
    public fun reset() {
        hasPending = false
        pending = null
        state.value = null
    }
}
