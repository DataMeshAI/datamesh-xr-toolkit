// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType

/** Slider dimensions, for apps that hit-test a slider's track themselves (poke, a far pointer). */
public object XrSliderDefaults {
    /**
     * How far the thumb's travel is inset from each end of the track. For a track laid out at `left..right`, pass
     * `left + ThumbInset` and `right - ThumbInset` to [XrSliderMath.valueAt].
     */
    public val ThumbInset: Dp = 12.dp

    /** The track's height: the touch target. The drawn line is thinner. */
    public val TrackHeight: Dp = XrTargetSize.Minimum
}

/** How far a left or right key moves a continuous slider, as a fraction of the range: a D-pad is coarse. */
internal const val SliderKeyStepFraction: Float = 0.05f

/**
 * A slider: [label] (and [valueText], when given) above a track with a thumb at [value]. Touch, the system pointer
 * (tap or drag) and TalkBack (`setProgress`) call [onValueChange] with a value snapped by [XrSliderMath]; [steps] is
 * the number of stops between the ends (0: continuous). [visual] (from poke or a far pointer) glows on the thumb; to
 * set the value by hand, map the fingertip or ray hit point with [XrSliderMath.valueAt] over the track's rectangle,
 * which [trackModifier] can register (for example with [xrPokeTarget]).
 *
 * Keyboard, D-pad and touchpad: the slider is a focus target (not when disabled), drawn with the toolkit's focus look
 * (the thumb's full hover glow and an accent outline around the track). Left and right move the value one stop
 * ([steps] > 0) or 5 % of the range (continuous), in the direction the key points (the track runs left to right in
 * every layout direction), and [onValueChangeFinished] is called when the key is released. Up and down are left to
 * the screen. Like the toolkit's buttons, it takes focus only outside touch mode.
 *
 * TalkBack: a slider named [label]; [valueText] is read as its state, otherwise the percentage.
 */
@Composable
public fun XrSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    valueText: String? = null,
    visual: PressVisual = PressVisual.IDLE,
    onValueChangeFinished: (() -> Unit)? = null,
    trackModifier: Modifier = Modifier,
) {
    val theme = LocalXrTheme.current
    val colors = theme.colors
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onValueChangeFinished)
    // Two flags: the tap detector's press is cancelled once the drag detector takes over.
    var pressed by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    // Whether the slider took the key down of the left or right press now held: only then is its key up the slider's.
    var keyStepping by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val focused = focusedOf(interaction, enabled)
    val inputMode = LocalInputModeManager.current
    val v = controlVisual(visual, interaction, enabled, pressed || dragging, focused)
    val glow = glowOf(v)
    val fraction = XrSliderMath.fractionOf(value, valueRange)
    val look = theme.controlLook(checked = true)

    Column(
        modifier.widthIn(min = 160.dp)
            .graphicsLayer { alpha = if (enabled) 1f else theme.button.disabledAlpha }
            .semantics(mergeDescendants = true) {
                progressBarRangeInfo = ProgressBarRangeInfo(XrSliderMath.snap(value, valueRange, steps), valueRange, steps)
                valueText?.let { stateDescription = it }
                if (enabled) setProgress { target -> change(XrSliderMath.snap(target, valueRange, steps)); finished?.invoke(); true }
                else disabled()
            }
            .onKeyEvent { e ->
                if (!enabled || (e.key != Key.DirectionLeft && e.key != Key.DirectionRight)) return@onKeyEvent false
                when (e.type) {
                    KeyEventType.KeyDown -> {
                        val stops = if (e.key == Key.DirectionRight) 1 else -1
                        change(XrSliderMath.stepBy(value, stops, valueRange, steps, SliderKeyStepFraction))
                        keyStepping = true
                        true
                    }
                    KeyEventType.KeyUp -> {
                        if (!keyStepping) return@onKeyEvent false
                        keyStepping = false
                        finished?.invoke()
                        true
                    }
                    else -> false
                }
            }
            // As a clickable: focusable by keys, never in touch mode.
            .focusProperties { canFocus = inputMode.inputMode != InputMode.Touch }
            .focusable(enabled, interaction),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = XrType.Body, color = colors.text, modifier = Modifier.weight(1f, fill = false))
            valueText?.let { Text(it, style = XrType.Meta, color = colors.meta) }
        }
        Box(
            trackModifier.fillMaxWidth().height(XrSliderDefaults.TrackHeight)
                .focusRing(focused, colors.accent, theme.button.ring, CornerSize(50))
                .pointerInput(enabled, valueRange, steps) {
                    if (!enabled) return@pointerInput
                    val inset = XrSliderDefaults.ThumbInset.toPx()
                    fun at(x: Float) = XrSliderMath.valueAt(x, inset, size.width - inset, valueRange, steps)
                    detectTapGestures(onPress = { pressed = true; tryAwaitRelease(); pressed = false },
                        onTap = { change(at(it.x)); finished?.invoke() })
                }
                .pointerInput(enabled, valueRange, steps) {
                    if (!enabled) return@pointerInput
                    val inset = XrSliderDefaults.ThumbInset.toPx()
                    fun at(x: Float) = XrSliderMath.valueAt(x, inset, size.width - inset, valueRange, steps)
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = true; change(at(it.x)) },
                        onDragEnd = { dragging = false; finished?.invoke() },
                        onDragCancel = { dragging = false },
                    ) { c, _ -> change(at(c.position.x)) }
                }
                .drawBehind {
                    val inset = XrSliderDefaults.ThumbInset.toPx()
                    val travel = size.width - 2 * inset
                    val cy = size.height / 2
                    val h = 4.dp.toPx()
                    val x = inset + travel * fraction
                    // Track: the faint off face with an outline; the filled part a dim accent with an accent edge.
                    drawRoundRect(colors.tonalFill, Offset(inset, cy - h / 2), Size(travel, h), CornerRadius(h / 2))
                    drawRoundRect(colors.meta.copy(alpha = 0.35f), Offset(inset, cy - h / 2), Size(travel, h), CornerRadius(h / 2), style = Stroke(1.dp.toPx()))
                    if (x > inset) drawRoundRect(look.mark.copy(alpha = 0.55f), Offset(inset, cy - h / 2), Size(x - inset, h), CornerRadius(h / 2))
                    if (steps in 1..40) for (i in 0..steps + 1) {
                        val sx = inset + travel * i / (steps + 1)
                        drawCircle(colors.meta.copy(alpha = 0.6f), 1.5.dp.toPx(), Offset(sx, cy + 9.dp.toPx()))
                    }
                    // Glow: the pressable button's halo and ring, around the thumb.
                    val r = 10.dp.toPx()
                    if (glow > 0f) {
                        drawCircle(colors.nearGlow.copy(alpha = colors.nearGlow.alpha * 0.35f * glow), r + 8.dp.toPx(), Offset(x, cy))
                        drawCircle(colors.nearGlow.copy(alpha = colors.nearGlow.alpha * glow), r + 5.dp.toPx(), Offset(x, cy),
                            style = Stroke(theme.button.ring.toPx() * (0.4f + 0.6f * glow)))
                    }
                    // Thumb: a dark disc with a luminous accent rim and a small bright core.
                    drawCircle(colors.panel.copy(alpha = 1f), r, Offset(x, cy))
                    drawCircle(look.fill, r, Offset(x, cy))
                    drawCircle(glowEdge(look.edge, colors.nearGlow, glow), r, Offset(x, cy), style = Stroke(2.dp.toPx()))
                    drawCircle(look.mark, if (depthOf(v) > 0f) 3.dp.toPx() else 4.dp.toPx(), Offset(x, cy))
                },
        )
    }
}

/**
 * [XrSlider] driven by an [InteractionState]: disabled while [InteractionState.disabled], and the thumb's glow drawn from
 * [InteractionState.toPressVisual]. The other parameters are as for the [PressVisual] form.
 */
@Composable
public fun XrSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    state: InteractionState,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    valueText: String? = null,
    onValueChangeFinished: (() -> Unit)? = null,
    trackModifier: Modifier = Modifier,
): Unit = XrSlider(label, value, onValueChange, modifier, valueRange, steps, !state.disabled, valueText, state.toPressVisual(),
    onValueChangeFinished, trackModifier)
