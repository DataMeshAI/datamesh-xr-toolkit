# toolkit-ui

Compose components and themes. Packages `com.datamesh.xr.toolkit.ui` and `com.datamesh.xr.toolkit.theme`.

The components draw into ordinary Compose layouts: put them in a Jetpack XR `SpatialPanel` or `Orbiter`, or in a
regular screen. They read the theme from `LocalXrTheme`.

## Themes

```kotlin
XrThemeProvider(XrThemes.Additive) { /* components */ }
```

| Preset | For |
|---|---|
| `XrThemes.Additive` (default) | Optical see-through (additive) displays, where black is transparent: near-black fills, a 1.5 dp luminous edge, bright text, one pale accent |
| `XrThemes.Mrtk3Style` | MRTK3's slate-and-button look, retuned to stay dark on additive displays. Its pressed face sinks |
| `XrThemes.HighContrast` | Opaque black plates, white text, solid white edges, thicker outlines: WCAG AAA text |
| `XrThemes.Passthrough` | Video see-through displays: opaque-enough plates that stay readable over a bright camera feed |

To make your own theme, `copy()` a preset, use `withAccent(color)`, or build an `XrTheme(name, XrColors(...),
XrShapes(...), XrButtonTokens(...))`; check it with `contrastRatio`. [themes.md](themes.md) has the recipe and the
measured contrast of every preset. `AdditiveColors.scheme` is a matching Material 3 dark colour scheme for Material
components.

## Components

| Composable | Notes |
|---|---|
| `PressableButton(command, visual, modifier, size)` | `visual: PressVisual` comes from `PokeStateMachine` / `HandMenuEngine`. The system pointer (gaze and pinch, touch) also presses it |
| `HandMenu(commands, visuals)` | Sized exactly `HandMenuLayout.width/height`, so the poke hit test matches what is drawn. A new but equal `visuals` or `commands` list skips recomposition (toolkit-ui declares `List`, `PressVisual` and `XrCommand` stable); commands rebuilt with new `onClick` lambdas still recompose. `HandMenu(commands, visuals: State<List<PressVisual>>)` also keeps the caller from recomposing when only the visuals change ([performance](performance.md#recompositions)) |
| `NearMenu(commands, visuals, pinned, onPinnedChange, pinLabel, pinnedState, followingState)` | Hand-menu grid under a grab bar. With `onPinnedChange` the pin glyph is a switch (`Role.Switch`, a 48 dp target in the top-right corner, inside the panel; the grab bar grows from `GrabBarDp` to `PinGrabBarDp` to make room; your localised label and state texts); place the menu with `NearMenuPlacement` (see [placement](placement.md)) |
| `XrDialog(title, body, actions, visuals)` | Up to three actions, 400 dp wide |

Each of these also has an `InteractionState` overload that draws the same; see
[interaction-state.md](interaction-state.md#components-that-take-a-state-toolkit-ui).
| `XrSlate(title) { ... }` | A card with an optional title bar |
| `XrTooltip(text, connectorDp)` | A label with an optional connector line |
| `XrPageDots(page, count, stateDescription)` | A page indicator; `stateDescription` ("Page 2 of 5") is what TalkBack reads |
| `CommandDock(commands, cardWidth)` | The fixed dock presenter, in the current theme (the Additive look by default) |
| `XrFocusList(commands, modifier, initialFocus)` / `XrFocusList(commands, modifier, initialFocus) { command, focused, modifier -> }` | The focus-list presenter: a vertical list that takes focus on its own; D-pad up and down move, Enter or the D-pad centre runs. The slot form draws the items yourself; see [commands](commands.md#focus-list) |
| `XrFocusRow(commands, modifier, initialFocus, requestFocus)` / `XrFocusRow(...) { command, focused, modifier -> }` | The focus list as a row of equal-width commands: D-pad left and right move, up and down are left to the screen. `requestFocus = false` leaves the first focus to another control; the slot runs in a `RowScope`. See [commands](commands.md#focus-row) |
| `Modifier.xrGlass(fill, shape, colors, edgeWidth)` / `Modifier.glass(color)` | The luminous-edge surface |
| `Modifier.xrScrim(colors)` | The theme's caption scrim behind text with no plate under it (Passthrough only; a no-op elsewhere), see [themes](themes.md) |
| `Modifier.xrMinTargetSize()` / `XrTargetSize.Minimum` | Keeps an interactive element at least 48 dp in both directions |
| `XrToggleButton`, `XrCheckbox`, `XrSwitch` | Two-state controls; see [controls](controls.md) |
| `XrToggleCollection` / `XrToggleSelection` | One choice from several, segmented or radio, with per-item `InteractionState`s; see [controls](controls.md#toggle-collections) |
| `rememberXrFlick`, `XrFlickState`, `FlickScroller`, `Modifier.xrFlickOverscroll`, `XrList(modifier, flick)` | Drag-and-flick scrolling of a list by poke or far pinch; see [controls](controls.md#flick-scrolling) |
| `XrDiagnosticsPanel`, `rememberXrDiagnostics` | Frame rate, frame time, memory and thermal readout; see [diagnostics](diagnostics.md) |
| `XrSlider` / `XrSliderMath` | A slider and the pure maths that turns a point on its track into a value |
| `XrList`, `XrListItem` | A scrollable list on the panel surface and its rows |
| `XrProgress(progress, label)` | Determinate or (null) indeterminate progress; `label` (required) names it for TalkBack |
| `toggleCommands`, `sliderCommands`, `listItemCommands`, `listScrollCommands` | The controls' voice commands as `XrCommand`s, from phrases you pass |
| `XrPokeTargets`, `Modifier.xrPokeTarget(targets, key)` | Records controls' bounds so `PokeStateMachine` can poke any panel |
| `XrAppBar(adjusting, onAdjustingChange, adjustLabel, doneLabel, removeLabel, onRemove)` / `XrAppBarLayout` | An object's app bar: Adjust (Done while adjusting) shows its bounds handles, optional Remove; see [manipulation](manipulation.md) |
| `XrDirectionalArrow(state, contentDescription)` | An edge-of-view arrow drawn from a `DirectionalIndicator` result; an overlay over the head-locked view that fades in while the target is out of view. Decorative unless you pass a description; see [solvers](solvers.md#directional-indicator) |
| `XrEntityHighlight(highlight, approximateCaption, contentDescription)` (0.12 preview) | The highlight round an entity, drawn from an `EntityHighlight`: a solid outline or glow when locked, dashed with an "Approximate position" caption when approximate, nothing when lost. Fill the panel at the entity's `HighlightFrame` with it. With the frame (`XrEntityHighlight(highlight, frame, tone = HighlightTone.ALERT)`), the line and caption are sized as angles, the same at any distance, and `ALERT` draws it in the failure colour; see [anchor to an entity](entity-anchoring.md#sized-in-angle) |
| `XrDwellRing(progress, size, strokeWidth)` | A dwell progress ring (accent arc over a faint track) for `HeadGazeDwell`; decorative, the button under it carries the semantics. See [dwell](dwell.md) |
| `XrHandCoach`, `HandCoachPolicy` | An animated hand showing a gesture to new users, and when to show it; see [hand coach](hand-coach.md) |
| `XrSayIt`, `XrSayItHint`, `XrHeardChip` | The voice phrase above a hovered control, and a chip confirming a heard command; see [voice feedback](voice-feedback.md) |
| `XrSoundPlayer`, `XrAudioFeedback`, `PressSoundEffect`, `InteractionSoundEffect` | Synthesised hover, press, release and toggle sounds, plain or spatial; see [audio](audio.md) |

Every interactive component sets TalkBack semantics, and buttons never draw below the minimum target size: see
[accessibility.md](accessibility.md).

The library ships no UI strings: every label comes from your commands and arguments. It ships no icons either; the
sample uses Material Symbols.
