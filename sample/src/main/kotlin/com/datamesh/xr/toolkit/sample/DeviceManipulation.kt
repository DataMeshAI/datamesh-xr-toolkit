// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.solvers.manipulation.AppBarPlacement
import com.datamesh.xr.toolkit.solvers.manipulation.BoundsControl
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationConstraints
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationPhase
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationState
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationTransform
import com.datamesh.xr.toolkit.solvers.manipulation.ObjectManipulator
import com.datamesh.xr.toolkit.solvers.manipulation.ObjectManipulatorConfig
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.XrAppBar
import com.datamesh.xr.toolkit.ui.XrAppBarLayout
import com.datamesh.xr.toolkit.ui.feedback.XrAnnouncerHost
import com.datamesh.xr.toolkit.ui.feedback.rememberXrAnnouncer
import com.datamesh.xr.toolkit.ui.xrGlass
import java.util.Locale

/**
 * The manipulated card: its face in dp, inside a margin that holds the handles. It starts at arm's reach beside the
 * main panel, about 19 cm wide (some 18 degrees), big enough to pinch directly or to hit with the hand ray.
 */
private const val ObjWidthDp = 320f
private const val ObjHeightDp = 200f
private const val ObjMarginDp = 16f
private val ObjMetresPerDp = ArPlacement.mmPerDp(0.6f) / 1000f

/** How far from the eye the card starts: arm's reach, for a direct pinch. */
private const val ObjDistanceM = 0.6f
private val AppBarMpd = ArPlacement.mmPerDp(0.6f) / 1000f

/**
 * Object manipulation on real hands: a card beside the main panel, grabbed with the hand ray and a pinch (or a pinch at it), moved
 * and turned with one hand and scaled with two ([ObjectManipulator], kept upright). The app bar under it (a panel that
 * takes the system's pointer) shows the corner and side handles of a [BoundsControl].
 */
@Composable
internal fun DeviceManipulation(device: DeviceXr, modifier: Modifier = Modifier) {
    val res = LocalContext.current.resources
    val manipulator = remember {
        ObjectManipulator(ManipulationTransform(), Vec3(ObjWidthDp / 2 * ObjMetresPerDp, ObjHeightDp / 2 * ObjMetresPerDp, 0.01f),
            ObjectManipulatorConfig(constraints = ManipulationConstraints(keepUpright = true))).also { it.bounds = BoundsControl() }
    }
    var placed by remember { mutableStateOf(false) }
    // Where the card was placed from; until it is first grabbed it goes back beside the main panel when that moves.
    var placedBeside by remember { mutableStateOf<MainPanel?>(null) }
    var grabbed by remember { mutableStateOf(false) }
    var adjusting by remember { mutableStateOf(false) }
    var state by remember { mutableStateOf<ManipulationState?>(null) }
    var lines by remember { mutableStateOf(emptyList<String>()) }
    var hudPose by remember { mutableStateOf<Pose3?>(null) }
    val log = remember { ReadoutLog("manipulation") }
    // TalkBack: grab and release are announced; the card entity has a description (docs/accessibility.md).
    val announcer = rememberXrAnnouncer()

    LaunchedEffect(device) {
        snapshotFlow { device.frame }.collect { f ->
            val head = f.head
            val main = device.mainPanel()
            if (head != null && (!placed || (!grabbed && main != null && main.movedFrom(placedBeside)))) {
                placedBeside = main
                // At arm's reach beside the main panel as the wearer sees it (with room under it for the app bar); in the
                // slot when the head pose is not in front of the main panel; ahead of the eye only without a main panel.
                val w = (ObjWidthDp + 2 * ObjMarginDp) * ObjMetresPerDp; val h = (ObjHeightDp + 2 * ObjMarginDp) * ObjMetresPerDp
                val at = main?.let { m ->
                    SidePanels.near(m, head.position, Side.RIGHT, w, h * 1.5f, ObjDistanceM)?.let { p -> Pose3(p.position + Vec3(0f, h * 0.25f, 0f), p.rotation) }
                        ?: SidePanels.pose(m, Side.RIGHT, w, h)
                } ?: ahead(head, ObjDistanceM, upM = -0.25f)
                manipulator.transform = ManipulationTransform(at)
                placed = true
            }
            manipulator.bounds?.visible = adjusting
            val s = manipulator.update(f)
            state = s
            if (s.started) grabbed = true
            if (s.started) announcer.announce(res.getString(R.string.a11y_manip_grabbed))
            if (s.ended) announcer.announce(res.getString(R.string.a11y_manip_released))
            hudPose = hudPose(main, Side.LEFT)
            val p = s.transform.pose.position
            val eye = head?.position
            lines = handLines(res, f) + res.getString(R.string.ro_manip, s.phase.name.lowercase(Locale.ROOT), s.transform.scale,
                String.format(Locale.ROOT, "(%.2f, %.2f, %.2f)", p.x, p.y, p.z)) +
                res.getString(R.string.ro_manip_aim, eye?.let { String.format(Locale.ROOT, "%.2f m", it.distanceTo(p)) } ?: "–",
                    s.hovered.joinToString { sideName(res, it) }.ifEmpty { res.getString(R.string.ro_none) },
                    s.rayHits.keys.joinToString { sideName(res, it) }.ifEmpty { res.getString(R.string.ro_none) })
            log.maybeLog(f.timeMs, lines)
        }
    }

    DevicePage(device, modifier, stringResource(R.string.device_manip_intro), lines, hudPose) {
        OutlinedButton(onClick = { placed = false; grabbed = false; manipulator.release() }) { Text(stringResource(R.string.device_recentre)) }
        XrAnnouncerHost(announcer)
    }
    val s = state ?: return
    val scale = s.transform.scale
    val wDp = ObjWidthDp + 2 * ObjMarginDp; val hDp = ObjHeightDp + 2 * ObjMarginDp
    val card = WorldPanel(device, s.transform.pose.takeIf { placed }, wDp, hDp, ObjMetresPerDp * scale, "manipulated", toolkitInput = true) {
        XrThemeProvider(XrThemes.Mrtk3Style) {
            val theme = LocalXrTheme.current
            val held = s.phase != ManipulationPhase.IDLE
            Box(Modifier.size(wDp.dp, hDp.dp)) {
                Box(Modifier.padding(ObjMarginDp.dp).size(ObjWidthDp.dp, ObjHeightDp.dp)
                    .xrGlass(theme.colors.panel, theme.shapes.panel, theme.colors)
                    .then(if (held || s.hovered.isNotEmpty()) Modifier.border(3.dp, if (held) Color(0xFFFFC857) else theme.colors.nearGlow, theme.shapes.panel) else Modifier),
                    contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.device_manip_card), style = XrType.Body, color = theme.colors.textHi)
                }
                // The system draws no ray for toolkit targets, so a dot marks where each hand's ray meets the card.
                s.rayHits.values.forEach { hit ->
                    val local = s.transform.pose.inverseTransformPoint(hit)
                    val x = wDp / 2 + local.x / (ObjMetresPerDp * scale); val y = hDp / 2 - local.y / (ObjMetresPerDp * scale)
                    val r = if (held) 6f else 9f
                    Box(Modifier.offset((x - r).dp, (y - r).dp).size((2 * r).dp).background(Color.White.copy(alpha = if (held) 1f else 0.7f), CircleShape))
                }
                if (adjusting) {
                    // The flat box's corner handles meet at the card's corners and its vertical-edge handles at its sides.
                    val spots = listOf(0f to 0f, 1f to 0f, 0f to 1f, 1f to 1f, 0f to 0.5f, 1f to 0.5f)
                    spots.forEachIndexed { i, (u, v) ->
                        val x = ObjMarginDp + u * ObjWidthDp; val y = ObjMarginDp + v * ObjHeightDp
                        Box(Modifier.offset((x - 8).dp, (y - 8).dp).size(16.dp)
                            .background(Color.White, if (i < 4) RectangleShape else CircleShape))
                    }
                }
            }
        }
    }
    val cardDescription = stringResource(R.string.a11y_manip_card)
    // Set once per entity and text, not every frame: SceneCore keeps an accessibility view per entity.
    LaunchedEffect(card, cardDescription) { card?.let { runCatching { it.contentDescription = cardDescription } } }
    val barPose = AppBarPlacement.pose(s.bounds, device.frame.head?.position ?: HeadPose.DEFAULT.position)
    val count = XrAppBarLayout.count(removable = false)
    WorldPanel(device, barPose.takeIf { placed }, XrAppBarLayout.widthDp(count), XrAppBarLayout.heightDp, AppBarMpd, "app-bar", toolkitInput = false) {
        XrThemeProvider(XrThemes.Mrtk3Style) {
            XrAppBar(adjusting, { adjusting = it }, stringResource(R.string.manip_adjust), stringResource(R.string.manip_done),
                adjustIcon = Icons.Filled.Edit, doneIcon = Icons.Filled.Check)
        }
    }
}
