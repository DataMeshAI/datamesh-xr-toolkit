// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.industrial

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.render.XrUiData
import com.datamesh.xr.toolkit.render.XrUiDatum
import com.datamesh.xr.toolkit.render.XrUiHost
import com.datamesh.xr.toolkit.render.XrUiKitBinding
import com.datamesh.xr.toolkit.spec.XrUiKitNode
import com.datamesh.xr.toolkit.spec.XrUiLayout
import com.datamesh.xr.toolkit.spec.XrUiLevel
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrColors
import com.datamesh.xr.toolkit.theme.XrType
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * One point of a trend line: a time (the app's clock, milliseconds) and a value as the data source gives it.
 */
public class IndustrialPoint(public val timeMs: Long, public val value: Double) {
    init {
        require(value.isFinite()) { "a point's value must be finite" }
    }

    override fun equals(other: Any?): Boolean = other is IndustrialPoint && other.timeMs == timeMs && other.value == value

    override fun hashCode(): Int = timeMs.hashCode() * 31 + value.hashCode()

    override fun toString(): String = "($timeMs, $value)"
}

/**
 * A threshold line across a trend, at [value], with its [label] as the app formats it (for example `Alarm 90`).
 */
public class IndustrialThreshold(public val value: Double, public val label: String) {
    init {
        require(value.isFinite()) { "a threshold must be finite" }
    }
}

/**
 * What a trend shows, as the app's data source gives it: one or two lines of points in time order, and at most one
 * threshold line. Nothing is computed from it but where to draw: no fit, no average, no forecast.
 *
 * @property lines one or two lines; the first is the value the trend is about, drawn solid, the second dashed.
 * @property thresholds at most one threshold line, drawn dashed in the warning colour with its label.
 * @property description what TalkBack reads for the trend, as the app words it; without one it reads the current value.
 */
public class IndustrialTrend @JvmOverloads constructor(
    public val lines: List<List<IndustrialPoint>>,
    public val thresholds: List<IndustrialThreshold> = emptyList(),
    public val description: String? = null,
) {
    init {
        require(lines.size in 1..MAX_LINES) { "a trend has 1 or 2 lines, not ${lines.size}: more are not readable on glasses" }
        require(thresholds.size <= MAX_THRESHOLDS) { "a trend has at most $MAX_THRESHOLDS threshold line" }
        for (l in lines) require(l.zipWithNext().all { (a, b) -> a.timeMs <= b.timeMs }) { "a line's points are in time order" }
    }

    /** Limits. */
    public companion object {
        /** At most two lines. */
        public const val MAX_LINES: Int = 2

        /** At most one threshold line: a second label does not fit beside the current value in 56 dp. */
        public const val MAX_THRESHOLDS: Int = 1
    }
}

/**
 * Where the trends' points come from, by data ID (the trend's `bind`, without `data:`). The trend's current value is
 * the host's datum of the same ID ([XrUiData]), as text the app formatted. Safe to call from any thread.
 */
public interface IndustrialTrendData {
    /** True when the source knows [id]. */
    public fun has(id: String): Boolean

    /** The trend of [id] as it changes; null while there is none. Return the same flow for the same [id]. */
    public fun observe(id: String): StateFlow<IndustrialTrend?>

    /** Constants. */
    public companion object {
        /** No trends: a view with a trend is refused until the app gives a source. */
        @JvmField
        public val None: IndustrialTrendData = object : IndustrialTrendData {
            override fun has(id: String): Boolean = false
            override fun observe(id: String): StateFlow<IndustrialTrend?> = MutableStateFlow(null)
        }
    }
}

/** An [IndustrialTrendData] the app fills by hand: [set] a trend, and every view showing it redraws. */
public class MutableIndustrialTrendData : IndustrialTrendData {
    private val flows = ConcurrentHashMap<String, MutableStateFlow<IndustrialTrend?>>()
    private val known = ConcurrentHashMap.newKeySet<String>()

    override fun has(id: String): Boolean = id in known

    override fun observe(id: String): StateFlow<IndustrialTrend?> = flows.getOrPut(id) { MutableStateFlow(null) }

    /** Sets the trend of [id] (null clears it but keeps [id] known). */
    public fun set(id: String, trend: IndustrialTrend?) {
        known += id
        flows.getOrPut(id) { MutableStateFlow(null) }.value = trend
    }
}

/**
 * How a trend is drawn (pure, for tests): the points within the window, scaled into the plot, and the stroke width.
 */
internal object TrendGeometry {
    /** One dp, in arcminutes: a dp covers the same angle at any distance (0.868 mm at 1 m). */
    val ARCMIN_PER_DP: Double = XrUiLayout.DEG_PER_DP * 60.0

    /** The default stroke, dp: wider than the thinnest stroke any built-in profile allows. */
    const val DEFAULT_STROKE_DP: Float = 3f

    /** The stroke, dp: the default, or wider when the profile's thinnest stroke ([minStrokeArcmin]) needs it. */
    fun strokeDp(minStrokeArcmin: Double?): Float =
        max(DEFAULT_STROKE_DP.toDouble(), (minStrokeArcmin ?: 0.0) / ARCMIN_PER_DP).toFloat()

    /** The points of [line] within [windowMs] of the trend's last point ([endMs]); all of them without a window. */
    fun visible(line: List<IndustrialPoint>, windowMs: Long?, endMs: Long): List<IndustrialPoint> =
        if (windowMs == null) line else line.filter { it.timeMs >= endMs - windowMs }

    /** The value range to draw: every visible point and threshold, with a margin; a flat range gets one of its own. */
    fun range(lines: List<List<IndustrialPoint>>, thresholds: List<IndustrialThreshold>): ClosedFloatingPointRange<Double> {
        val values = lines.flatten().map { it.value } + thresholds.map { it.value }
        if (values.isEmpty()) return 0.0..1.0
        val lo = values.min()
        val hi = values.max()
        val pad = if (hi > lo) (hi - lo) * 0.12 else max(1.0, kotlin.math.abs(hi) * 0.05)
        return (lo - pad)..(hi + pad)
    }
}

/** An ISO-8601 duration of hours, minutes and seconds (`PT30M`, `PT1H30M`, `PT45S`), milliseconds; null if not one. */
internal fun isoDurationMs(s: String): Long? {
    val m = Regex("PT(?:(\\d{1,4})H)?(?:(\\d{1,4})M)?(?:(\\d{1,6})S)?").matchEntire(s) ?: return null
    if (m.groupValues.drop(1).all { it.isEmpty() }) return null
    val (h, min, sec) = m.groupValues.drop(1).map { it.toLongOrNull() ?: 0L }
    val ms = ((h * 60 + min) * 60 + sec) * 1000
    return if (ms > 0) ms else null
}

/** `industrial.trend` in one view: the points from the kit's trend data, the current value from the host's data. */
internal class TrendBinding(override val node: XrUiKitNode, private val host: XrUiHost, private val trends: IndustrialTrendData) : XrUiKitBinding {
    val dataId: String = (node.properties["bind"] as String).removePrefix("data:")
    val windowMs: Long? = (node.properties["window"] as? String)?.let(::isoDurationMs)

    @Composable
    override fun Content(modifier: Modifier) {
        val trend by trends.observe(dataId).collectAsState()
        val current by host.data.observe(dataId).collectAsState()
        IndustrialTrendChart(trend, current, windowMs, TrendGeometry.strokeDp(host.limits?.minStrokeArcmin), modifier)
    }
}

/**
 * A trend as the kit draws it, [IndustrialSizes.TREND_WIDTH] by [IndustrialSizes.TREND_HEIGHT] dp: the lines (the
 * second dashed), threshold lines (dashed, in the warning colour) and a dot at the current value, with the current
 * value's text and the thresholds' labels at the right. No grid, no axes, no cursor, no error band. Colours are the
 * theme's, which the Additive theme keeps bright on black. While [trend] is null nothing but the current value shows.
 */
@Composable
internal fun IndustrialTrendChart(trend: IndustrialTrend?, current: XrUiDatum?, windowMs: Long?, strokeDp: Float, modifier: Modifier = Modifier) {
    val colors = LocalXrTheme.current.colors
    val measurer = rememberTextMeasurer()
    val currentText = current?.text ?: "—"
    val described = trend?.description ?: currentText
    Canvas(
        modifier.size(IndustrialSizes.TREND_WIDTH.dp, IndustrialSizes.TREND_HEIGHT.dp).semantics { contentDescription = described },
    ) {
        drawTrend(trend, current, currentText, windowMs, strokeDp.dp, colors, measurer)
    }
}

private fun DrawScope.drawTrend(
    trend: IndustrialTrend?,
    current: XrUiDatum?,
    currentText: String,
    windowMs: Long?,
    stroke: Dp,
    colors: XrColors,
    measurer: TextMeasurer,
) {
    val labelW = LABEL_WIDTH.dp.toPx()
    val w = size.width - labelW
    val h = size.height
    val s = stroke.toPx()
    val inset = s * 1.5f
    val endMs = trend?.lines?.mapNotNull { it.lastOrNull()?.timeMs }?.maxOrNull() ?: 0L
    val lines = trend?.lines?.map { TrendGeometry.visible(it, windowMs, endMs) } ?: emptyList()
    val thresholds = trend?.thresholds ?: emptyList()
    val range = TrendGeometry.range(lines, thresholds)
    val startMs = lines.mapNotNull { it.firstOrNull()?.timeMs }.minOrNull() ?: 0L
    val spanMs = max(1L, endMs - startMs)
    fun x(t: Long) = inset + (w - 2 * inset) * ((t - startMs).toFloat() / spanMs)
    fun y(v: Double) = inset + (h - 2 * inset) * (1f - ((v - range.start) / (range.endInclusive - range.start)).toFloat())
    val meta = XrType.Meta
    val dash = PathEffect.dashPathEffect(floatArrayOf(s * 3f, s * 2f))
    for (t in thresholds) {
        val ty = y(t.value)
        drawLine(colors.warn, Offset(0f, ty), Offset(w, ty), strokeWidth = s, pathEffect = dash)
    }
    lines.forEachIndexed { i, line ->
        if (line.isEmpty()) return@forEachIndexed
        val color = if (i == 0) colors.accent else colors.pass
        val path = Path()
        line.forEachIndexed { k, p -> if (k == 0) path.moveTo(x(p.timeMs), y(p.value)) else path.lineTo(x(p.timeMs), y(p.value)) }
        if (line.size == 1) drawCircle(color, s, Offset(x(line[0].timeMs), y(line[0].value)))
        drawPath(path, color, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = if (i == 0) null else dash))
    }
    // The current value: a dot at the first line's last point, and its text at the right.
    val last = lines.firstOrNull()?.lastOrNull()
    val valueColor = levelColor(current?.level, colors)
    if (last != null) drawCircle(valueColor, s * 1.6f, Offset(x(last.timeMs), y(last.value)))
    val labels = ArrayList<Triple<String, Color, Float>>()
    labels += Triple(currentText, valueColor, last?.let { y(it.value) } ?: (h / 2))
    for (t in thresholds) labels += Triple(t.label, colors.warn, y(t.value))
    drawLabels(labels, w + LABEL_GAP.dp.toPx(), labelW - LABEL_GAP.dp.toPx(), measurer, TextStyle(fontSize = meta.fontSize, lineHeight = meta.lineHeight, fontWeight = meta.fontWeight))
}

/** Labels at the right, each centred on its line's height, moved apart so they never overlap and kept inside. */
private fun DrawScope.drawLabels(labels: List<Triple<String, Color, Float>>, left: Float, width: Float, measurer: TextMeasurer, style: TextStyle) {
    val laid = labels.map { (text, color, y) -> Triple(measurer.measure(text, style.copy(color = color), maxLines = 1, softWrap = false,
        constraints = androidx.compose.ui.unit.Constraints(maxWidth = max(1, width.toInt()))), color, y) }
        .sortedBy { it.third }
    var floor = 0f
    val tops = FloatArray(laid.size)
    for ((i, l) in laid.withIndex()) {
        val hgt = l.first.size.height
        tops[i] = maxOf(floor, l.third - hgt / 2f).coerceAtMost(size.height - hgt)
        floor = tops[i] + hgt
    }
    // Pushed past the bottom: move the stack up as one.
    val over = floor - size.height
    for ((i, l) in laid.withIndex()) drawText(l.first, topLeft = Offset(left, max(0f, tops[i] - max(0f, over))))
}

private fun levelColor(level: XrUiLevel?, colors: XrColors): Color = when (level) {
    XrUiLevel.WARNING -> colors.warn
    XrUiLevel.ALARM -> colors.fail
    else -> colors.textHi
}

private const val LABEL_WIDTH = 64f
private const val LABEL_GAP = 6f
