// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.industrial

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.render.XrUiHost
import com.datamesh.xr.toolkit.render.XrUiKitBinding
import com.datamesh.xr.toolkit.solvers.EntityHighlight
import com.datamesh.xr.toolkit.solvers.HighlightFrame
import com.datamesh.xr.toolkit.solvers.HighlightStyle
import com.datamesh.xr.toolkit.spec.XrUiAnchor
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiKitNode
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.DefaultStrokeDeg
import com.datamesh.xr.toolkit.ui.HighlightTone
import com.datamesh.xr.toolkit.ui.XrEntityHighlight
import kotlin.math.max

/**
 * The app's cutaway models: for `industrial.cutaway` with `mode: variant`, the app swaps its whole model of an entity
 * for a cutaway version it made beforehand, and back. The toolkit never cuts a model itself. Called on the main
 * thread, except [has], which the kit's check calls off it.
 */
public interface IndustrialCutaways {
    /** True when the app has a cutaway model of [entity] (an anchor's entity ID without `entity:`, for example `pump-b`). */
    public fun has(entity: String): Boolean

    /** Shows the cutaway model of [entity] in place of its whole model. */
    public fun show(entity: String)

    /** Shows the whole model of [entity] again. */
    public fun restore(entity: String)

    /** Constants. */
    public companion object {
        /** No cutaway models: a view with a cutaway is refused. */
        @JvmField
        public val None: IndustrialCutaways = object : IndustrialCutaways {
            override fun has(entity: String): Boolean = false
            override fun show(entity: String) {}
            override fun restore(entity: String) {}
        }
    }
}

/**
 * What a highlight shows for one fix (pure): the style and confidence (solid when locked, dashed and captioned when
 * approximate, nothing when lost), where its panel goes, its tone and the stroke as an angle.
 *
 * @property highlight the decision of [EntityHighlight.of].
 * @property frame the panel's pose and size, at the near side of the part's box, facing the eye.
 * @property tone the accent, or the failure colour for `tone: alert`.
 * @property strokeDeg the line's width as seen from the eye: the toolkit's default, or the profile's thinnest stroke
 *   when that is wider.
 */
public class IndustrialHighlightDraw internal constructor(
    public val highlight: EntityHighlight,
    public val frame: HighlightFrame,
    public val tone: HighlightTone,
    public val strokeDeg: Float,
)

/** The entity of [anchorId] in [doc], or null. */
internal fun entityOf(doc: XrUiDoc, anchorId: String?): XrUiAnchor? = anchorId?.let { id -> doc.anchors.firstOrNull { it.id == id } }

/** The stroke angle, degrees, for the profile's thinnest stroke [minStrokeArcmin]. */
internal fun highlightStrokeDeg(minStrokeArcmin: Double?): Float = max(DefaultStrokeDeg, ((minStrokeArcmin ?: 0.0) / 60.0).toFloat())

/** Base of the two 3D nodes: a highlighted anchor (the part itself, or a cutaway's focus). */
internal abstract class SceneBinding(
    final override val node: XrUiKitNode,
    doc: XrUiDoc,
    protected val host: XrUiHost,
    protected val words: IndustrialWords,
) : XrUiKitBinding {
    /** The anchor highlighted, or null for a cutaway without a focus. */
    abstract val highlighted: XrUiAnchor?
    abstract val style: HighlightStyle
    abstract val tone: HighlightTone
    abstract val caption: String?
    val label: String? = node.properties["label"] as? String
    protected val doc: XrUiDoc = doc

    /** What to draw for [fix] seen from [eye]; null while there is nothing to draw (no anchor, lost, no style). */
    fun draw(eye: Vec3, fix: EntityFix?): IndustrialHighlightDraw? {
        if (highlighted == null || fix == null) return null
        val h = EntityHighlight.of(style, fix)
        if (!h.visible) return null
        val frame = HighlightFrame.of(eye, fix) ?: return null
        return IndustrialHighlightDraw(h, frame, tone, highlightStrokeDeg(host.limits?.minStrokeArcmin))
    }

    /** The highlight's panel content, for the panel the scene code puts at [draw]'s frame. */
    @Composable
    fun Overlay(draw: IndustrialHighlightDraw, modifier: Modifier = Modifier) {
        Box(modifier.fillMaxSize()) {
            XrEntityHighlight(
                draw.highlight, draw.frame, Modifier.fillMaxSize(), tone = draw.tone, strokeDeg = draw.strokeDeg,
                approximateCaption = words.approximate, contentDescription = label,
            )
            val c = caption
            if (c != null) {
                Text(c, Modifier.align(Alignment.TopCenter).padding(top = 6.dp), style = XrType.Meta, color = LocalXrTheme.current.colors.meta)
            }
        }
    }

    /** 3D content is drawn by [IndustrialScene] in panels of its own, not in a card. */
    @Composable
    override fun Content(modifier: Modifier) {}
}

/** `industrial.highlight`: a part of an entity (`entity:<x>/part:<y>`), highlighted. */
internal class HighlightBinding(node: XrUiKitNode, doc: XrUiDoc, host: XrUiHost, words: IndustrialWords) : SceneBinding(node, doc, host, words) {
    override val highlighted: XrUiAnchor? = entityOf(doc, node.properties["anchor"] as? String)
    override val style: HighlightStyle = if (node.properties["style"] == "glow") HighlightStyle.GLOW else HighlightStyle.OUTLINE
    override val tone: HighlightTone = if (node.properties["tone"] == "alert") HighlightTone.ALERT else HighlightTone.NORMAL
    override val caption: String? = null
}

/**
 * `industrial.cutaway` with `mode: variant`: the app's cutaway model of the anchor's entity in place of the whole one
 * ([IndustrialCutaways]), and the `focus` part, if any, highlighted with the cutaway caption.
 */
internal class CutawayBinding(node: XrUiKitNode, doc: XrUiDoc, host: XrUiHost, words: IndustrialWords) : SceneBinding(node, doc, host, words) {
    val entity: String = entityOf(doc, node.properties["anchor"] as String)!!.entityId
    override val highlighted: XrUiAnchor? = entityOf(doc, node.properties["focus"] as? String)
    override val style: HighlightStyle = HighlightStyle.GLOW
    override val tone: HighlightTone = HighlightTone.NORMAL
    override val caption: String = words.cutaway
}

/**
 * Keeps the app's cutaway models in step with the shown view: [update] with the current view's 3D content shows the
 * cutaway of each entity a cutaway names and restores those no view names any more; [clear] restores them all.
 * Main thread only.
 */
public class IndustrialCutawayController(private val cutaways: IndustrialCutaways) {
    private val shown = LinkedHashSet<String>()

    /** The entities whose cutaway is shown now. */
    public val showing: Set<String> get() = LinkedHashSet(shown)

    /** Follows [content] (`host.sceneContent`): its cutaways are shown, every other one restored. */
    public fun update(content: List<XrUiKitBinding>) {
        val wanted = content.filterIsInstance<CutawayBinding>().mapTo(LinkedHashSet()) { it.entity }
        for (e in shown.toList()) if (e !in wanted) { cutaways.restore(e); shown -= e }
        for (e in wanted) if (shown.add(e)) cutaways.show(e)
    }

    /** Restores every cutaway shown. */
    public fun clear(): Unit = update(emptyList())
}

/**
 * The highlights to draw for [host]'s current view, seen from [eye], with the fixes [entityPose] gives for their
 * anchors (pure, so a test or the app's own scene code can use it). One per `industrial.highlight` and per cutaway
 * with a `focus`, in document order; those lost or without a style are left out.
 */
public fun industrialHighlights(host: XrUiHost, eye: Vec3, entityPose: (XrUiAnchor) -> EntityFix?): List<Pair<XrUiKitBinding, IndustrialHighlightDraw>> =
    host.sceneContent.filterIsInstance<SceneBinding>().mapNotNull { b ->
        val a = b.highlighted ?: return@mapNotNull null
        b.draw(eye, entityPose(a))?.let { b to it }
    }
