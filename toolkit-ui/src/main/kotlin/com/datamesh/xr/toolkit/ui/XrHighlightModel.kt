// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.xr.runtime.Session
import androidx.xr.runtime.math.Pose
import androidx.xr.runtime.math.Quaternion
import androidx.xr.runtime.math.Vector3
import androidx.xr.scenecore.Entity
import androidx.xr.scenecore.GltfModel
import androidx.xr.scenecore.GltfModelEntity
import androidx.xr.scenecore.scene
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.EntityHighlight
import com.datamesh.xr.toolkit.solvers.HighlightFrame
import com.datamesh.xr.toolkit.solvers.HighlightStyle
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The line of a highlight at [frame] as a glTF binary (pure): flat bands along the frame's rounded rectangle, in the
 * frame's plane with the frame's centre at the origin, so a glTF model entity put at [HighlightFrame.pose] draws it.
 * A model takes no system pointer (unlike a panel, which takes it wherever it is, drawn or not), so the outline never
 * catches a ray meant for a card in front of it. Draw it with [XrHighlightModels]; draw the captions, if any, on small
 * panels of their own ([xrHighlightCaptions]).
 *
 * The line is [strokeDeg] wide as seen from the eye (a glow's line twice that, with two wider, fainter bands under it),
 * its corners [cornerDeg], and it is dashed for an approximate fix, as [XrEntityHighlight] draws it. Unlit and
 * double-sided, in [color] (for example the theme's accent, or its failure colour for an entity in alarm).
 *
 * The overlay only shows roughly where the entity is: it is no measurement and makes no precision claim.
 *
 * @return the glb, or null when there is nothing to draw (a lost fix, the `NONE` style, an empty frame).
 */
public fun xrHighlightGlb(
    highlight: EntityHighlight,
    frame: HighlightFrame,
    color: Color,
    strokeDeg: Float = DefaultStrokeDeg,
    cornerDeg: Float = DefaultCornerDeg,
): ByteArray? = GlbWriter.write(highlightParts(highlight, frame, color, strokeDeg, cornerDeg))

/**
 * A highlight's caption on a panel of its own ([xrHighlightCaptions]): put a panel at [pose], [widthM] x [heightM],
 * and fill it with [XrHighlightCaptionContent]. The panel takes the pointer, but it is only as large as its text.
 *
 * @property text the caption.
 * @property pose the panel's centre and rotation: the frame's, moved up or down.
 * @property widthM the panel's width, metres (the caption's estimated width and its padding).
 * @property heightM the panel's height, metres.
 * @property textM the text's size on the panel, metres.
 * @property below whether it is the caption below the line (the approximate one) rather than the one above.
 */
public class XrHighlightCaption internal constructor(
    public val text: String,
    public val pose: Pose3,
    public val widthM: Float,
    public val heightM: Float,
    public val textM: Float,
    public val below: Boolean,
) {
    override fun equals(other: Any?): Boolean = other is XrHighlightCaption && text == other.text && pose == other.pose &&
        widthM == other.widthM && heightM == other.heightM && textM == other.textM && below == other.below

    override fun hashCode(): Int = ((((text.hashCode() * 31 + pose.hashCode()) * 31 + widthM.hashCode()) * 31 + heightM.hashCode()) * 31 +
        textM.hashCode()) * 31 + below.hashCode()

    override fun toString(): String = "XrHighlightCaption(text=$text, pose=$pose, widthM=$widthM, heightM=$heightM, textM=$textM, below=$below)"
}

/**
 * The captions of [highlight] on [panel] (pure), each on a small panel of its own: [approximateCaption] below the
 * line while the fix is approximate, and [topCaption] above it if given. They go where the panel overlay draws them:
 * inside the frame when it holds them, outside it when it is small as seen from the eye ([XrHighlightPanel.captionsOutside]),
 * their text [captionDeg] tall. Pass the values [panel] was made with ([xrHighlightPanel]).
 */
public fun xrHighlightCaptions(
    panel: XrHighlightPanel,
    highlight: EntityHighlight,
    approximateCaption: String = "Approximate position",
    topCaption: String? = null,
    strokeDeg: Float = DefaultStrokeDeg,
    captionDeg: Float = DefaultCaptionDeg,
): List<XrHighlightCaption> {
    if (!highlight.visible) return emptyList()
    val frame = panel.frame
    val g = HighlightGeometry(frame, highlight, strokeDeg, captionDeg)
    val up = frame.pose.rotation.rotate(Vec3.UP)
    fun caption(text: String, below: Boolean): XrHighlightCaption {
        val lines = g.captionLines(text)
        val w = min(g.captionLineWidthM(text), panel.widthM)
        val h = g.captionBoxM(lines)
        val fromCentre = if (panel.captionsOutside) frame.heightM / 2 + g.gapM + g.haloM + h / 2 else frame.heightM / 2 - g.gapM - g.lineM - h / 2
        val at = frame.pose.position + up * (if (below) -fromCentre else fromCentre)
        return XrHighlightCaption(text, Pose3(at, frame.pose.rotation), w, h, g.captionM, below)
    }
    return listOfNotNull(
        if (highlight.captioned) caption(approximateCaption, below = true) else null,
        topCaption?.let { caption(it, below = false) },
    )
}

/**
 * Fills a caption's panel ([XrHighlightCaption]): its text on the theme's panel colour, at the caption's size in
 * metres whatever the panel's pixel density. Read by TalkBack as [contentDescription] if given, else as its text.
 */
@Composable
public fun XrHighlightCaptionContent(caption: XrHighlightCaption, modifier: Modifier = Modifier, contentDescription: String? = null) {
    val colors = LocalXrTheme.current.colors
    var widthPx by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val pxPerM = if (caption.widthM > 0f) widthPx / caption.widthM else 0f
    val sp = (caption.textM * pxPerM / density.fontScale / density.density).coerceAtLeast(0.1f)
    val described = if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
    Box(
        modifier.fillMaxSize().then(described).onSizeChanged { widthPx = it.width.toFloat() }
            .background(colors.panel, RoundedCornerShape(with(density) { (caption.heightM * pxPerM / 4).toDp() })),
        contentAlignment = Alignment.Center,
    ) {
        if (pxPerM > 0f) {
            Text(
                caption.text, style = XrType.Meta.copy(fontSize = sp.sp, lineHeight = (sp * 1.2f).sp), color = colors.textHi,
                maxLines = 2, textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Draws highlights as glTF models in [session]'s scene ([xrHighlightGlb]): models take no system pointer, so an
 * outline never catches a ray meant for a card in front of it. One model entity per key (an entity ID, say) is shown
 * at a time; each distinct glb is made into a model once and kept, so switching back to an earlier look (the alarm
 * colour and back, a glow and back) is immediate. Main thread only; [close] when done.
 *
 * @param session the SceneCore session.
 * @param parent the entity the models are put under, or null for the activity space.
 */
public class XrHighlightModels(private val session: Session, private val parent: Entity? = null) : AutoCloseable {
    private class Made(val model: GltfModel, val entity: GltfModelEntity)

    private val made = HashMap<String, LinkedHashMap<Int, Made>>()
    private val shown = HashMap<String, Made>()

    /**
     * Shows [glb] (from [xrHighlightGlb]) at [pose] (the frame's) for [key], hiding what [key] showed before; with a
     * null [glb], hides it. Suspends while a new glb is made into a model. Returns false when the model could not be made.
     */
    public suspend fun show(key: String, glb: ByteArray?, pose: Pose3): Boolean {
        if (glb == null) { hide(key); return true }
        val id = glb.contentHashCode() * 31 + glb.size
        val forKey = made.getOrPut(key) { LinkedHashMap() }
        val m = forKey[id] ?: runCatching {
            val model = load(glb, "xrtk-highlight-$key-${Integer.toHexString(id)}")
            val e = GltfModelEntity.create(session, model, pose.toRuntime(), parent ?: session.scene.activitySpace)
            e.setEnabled(false)
            Made(model, e)
        }.onFailure { Log.w(TAG, "highlight model for $key not made", it) }.getOrNull()?.also {
            forKey[id] = it
            trim(key, forKey)
        } ?: return false
        val before = shown[key]
        if (before != null && before !== m) runCatching { before.entity.setEnabled(false) }
        runCatching {
            m.entity.setPose(pose.toRuntime())
            m.entity.setEnabled(true)
        }.onFailure { Log.w(TAG, "highlight model for $key not shown", it) }
        shown[key] = m
        return true
    }

    /**
     * [glb] as a model: written to a file in the app's cache and loaded through the public `GltfModel.create(session,
     * Uri)`. If that fails (SceneCore 1.0.1 documents only URLs and asset paths for it, and its `Path` overload refuses
     * absolute paths), loaded from the bytes through the restricted `GltfModel.create(session, bytes, key)`, which
     * loaded and drew a model made at run time on an XREAL Aura. The route that worked is logged once.
     */
    private suspend fun load(glb: ByteArray, name: String): GltfModel {
        if (!fileFailed) {
            val file = runCatching {
                withContext(Dispatchers.IO) {
                    File(File(session.context.cacheDir, CacheDir).apply { mkdirs() }, "$name.glb").apply { writeBytes(glb) }
                }
            }.getOrNull()
            if (file != null) {
                val model = runCatching { GltfModel.create(session, Uri.fromFile(file)) }
                    .onFailure { Log.w(TAG, "highlight model not loaded from ${file.name}; loading from its bytes instead", it) }
                    .getOrNull()
                if (model != null) {
                    if (!logged) { Log.i(TAG, "highlight models load from a file in the cache (public GltfModel.create(session, Uri))"); logged = true }
                    return model
                }
                fileFailed = true
            }
        }
        if (!logged) { Log.i(TAG, "highlight models load from bytes (restricted GltfModel.create(session, bytes, key))"); logged = true }
        return createFromBytes(glb, name)
    }

    @SuppressLint("RestrictedApi")
    private suspend fun createFromBytes(glb: ByteArray, name: String): GltfModel = GltfModel.create(session, glb, name)

    private var fileFailed = false
    private var logged = false

    /** Hides what [key] shows. */
    public fun hide(key: String) {
        shown.remove(key)?.let { runCatching { it.entity.setEnabled(false) } }
    }

    /** Hides and releases every model. */
    override fun close() {
        for (forKey in made.values) for (m in forKey.values) release(m)
        made.clear()
        shown.clear()
    }

    /** Keeps the last [KeptPerKey] looks of [key] made, releasing older ones not shown. */
    private fun trim(key: String, forKey: LinkedHashMap<Int, Made>) {
        while (forKey.size > KeptPerKey) {
            val oldest = forKey.entries.firstOrNull { it.value !== shown[key] } ?: return
            forKey.remove(oldest.key)
            release(oldest.value)
        }
    }

    /** `Entity.dispose` is restricted in SceneCore 1.0.1, but the only way to release an entity. */
    @SuppressLint("RestrictedApi")
    private fun release(m: Made) {
        runCatching { m.entity.setEnabled(false) }
        runCatching { m.entity.dispose() }
        runCatching { m.model.close() }
    }
}

private const val TAG = "XrToolkitHighlight"

/** The folder in the app's cache the highlight models are written to before they are loaded. */
private const val CacheDir = "xrtk-highlights"

/** The looks of one key [XrHighlightModels] keeps made. */
private const val KeptPerKey = 8

private fun Pose3.toRuntime(): Pose =
    Pose(Vector3(position.x, position.y, position.z), Quaternion(rotation.x, rotation.y, rotation.z, rotation.w))

/** The bands of a highlight's line (pure): for a glow, the two faint ones under it first. Empty when nothing is drawn. */
internal fun highlightParts(highlight: EntityHighlight, frame: HighlightFrame, color: Color, strokeDeg: Float, cornerDeg: Float): List<GlbWriter.Part> {
    if (!highlight.visible || frame.widthM <= 0f || frame.heightM <= 0f) return emptyList()
    val g = HighlightGeometry(frame, highlight, strokeDeg, DefaultCaptionDeg)
    val path = roundedRect(frame.widthM, frame.heightM, min(frame.sizeForAngleM(cornerDeg), min(frame.widthM, frame.heightM) / 2))
    val dashes = if (highlight.dashed) g.dashM(frame.sizeForAngleM(strokeDeg)) else null
    val lin = color.convert(ColorSpaces.LinearSrgb)
    val layers = if (highlight.style == HighlightStyle.GLOW) {
        listOf(g.glowM to 0.12f, (g.lineM + (g.glowM - g.lineM) / 2f) to 0.25f, g.lineM to 1f)
    } else listOf(g.lineM to 1f)
    return layers.mapIndexed { i, (width, alpha) ->
        val (pos, idx) = ribbon(path, width / 2f, i * LayerStepM, dashes)
        GlbWriter.Part(pos, idx, lin.red, lin.green, lin.blue, alpha * color.alpha)
    }
}

/** The layers of a glow this far apart toward the eye, metres, so they never fight for the same depth. */
internal const val LayerStepM: Float = 0.002f

/** A rounded rectangle [w] x [h] about the origin, corners of radius [r], as a closed polyline (x, y pairs), anticlockwise. */
internal fun roundedRect(w: Float, h: Float, r: Float): List<Pair<Float, Float>> {
    val pts = ArrayList<Pair<Float, Float>>()
    val hw = w / 2
    val hh = h / 2
    val steps = if (r > 0f) CornerSteps else 0
    // Corners anticlockwise from the bottom right; each arc a quarter turn about its centre.
    val centres = listOf(Pair(hw - r, -hh + r), Pair(hw - r, hh - r), Pair(-hw + r, hh - r), Pair(-hw + r, -hh + r))
    for ((c, centre) in centres.withIndex()) {
        val start = -PI / 2 + c * PI / 2
        if (steps == 0) {
            pts += centre
        } else for (s in 0..steps) {
            val a = start + (PI / 2) * s / steps
            pts += Pair(centre.first + r * cos(a).toFloat(), centre.second + r * sin(a).toFloat())
        }
    }
    return pts
}

private const val CornerSteps = 8

/**
 * A band [halfWidth] either side of the closed [path], at depth [z]: solid, or dashed with ([dashes]) on and off
 * lengths. Returns positions (x, y, z) and triangle indices.
 */
internal fun ribbon(path: List<Pair<Float, Float>>, halfWidth: Float, z: Float, dashes: Pair<Float, Float>?): Pair<FloatArray, IntArray> {
    val n = path.size
    // Segment lengths and the total, the path closed.
    val seg = FloatArray(n) { i ->
        val a = path[i]; val b = path[(i + 1) % n]
        kotlin.math.hypot(b.first - a.first, b.second - a.second)
    }
    val total = seg.sum()
    val pos = ArrayList<Float>()
    val idx = ArrayList<Int>()
    if (total <= 0f) return FloatArray(0) to IntArray(0)
    // The outward normal of segment i (the path runs anticlockwise).
    fun normal(i: Int): Pair<Float, Float> {
        val a = path[i]; val b = path[(i + 1) % n]
        val l = seg[i].takeIf { it > 0f } ?: 1f
        return Pair((b.second - a.second) / l, -(b.first - a.first) / l)
    }
    // The offset at vertex i, mitred between the segments before and after it.
    fun miter(i: Int): Pair<Float, Float> {
        val p = normal((i - 1 + n) % n); val q = normal(i)
        var mx = p.first + q.first; var my = p.second + q.second
        val ml = kotlin.math.hypot(mx, my)
        if (ml < 1e-6f) return Pair(q.first * halfWidth, q.second * halfWidth)
        mx /= ml; my /= ml
        val k = halfWidth / max(0.2f, mx * q.first + my * q.second)
        return Pair(mx * k, my * k)
    }
    fun emit(points: List<Triple<Float, Float, Pair<Float, Float>>>) {
        if (points.size < 2) return
        val base = pos.size / 3
        for ((x, y, o) in points) {
            pos += listOf(x - o.first, y - o.second, z, x + o.first, y + o.second, z)
        }
        for (k in 0 until points.size - 1) {
            val a = base + 2 * k
            // Inner a, outer a+1; next inner a+2, outer a+3: anticlockwise seen from +z.
            idx += listOf(a, a + 2, a + 1, a + 1, a + 2, a + 3)
        }
    }
    // A point at arc length s along the path, with its offset: a vertex's mitre, or the segment's normal between.
    val starts = FloatArray(n)
    for (i in 1 until n) starts[i] = starts[i - 1] + seg[i - 1]
    fun at(s: Float): Triple<Float, Float, Pair<Float, Float>> {
        val u = ((s % total) + total) % total
        val i = starts.indexOfLast { it <= u }.coerceAtLeast(0)
        val t = if (seg[i] > 0f) (u - starts[i]) / seg[i] else 0f
        val a = path[i]; val b = path[(i + 1) % n]
        val nrm = normal(i)
        return Triple(a.first + (b.first - a.first) * t, a.second + (b.second - a.second) * t, Pair(nrm.first * halfWidth, nrm.second * halfWidth))
    }
    fun span(s0: Float, s1: Float) {
        val pts = ArrayList<Triple<Float, Float, Pair<Float, Float>>>()
        pts += at(s0)
        // The vertices strictly inside (s0, s1), over the path's end if need be.
        var lap = 0f
        while (lap < s1) {
            for (i in 0 until n) {
                val s = starts[i] + lap
                if (s > s0 && s < s1) pts += Triple(path[i].first, path[i].second, miter(i))
            }
            lap += total
        }
        pts += at(s1)
        emit(pts)
    }
    if (dashes == null) {
        // Closed: every vertex mitred, the last joined to the first.
        val pts = (0..n).map { i -> val v = i % n; Triple(path[v].first, path[v].second, miter(v)) }
        emit(pts)
    } else {
        val (on, off) = dashes
        val period = on + off
        if (on <= 0f || period <= 0f) return FloatArray(0) to IntArray(0)
        // Whole periods round the path, stretched a little so the dashes meet evenly where the path closes.
        val count = max(1, (total / period).toInt())
        val k = total / (count * period)
        for (d in 0 until count) span(d * period * k, (d * period + on) * k)
    }
    return pos.toFloatArray() to idx.toIntArray()
}
