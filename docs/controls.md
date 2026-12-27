# Controls

Toggle button, checkbox, switch, slider, list and progress bar, in toolkit-ui (package `com.datamesh.xr.toolkit.ui`).
Each control works with three kinds of input:

1. **Hand input.** Every interactive control takes `visual: PressVisual` from `PokeStateMachine` (or a far pointer)
   and draws idle, near and pressed states with the pressable button's proximity glow. It is also an ordinary Compose
   `toggleable` / `selectable` / draggable, so the system pointer (Android XR's panel ray and pinch) and touch work
   with no extra code.
2. **Voice.** Each control can produce its actions as `XrCommand`s whose labels are the voice phrases. You pass the
   phrases; the library ships none.
3. **TalkBack.** Each control sets its role, label, state and (slider, progress) range, and is at least
   `XrTargetSize.Minimum` (48 dp) tall. A checkbox glyph or a slider thumb keeps its small look; the whole row or track
   is the target.

![Every control in every state, in the Additive and MRTK3-style presets](images/controls.png)

The same states in the high-contrast and passthrough presets, over grey: [controls-high-contrast.png](images/controls-high-contrast.png).

## Components

| Composable | Notes | TalkBack |
|---|---|---|
| `XrToggleButton(label, checked, onCheckedChange, icon, enabled, visual, size)` | The pressable button's square face that stays lit while checked | Switch role, on or off |
| `XrCheckbox(label, checked, onCheckedChange, enabled, visual)` | A 22 dp box beside the label; the whole row toggles | Checkbox role, checked or not |
| `XrSwitch(label, checked, onCheckedChange, enabled, visual)` | Label, then a 44 x 26 dp track; give it a width to push the track right | Switch role, on or off |
| `XrSlider(label, value, onValueChange, valueRange, steps, enabled, valueText, visual, onValueChangeFinished, trackModifier)` | Label and value text above a 48 dp track. `steps` is the number of stops between the ends (0: continuous), as in Compose. With keyboard or D-pad focus, left and right move it one stop (5 % of the range when continuous) | Range info, `setProgress`; `valueText` as state |
| `XrList(state) { items(...) { XrListItem(...) } }` | A `LazyColumn` on the panel surface with a scroll indicator; give it a height | Scrolls with the usual gestures |
| `XrListItem(label, onClick, supporting, icon, selected, enabled, visual)` | One row, at least 56 dp tall; selected rows get an accent bar | Button role, selected state |

Each control also takes an `InteractionState` in place of `checked` / `selected`, `enabled` and `visual`; see
[interaction-state.md](interaction-state.md#components-that-take-a-state-toolkit-ui).
| `XrProgress(progress, label, modifier, valueText, showLabel)` | `progress` 0..1, or null for indeterminate. `label` is required; `showLabel = false` hides it for a compact bar. Not interactive, so it has no voice commands | Named by `label` in either case; range info (or indeterminate); `valueText` as state |
| `XrToggleCollection(labels, selected, onSelect, layout, allowNone, icons, states, enabled, itemModifier)` | One choice from several: a segmented row (`XrToggleLayout.SEGMENTED`) or a radio column (`RADIO`). `selected` is an index or null; with `allowNone` activating the selected item clears it. `states` are per-item `InteractionState`s (see [toggle collections](#toggle-collections)) | Selectable group of radio buttons, selected or not |

The looks derive from the theme's existing tokens (accent, tonalFill, buttonBase, meta, nearGlow, pressedFill, edgeScale): dark fills,
luminous edges and small bright marks (a tick, a thumb, a short bar), so the controls fit any preset built from the
same tokens. The library ships no strings: labels, value texts and phrases all come from your app.

Roles follow one rule: an on/off control (toggle button, switch) is a switch, and only the checkbox is a checkbox. A
tri-state checkbox is not offered yet (see the roadmap in the README).

## Voice

```kotlin
val commands =
    toggleCommands(XrTogglePhrases(on = "Alerts on", off = "Alerts off"), alerts, { alerts = it }) +
    sliderCommands(XrSliderPhrases("Volume up", "Volume down", minimum = "Volume minimum", maximum = "Volume maximum"),
        volume, { volume = it }, valueRange = 0f..10f, steps = 9) +
    listItemCommands(rooms, { room = it }) +
    listScrollCommands(XrListPhrases(up = "Scroll up", down = "Scroll down"), listState, scope)
```

- Pass whole phrases in the user's language ("Alerts on", not "on"). They must be unique among the commands active
  together, like any `XrCommand` label.
- `XrTogglePhrases.toggle` adds an optional "flip it" command.
- Slider increase and decrease move one stop, or a tenth of the range (`continuousFraction`) when the slider is
  continuous.
- Match recognized text against the labels with the rest of the screen's commands (see [commands](commands.md)).

## Poke and far pointer

Feed the controls' rectangles to `PokeStateMachine` and pass its visuals back:

```kotlin
val targets = remember { XrPokeTargets() }
XrToggleButton("Alerts", alerts, { alerts = it }, Modifier.xrPokeTarget(targets, "alerts"), visual = visuals[0])
XrSlider("Volume", volume, { volume = it }, trackModifier = Modifier.xrPokeTarget(targets, "volume"))

// Each hand frame: rectangles in panel dp, mapped to the panel's local frame.
targets.rects(listOf("alerts"))?.let { rects ->
    val result = poke.update(tipInPanel, mapping.buttons(rects), nowMs)
    visuals = result.visuals
    if (result.clicked == 0) alerts = !alerts
}
```

`xrPokeTarget` records an element's bounds relative to the Compose root, so the root must be the panel's face. The
list from `rects(keys)` keeps its order and stays equal while nothing moves, so the poke state machine keeps a press
in progress.

A slider is set by position, not by a click: convert the fingertip or ray hit point to the panel's dp layout and call

```kotlin
val inset = XrSliderDefaults.ThumbInset.value
volume = XrSliderMath.valueAt(xDp, track.left + inset, track.right - inset, 0f..10f, steps = 9)
```

`XrSliderMath` works in any unit (dp or metres); `snap`, `fractionOf` and `stepBy` are there too. The slider's own touch
handling uses the same functions, so touch, poke and voice agree.

With a keyboard, D-pad or touchpad the slider is a focus target (not while disabled, and never in touch mode, as for
the other controls): focus draws the thumb's full glow and an accent outline around the track. Left and right move the
value one stop, or 5 % of the range when the slider is continuous (a D-pad is coarse), and `onValueChangeFinished` runs
when the key is released. The track runs left to right in every layout direction, so the keys do too. Up and down are
left to the screen, so focus moves on to the controls above and below. `SliderFocusTest` in toolkit-ui drives it with
key input; the sample's `SliderFocusShotTest` renders `slider-focused.png`.

### One input path per control

On a panel that receives the system's ray and pinch, a control is already clicked by the system. Drive a control from
the toolkit's poke or far pointer only where the system does not reach it, or feed it `visual` for the glow while
letting the system do the click. Never act on both a toolkit click and the system's click for the same control: the
same rule as for buttons in [far interaction](far-interaction.md#one-activation-per-button).

## Toggle collections

`XrToggleCollection` holds one choice from several. The caller keeps the selected index; `XrToggleSelection.next`
is the pure rule the component uses (a new item replaces the choice; activating the chosen item keeps it, or clears it
with `allowNone`). Hand input arrives as one `InteractionState` per item (in toolkit-core, package
`com.datamesh.xr.toolkit.interaction`), for example the merged states of an `InteractionRegistry` fed by poke, a far
pointer, dwell or voice: hover glows, a press sinks the item, and `disabled = true` disables it. Which item is on is
decided by the collection, so a state's `toggled` is ignored. To record the items' bounds for a poke hit test, pass
`itemModifier = { i -> Modifier.xrPokeTarget(targets, i) }`.

## Flick scrolling

On a device, a list on a toolkit panel is scrolled by a hand, not a touch screen. `rememberXrFlick(listState)` gives
an `XrFlickState` that drives the list's `LazyListState` from a drag: call `feed(down, positionPx, timeMs)` every frame
with whether the poke is pressed (or the far pinch held) on the list and the fingertip's or hit point's y in the list,
in px. Moving up scrolls toward the end; on release the list glides on at the drag's recent speed and slows down
exponentially; a drag that pauses before letting go does not glide. Past either end the list follows the hand with
resistance and springs back. Pass the state to `XrList(modifier, flick = flick)` and the list scrolls `flick.list`
and draws that overscroll itself (for another lazy list, add `Modifier.xrFlickOverscroll(flick)`). Frames run only
while a drag or glide is under way.

```kotlin
val listState = rememberLazyListState()
val flick = rememberXrFlick(listState)
XrList(Modifier.height(260.dp), flick = flick) { items(rows) { XrListItem(it, {}) } }
// Each hand frame, with the poke or far-pointer result mapped into the list's frame:
flick.feed(down = pressed, positionPx = yPx, timeMs = frame.timeMs)
```

The maths is the pure `FlickScroller` (`press`, `drag`, `release`, `step`), with `FlickConfig(velocityWindowMs = 100,
decayHalfLifeMs = 120, minFlickVelocity = 150, maxFlickVelocity = 8000, stopVelocity = 20, maxOverscroll = 80,
overscrollReturnMs = 60)`: speeds in px per second, distances in px; starting points to tune on a device.

## Sample

The sample's **Controls** tab shows the controls live in both presets (touch works on a phone or emulator), a button
that runs a scripted fingertip through the real poke state machine on the Alerts toggle, and a typed "say a phrase"
field that runs the voice commands. Below it is every control in every state (`ControlsGallery`), which
`ControlsShotTest` renders to `controls.png`.

The **Lists** tab plays a loop on its own: a simulated hand ray hovers, presses and selects each segment of a toggle
collection, and a simulated drag flicks a list (a quick flick glides, a paused drag stops, a flick back springs back
from the top). `ListsShotTest` renders it.
