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
| `XrSlider(label, value, onValueChange, valueRange, steps, enabled, valueText, visual, onValueChangeFinished, trackModifier)` | Label and value text above a 48 dp track. `steps` is the number of stops between the ends (0: continuous), as in Compose | Range info, `setProgress`; `valueText` as state |
| `XrList(state) { items(...) { XrListItem(...) } }` | A `LazyColumn` on the panel surface with a scroll indicator; give it a height | Scrolls with the usual gestures |
| `XrListItem(label, onClick, supporting, icon, selected, enabled, visual)` | One row, at least 56 dp tall; selected rows get an accent bar | Button role, selected state |

Each control also takes an `InteractionState` in place of `checked` / `selected`, `enabled` and `visual`; see
[interaction-state.md](interaction-state.md#components-that-take-a-state-toolkit-ui).
| `XrProgress(progress, label, modifier, valueText, showLabel)` | `progress` 0..1, or null for indeterminate. `label` is required; `showLabel = false` hides it for a compact bar. Not interactive, so it has no voice commands | Named by `label` in either case; range info (or indeterminate); `valueText` as state |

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

### One input path per control

On a panel that receives the system's ray and pinch, a control is already clicked by the system. Drive a control from
the toolkit's poke or far pointer only where the system does not reach it, or feed it `visual` for the glow while
letting the system do the click. Never act on both a toolkit click and the system's click for the same control: the
same rule as for buttons in [far interaction](far-interaction.md#one-activation-per-button).

## Sample

The sample's **Controls** tab shows the controls live in both presets (touch works on a phone or emulator), a button
that runs a scripted fingertip through the real poke state machine on the Alerts toggle, and a typed "say a phrase"
field that runs the voice commands. Below it is every control in every state (`ControlsGallery`), which
`ControlsShotTest` renders to `controls.png`.
