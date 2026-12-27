# DataMesh XR Toolkit for Godot

Hand interaction for Godot 4.8 .NET apps on OpenXR headsets with hand tracking: poke-or-pinch buttons, hold to
confirm, a pinch-drag virtual stick, see-through themes, spatial text helpers, synthesised cues, simulated hands and
recording replay. The interaction logic is the same as the DataMesh XR Toolkit's Android XR libraries (same type
names, same thresholds, checked against shared conformance recordings).

Version 0.1.0. Licence: Apache-2.0.

## Requirements

- Godot 4.8 with .NET (the C# build), .NET SDK 10.
- For a headset: OpenXR enabled in the project settings, and a runtime with hand tracking (`XR_EXT_hand_tracking`).
  Export through the official [Godot OpenXR Vendors plugin](https://github.com/GodotVR/godot_openxr_vendors) for
  your device (see [docs/godot.md](../../../docs/godot.md) in the repository).
- No headset is needed to develop: `XrHandSim` simulates the hands in the editor, on the desktop and headless.

## Install

Copy `addons/datamesh_xr_toolkit/` into your project's `addons/` folder (or add the repository as a git submodule and
link the folder), build the C# project once, and enable the plugin under Project Settings > Plugins. The nodes also
work without enabling the plugin; it only registers the editor icon.

The folder has two parts:

| Folder | Content |
|---|---|
| `Core/` | Pure C# (no Godot references): hands, recordings, pinch, poke, stick, hold, grace, interaction state, commands, theme presets. Namespaces `DataMesh.Xr.*` |
| `Nodes/` | The Godot nodes and helpers below. Namespace `DataMesh.Xr.Nodes` |

Inside `DataMesh.Xr.*` namespaces, `Input` means the core's `DataMesh.Xr.Input`: write `Godot.Input` for Godot's.

## Nodes

All positions are in metres, in world space (Y up, -Z forward). Defaults are starting points: tune them on your
device. They match the toolkit's shared defaults for spec version 1.

### XrHandSource

Reads `/user/hand_tracker/left` and `/right` (`XRHandTracker`, real or simulated) into a `HandsFrame` each frame,
with world transforms (`XRServer.WorldOrigin` times the reference frame). A joint is present when its position is
valid and tracked. The other nodes read the static `XrHandSource.Shared` (one read per process frame); add the node
when you want the frame as a node property (`Frame`). Frames are stamped by `XrHandSource.Clock`,
`Time.GetTicksMsec()` by default.

### XrButton3D and XrButtonGroup

```csharp
var row = new XrButtonGroup { Position = new Vector3(0, -0.12f, -0.45f) };
AddChild(row);
var start = new XrButton3D { Text = "Start", Position = new Vector3(-0.07f, 0, 0) };
var reset = new XrButton3D { Text = "Reset", Position = new Vector3(0.07f, 0, 0), Hold = true };
row.AddChild(start);
row.AddChild(reset);
start.Pressed += () => GD.Print("start");
reset.Pressed += () => GD.Print("reset (held 0.6 s)");
```

A button is pressed by poking it with the index fingertip (in from the front, through the face; the click fires as
the finger pulls back) or by pinching at it (the pinch must start at the button, or within 200 ms after the hand
aimed at it; the click fires when the pinch opens). The face lies in the node's XY plane, facing +Z.

| Property | Default | Meaning |
|---|---|---|
| `Text` | `""` | Label: a translation key or finished text, shrunk to fit the face |
| `Size` | 0.11 x 0.05 m | Face size |
| `TextHeightM` | 0.014 | Label height |
| `Enabled` | true | A disabled button is dimmed and ignores presses |
| `Hold`, `HoldMs` | false, 600 | Require holding; fires once when the progress fill completes, a shorter press does nothing |
| `Sounds`, `HoverSound`, `Volume` | true, false, 0.5 | Synthesised press, release and confirm cues |
| `Command` | null | An `XrCommand`: its label and enabled state show on the button; activating runs it |

Signal `Pressed`; state `State` (`InteractionState`, hold progress as `Selectedness`), `Progress`, `IsDown`.

Put sibling buttons under one `XrButtonGroup` (the panel; keep it unscaled): it runs one `PokeOrPinchButtons` per
hand for all of them, so a pinch between two neighbours presses one, never both. A button without a group drives
itself. Thresholds: `XrButtonGroup.Poke` (`PokeConfig`) and `NearPinch` (`NearPinchConfig`).

### XrPinchStick

A virtual joystick per hand: pinch anywhere (not at a button) to place it, drag to deflect it, open the fingers to
let go. `Axes` is -1..1 per axis; by default the frame is the camera's heading when the pinch started (x right, y up,
z toward the user). A short tracking loss (`LostGraceMs`, 300) keeps the stick; after a longer one, or after
`Release()`, a new stick needs a fresh pinch.

| Property | Default | Meaning |
|---|---|---|
| `Side` | Right | The hand |
| `FollowCamera` | true | Camera heading at pinch start; off: this node's orientation |
| `TravelM`, `DeadZoneM` | 0.06, 0.008 | Full deflection and dead zone |
| `CrossConeX`, `CrossConeY` | 0, 0 | Each axis's dead zone grows with the other's deflection (for diagonal hand paths) |
| `SmoothingHz`, `LostGraceMs` | 6, 300 | Smoothing cut-off, tracking-loss grace |
| `RingUpright`, `ShowVisuals` | false, true | Dot at the pinch point, ring of full travel, pole from the anchor |

All other settings: `Config` (`PinchDragStickConfig`). Signals `Started`, `Ended`. A hand that holds a button down is
claimed for that frame (`XrHandClaims`), and its stick lets go.

### Themes: XrStyle

`XrStyle.Theme` is the core's `XrThemes.Additive` on additive (optical see-through) displays and
`XrThemes.Passthrough` on alpha-blend (video see-through) and opaque ones, read from the primary XR interface's
environment blend mode; Additive when there is no XR session. Set `XrStyle.Override` to any `XrTheme` to choose.

### XrPanel, XrLabel, XrText

- `XrPanel`: a rounded panel (quad with a small unshaded shader): `Size`, `Radius`, `Fill`, `Border`, `BorderWidth`,
  `Progress` with `ProgressColor`, `Mirror` (progress from the right for right-to-left layouts).
- `XrLabel`: a `Label3D` sized in metres (`TextHeightM`), scaled down as a whole when wider than `MaxWidthM`,
  right to left for Arabic, Hebrew, Persian and Urdu locales, with the CJK glyph variant set from the locale.
  `Locale` overrides `TranslationServer`'s locale per label.
- `XrText.UseCjkFallback(locale)`: sets the system CJK font as the default font's fallback. Godot looks fallback
  fonts up per script run, and next to Latin text a full-width bracket can end up in a font without CJK glyphs (blank
  boxes on some headsets). The font comes from the system, never from the add-on; when none is found the engine's own
  lookup stays in charge. Call it at start-up and after changing the locale.

### XrMessageBar

One hint at a time: `Post(id, text, priority)` and `Remove(id)`; the bar shows the highest priority (the latest among
equals), at most two lines, and hides when empty.

### XrSynth

`XrSynth.CueStream(XrCue.Press | Release | Confirm | Hover)` (the Android toolkit's tone recipes), `LoopNoise`
(seamless low-pass noise), `Normalize`, and `Stream(rate, loop, left, right)`. A looping stream carries
`LoopPad` (8) samples after `LoopEnd`: Godot's player reads the `LoopEnd` sample itself, which on Android can fall on
a guard page past the buffer and crash.

### XrHandSim

Registers two `XRHandTracker`s with `XRServer.AddTracker`, so your code reads them exactly like real hands (it leaves
real trackers alone unless `ReplaceExisting`). From code: `SetHand(isLeft, position, HandPose.Open | Pinch | Point)`,
`SetTracked(isLeft, tracked)`. Keyboard (`KeyboardEnabled`): `Tab` switches hands, `W`/`S` forward/back, `A`/`D`
left/right, `Q`/`E` down/up (`Shift` fine), hold `Space` to pinch, `F` points the index, `T` toggles tracking.
`FixedStepMs` replaces the wall clock by a virtual one for repeatable runs. Replay: `Play(XrHandSim.Load(path),
loop)` on the clock, or `PlayFrameByFrame(recording)` (each frame once, at its recorded spacing). Recordings use the
toolkit's JSON Lines format (docs/recording.md), the same files as the Android toolkit and `conformance/`.

## Demo and tests

The repository's `godot/` folder is a project with a self-playing demo (`demo/demo.tscn`, the main scene; press any
key to drive the hands yourself) and headless tests: `godot/tests/run.sh <godot binary>`.
