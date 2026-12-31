# DataMesh XR Toolkit for Godot

Hand interaction for Godot 4.8 .NET apps on OpenXR headsets with hand tracking (made for Android XR, Meta Quest and
Pico; expected to work there but not yet run on a device, see [Verified and pending](../../../docs/godot.md#verified-and-pending)): poke-or-pinch buttons, hold to
confirm, a pinch-drag virtual stick, a palm-up hand menu, a far ray, object manipulation with bounds handles and an
app bar, follow / near-menu / hand-held placement,
voice commands from your recogniser's transcripts, see-through themes, spatial text helpers, synthesised cues,
simulated hands and recording replay. The interaction logic is the same as the DataMesh XR Toolkit's Android XR libraries (same type
names, same thresholds, checked against shared conformance recordings).

Version 0.8.0. Licence: Apache-2.0.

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
| `Core/` | Pure C# (no Godot references): hands, recordings, pinch, poke, stick, hold, grace, palm up, hand ray, far pointer, interaction state, commands and the hand-menu engine, solvers and solver chains, the voice command matcher, theme presets; UI descriptions, their validator, the rule and device profiles and the agent tool export (`DataMesh.Xr.Spec`); slot poses, actions, data and the renderer's logic (`DataMesh.Xr.Render`). Namespaces `DataMesh.Xr.*` |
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
| `FollowHand` | false | A hand past full deflection takes the centre along, so moving back eases the stick at once |
| `RingUpright`, `ShowVisuals` | false, true | Dot at the pinch point, ring of full travel, pole from the centre |

All other settings: `Config` (`PinchDragStickConfig`). Signals `Started`, `Ended`. A hand that holds a button down is
claimed for that frame (`XrHandClaims`), and its stick lets go. To shape `State.Offset` yourself, read `TrackedNow`
(tracked on this frame, no grace) and `Frame` (the frame the stick measures in).

### XrFlightSticks (game kit)

`Kit/Game/`, namespace `DataMesh.Xr.Kit.Game`; not in a release yet. Two-hand "mode 2" flight sticks: two
`XrPinchStick` children (`Left`, upright ring; `Right`, flat), shaped by the core's `FlightSticks.Axes`. `Axes`
(`FlightAxes`) gives `Throttle` (left hand up), `Yaw` (left hand right), `Pitch` (right hand forward) and `Roll` (right
hand right), each -1..1, and `LeftActive`, `RightActive` and `Active`. While a hand is lost its axes are 0 at once;
a short loss keeps its stick. `Release()` ends both.

| Property | Default (`FlightSticks.Mode2Hands`) | Meaning |
|---|---|---|
| `YawTravelM`, `YawDeadZoneM`, `YawCrossCone`, `YawExpo` | 0.07, 0.015, 0.45, 0.5 | The yaw axis's shape |
| `ThrottleTravelM`, `ThrottleDeadZoneM`, `ThrottleCrossCone` | 0.06, 0.008, 0.3 | The throttle axis's shape |
| `RightRadial` | true | The right hand shaped by its drag's length, keeping the direction; off: pitch and roll each on their own |
| `LeftSmoothingHz`, `RightSmoothingHz` | 3, 6 | The sticks' smoothing |
| `ShowVisuals` | true | The sticks' dots, rings and poles |

`RightFrame` (`Func<Basis>?`) gives the right hand's reference, for example a map's direction; by default both
sticks measure in the camera's heading when the pinch started. All settings: `Config` (`FlightSticksConfig`). The
values are starting points to tune on your device; see [flight sticks](../../../docs/godot-game.md#flight-sticks-game-kit).

### XrConsole, XrGameCues, XrFeedback, XrRadialMenu (game kit)

- `XrConsole`: an `XrButtonGroup` of slots that change role (`SetSlot(index, role, text, hold, visible)`, `Ran(role)`).
  A new role, or a slot shown again, keeps it hidden for `SwapArmMs` (2 s) and drops a press or hold in progress.
- `XrGameCues`: multi-note cues (`Start`, `Gate`, `Finish`, `Record`, or `Tones(eachS, notes...)`).
- `XrFeedback.Pulse(target, cue)`: XR controllers and ordinary gamepads vibrate; a bare hand hears the cue.
- `XrRadialMenu`: a ring of registered `XrAction`s that need no confirmation.

See [console, cues, feedback and radial menu](../../../docs/godot-game.md#console-cues-feedback-and-radial-menu-game-kit).

### XrHandMenu

```csharp
var menu = new XrHandMenu
{
    Commands = new[]
    {
        new XrCommand("home", "Home", () => GoHome()),
        new XrCommand("next", "Next", () => NextPage(), new[] { "next", "forward" }),
    },
};
AddChild(menu);
```

Hold one hand open with the palm toward your eyes: after `DwellMs` the commands appear as buttons on a panel beside
that palm (on the side toward the body's centre, facing you), and the other hand's index finger pokes them; the
click fires as the finger pulls back and runs the command. The layout is the Kotlin toolkit's: two columns up to four
commands, three after that, eight at most (further commands are not shown). The menu hides after the palm has been
down for the grace time. Place the node anywhere: it moves itself to the hand. A pinch at its buttons does nothing,
button groups and far pointers leave them alone, and a shown menu stops far rays.

| Property | Default | Meaning |
|---|---|---|
| `Commands` | empty | The `XrCommand`s shown (assigning rebuilds the buttons) |
| `MetresPerDp` | 0.4 x 0.868 mm | Scale: buttons of about 33 mm |
| `AutoProfile`, `Profile` | true, from the device | System-gesture mitigations (below) |
| `PalmUp`, `Poke`, `Constraint` | core defaults | `PalmUpConfig` (its `DwellMs` comes from `Profile`), `PokeConfig`, `HandConstraintConfig` |
| `FarSelect` | false | Also select with the other hand's ray and pinch (poke wins near the menu) |

Signals `Shown`, `Hidden`, `CommandClicked(id)`; state `IsShown`, `Side`, `State`, `Buttons`.

**System gestures.** Android XR and Meta Quest each have a system gesture that starts like the menu's (Pico is
expected to be similar; not checked yet): an open palm toward the eye, then a pinch, opens the system UI. `XrHandMenuProfile` holds the mitigations: `OnlySide` (raise
the menu with one hand only), `PinchSuppressM` (a pinching palm does not raise it, and a shown menu hides when its
own hand pinches) and `DwellMs` (a longer hold before it shows). `XrDevice.Family` tells the headset family from the
OpenXR runtime and system names and the device model (check `XrDevice.Describe()` on your device, or set
`XrDevice.Override`), and `XrHandMenuProfile.For(family)` picks a starting point:

| Family | Profile | Values |
|---|---|---|
| Android XR, Meta Quest, Pico | `SystemGesture` | Left hand only, 35 mm pinch suppression, 500 ms dwell |
| Unknown (editor, desktop, tests) | `Default` | Both hands, no suppression, 300 ms dwell (the shared defaults) |

These are starting points, not measured values: try the menu on each device you ship on, and tune them (or fall back
to fixed buttons or voice where the conflict cannot be avoided).

### XrFarPointer

```csharp
AddChild(new XrFarPointer { Side = HandSide.Right });
```

A hand ray (from the index knuckle, pointing away from an estimated shoulder pivot; hidden while the palm faces you
or up) that selects the buttons of every `XrButtonGroup` from a distance: the ray hovers a button, a pinch that
starts on it presses it, and releasing the pinch on it clicks it once. A pinch already held when the ray arrives does
nothing, and moving off the button cancels the press. The nearest hit wins; a group's `Bounds` (its panel's face), an
`XrPanel` with `BlocksFarRay`, a shown hand menu and an object with an `XrObjectManipulator` stop the ray, so targets
behind them are not reached. Near input
wins: while the fingertip or pinch point is over a panel and within `NearWinsWithinM` (0.07 m) of its face, the ray
is off and poke or pinch-at-button acts instead, so a pinch made at a button clicks once. A far press claims the hand,
so it never also starts a stick.

| Property | Default | Meaning |
|---|---|---|
| `Side` | Right | The pointing hand (use one node per hand) |
| `Config` | core defaults | `FarPointerConfig`: maximum distance, debounce, hand-ray pivot, pinch thresholds |
| `NearWinsWithinM` | 0.07 | Near input wins within this distance of a face |
| `ShowRay`, `RayLengthM` | true, 0.6 | Draw the ray (to the hit, or this long) and the cursor |

State `Result` (`FarPointerResult`), `NearActive`, `HitGroup`. Lone buttons (without a group) are not far targets.
`Arbiter` and `ArbiterPriority` (0): see [XrInputModality and the arbiter](#xrinputmodality-and-the-arbiter).

### XrInputModality and the arbiter

```csharp
var modality = new XrInputModality();
AddChild(modality);
modality.ActiveChanged += m => GD.Print(m < 0 ? "none" : ((InputModality)m).ToString());
```

Which way the user is interacting (`Active`: `Mouse`, `SurfaceTouch`, `Focus`, `Controller`, `HandPoke`,
`HandRaycast`, `Voice`, ...), from Godot's input events, XR controller buttons and the add-on's buttons, hand menu,
far pointer and voice commands, through the core's `InputModalityTracker`: a new modality takes over once it has kept
coming for `HoldMs` (800). `Report` and `Override` as in the core. Without the node nothing is tracked.

`XrHandMenu`, `XrFarPointer`, `XrObjectManipulator` and `XrPinchStick` take an optional `Arbiter` (`InputArbiter`)
and `ArbiterPriority` (10, 0, 0, -10): with one shared arbiter each hand has one owner at a time, by priority, then distance, and an engaged
owner (pressing, holding, a placed stick) keeps it. Unset, nothing changes. See the
[Godot guide](../../../docs/godot.md#input-modality-and-arbitration).

### XrObjectManipulator, XrBoundsControl, XrAppBar

```csharp
var manipulator = new XrObjectManipulator { HalfExtents = new Vector3(0.05f, 0.05f, 0.05f) };
cube.AddChild(manipulator);
manipulator.AddChild(new XrBoundsControl());
var bar = new XrAppBar { AdjustText = "Adjust", DoneText = "Done", RemoveText = "Remove" };
manipulator.AddChild(bar);
bar.RemovePressed += () => cube.QueueFree();
```

`XrObjectManipulator` moves its parent (or `Target`) with the hands, through the core's `ObjectManipulator`: a pinch
that starts at the object holds it near, a pinch that starts with the hand ray on it holds it from afar, two hands
move, turn and scale it. The bounds are a box of `HalfExtents` (unscaled) centred on the target's origin; the
target's uniform scale is the manipulation's scale (keep its parents unscaled). A transform set by your code while
nothing holds the object is the new start. No physics body is needed; for physics pickup and throwing use Godot XR
Tools' `function_pickup`.

| Member | Default | Meaning |
|---|---|---|
| `Target`, `HalfExtents`, `Enabled` | parent, 0.05 m each, true | What moves, its bounds, on or off (off lets go) |
| `NearGrabM`, `NearHoverM` | 0.03, 0.08 | Near grab and hover distances from the bounds |
| `FarGrab`, `FarDistanceGain`, `MinFarDistanceM` | true, 2, 0.2 | Far grab with the hand ray: push and pull gain, nearest distance |
| `AllowMove`, `AllowRotate`, `AllowScale`, `KeepUpright`, `MinScale`, `MaxScale` | true, true, true, false, 0.25, 4 | What grabs may change |
| `Config` | core defaults | `ObjectManipulatorConfig`, all of the above plus pinch and ray tuning |
| `Smooth`, `Smoothing` | false, null | Smooth the held object's motion (a One-Euro filter and a short tracking-loss grace; `Smoothing` for your own `ManipulationSmoothing`). Turn on for real hands |
| `RayPaddingDeg` | 0 | A hand ray within this angle of the bounds still hits them (1.5 to 2 for small or far objects) |
| `TransformConstraints` | empty | The core's `TransformConstraint`s (`TransformConstraints.MoveAxes(...)` and the others), run in order on every grab |
| `Arbiter`, `ArbiterPriority` | null, 0 | Optional `InputArbiter`: claim hands near or pointing at the object, lose hands another owner has |

Signals `GrabStarted`, `GrabEnded`; state `State` (`ManipulationState`), `IsGrabbed`, `Box`; `Release()`. A hand that
presses a button, or whose ray meets a button group, a blocking panel, a shown hand menu or another manipulated
object first, does not grab until its pinch opens; a grab claims its hand (`XrHandClaims`), so a stick on it lets go.

`XrBoundsControl` (under the manipulator) draws the box and its handles, corner cubes to scale and edge spheres to
turn, and makes them grabbable near or with the ray. Its `Visible` is the switch. `NearRadiusM`, `FarRadiusM`
(0.03, 0.05), `ScaleHandles`, `RotateHandles`, `HandleSizeM`, `EdgeWidthM`, `Config` (`BoundsControlConfig`).

`XrAppBar` (under the manipulator) is a button group placed under the object, facing the user: Adjust (Done while
`Adjusting`) and, when `Removable`, Remove. Adjust shows the bounds control and Done hides it; Remove only emits its
signal. Labels `AdjustText`, `DoneText`, `RemoveText` are yours (empty by default); `MetresPerDp` (0.434 mm),
`TextHeightM`, `GapM` (0.04 m from the bounds to the plate). Signals `AdjustPressed`, `DonePressed`, `RemovePressed`.

### XrFollow, XrNearMenu, XrHandConstraint, XrSolverChain

Placement nodes: put content under them; each moves itself in world space every frame (their parent's transform is
not used) and waits for a head pose.

- `XrFollow`: a lazy head follow (`FollowSolver`, as MRTK3's Follow for near menus): stays put inside a view cone and
  a distance band, then glides back to its rest spot (0.45 m ahead, 15 degrees below the gaze), facing you. `Config`
  (`FollowConfig`), `Snap()`, `CatchingUp`.
- `XrNearMenu`: `NearMenuPlacement`: follows like `XrFollow` until `Pinned`; `TogglePin()`, `MoveTo(pose)` (pins).
- `XrHandConstraint`: beside one hand (`Side`) on its ulnar side, facing the eye without rolling with the wrist,
  smoothed (`SmoothingHalfLifeMs`); `SizeM` keeps it clear of the hand. With `OnlyWhenPalmUp` (default) it shows only
  while that palm is up, otherwise whenever the hand is tracked; hidden when the hand is gone. For a menu of
  commands, use `XrHandMenu`.
- `XrSolverChain`: runs a `SolverChain` of pose steps on the head pose, smoothed once at the end:

```csharp
var card = new XrSolverChain { Chain = new SolverChain(new[] { PoseSteps.FollowTarget(), PoseSteps.FixedDistance(0.6f), PoseSteps.FaceUser() }) };
```

### XrEntityHighlight, XrDirectionalArrow

Anchoring UI to an entity in the room (see [anchor to an entity](../../../docs/entity-anchoring.md#godot)). Give each
node a fix every frame (`Fix`, an `EntityFix` in the `XROrigin3D`'s local space), or an `IEntityLocator` (`Locator`)
and an `Entity` ID. They move themselves in world space and wait for a head pose. An overlay only shows roughly where
the entity is: it is no measurement and makes no precision claim.

- `XrEntityHighlight`: a rounded outline (`Style` `Outline`, `Glow` or `None`) on a frame at the near side of the
  entity, facing the eye. Solid for a locked fix; dashed with `ApproximateCaption` for an approximate one; nothing for
  a lost one. The line, corners and caption are sized in angle as seen from the eye (`StrokeDeg` 0.2, `CornerDeg`
  0.7, `CaptionDeg` 0.5 degrees), so they look the same at any distance. `Tone = HighlightTone.Alert` uses the theme's
  failure colour for an entity in alarm; say why in the view as well. On a small part far away the line stays on the
  frame, the corners are no rounder than half its smaller side, and the caption goes below the frame
  (`CaptionOutside`), never over the part.
- `XrDirectionalArrow`: a head-locked arrowhead at the edge of the view, pointing toward the entity while it is out of
  view (`EntityIndicator`, with hysteresis); hidden for a lost fix. Set `Config` to the device's indicator half angles.

```csharp
var locator = new FixedPoseLocator();
locator.Set("entity:unit-3", new EntityFix(new Pose3(new Vec3(0f, 1f, -2.5f)), new Vec3(0.6f, 0.9f, 0.6f), FixConfidence.Locked, nowMs));
AddChild(new XrEntityHighlight { Locator = locator, Entity = "entity:unit-3" });
AddChild(new XrDirectionalArrow { Locator = locator, Entity = "entity:unit-3", Config = new DirectionalIndicatorConfig(25f, 15f) });
```

### XrVoiceCommands

Godot has no speech recognition of its own, and the add-on does not include one. `XrVoiceCommands` does everything
after the recogniser: it matches each transcript against its `Commands`' phrases with `CommandMatcher` (exact, then
the longest phrase contained in the text; only enabled commands), runs the match, and shows what was heard on an
`XrMessageBar`.

```csharp
var voice = new XrVoiceCommands { Commands = commands, MessageBar = bar, HeardText = c => $"Heard: {c.Label}" };
AddChild(voice);
// From your recogniser (a platform plugin, an on-device model or a cloud service), for each final result:
voice.Submit(transcript);
```

| Member | Default | Meaning |
|---|---|---|
| `Commands` | empty | The commands a transcript can run (read at each `Submit`) |
| `Matcher` | `new CommandMatcher()` | Aliases and the locale for lower-casing |
| `Submit(transcript)` | | Runs the match and returns it, or null |
| `MessageBar`, `MessagePriority`, `HeardMs` | null, 1, 1500 | Where and how long the heard feedback shows |
| `HeardText`, `UnmatchedText` | label, nothing | Your text for the bar (the add-on has no user-visible strings) |
| `TextInput`, `TextBox` | false | A text box at the bottom of the window that submits typed transcripts, for the desktop and the editor |

Signals `Heard(commandId, transcript)` and `Unmatched(transcript)`; `HeardLabel` and `HeardId` until `HeardMs` has
passed. While the text box has the focus, `XrHandSim` ignores the keyboard.

### Themes: XrStyle

`XrStyle.Theme` is the core's `XrThemes.Additive` on additive (optical see-through) displays and
`XrThemes.Passthrough` on alpha-blend (video see-through) and opaque ones, read from the primary XR interface's
environment blend mode; Additive when there is no XR session. Set `XrStyle.Override` to any `XrTheme` to choose.

### Device profiles: XrDeviceProfiles

`XrDeviceProfiles.Current` is the built-in device profile for the headset (`DataMesh.Xr.Spec.BuiltInDeviceProfiles`):
`Override` when set, else the profile for `XrDevice.Family`, with the display kind from the OpenXR blend mode and the
field of view from the head camera's projections read at run time. Pass it to `LayoutLimits.Of` for the UI
validator. `XrDeviceProfiles.Detected` gives how it was chosen and the evidence; log it on your device. See
[Godot: device profiles](../../../docs/godot.md#device-profiles).

### XrUiHost

Shows a UI description (`datamesh-xr-ui/1.0` JSON, for example one an AI generated) with the nodes below, after the
parser, the renderer's own check, the validator and the geometry probe's card checks (field of view, keep-out) have
passed it; otherwise the current view stays and `Rejected` says why. Buttons run only actions registered in an
`XrActionRegistry`; one that needs a confirmation is held to confirm. Cards go to their slots' poses from the layout
limits and the device profile. A new view waits while a hand holds a control (`Transition`, up to 2 s), keeps a card
that has not moved in place, and fades the others in.

```csharp
var host = new XrUiHost();
AddChild(host);
host.Configure(actions, data, LayoutLimits.Of(RuleProfiles.IndustrialGlasses, XrDeviceProfiles.Current).OrThrow(), audit: true);
await host.Submit(json);
```

See [Showing a view](../../../docs/godot.md#showing-a-view).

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
- `XrText.MissingGlyphs(text, font, locale)` and `XrText.MissingGlyphs(locales, useCjkFallback)`: the characters a
  font cannot draw, for one text or for every translated message of each locale. Run it on each device you ship on.

### XrSession and XrDeviceCheck

`XrSession.Start(GetViewport(), new XrSessionOptions(PreferPassthrough: true))` enters XR when an OpenXR runtime runs
(false otherwise), picks the `AlphaBlend` blend mode, else `Additive`, with a transparent background, and asks for
the hand-tracking permission on Android. `XrSession.Paused` and `Resumed` are raised once per change when the session
loses or regains the focus or the app goes to the background and back. `XrDeviceCheck` (debug builds only: add it
inside `#if DEBUG`) answers adb keys: `0` logs the messages with missing glyphs, `7` and `8` change the render scale.
Its log lines start with `XRCHECK`. See [session set-up](../../../docs/godot.md#session-set-up).

### XrMessageBar

One hint at a time: `Post(id, text, priority)` and `Remove(id)`; the bar shows the highest priority (the latest among
equals), at most two lines, and hides when empty. `Post(id, text, priority, durationMs)` removes the message after
that many milliseconds (on `XrHandSource.Clock`), so the next one shows again; posting the same id again starts the
time over, and posting it without a duration keeps it.

### XrSynth

`XrSynth.CueStream(XrCue.Press | Release | Confirm | Hover)` (the Android toolkit's tone recipes), `LoopNoise`
(seamless low-pass noise), `Normalize`, and `Stream(rate, loop, left, right)`. A looping stream carries
`LoopPad` (8) samples after `LoopEnd`: Godot's player reads the `LoopEnd` sample itself, which on Android can fall on
a guard page past the buffer and crash.

### XrHandSim

Registers two `XRHandTracker`s with `XRServer.AddTracker`, so your code reads them exactly like real hands (it leaves
real trackers alone unless `ReplaceExisting`). From code: `SetHand(isLeft, position, HandPose.Open | Pinch | Point)`,
`SetTracked(isLeft, tracked)`, `HandPose.PalmUp` (palm toward the head, for the hand menu), and
`AimAt(isLeft, point, pinch)` (poses the hand so its ray passes through a point). Without a real head it also
registers a `head` tracker (`HeadTransform`). Keyboard (`KeyboardEnabled`): `Tab` switches hands, `W`/`S`
forward/back, `A`/`D` left/right, `Q`/`E` down/up (`Shift` fine), hold `Space` to pinch, `F` points the index, `P`
turns the palm up, `T` toggles tracking; ignored while a text field has the focus.
`FixedStepMs` replaces the wall clock by a virtual one for repeatable runs. Replay: `Play(XrHandSim.Load(path),
loop)` on the clock, or `PlayFrameByFrame(recording)` (each frame once, at its recorded spacing). Recordings use the
toolkit's JSON Lines format (docs/recording.md), the same files as the Android toolkit and `conformance/`.

## Demo and tests

The repository's `godot/` folder is a project with a self-playing demo (`demo/demo.tscn`, the main scene; press any
key to drive the hands yourself) and headless tests: `godot/tests/run.sh <godot binary>`. The demo also shows the
hand menu, the far ray on a far panel, a voice text box (type `next`, `back`, `home` or `help` and press Enter) and a
cube to grab, adjust with its handles and pull with the ray.
