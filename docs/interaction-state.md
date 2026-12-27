# Interaction state

One state type for every interactive control, whatever drives it: poke, hand ray and pinch, gaze dwell, voice or
touch. Package `com.datamesh.xr.toolkit.interaction` (toolkit-core). It is plain Kotlin with no Android dependency.

## Types

| Type | What it is |
|---|---|
| `InteractorKind` | `POKE`, `FAR_RAY`, `GAZE_DWELL`, `VOICE`, `TOUCH`, `FOCUS` (keyboard, D-pad or touchpad focus) |
| `Interactor(kind, side = null)` | One input, for example `Interactor(FAR_RAY, HandSide.RIGHT)`. `side` is null when it does not apply |
| `InteractionState` | What a control draws and who interacts with it (below) |
| `InteractionRegistry<K>` | Merges what several sources report about an app's own controls, by key |

`InteractionState` is immutable:

| Field | Meaning |
|---|---|
| `hoveredBy: Set<Interactor>` | Interactors hovering: a fingertip near the face, a ray or gaze on it |
| `selectedBy: Set<Interactor>` | Interactors selecting right now: a poke pushed in, a pinch held, a completed dwell, a spoken command |
| `pressed` | Latched down; the control clicks on release |
| `toggled` | On (toggle buttons, checkboxes, switches, selected items). Declared by the control |
| `disabled` | Disabled. Declared by the control |
| `selectedness` | 0..1, how far selection has progressed: poke depth, pinch, dwell progress |
| `proximity` | 0..1, how close the nearest interactor is (1 = touching), for the near glow |

Derived: `hovered`, `selected`, `heard` (a `VOICE` interactor in `selectedBy`), and `hoveredBy(kind)` /
`selectedBy(kind)`.

`a.merge(b)` (or `InteractionState.merge(list)`) combines the contributions of several sources: the union of the
interactor sets, any of the flags, and the larger `selectedness` and `proximity`.

`Modifier.xrFocusState { state -> }` (toolkit-ui) reports an element's input focus as a state hovered by `FOCUS`
(proximity 1), or `IDLE` when it loses focus; put it before the `clickable` or `focusable` it watches. The toolkit's
own buttons and controls show focus without it (see [accessibility](accessibility.md#keyboard-d-pad-and-touchpad)).

Clicks are events, not state. Read them from `PokeResult.clicked`, `FarPointerResult.clicked` or your own callbacks.

## PressVisual and the 0.1 components

`PressVisual` (what `PressableButton`, `HandMenu` and the dock take) converts both ways without loss:

- `visual.toInteractionState(interactor)`: NEAR hovers; PRESSED hovers, selects and presses. The depth becomes
  `selectedness`, and the proximity is kept as is.
- `state.toPressVisual()`: PRESSED when `pressed`, NEAR when `hovered`, IDLE otherwise, with `proximity` and
  `selectedness` (as the depth) unchanged. A disabled state gives `PressVisual.IDLE`.

So `v.toInteractionState(i).toPressVisual() == v` for every visual, and the existing APIs keep working unchanged.

## Components that take a state (toolkit-ui)

Every interactive component has an `InteractionState` overload next to its `PressVisual` form. The `PressVisual`
forms are unchanged, and both forms share the drawing code, so a state draws exactly like its `toPressVisual()`.

| Component | State overload | What the state drives |
|---|---|---|
| `PressableButton` | `PressableButton(command, state, modifier, size)` | Hover and press; `disabled` disables, `heard` shows the heard ring (as `XrCommand.enabled` / `heard`) |
| `HandMenu`, `NearMenu` | `HandMenu(commands, state = { i -> ... })`, `NearMenu(commands, state = { i -> ... }, ...)` | Each button as `PressableButton` with a state |
| `XrDialog` | `XrDialog(title, body, actions, state = { i -> ... })` | Each action as `PressableButton` with a state: disabled disables it, heard shows the heard ring; asked only for the (up to three) actions drawn |
| `DockButton` | `DockButton(label, icon, style, state, width, height, onClick)` | `disabled` disables; `heard` or `hovered` shows the heard look (it also marks focus) |
| `CommandDock` | `CommandDock(commands, cardWidth) { i -> ... }` | Each button as `DockButton` with a state |
| `XrToggleButton`, `XrCheckbox`, `XrSwitch` | `XrToggleButton(label, state, onCheckedChange, ...)` and likewise | `toggled` is the checked state, `disabled` disables, hover and press glow |
| `XrSlider` | `XrSlider(label, value, onValueChange, state, ...)` | `disabled` disables, the thumb's glow |
| `XrListItem` | `XrListItem(label, state, onClick, ...)` | `toggled` is the selected state, `disabled` disables, glow and press |

The menus and the dock take a function from index to state (not a list), so existing calls such as
`HandMenu(commands, emptyList())` still resolve to the `PressVisual` form. With a registry, pass
`{ i -> registry.state(keys[i]) }`.

Voice: report a `VOICE` interactor in `selectedBy` while a spoken command is handled (see below). `heard` is then true,
and buttons, menus and the dock draw their heard look.

The sample's **Own controls** tab shows three lamps the app draws itself and a `PressableButton`, all fed by one
registry: a fingertip, a hand ray and a spoken command take turns, and a disabled lamp ignores the ray. Saying or
typing a control's name there runs it through `VoiceCommands`, and `reportHeardTo` lights its heard state in the same
registry.

## From poke and far pointing

`PokeResult.toInteractionStates(interactor)` gives one state per button. `FarPointerResult.toInteractionStates(interactor)`
gives one list per target.

```kotlin
val right = Interactor(InteractorKind.POKE, HandSide.RIGHT)
val result = poke.update(tip, buttons, frame.timeMs)
val states = result.toInteractionStates(right)  // by button index
result.clicked?.let(::run)
```

## Hold to confirm

`HoldToConfirm` (package `interaction`) makes a control run only after it has been held down for `HoldConfig.holdMs`
(600 ms), once per press; letting go earlier cancels. It is a plain time state machine on your clock, fed with any
"pressed" signal. Like dwell, its progress goes through `selectedness`, so no component needs a new parameter: a
pressed button draws its selectedness as the fill of its face. Wrap the action instead of passing it as the click:

```kotlin
val hold = remember { HoldToConfirm() }
// Every frame, with the button's merged state:
val h = hold.update(pressed = state.pressed, timeMs = frame.timeMs)
if (h.fired) eraseAll()
Box(contentAlignment = Alignment.Center) {
    PressableButton(command, state.copy(selectedness = h.progress))
    if (h.progress > 0f) XrDwellRing(h.progress)
}
```

`HoldState(progress, fired)`: `progress` is 0 on the first pressed frame and stays 1 after confirming until the press
ends; `fired` is true on exactly one update per press. The command itself (`XrCommand`) does not change. Hold to
confirm was extracted from an internal DataMesh Godot app; the Godot plugin follows the same rules (see
[conformance/README.md](../conformance/README.md)). The sample's **Stick** tab shows it next to the pinch-drag stick.

## Registering your own controls

`InteractionRegistry` holds the merged state of controls your app draws itself (a 3D object, a custom panel region).
Register each control by a stable key (a string, an enum constant), declare whether it is toggled or disabled, and let
every source report its contributions once per frame:

```kotlin
val registry = InteractionRegistry<String>()
registry.register("lamp", toggled = lampOn)

// Each frame, per source. A report replaces that source's previous one.
val keys = listOf("lamp", "fan")
registry.report(rightPoke, keys.zip(pokeResult.toInteractionStates(rightPoke)).toMap())
registry.report(leftRay, keys.zip(farResult.toInteractionStates(leftRay)[0]).toMap())

// Voice: select while the command is being handled, then clear.
registry.report(voice, mapOf("lamp" to InteractionState(selectedBy = setOf(voice))))
registry.clear(voice)

// Draw: a StateFlow of an immutable map, in registration order.
val lamp = registry.states.value["lamp"] ?: InteractionState.IDLE
```

Rules:

- A report replaces the source's previous one, so a control the source no longer mentions stops being hovered by it.
  Call `clear(source)` (or report an empty map) when a source stops or loses tracking.
- `toggled` and `disabled` come from the control's declaration (`register`, `setToggled`, `setDisabled`); the flags in
  contributions are ignored.
- A disabled control is never hovered, selected or pressed; only its toggled flag is kept.
- Contributions for keys that are not registered are ignored.
- Sources may report from any thread. In Compose, collect `states` with `collectAsState()`.

With toolkit-voice, `VoiceCommands.reportHeardTo(registry) { label -> key }` does the voice part for you: while
`VoiceCommands.heard` names a command, the control its label maps to is selected by the `VOICE` interactor (so it reads
`heard`), and the contribution clears with the mark. See [voice](voice.md#heard-controls-in-an-interactionregistry).
