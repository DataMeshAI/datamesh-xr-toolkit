// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.focused
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandBar
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.interaction.HoldToConfirm
import com.datamesh.xr.toolkit.spec.XrUiButton
import com.datamesh.xr.toolkit.spec.XrUiCard
import com.datamesh.xr.toolkit.spec.XrUiColumn
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiDivider
import com.datamesh.xr.toolkit.spec.XrUiHint
import com.datamesh.xr.toolkit.spec.XrUiIcon
import com.datamesh.xr.toolkit.spec.XrUiKitNode
import com.datamesh.xr.toolkit.spec.XrUiLevel
import com.datamesh.xr.toolkit.spec.XrUiLayout
import com.datamesh.xr.toolkit.spec.XrUiList
import com.datamesh.xr.toolkit.spec.XrUiNode
import com.datamesh.xr.toolkit.spec.XrUiRow
import com.datamesh.xr.toolkit.spec.XrUiSlot
import com.datamesh.xr.toolkit.spec.XrUiStatus
import com.datamesh.xr.toolkit.spec.XrUiText
import com.datamesh.xr.toolkit.spec.XrUiTextRole
import com.datamesh.xr.toolkit.spec.XrUiToggle
import com.datamesh.xr.toolkit.spec.XrUiValue
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrColors
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.DockButton
import com.datamesh.xr.toolkit.ui.XrSlate
import com.datamesh.xr.toolkit.ui.XrSwitch
import com.datamesh.xr.toolkit.ui.feedback.XrSayItHint

/*
 * The renderer: a fixed table from node type to toolkit-ui component (card: XrSlate, button: DockButton, toggle:
 * XrSwitch, hint: XrSayItHint, text: the theme's text styles). Nothing is loaded or looked up by name, and text is
 * always plain. A kit node is drawn by its kit's binding when an installed kit draws it ([XrUiKitRenderer]); otherwise
 * it shows its fallback, and the host has refused any description with such a node that has none.
 */

/**
 * Draws [host]'s current view: every card, in document order, one above the other, each as wide as [modifier] allows
 * (give it a width, for example 420 dp). Draws nothing while no view is shown. For one slot at a time (each in its
 * own panel), use the overload that takes a slot.
 */
@Composable
public fun XrUiHostContent(host: XrUiHost, modifier: Modifier = Modifier): Unit = Cards(host, null, modifier)

/**
 * Draws the cards of [host]'s current view that go in [slot], for an app that puts each slot in its own place (a
 * panel below the line of sight for [XrUiSlot.BELOW], the hand menu's panel for [XrUiSlot.HAND], and so on; see
 * docs/render.md). Draws nothing when the view has no card there ([XrUiHost.slots]).
 */
@Composable
public fun XrUiHostContent(host: XrUiHost, slot: XrUiSlot, modifier: Modifier = Modifier): Unit = Cards(host, slot, modifier)

@Composable
private fun Cards(host: XrUiHost, slot: XrUiSlot?, modifier: Modifier) {
    val view = host.current ?: return
    if (view.cards.none { slot == null || it.slot == slot }) return
    // A new view starts fresh: no hold, focus or scroll carries over from the last one.
    key(view) {
        val fade = fadeIn(host)
        val kept = host.keptCards
        Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            for ((i, card) in view.cards.withIndex()) {
                if (slot != null && card.slot != slot) continue
                val keeps = kept.getOrElse(i) { false }
                XrSlate(Modifier.fillMaxWidth().faded(fade, keeps).semantics { isTraversalGroup = true }) {
                    for (child in card.children) Node(host, child, Modifier)
                }
            }
        }
    }
}

/**
 * The fade-in of the view just shown (call it inside `key(view)`): 0 to 1 over the transition's `fadeMs`, or null when
 * the view does not fade in (the first view, [XrUiViewTransition.None] or a `fadeMs` of 0).
 */
@Composable
internal fun fadeIn(host: XrUiHost): Animatable<Float, AnimationVector1D>? {
    val ms = host.transition.config.fadeMs
    val fades = remember { host.fadesIn && ms > 0 }
    if (!fades) return null
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(ms.toInt(), easing = LinearEasing)) }
    return a
}

/**
 * Draws at [fade]'s opacity, unless there is no fade or the card [keeps] its place from the last view. While it fades
 * in, pointer input inside it is consumed before its controls see it: nothing is pressed before it can be seen.
 */
internal fun Modifier.faded(fade: Animatable<Float, AnimationVector1D>?, keeps: Boolean): Modifier =
    if (fade == null || keeps) this else graphicsLayer { alpha = fade.value }.pointerInput(fade) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (fade.value < 1f) event.changes.forEach { it.consume() }
            }
        }
    }

/** Draws card [index] of [view] alone, for a panel of its own ([XrUiSpatialPanels]). */
@Composable
internal fun XrUiCardContent(host: XrUiHost, view: RenderView, index: Int, modifier: Modifier = Modifier, keeps: Boolean = false) {
    val card = view.cards.getOrNull(index) ?: return
    key(view) {
        val fade = fadeIn(host)
        XrSlate(modifier.fillMaxWidth().faded(fade, keeps).semantics { isTraversalGroup = true }) {
            for (child in card.children) Node(host, child, Modifier)
        }
    }
}

@Composable
private fun Node(host: XrUiHost, node: XrUiNode, modifier: Modifier) {
    when (node) {
        is XrUiText -> TextNode(host, node, modifier)
        is XrUiValue -> ValueNode(host, node, modifier)
        is XrUiStatus -> StatusNode(host, node, modifier)
        is XrUiIcon -> IconNode(node, modifier)
        is XrUiButton -> ButtonNode(host, node, modifier)
        is XrUiToggle -> ToggleNode(host, node, modifier)
        is XrUiList -> Column(modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) { for (item in node.children) Node(host, item, Modifier) }
        is XrUiHint -> XrSayItHint(resolved(host, node.text), modifier)
        is XrUiDivider -> Box(modifier.fillMaxWidth().height(1.dp).background(LocalXrTheme.current.colors.hairline))
        is XrUiRow -> Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            var prev: XrUiNode? = null
            for (child in node.children) {
                // Controls share the row's width evenly; other nodes take what they need. Neighbours that both hold
                // a control are 12 dp apart (the layout estimate's target gap, which V-TGT-002 checks), others 8 dp.
                val shown = (if (child is XrUiKitNode && host.current?.bindings?.get(child) == null) child.fallback else child) ?: continue
                val control = shown is XrUiButton || shown is XrUiToggle
                if (prev != null) Spacer(Modifier.width(if (holdsTarget(host, shown) && holdsTarget(host, prev)) 12.dp else 8.dp))
                // A button's registered name takes its own width beside it: the faces still share the rest evenly.
                val name = (shown as? XrUiButton)?.let { host.nameOf(it) }
                if (name != null) {
                    ButtonFace(host, shown as XrUiButton, Modifier.weight(1f))
                    ActionName(name, readWithButton = host.accessibilityConfirm != null)
                } else {
                    Node(host, child, if (control) Modifier.weight(1f) else Modifier)
                }
                prev = shown
            }
        }
        is XrUiColumn -> Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) { for (child in node.children) Node(host, child, Modifier) }
        is XrUiKitNode -> {
            val binding = host.current?.bindings?.get(node)
            if (binding != null) binding.Content(modifier) else node.fallback?.let { Node(host, it, modifier) }
        }
        // Cards do not nest (the parser refuses it); draw the content if one ever does.
        is XrUiCard -> Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) { for (child in node.children) Node(host, child, Modifier) }
    }
}

@Composable
private fun TextNode(host: XrUiHost, node: XrUiText, modifier: Modifier) {
    val colors = LocalXrTheme.current.colors
    val text = resolved(host, node.text)
    when (node.role) {
        XrUiTextRole.TITLE -> Text(text, modifier.semantics { heading() }, style = XrType.Title, color = colors.textHi)
        XrUiTextRole.BODY -> Text(text, modifier, style = XrType.Body, color = colors.text)
        XrUiTextRole.CAPTION -> Text(text, modifier, style = XrType.Meta, color = colors.meta)
    }
}

@Composable
private fun ValueNode(host: XrUiHost, node: XrUiValue, modifier: Modifier) {
    val colors = LocalXrTheme.current.colors
    val datum by host.data.observe(node.dataId).collectAsState()
    val d = datum
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(node.label, style = XrType.Meta, color = colors.meta)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (d != null && d.level != XrUiLevel.NORMAL) LevelMark(d.level, 12.dp)
            Text(d?.text ?: MISSING, style = XrType.Title, color = if (d == null) colors.faint else levelColor(d.level, colors, colors.textHi))
            if (d != null && node.unit != null) Text(node.unit!!, style = XrType.Body, color = colors.meta)
        }
    }
}

@Composable
private fun StatusNode(host: XrUiHost, node: XrUiStatus, modifier: Modifier) {
    val colors = LocalXrTheme.current.colors
    Row(modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LevelMark(node.level, 12.dp)
        Text(resolved(host, node.text), style = XrType.Body, color = if (node.level == XrUiLevel.NORMAL) colors.text else colors.textHi)
    }
}

@Composable
private fun IconNode(node: XrUiIcon, modifier: Modifier) {
    val glyph = XrUiGlyphs.of(node.name) ?: return
    Icon(glyph, contentDescription = node.label, tint = LocalXrTheme.current.colors.meta, modifier = modifier.size(24.dp))
}

/**
 * A button: its face, and for one that needs a confirmation the registered name of its action beside it ([ActionName]).
 * In a row the face takes the control's share of the width and the name its own width ([Node]).
 */
@Composable
private fun ButtonNode(host: XrUiHost, node: XrUiButton, modifier: Modifier) {
    val name = host.nameOf(node)
    if (name == null) {
        ButtonFace(host, node, modifier)
        return
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ButtonFace(host, node, Modifier.weight(1f))
        ActionName(name, readWithButton = host.accessibilityConfirm != null)
    }
}

@Composable
private fun ButtonFace(host: XrUiHost, node: XrUiButton, modifier: Modifier) {
    val confirm = host.confirmationOf(node)
    val icon = node.icon?.let(XrUiGlyphs::of)
    // A button armed by TalkBack or voice is drawn heard until its second step.
    val heard = host.heard == node.label || host.pending?.button === node
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = if (constraints.hasBoundedWidth) maxWidth else CommandBar.buttonWidth().dp
        val lines = if (CommandBar.em(node.label) * CommandBar.LabelSp * 1.04f <= width.value - 2 * CommandBar.LabelInset) 1 else 2
        val height = (CommandBar.ButtonHeight + (lines - 1) * CommandBar.LabelLineHeight).dp
        if (confirm == null || confirm == XrUiConfirm.NONE) {
            TapButton(host, node, icon, enabled = confirm != null, heard = heard, width = width, height = height)
        } else {
            Column {
                // Room for the hold bar under an icon and its label.
                HoldButton(host, node, icon, heard, width, if (icon != null) height + 12.dp else height)
                ConfirmPrompt(host, node)
            }
        }
    }
}

/**
 * A button that runs on a tap. A pointer's tap is decided here, not by the button's own click, so that a press may
 * slip a little off the button ([XrUiHost.pressSlopDeg], [pressWithSlop]) and still tap it, once; the button's own
 * click then ignores that press. A key or TalkBack click still runs it through the button's click.
 */
@Composable
private fun TapButton(host: XrUiHost, node: XrUiButton, icon: androidx.compose.ui.graphics.vector.ImageVector?, enabled: Boolean, heard: Boolean, width: Dp, height: Dp) {
    // True from a pointer's down until after its release, so the button's click for that same press does nothing.
    var pointerPress by remember { mutableStateOf(false) }
    val usable by rememberUpdatedState(enabled)
    Box(Modifier.pressWithSlop(host, unconsumedDown = true, onDown = { pointerPress = true }, onCancel = {}) { kept ->
        pointerPress = false
        if (kept && usable) host.tap(node)
    }.marginTarget(host) {
        // A press that went down in the card panel's margin, nearest this button: a tap like any other.
        if (!usable) null else object : MarginTargets.Press {
            override fun up(kept: Boolean) { if (kept && usable) host.tap(node) }
        }
    }) {
        DockButton(node.label, icon, CommandStyle.TONAL, enabled = enabled, heard = heard, width = width, height = height) {
            if (!pointerPress) host.tap(node)
        }
    }
}

/**
 * Watches a press on the control without taking it, so the control below still draws it. A press that goes down on
 * the control counts as on it while the pointer stays within its bounds plus [XrUiHost.pressSlopDeg] (a dp is an
 * angle, [XrUiLayout.DEG_PER_DP]). Moving beyond that, or a drag that something else takes (a scrolling list, a card
 * fading in), cancels it until the pointer is lifted: [onCancel] once, then [onUp] with `kept` false. [onUp] gets
 * `kept` true only for a press that was never cancelled. With [unconsumedDown], a down already consumed (by a card
 * fading in) is ignored, as the button's own click ignores it. Allocates nothing per move beyond Compose's events.
 */
private fun Modifier.pressWithSlop(host: XrUiHost, unconsumedDown: Boolean, onDown: () -> Unit, onCancel: () -> Unit, onUp: (kept: Boolean) -> Unit): Modifier =
    pointerInput(host) {
        awaitPointerEventScope {
            while (true) {
                val changes = awaitPointerEvent(PointerEventPass.Initial).changes
                var first: androidx.compose.ui.input.pointer.PointerInputChange? = null
                for (i in changes.indices) if (changes[i].changedToDownIgnoreConsumed()) { first = changes[i]; break }
                if (first == null || (unconsumedDown && first.isConsumed)) continue
                val id = first.id
                onDown()
                var kept = true
                while (true) {
                    // The release, before anything takes it: a release that arrives consumed is a cancellation (the
                    // control went away under the pointer, or its card is fading in), never a tap.
                    val early = awaitPointerEvent(PointerEventPass.Initial).changes
                    var u: androidx.compose.ui.input.pointer.PointerInputChange? = null
                    for (i in early.indices) if (early[i].id == id) { u = early[i]; break }
                    if (u == null) { onUp(false); break }
                    val released = !u.pressed
                    val clean = released && !u.isConsumed
                    // The same event after the controls' own handling: a list that scrolls has consumed the move, and
                    // the button's own click has seen the release (so it knows this press was a pointer's).
                    val moved = awaitPointerEvent(PointerEventPass.Final).changes
                    if (released) { onUp(kept && clean); break }
                    var c: androidx.compose.ui.input.pointer.PointerInputChange? = null
                    for (i in moved.indices) if (moved[i].id == id) { c = moved[i]; break }
                    if (c == null || !kept) continue
                    val slop = (host.pressSlopDeg / XrUiLayout.DEG_PER_DP).toFloat().dp.toPx()
                    val p = c.position
                    val off = p.x < -slop || p.y < -slop || p.x > size.width + slop || p.y > size.height + slop
                    val taken = c.isConsumed && c.previousPressed && c.position != c.previousPosition
                    if (off || taken) { kept = false; onCancel() }
                }
            }
        }
    }

/**
 * A button for an action that needs a confirmation: it runs only after being held for [HoldToConfirm]'s time, once per
 * press, with a bar along its bottom that fills while held (always drawn, so the button reads as hold to confirm). A
 * pointer that moves beyond the button's bounds plus [XrUiHost.pressSlopDeg], or a drag that a scrolling list takes,
 * cancels the hold until it is lifted ([pressWithSlop]). The confirm key held
 * while the button has focus holds it the same way; releasing it, any other key, focus or the window's focus moving
 * away cancels. With the app's words, TalkBack's custom actions and voice arm it for a second step (see
 * [XrUiAccessibilityConfirm], [XrUiVoiceConfirm]); the prompt for that step is shown under it. A click, a key press or
 * a voice phrase alone does nothing.
 */
@Composable
private fun HoldButton(host: XrUiHost, node: XrUiButton, icon: androidx.compose.ui.graphics.vector.ImageVector?, heard: Boolean, width: Dp, height: Dp) {
    val theme = LocalXrTheme.current
    var pointerHeld by remember { mutableStateOf(false) }
    var keyHeld by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    val hold = remember { HoldToConfirm() }
    val window = LocalWindowInfo.current
    // Read live in the frame loop, so a release, a focus change or the window losing focus stops the hold that frame.
    fun keyDown() = keyHeld && focused && window.isWindowFocused
    LaunchedEffect(window) { snapshotFlow { window.isWindowFocused }.collect { if (!it) keyHeld = false } }
    val pressed = pointerHeld || keyDown()
    LaunchedEffect(pressed) {
        if (!pressed) { hold.reset(); progress = 0f; return@LaunchedEffect }
        while (true) withFrameMillis { t ->
            val byPointer = pointerHeld
            val s = hold.update(pressed = byPointer || keyDown(), timeMs = t)
            progress = s.progress
            if (s.fired) host.held(node, if (byPointer) XrConfirmInput.POINTER_HOLD else XrConfirmInput.KEY_HOLD)
        }
    }
    val pending = host.pending?.takeIf { it.button === node }
    val words = host.accessibilityConfirm
    val name = host.nameOf(node)
    Box(
        Modifier
            .onFocusChanged { focused = it.hasFocus; if (!it.hasFocus) keyHeld = false }
            // Watches the keys without taking them, so the button below still draws its pressed look.
            .onPreviewKeyEvent { e ->
                if (e.key in ConfirmKeys) {
                    when (e.type) {
                        // Only a new press starts a hold: a key still down from an earlier view repeats, and is ignored.
                        KeyEventType.KeyDown -> if (e.nativeKeyEvent.repeatCount == 0) keyHeld = true
                        KeyEventType.KeyUp -> keyHeld = false
                    }
                } else if (e.type == KeyEventType.KeyDown) {
                    keyHeld = false
                }
                false
            }
            .then(if (words == null) Modifier else Modifier.clearAndSetSemantics {
                // The button's own semantics, plus TalkBack's two steps as custom actions. A double tap (a click) does
                // what the button's click does: nothing. TalkBack reads the registered name with the label, as the
                // button's state, so what the wearer confirms is said with the button, not only as the text beside it.
                // (Without TalkBack's words the button keeps its own semantics and TalkBack reads the name beside it.)
                role = Role.Button
                text = AnnotatedString(node.label)
                if (name != null) stateDescription = name
                this.focused = focused
                onClick { true }
                customActions = if (pending != null && pending.input == XrConfirmInput.ACCESSIBILITY) {
                    val token = pending.token
                    listOf(
                        CustomAccessibilityAction(words.confirm(host.confirmName(node))) { host.confirmPending(XrConfirmInput.ACCESSIBILITY, token) },
                        CustomAccessibilityAction(words.cancel) { host.cancelConfirmation(); true },
                    )
                } else {
                    listOf(CustomAccessibilityAction(words.arm(host.confirmName(node))) { host.arm(node, XrConfirmInput.ACCESSIBILITY) })
                }
            })
            // Held while the pointer stays on the button or within the slop around it; moving beyond, or a drag that
            // the list it is in takes, cancels the hold until the pointer is lifted.
            .pressWithSlop(host, unconsumedDown = false, onDown = { pointerHeld = true }, onCancel = { pointerHeld = false }) { pointerHeld = false }
            // A press that went down in the card panel's margin, nearest this button: held like any other, for the
            // whole hold.
            .marginTarget(host) {
                pointerHeld = true
                object : MarginTargets.Press {
                    override fun up(kept: Boolean) { pointerHeld = false }
                    override fun cancel() { pointerHeld = false }
                }
            }
            .drawWithContent {
                drawContent()
                val inset = (theme.button.ring + 18.dp).toPx()
                val h = 3.dp.toPx()
                val y = size.height - theme.button.ring.toPx() - 7.dp.toPx() - h
                val w = size.width - 2 * inset
                if (w <= 0f) return@drawWithContent
                val r = CornerRadius(h / 2)
                drawRoundRect(theme.colors.meta.copy(alpha = 0.35f), Offset(inset, y), Size(w, h), r)
                if (progress > 0f) drawRoundRect(theme.colors.accent, Offset(inset, y), Size(w * progress, h), r)
            },
    ) {
        DockButton(node.label, icon, CommandStyle.TONAL, enabled = true, heard = heard, width = width, height = height) { }
    }
}

/**
 * The registered name of the action of a button that needs a confirmation ([XrAction.name]), beside its face on one
 * line: the secondary text size in the primary text colour (it is the security cue, so it reads as clearly as the
 * button labels): what the wearer confirms, whatever the description's label says. At most 200 dp
 * wide, cut with an ellipsis beyond (the layout estimate's width). Not a control. With [XrUiHost.accessibilityConfirm]
 * set, TalkBack reads it with the button (as its state); without, right after it.
 */
@Composable
private fun ActionName(name: String, readWithButton: Boolean) {
    Spacer(Modifier.width(8.dp))
    // With TalkBack's words the button reads the name as its state, so it is not read a second time on its own.
    Text(name, Modifier.widthIn(max = 200.dp).then(if (readWithButton) Modifier.semantics { hideFromAccessibility() } else Modifier), style = XrType.Meta, color = LocalXrTheme.current.colors.text,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** The prompt for an armed button's second step: shown under it, and announced by TalkBack. Not a control. */
@Composable
private fun ConfirmPrompt(host: XrUiHost, node: XrUiButton) {
    val pending = host.pending?.takeIf { it.button === node } ?: return
    Text(pending.prompt, Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = XrType.Meta, color = LocalXrTheme.current.colors.accent)
}

/** The keys that click a focused control, and so hold a button that needs a confirmation. */
private val ConfirmKeys = setOf(Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Spacebar)

@Composable
private fun ToggleNode(host: XrUiHost, node: XrUiToggle, modifier: Modifier) {
    val bound = node.dataId?.let { host.data.observe(it).collectAsState().value?.on }
    val on = if (node.dataId != null) bound ?: false else host.isOn(node)
    XrSwitch(node.label, on, { host.setToggle(node, it) }, modifier.fillMaxWidth(), enabled = host.usable(node))
}

/** A level's marker: a circle (normal), a triangle (warning) or a diamond (alarm), so colour is not the only cue. */
@Composable
private fun LevelMark(level: XrUiLevel, size: Dp) {
    val colors = LocalXrTheme.current.colors
    val color = levelColor(level, colors, colors.pass)
    Canvas(Modifier.padding(horizontal = 2.dp).size(size)) {
        val w = this.size.width
        when (level) {
            XrUiLevel.NORMAL -> drawCircle(color)
            XrUiLevel.WARNING -> drawPath(Path().apply { moveTo(w / 2, 0f); lineTo(w, w); lineTo(0f, w); close() }, color)
            XrUiLevel.ALARM -> drawPath(Path().apply { moveTo(w / 2, 0f); lineTo(w, w / 2); lineTo(w / 2, w); lineTo(0f, w / 2); close() }, color)
        }
    }
}

private fun levelColor(level: XrUiLevel, colors: XrColors, normal: Color): Color = when (level) {
    XrUiLevel.NORMAL -> normal
    XrUiLevel.WARNING -> colors.warn
    XrUiLevel.ALARM -> colors.fail
}

/** [text] with each `{data:<id>}` replaced by the value's text, or a dash while it has none. Redraws as values change. */
@Composable
private fun resolved(host: XrUiHost, text: String): String {
    val ids = remember(text) { XrUiPlaceholders.ids(text) }
    if (ids.isEmpty()) return text
    val values = ids.map { host.data.observe(it).collectAsState().value }
    return XrUiPlaceholders.fill(text) { id -> values[ids.indexOf(id)]?.text }
}

/** The text shown for a missing value. */
internal const val MISSING: String = "—"

/** `{data:<id>}` placeholders (the parser has checked their syntax). */
internal object XrUiPlaceholders {
    private val placeholder = Regex("""\{data:([^}]+)\}""")

    /** The data IDs in [text], in order, without repeats. */
    fun ids(text: String): List<String> = placeholder.findAll(text).map { it.groupValues[1] }.distinct().toList()

    /** [text] with each placeholder replaced by [value] of its ID, or [MISSING] when that is null. */
    fun fill(text: String, value: (String) -> String?): String = placeholder.replace(text) { m -> value(m.groupValues[1]) ?: MISSING }
}

/**
 * Whether [n] is a control or holds one (the layout estimate's rule for the gap between two neighbours). A kit node a
 * kit draws counts as none, as in the estimate.
 */
private fun holdsTarget(host: XrUiHost, n: XrUiNode): Boolean = when (n) {
    is XrUiButton, is XrUiToggle -> true
    is XrUiKitNode -> host.current?.bindings?.get(n) == null && n.fallback?.let { holdsTarget(host, it) } == true
    else -> n.children.any { holdsTarget(host, it) }
}
