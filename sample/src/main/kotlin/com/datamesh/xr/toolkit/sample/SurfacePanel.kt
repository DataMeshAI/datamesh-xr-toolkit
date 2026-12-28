// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.xr.runtime.Session
import androidx.xr.scenecore.AnchorPlacement
import androidx.xr.scenecore.MovableComponent
import androidx.xr.scenecore.PlaneOrientation
import androidx.xr.scenecore.PlaneSemanticType
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.xrGlass

/**
 * A panel the wearer anchors to a real wall or table with Jetpack XR's own anchorable placement: SceneCore's
 * `MovableComponent.createAnchorable` with `AnchorPlacement.createForPlanes(orientations, semantics)`, the component
 * Compose for XR's `SubspaceModifier.anchorable` is built on. Grab the panel with the system's move gesture and drop it
 * near a wall or a table top; the system attaches it there.
 *
 * This is the platform path for panels on real surfaces (drag and drop). The toolkit's
 * [com.datamesh.xr.toolkit.solvers.TapToPlace] is for placing by aiming and confirming, with no drag (see the Place
 * button on the same page), and for 3D entities and custom-drawn content.
 *
 * Device mode only, so phones and the screenshot tests never create it. It appears once, right of the main panel under the readout (or
 * 1.2 m ahead of the head when there is no main panel to go by).
 */
@Composable
internal fun SurfacePanel(device: DeviceXr, head: Pose3?, belowTopM: Float = 0f) {
    var start by remember { mutableStateOf<Pose3?>(null) }
    if (start == null) start = device.mainPanel()?.let {
        SidePanels.pose(it, Side.RIGHT, SurfacePanelSize.first, SurfacePanelSize.second, belowTopM)
    } ?: head?.let { ahead(it, 1.2f, upM = -0.1f) }
    WorldPanel(device, start, SurfacePanelWidthDp, SurfacePanelHeightDp, SurfacePanelMetresPerDp, "surface-panel",
        toolkitInput = false, placeOnce = true,
        components = { session -> listOf(anchorable(session)) }) {
        XrThemeProvider(XrThemes.Mrtk3Style) {
            val theme = LocalXrTheme.current
            Column(Modifier.fillMaxSize().xrGlass(theme.colors.panel, theme.shapes.panel, theme.colors).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.surface_panel_title), style = XrType.Body, color = theme.colors.textHi)
                Text(stringResource(R.string.surface_panel_body), style = XrType.Meta, color = theme.colors.text)
            }
        }
    }
}

// tutorial:k3-planes begin
/** Walls and table tops only: the panel does not attach to the floor or the ceiling. */
private val SurfacePlacement: AnchorPlacement = AnchorPlacement.createForPlanes(
    setOf(PlaneOrientation.VERTICAL, PlaneOrientation.HORIZONTAL),
    setOf(PlaneSemanticType.WALL, PlaneSemanticType.TABLE),
)
// tutorial:k3-planes end

// tutorial:k3-anchorable begin
/** SceneCore's anchorable movable component: the system's move gesture drags the panel onto [SurfacePlacement]. */
private fun anchorable(session: Session): MovableComponent =
    MovableComponent.createAnchorable(session, setOf(SurfacePlacement))
// tutorial:k3-anchorable end

private const val SurfacePanelWidthDp = 360f
private const val SurfacePanelHeightDp = 200f
private const val SurfacePanelMetresPerDp = 0.001f

/** The surface panel's size, metres. */
internal val SurfacePanelSize: Pair<Float, Float> = SurfacePanelWidthDp * SurfacePanelMetresPerDp to SurfacePanelHeightDp * SurfacePanelMetresPerDp
