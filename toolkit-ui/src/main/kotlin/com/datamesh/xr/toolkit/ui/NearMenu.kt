// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.theme.LocalXrTheme

/**
 * A floating near menu (the MRTK3 near-menu pattern): the hand menu's grid of [PressableButton]s under a grab bar with
 * a pin glyph. The grid uses [HandMenuLayout]'s rectangles, shifted down by the grab bar: [GrabBarDp], or
 * [PinGrabBarDp] when the pin is a switch. [visuals] pairs with [commands] by index.
 *
 * With [onPinnedChange] set, the pin glyph is a switch: a ring while the menu follows the wearer, a filled disc while
 * it is [pinned]. Its touch target is an [XrTargetSize.Minimum] square in the panel's top-right corner (the glyph
 * stays small inside it): the grab bar grows to [PinGrabBarDp] so the target stays inside the panel and above the
 * buttons. TalkBack reads [pinLabel] with [pinnedState] or [followingState]; pass localised text
 * (the library ships no UI strings). Placing the menu is up to the caller: drive it with
 * `com.datamesh.xr.toolkit.solvers.NearMenuPlacement` and feed its `pinned` back here. Without [onPinnedChange] the
 * glyph is decorative, as before.
 *
 * @param commands the buttons, at most [HandMenuLayout.MaxButtons].
 * @param visuals each button's press visual, by index.
 * @param modifier the panel's modifier.
 * @param pinned whether the menu is pinned in place (true) or follows the wearer (false).
 * @param onPinnedChange called with the new value when the pin is toggled; null makes the glyph decorative.
 * @param pinLabel the pin switch's spoken label, for example "Pin menu".
 * @param pinnedState the spoken state while pinned, for example "Pinned".
 * @param followingState the spoken state while following, for example "Following".
 */
@Composable
public fun NearMenu(
    commands: List<XrCommand>,
    visuals: List<PressVisual>,
    modifier: Modifier = Modifier,
    pinned: Boolean = false,
    onPinnedChange: ((Boolean) -> Unit)? = null,
    pinLabel: String = "",
    pinnedState: String = "",
    followingState: String = "",
) {
    val theme = LocalXrTheme.current
    val shown = commands.take(HandMenuLayout.MaxButtons)
    val n = shown.size
    val w = HandMenuLayout.width(n)
    val bar = if (onPinnedChange != null) PinGrabBarDp else GrabBarDp
    Box(modifier.size(w.dp, (HandMenuLayout.height(n) + bar).dp)
        .xrGlass(theme.colors.backplate, theme.shapes.backplate, theme.colors)) {
        Row(Modifier.fillMaxWidth().height(bar.dp).padding(horizontal = HandMenuLayout.PaddingDp.dp),
            verticalAlignment = Alignment.Bottom) {
            Spacer(Modifier.size(PinGlyphDp.dp))
            Spacer(Modifier.weight(1f))
            Box(Modifier.padding(bottom = 2.dp).width(40.dp).height(5.dp).background(theme.colors.meta.copy(alpha = 0.7f), RoundedCornerShape(3.dp)))
            Spacer(Modifier.weight(1f))
            PinGlyph(pinned && onPinnedChange != null)
        }
        HandMenuLayout.buttons(n).forEachIndexed { i, r ->
            PressableButton(shown[i], visuals.getOrElse(i) { PressVisual.IDLE },
                Modifier.offset(r.left.dp, (r.top + bar).dp), size = r.width.dp)
        }
        if (onPinnedChange != null) {
            // The switch's touch target: a 48 dp square in the top-right corner. The glyph sits inside it, and its bottom
            // edge is the top of the button grid (PinGrabBarDp + padding = 48 dp), so it covers neither the panel's
            // outside nor a button.
            val target = XrTargetSize.Minimum.value
            val interaction = remember { MutableInteractionSource() }
            val focused = focusedOf(interaction, enabled = true)
            Box(Modifier.offset((w - target).dp, 0.dp).xrMinTargetSize()
                .focusRing(focused, theme.colors.accent, theme.button.ring, CornerSize(50))
                .toggleable(value = pinned, interactionSource = interaction, indication = LocalIndication.current, role = Role.Switch,
                    onValueChange = onPinnedChange)
                .semantics {
                    contentDescription = pinLabel
                    stateDescription = if (pinned) pinnedState else followingState
                })
        }
    }
}

/**
 * [NearMenu] driven by an [InteractionState] per command: [state] gives the state of the command at an index. A
 * disabled state disables its button and a heard state shows the heard ring. The other parameters are as for the
 * [PressVisual] form.
 */
@Composable
public fun NearMenu(
    commands: List<XrCommand>,
    state: (index: Int) -> InteractionState,
    modifier: Modifier = Modifier,
    pinned: Boolean = false,
    onPinnedChange: ((Boolean) -> Unit)? = null,
    pinLabel: String = "",
    pinnedState: String = "",
    followingState: String = "",
) {
    val states = commands.indices.map(state)
    NearMenu(commands.withStates(states), states.map { it.toPressVisual() }, modifier, pinned, onPinnedChange, pinLabel,
        pinnedState, followingState)
}

/** The pin glyph: a ring with a dot while following, a filled disc while pinned. */
@Composable
private fun PinGlyph(pinned: Boolean) {
    val meta = LocalXrTheme.current.colors.meta
    Box(Modifier.size(PinGlyphDp.dp).border(1.5.dp, meta, CircleShape).then(if (pinned) Modifier.background(meta, CircleShape) else Modifier),
        contentAlignment = Alignment.Center) {
        if (!pinned) Box(Modifier.size(4.dp).background(meta, CircleShape))
    }
}

/** The height of the near menu's grab bar above the grid, dp, when the pin glyph is decorative. */
public const val GrabBarDp: Float = 20f

/**
 * The height of the near menu's grab bar when the pin is a switch, dp: tall enough that, with the grid's top padding,
 * the pin's 48 dp touch target fits inside the panel above the buttons.
 */
public const val PinGrabBarDp: Float = 36f

private const val PinGlyphDp = 12f
