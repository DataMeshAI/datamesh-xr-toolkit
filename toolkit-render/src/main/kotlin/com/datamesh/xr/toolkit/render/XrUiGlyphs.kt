// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * The glyph of each icon name of the format (`XrUiIcons.names`): Material icons where the core set has one, and
 * simple line drawings made here for the rest. An unknown name (from a newer minor version) has none.
 */
internal object XrUiGlyphs {
    fun of(name: String): ImageVector? = when (name) {
        "add" -> Icons.Rounded.Add
        "remove" -> remove
        "close" -> Icons.Rounded.Close
        "check" -> Icons.Rounded.Check
        "back" -> Icons.AutoMirrored.Rounded.ArrowBack
        "forward" -> Icons.AutoMirrored.Rounded.ArrowForward
        "up" -> Icons.Rounded.KeyboardArrowUp
        "down" -> Icons.Rounded.KeyboardArrowDown
        "refresh" -> Icons.Rounded.Refresh
        "search" -> Icons.Rounded.Search
        "settings" -> Icons.Rounded.Settings
        "info" -> Icons.Rounded.Info
        "help" -> help
        "warning" -> Icons.Rounded.Warning
        "error" -> error
        "success" -> Icons.Rounded.CheckCircle
        "home" -> Icons.Rounded.Home
        "menu" -> Icons.Rounded.Menu
        "more" -> Icons.Rounded.MoreVert
        "play" -> Icons.Rounded.PlayArrow
        "pause" -> pause
        "stop" -> stop
        "mic" -> mic
        "mic-off" -> micOff
        "volume" -> volume
        "mute" -> mute
        "visible" -> visible
        "hidden" -> hidden
        "lock" -> Icons.Rounded.Lock
        "unlock" -> unlock
        "location" -> Icons.Rounded.LocationOn
        "flag" -> flag
        "time" -> time
        "history" -> history
        "list" -> Icons.AutoMirrored.Rounded.List
        "note" -> note
        "send" -> Icons.AutoMirrored.Rounded.Send
        "save" -> save
        "edit" -> Icons.Rounded.Edit
        "delete" -> Icons.Rounded.Delete
        else -> null
    }

    private val remove by lazy { lines("remove") { moveTo(5f, 12f); horizontalLineTo(19f) } }
    private val help by lazy {
        lines("help", dot = 12f to 17f) {
            circle(12f, 12f, 9f)
            moveTo(9.6f, 9.6f); arcToRelative(2.5f, 2.5f, 0f, true, true, 3.6f, 2.2f)
            curveTo(12.4f, 12.2f, 12f, 12.7f, 12f, 13.6f)
        }
    }
    private val error by lazy { lines("error", dot = 12f to 16.5f) { circle(12f, 12f, 9f); moveTo(12f, 7.5f); verticalLineTo(13f) } }
    private val pause by lazy { lines("pause", width = 2.6f) { moveTo(9f, 6f); verticalLineTo(18f); moveTo(15f, 6f); verticalLineTo(18f) } }
    private val stop by lazy { filled("stop") { moveTo(7f, 7f); horizontalLineTo(17f); verticalLineTo(17f); horizontalLineTo(7f); close() } }
    private val mic by lazy { lines("mic") { micShape() } }
    private val micOff by lazy { lines("mic-off") { micShape(); moveTo(5f, 4f); lineTo(19f, 20f) } }
    private val volume by lazy {
        lines("volume") {
            speaker()
            moveTo(15.5f, 9f); arcToRelative(4f, 4f, 0f, false, true, 0f, 6f)
            moveTo(18f, 6.5f); arcToRelative(7.5f, 7.5f, 0f, false, true, 0f, 11f)
        }
    }
    private val mute by lazy { lines("mute") { speaker(); moveTo(16f, 9.5f); lineTo(21f, 14.5f); moveTo(21f, 9.5f); lineTo(16f, 14.5f) } }
    private val visible by lazy { lines("visible") { eye() } }
    private val hidden by lazy { lines("hidden") { eye(); moveTo(4f, 4f); lineTo(20f, 20f) } }
    private val unlock by lazy {
        lines("unlock") {
            moveTo(6f, 11f); horizontalLineTo(18f); verticalLineTo(20f); horizontalLineTo(6f); close()
            moveTo(8.5f, 11f); verticalLineTo(7.5f); arcToRelative(3.5f, 3.5f, 0f, false, true, 6.8f, -1.2f)
        }
    }
    private val flag by lazy {
        lines("flag") {
            moveTo(6f, 21f); verticalLineTo(4f)
            moveTo(6f, 4.5f); horizontalLineTo(17f); lineTo(15f, 8.5f); lineTo(17f, 12.5f); horizontalLineTo(6f)
        }
    }
    private val time by lazy { lines("time") { circle(12f, 12f, 9f); moveTo(12f, 7f); verticalLineTo(12f); lineTo(15.5f, 14f) } }
    private val history by lazy {
        lines("history") {
            moveTo(4.5f, 12f); arcToRelative(7.5f, 7.5f, 0f, true, false, 2.2f, -5.3f)
            moveTo(4f, 4.5f); verticalLineTo(8f); horizontalLineTo(7.5f)
            moveTo(12f, 8f); verticalLineTo(12f); lineTo(14.5f, 14f)
        }
    }
    private val note by lazy {
        lines("note") {
            moveTo(6f, 3.5f); horizontalLineTo(14f); lineTo(18f, 7.5f); verticalLineTo(20.5f); horizontalLineTo(6f); close()
            moveTo(14f, 3.5f); verticalLineTo(7.5f); horizontalLineTo(18f)
            moveTo(9f, 12f); horizontalLineTo(15f); moveTo(9f, 15.5f); horizontalLineTo(15f)
        }
    }
    private val save by lazy {
        lines("save") {
            moveTo(5f, 4f); horizontalLineTo(16f); lineTo(20f, 8f); verticalLineTo(20f); horizontalLineTo(5f); close()
            moveTo(8f, 4f); verticalLineTo(9f); horizontalLineTo(15f); verticalLineTo(4f)
            moveTo(8f, 20f); verticalLineTo(14f); horizontalLineTo(16f); verticalLineTo(20f)
        }
    }

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcToRelative(r, r, 0f, true, false, 2 * r, 0f)
        arcToRelative(r, r, 0f, true, false, -2 * r, 0f)
    }

    private fun PathBuilder.micShape() {
        moveTo(9f, 6f); arcToRelative(3f, 3f, 0f, false, true, 6f, 0f); verticalLineTo(11f)
        arcToRelative(3f, 3f, 0f, false, true, -6f, 0f); close()
        moveTo(6f, 11f); arcToRelative(6f, 6f, 0f, false, false, 12f, 0f)
        moveTo(12f, 17f); verticalLineTo(20f); moveTo(9f, 20f); horizontalLineTo(15f)
    }

    private fun PathBuilder.speaker() {
        moveTo(4f, 9.5f); horizontalLineTo(7.5f); lineTo(12f, 6f); verticalLineTo(18f); lineTo(7.5f, 14.5f); horizontalLineTo(4f); close()
    }

    private fun PathBuilder.eye() {
        moveTo(2.5f, 12f)
        curveTo(5f, 7f, 9f, 5f, 12f, 5f); curveTo(15f, 5f, 19f, 7f, 21.5f, 12f)
        curveTo(19f, 17f, 15f, 19f, 12f, 19f); curveTo(9f, 19f, 5f, 17f, 2.5f, 12f); close()
        circle(12f, 12f, 3f)
    }

    /** A 24 x 24 line drawing (2 dp round strokes), with an optional filled [dot] (centre). Tinted like any icon. */
    private fun lines(name: String, width: Float = 2f, dot: Pair<Float, Float>? = null, draw: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder("XrUi.$name", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = width, strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round, pathBuilder = draw)
            if (dot != null) path(fill = SolidColor(Color.Black)) { circle(dot.first, dot.second, 1.3f) }
        }.build()

    private fun filled(name: String, draw: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder("XrUi.$name", 24.dp, 24.dp, 24f, 24f).apply { path(fill = SolidColor(Color.Black), pathBuilder = draw) }.build()
}
