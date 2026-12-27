// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandShape
import com.datamesh.xr.toolkit.input.HandShapeModel
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.PinchDragStick
import com.datamesh.xr.toolkit.input.PinchDragStickConfig
import com.datamesh.xr.toolkit.input.PinchRecognizer
import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.input.StickState
import com.datamesh.xr.toolkit.interaction.HoldState
import com.datamesh.xr.toolkit.interaction.HoldToConfirm
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.interaction.Interactor
import com.datamesh.xr.toolkit.interaction.InteractorKind
import com.datamesh.xr.toolkit.interaction.toInteractionState
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.PressableButton
import com.datamesh.xr.toolkit.ui.XrDwellRing
import com.datamesh.xr.toolkit.ui.xrGlass
import java.util.Locale

/** The length of the self-playing script, milliseconds. */
private const val StickLoopMs = 8_000L

/** Where the scripted right hand's palm rests (ActivitySpace, metres). */
private val StickPalm = Vec3(0.12f, 1.10f, -0.35f)

/** A value over the loop: linear between keyframes ([ms] to value), held before the first and after the last. */
private fun keyed(t: Long, vararg keys: Pair<Long, Float>): Float {
    if (t <= keys.first().first) return keys.first().second
    for (k in 1 until keys.size) {
        val (t1, v1) = keys[k]
        if (t <= t1) { val (t0, v0) = keys[k - 1]; return v0 + (v1 - v0) * (t - t0) / (t1 - t0) }
    }
    return keys.last().second
}

/**
 * The scripted right hand [t] ms into the loop, and whether it is at the hold button. First it pinches and drags the
 * stick right, up and left and back; then, at the button, it holds a pinch past [HoldToConfirm]'s 600 ms (it fires),
 * and later lets go of a second pinch halfway (it cancels).
 */
internal fun stickScript(t: Long): Pair<HandFrame, Boolean> {
    val x = keyed(t, 700L to 0f, 1500L to 0.05f, 2300L to 0.04f, 3100L to -0.05f, 3700L to 0f)
    val y = keyed(t, 1500L to 0f, 2300L to 0.04f, 3100L to 0.01f, 3700L to 0f)
    val pinch = keyed(t, 500L to 0f, 700L to 0.9f, 3800L to 0.9f, 4000L to 0f, 4400L to 0f, 4600L to 0.9f, 5600L to 0.9f,
        5800L to 0f, 6400L to 0f, 6600L to 0.9f, 6900L to 0.9f, 7100L to 0f)
    val palm = Pose3(StickPalm + Vec3(x, y, 0f))
    val hand = HandFrame(HandSide.RIGHT, true, HandShapeModel.joints(HandSide.RIGHT, palm, HandShape.AIMING.copy(pinch = pinch)))
    return hand to (t in 4200L until 7600L)
}

/**
 * Pinch-drag stick and hold to confirm, played by a scripted hand:
 *  - [PinchDragStick]: the pinch sets the anchor (the centre dot), the drag moves the stick (the bright dot) inside its
 *    range (the outer ring, `travelM`), with a dead zone (the inner ring). The axes are shown below.
 *  - [HoldToConfirm]: a danger button that runs only after a 0.6 s hold. Its progress is the button's
 *    [InteractionState.selectedness] (the face fills while held) and an [XrDwellRing]; letting go early cancels.
 *
 * @param onConfirm called when the hold fires (the screenshot test counts it).
 */
@Composable
fun StickDemo(modifier: Modifier = Modifier, onConfirm: () -> Unit = {}) {
    val stick = remember { PinchDragStick(PinchDragStickConfig(crossConeY = 0.3f, crossConeX = 0.45f)) }
    val pinch = remember { PinchRecognizer() }
    val hold = remember { HoldToConfirm() }
    var state by remember { mutableStateOf(StickState(false, null, Vec3.ZERO, Vec3.ZERO)) }
    var holdState by remember { mutableStateOf(HoldState(0f, false)) }
    var atButton by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    var confirmed by remember { mutableIntStateOf(0) }

    LaunchedEffect(stick) {
        var start = -1L
        while (true) {
            withFrameMillis { ms ->
                if (start < 0) start = ms
                val (hand, button) = stickScript((ms - start) % StickLoopMs)
                atButton = button
                // The stick reads the hand only away from the button; the button presses with the same hand's pinch.
                state = stick.update(if (button) null else hand, ms)
                pressed = pinch.update(hand) && button
                holdState = hold.update(pressed, ms)
                if (holdState.fired) { confirmed++; onConfirm() }
            }
        }
    }

    val confirmCommand = XrCommand(stringResource(R.string.stick_hold_label), Icons.Rounded.Warning, CommandStyle.DANGER) {}
    val hand = Interactor(InteractorKind.POKE, HandSide.RIGHT)
    val buttonState = when {
        pressed -> PressVisual(PressPhase.PRESSED, 1f, 0f).toInteractionState(hand).copy(selectedness = holdState.progress)
        atButton -> PressVisual(PressPhase.NEAR, 1f, 0f).toInteractionState(hand)
        else -> InteractionState.IDLE
    }
    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.stick_intro), style = XrType.Meta, color = XrThemes.Additive.colors.meta)
        XrThemeProvider(XrThemes.Mrtk3Style) {
            val theme = LocalXrTheme.current
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.xrGlass(theme.colors.panel, theme.shapes.panel, theme.colors).padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StickView(state, stick.config, Modifier.size(200.dp))
                    Text(stringResource(R.string.stick_axes, fmt(state.axes.x), fmt(state.axes.y)), style = XrType.Body, color = theme.colors.textHi)
                }
                Column(Modifier.xrGlass(theme.colors.panel, theme.shapes.panel, theme.colors).padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(140.dp), contentAlignment = Alignment.Center) {
                        PressableButton(confirmCommand, buttonState)
                        if (holdState.progress > 0f) XrDwellRing(holdState.progress, size = 128.dp)
                    }
                    Text(stringResource(R.string.stick_confirmed, confirmed), style = XrType.Body, color = theme.colors.textHi)
                }
            }
        }
    }
}

private fun fmt(v: Float) = String.format(Locale.ROOT, "%+.2f", v)

/** The stick seen from the user: range ring, dead zone, anchor (centre) and the stick's position (x right, y up). */
@Composable
private fun StickView(state: StickState, config: PinchDragStickConfig, modifier: Modifier) {
    val colors = LocalXrTheme.current.colors
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = size.minDimension / 2 - 6.dp.toPx()
        drawCircle(colors.edge, r, c, style = Stroke(2.dp.toPx()))
        drawCircle(colors.edgeLow, r * config.deadZoneM / config.travelM, c, style = Stroke(1.dp.toPx()))
        drawLine(colors.hairline, Offset(c.x - r, c.y), Offset(c.x + r, c.y))
        drawLine(colors.hairline, Offset(c.x, c.y - r), Offset(c.x, c.y + r))
        if (!state.active) return@Canvas
        drawCircle(colors.meta, 4.dp.toPx(), c)
        val scale = r / config.travelM
        val p = Offset((state.offset.x * scale).coerceIn(-r, r), (-state.offset.y * scale).coerceIn(-r, r))
        drawLine(colors.accent, c, c + p, strokeWidth = 2.dp.toPx())
        drawCircle(colors.accent, 10.dp.toPx(), c + p)
        // The axes as a second marker: where the stick's output points (each axis -1..1 on the ring).
        drawCircle(colors.textHi, 4.dp.toPx(), c + Offset(state.axes.x * r, -state.axes.y * r))
    }
}
