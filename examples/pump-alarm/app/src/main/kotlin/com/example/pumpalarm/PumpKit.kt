// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.datamesh.xr.toolkit.kit.industrial.IndustrialCutaways
import com.datamesh.xr.toolkit.kit.industrial.IndustrialKit
import com.datamesh.xr.toolkit.render.XrUiKitBinding
import com.datamesh.xr.toolkit.solvers.HighlightStyle
import com.datamesh.xr.toolkit.spec.XrUiDoc

/**
 * The app's cutaway models for the industrial kit's `industrial.cutaway` (`mode: variant`): pump B has one,
 * `models/pump-cutaway.glb`, made beforehand by `model/make_pump.py --cutaway` (the front half of the casing and the
 * discharge cut away, the sensor's probe in view). The kit asks for it while the sensor view is shown ([show]) and for
 * the whole pump again after ([restore]); [PumpScene] follows [showing], swapping the two models of pump B in place.
 *
 * [has] answers from the files the app ships, so the kit's check passes before the models are loaded and off Android
 * XR too. The cutaway is illustrative and not to scale, like the highlight on it.
 */
class PumpCutaways : IndustrialCutaways {
    /** The entities whose cutaway model is shown now, by entity ID (`pump-b`). Snapshot state: the scene follows it. */
    var showing: Set<String> by mutableStateOf(emptySet())
        private set

    override fun has(entity: String): Boolean = entity == Pump.B.id

    override fun show(entity: String) {
        if (has(entity)) showing = showing + entity
    }

    override fun restore(entity: String) {
        showing = showing - entity
    }
}

/**
 * The highlights the app draws itself for [doc]'s anchors, by entity ID: one per anchor with a highlight, except an
 * anchor that the industrial kit already highlights in the view's 3D content ([sceneContent]: an
 * `industrial.highlight`'s anchor, a cutaway's `focus`). So a part gets one overlay, never two: where the kit draws a
 * focus highlight on a cutaway, the anchor's own glow is skipped. Without the kit (no 3D content) every anchor's
 * highlight is the app's, as the description asks.
 */
fun appHighlights(doc: XrUiDoc?, sceneContent: List<XrUiKitBinding>): Map<String, HighlightStyle> {
    val byKit = kitHighlightedAnchors(sceneContent)
    return doc?.anchors.orEmpty().filter { it.id !in byKit }.associate { it.entityId to highlightStyle(it.highlight) }
}

/** The anchor IDs the industrial kit highlights in [sceneContent]. */
fun kitHighlightedAnchors(sceneContent: List<XrUiKitBinding>): Set<String> = sceneContent.mapNotNullTo(LinkedHashSet()) { b ->
    when (b.node.type) {
        IndustrialKit.HIGHLIGHT -> b.node.properties["anchor"] as? String
        IndustrialKit.CUTAWAY -> b.node.properties["focus"] as? String
        else -> null
    }
}
