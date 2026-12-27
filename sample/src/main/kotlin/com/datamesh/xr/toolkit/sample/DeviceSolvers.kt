// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.solvers.CardPlacement
import com.datamesh.xr.toolkit.solvers.ConstantViewSize
import com.datamesh.xr.toolkit.solvers.DirectionalIndicator
import com.datamesh.xr.toolkit.solvers.IndicatorState
import com.datamesh.xr.toolkit.solvers.MagnetismOrientation
import com.datamesh.xr.toolkit.solvers.SurfaceMagnetism
import com.datamesh.xr.toolkit.solvers.SurfaceMagnetismConfig
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.XrDirectionalArrow
import com.datamesh.xr.toolkit.ui.xrGlass
import kotlin.math.tan

/** The label: its authored size is right at 1 m. */
private const val LabelWidthDp = 200f
private const val LabelHeightDp = 80f
private const val LabelMetresPerDp = ArPlacement.MmPerDpAt1m / 1000f

/** The arrow's own small panel, 1 m ahead of the eye at the view edge. */
private const val ArrowDp = 72f
private const val ArrowDistanceM = 1f

/**
 * Solvers on the device's head pose and planes: a label snaps onto the surface the gaze meets ([SurfaceMagnetism] on
 * the device's anchors, floating 1.5 m ahead when no plane is hit) and keeps its apparent size ([ConstantViewSize]).
 * Hold it, look away, and an arrow at the edge of view points back to it ([DirectionalIndicator]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DeviceSolvers(device: DeviceXr, modifier: Modifier = Modifier) {
    val anchors = device.anchors ?: return
    val res = LocalContext.current.resources
    val magnet = remember(anchors) {
        SurfaceMagnetism(anchors, SurfaceMagnetismConfig(orientation = MagnetismOrientation.AUTO, missDistanceM = 1.5f))
    }
    val size = remember { ConstantViewSize() }
    val indicator = remember { DirectionalIndicator() }
    var held by remember { mutableStateOf(false) }
    val holding by rememberUpdatedState(held)
    var label by remember { mutableStateOf<Pose3?>(null) }
    var scale by remember { mutableStateOf(1f) }
    var arrow by remember { mutableStateOf<IndicatorState?>(null) }
    var arrowPose by remember { mutableStateOf<Pose3?>(null) }
    var lines by remember { mutableStateOf(emptyList<String>()) }

    LaunchedEffect(device, magnet) {
        snapshotFlow { device.frame }.collect { f ->
            val head = f.head ?: return@collect
            if (!holding) label = magnet.update(Ray3.of(head.position, head.forward), f.timeMs)
            val at = label ?: return@collect
            scale = size.update(head.position, at.position, f.timeMs)
            val s = indicator.update(head, at.position)
            arrow = s
            arrowPose = if (!s.outOfView) null else {
                val c = indicator.config
                val x = s.x * ArrowDistanceM * tan(CardPlacement.rad(c.halfFovHorizontalDeg))
                val y = s.y * ArrowDistanceM * tan(CardPlacement.rad(c.halfFovVerticalDeg))
                Pose3(head.transformPoint(Vec3(x, y, -ArrowDistanceM)), head.rotation)
            }
            val surface = magnet.surface?.let { res.getString(R.string.solvers_device_surface,
                res.getString(if (it.normal.y > 0.8f) R.string.ro_floor else R.string.ro_wall), it.distance) }
                ?: res.getString(R.string.solvers_device_no_surface)
            lines = listOf(
                res.getString(R.string.solvers_device_label, at.position.distanceTo(head.position), scale),
                res.getString(R.string.ro_surface, surface),
                res.getString(R.string.ro_planes, device.planes.name.lowercase()),
                res.getString(R.string.solvers_device_arrow, s.offset.yaw, s.offset.pitch,
                    res.getString(if (s.outOfView) R.string.solvers_out_of_view else R.string.solvers_in_view)),
            )
        }
    }

    val colors = XrThemes.Additive.colors
    Column(modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.solvers_device_intro), style = XrType.Meta, color = colors.meta)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { held = !held }) {
                Text(stringResource(if (held) R.string.solvers_device_release else R.string.solvers_device_hold))
            }
        }
        Text(stringResource(R.string.device_readout), style = XrType.Meta, color = colors.meta)
        lines.forEach { Text(it, style = XrType.Body, color = colors.textHi) }
    }
    // The label's anchor point is its bottom centre, so on a floor or a table it stands on the surface.
    val standing = label?.compose(Pose3(Vec3(0f, LabelHeightDp * scale * LabelMetresPerDp / 2, 0f)))
    WorldPanel(device, standing, LabelWidthDp * scale, LabelHeightDp * scale, LabelMetresPerDp, "solver-label", toolkitInput = true) {
        XrThemeProvider(XrThemes.Mrtk3Style) {
            val theme = LocalXrTheme.current
            Box(Modifier.fillMaxSize().xrGlass(theme.colors.panel, RoundedCornerShape(16.dp), theme.colors), contentAlignment = Alignment.Center) {
                Text(stringResource(if (held) R.string.solvers_device_held else R.string.solvers_device_snapping),
                    style = XrType.Body, color = theme.colors.textHi, modifier = Modifier.padding(12.dp))
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).size(10.dp).background(theme.colors.accent, CircleShape))
            }
        }
    }
    val a = arrow
    WorldPanel(device, arrowPose, ArrowDp, ArrowDp, LabelMetresPerDp, "solver-arrow", toolkitInput = true) {
        XrThemeProvider(XrThemes.Mrtk3Style) {
            // The panel itself sits at the edge; the arrow is drawn at its centre, turned toward the label.
            if (a != null) XrDirectionalArrow(a.copy(x = 0f, y = 0f), Modifier.fillMaxSize(), size = 56.dp, fadeMs = 0)
        }
    }
}
