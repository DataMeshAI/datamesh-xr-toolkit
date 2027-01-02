# Godot plugin

The toolkit's hand interactions for Godot 4.8 .NET apps on OpenXR headsets, made for Android XR, Meta Quest and Pico.
The plugin has not been run on a device yet: on each of them it is expected to work, untested (see
[Verified and pending](#verified-and-pending) and the [device tiers](../README.md#devices)). The
add-on lives in [`godot/addons/datamesh_xr_toolkit/`](../godot/addons/datamesh_xr_toolkit/); its
[README](../godot/addons/datamesh_xr_toolkit/README.md) covers installation and every node.

## What it is

Two layers, both C#:

- **Core** (`Core/`, pure C# without Godot references): the same interaction logic as the Kotlin libraries, with the same type
  names and thresholds: pinch with optional adaptive release, poke, pinch-drag stick, tracking-loss grace,
  poke-or-pinch buttons with aim memory, hold to confirm, interaction state, commands, theme presets, the recording
  format; since 0.2 also palm up (`PalmUpRecognizer`), the hand menu's logic (`HandMenuEngine`, `HandMenuLayout`), the
  hand ray and far pointer (`HandRay`, `FarPointer`), the solvers a hand menu and a near menu need
  (`HandConstraintSolver`, `FollowSolver`, `NearMenuPlacement`), solver chaining (`SolverChain`, `PoseSteps`) and voice
  command matching (`CommandMatcher`); since 0.3 also input modality tracking (`InputModalityTracker`) and hand
  arbitration (`InputArbiter`); since 0.7 also the [UI description](spec/ui.md) parser (`Core/Spec`, see
  [UI descriptions](#ui-descriptions)), anchoring to an entity: the locator types (`Core/Entity`),
  `BesideAnchor`, `DirectionalIndicator`, `EntityIndicator`, `EntityHighlight` and `HighlightFrame` (see
  [anchor to an entity](entity-anchoring.md#godot)); and the context inputs (`Core/Context`: `IGazeTargetSource`,
  `IRecognisedPartSource`, `ITaskStepSource` and their settable sources, and `HeadGazeTargetSource`, see
  [context inputs](context-inputs.md#godot)); since 0.7.1 also head-gaze dwell (`DwellConfig`,
  `DwellTimer<TKey>`, `HeadGazeDwell`, `DwellResult`, see [dwell](dwell.md)) and `FarHit.EntityIn`; since 0.9 the game kit's
  stick logic (`Core/Kit/Game`: `AxisShape`, `StickShaping`, `FlightSticks`, `FlightSticksConfig`, `FlightAxes`, see
  [flight sticks](godot-game.md#flight-sticks-game-kit)). Time is always the caller's millisecond timestamp.
  `dotnet test godot/dotnet/DataMesh.Xr.Core.Tests` runs its unit tests and every case in
  [conformance/](../conformance/README.md), `conformance/ui` included, against the Kotlin results. A case whose
  subject the plugin does not implement yet is reported as skipped.
- **Nodes** (`Nodes/`): `XrHandSource` (OpenXR hand trackers to `HandsFrame`), `XrButton3D` / `XrButtonGroup`,
  `XrPinchStick`, `XrStyle` (theme by blend mode), `XrPanel`, `XrLabel` / `XrText`, `XrMessageBar`, `XrSynth`,
  `XrHandSim`; since 0.2 also `XrHandMenu` (palm-up hand menu of `XrCommand`s, with per-device system-gesture
  profiles from `XrDevice`), `XrFarPointer` (hand ray and pinch on button groups), the placement nodes `XrFollow`,
  `XrNearMenu`, `XrHandConstraint` and `XrSolverChain`, and `XrVoiceCommands` (transcripts to commands); since 0.3
  also `XrInputModality` (the active input modality) and object manipulation: `XrObjectManipulator`,
  `XrBoundsControl` and `XrAppBar` (see [Object manipulation](#object-manipulation)); since 0.7
  also `XrEntityHighlight` and `XrDirectionalArrow` (see [anchor to an entity](entity-anchoring.md#godot)) and `XrUiHost`,
  the renderer of UI descriptions (see [Showing a view](#showing-a-view)); since 0.9 the game kit's
  `XrFlightSticks` (`Kit/Game/`, two-hand flight sticks on two `XrPinchStick`s, see
  [flight sticks](godot-game.md#flight-sticks-game-kit)) and its `XrConsole`, `XrGameCues`, `XrFeedback` and
  `XrRadialMenu` (see [console, cues, feedback and radial menu](godot-game.md#console-cues-feedback-and-radial-menu-game-kit)), and `XrSession` (blend mode, hand-tracking permission,
  pause and resume), `XrText.MissingGlyphs` and the debug-only `XrDeviceCheck` (see [session set-up](#session-set-up)).

![Godot demo: a simulated left palm raises the hand menu and the right index finger pokes "Next"](images/godot-hand-menu.png)

![Godot demo: the right hand's far ray presses a button on a panel a metre away](images/godot-far-ray.png)

![Godot demo: a cube with its bounds handles shown, scaled by a corner handle, with its app bar showing Done and Remove](images/godot-manipulation.png)

The screenshots come from the self-playing demo on the virtual clock: `godot/tests/screenshots.sh <godot binary>`
renders them again (it needs a display).

It builds on Godot's own OpenXR support (`XRHandTracker`, 26 joints in the same order as the toolkit's `HandJoint`).
General pointers, physics pickup and locomotion are left to [Godot XR Tools](https://github.com/GodotVR/godot-xr-tools);
the nodes work alongside its `XROrigin3D` / `XRController3D` setup.

Voice: Godot has no speech recognizer of its own, and **speech recognition is out of scope for the plugin in 0.2**:
it neither records audio nor ships a recognizer. The core matches transcripts your app gets from an engine of its
choice (`CommandMatcher`, the same rules as the Kotlin toolkit). See [Plugging in a recognizer](#plugging-in-a-recognizer). The core's solver chain has
no surface step (the Kotlin one hit-tests world anchors; in Godot use a physics ray cast in your own `PoseStep`).

Allocation: the core's per-frame paths that return a value (pinch, tracking grace, hold, palm up, hand ray, stick,
follow, hand constraint, solver chain) allocate nothing per frame; paths that return a result object (poke,
poke-or-pinch, far pointer, hand menu) stay within the ceilings checked by `AllocationTest`.

## Plugging in a recognizer

`XrVoiceCommands` does everything after recognition: matching, running the command and the heard feedback on an
`XrMessageBar`. Feed it final transcripts from whatever recognizer suits your app and devices:

```csharp
var voice = new XrVoiceCommands { Commands = commands, MessageBar = bar, HeardText = c => $"Heard: {c.Label}" };
AddChild(voice);
myRecognizer.FinalResult += text => voice.Submit(text);   // your recognizer's event, on the main thread
```

- **On Android XR devices**, wrap the platform's `SpeechRecognizer` in a Godot Android plugin (or reuse the Kotlin
  toolkit's `toolkit-voice` engines inside one) and call `Submit` from its result signal. Ask for the
  `RECORD_AUDIO` permission in the export preset and at run time.
- **Offline or on other headsets**, an on-device model (for example a Vosk or Whisper binding for Godot) or a cloud
  service works the same way: only final results go to `Submit`; partial results can be shown by your own UI.
- **In the editor and on the desktop**, `TextInput = true` shows a text box at the bottom of the window whose lines
  go to `Submit`, so voice flows can be tried and tested without a microphone. `XrHandSim` ignores the keyboard
  while the box has the focus.
- The Kotlin toolkit's `PushToTalk` (listen only while a button is held) and the four-finger palm-up gesture that can hold it
  (`FourFingerPalmUpRecognizer`) are not ported: start and stop your recognizer from your own button.
- Call `Submit` on the main thread (use `CallDeferred` from a recognizer's worker thread). Recognisers that return
  several alternatives: match each in order with `Matcher.Match` and submit the first that names a command.

Tutorials: [G1, a row of buttons](tutorials/g1-button-row.md),
[G2, simulated hands and replay](tutorials/g2-simulated-hands-and-replay.md) and
[G3, a hand menu](tutorials/g3-hand-menu.md).

## Object manipulation

`XrObjectManipulator` lets the hands grab, move, turn and scale any `Node3D` with the same rules as the Kotlin
toolkit's `ObjectManipulator` (see [manipulation](manipulation.md)): a pinch that starts at the object holds it near,
a pinch that starts while the hand ray points at it holds it from afar (it slides along the ray and comes nearer or
goes farther as the hand pulls or pushes), and two hands move, turn and scale it between them. `XrBoundsControl` adds
corner handles (scale) and edge handles (turn), and `XrAppBar` a row of buttons under the object: Adjust shows the
handles, Done hides them, Remove asks the app to remove the object.

```csharp
var manipulator = new XrObjectManipulator { HalfExtents = new Vector3(0.05f, 0.05f, 0.05f) };
cube.AddChild(manipulator);                       // moves its parent; or set Target
manipulator.AddChild(new XrBoundsControl());
var bar = new XrAppBar { AdjustText = "Adjust", DoneText = "Done", RemoveText = "Remove" };
manipulator.AddChild(bar);
bar.RemovePressed += () => cube.QueueFree();
manipulator.TransformConstraints = new[] { TransformConstraints.MoveAxes(true, false, true) };   // keep the height
```

- **The object.** Any `Node3D`; no physics body is needed. Its bounds are a box of `HalfExtents` (unscaled, along
  its local axes) centred on its origin, so centre the meshes on the origin. Its uniform scale is the manipulation's
  scale; keep its parents unscaled. A transform your code sets while nothing holds the object is the new start.
- **Settings.** `NearGrabM`, `NearHoverM`, `FarGrab`, `FarDistanceGain`, `MinFarDistanceM`, `AllowMove`,
  `AllowRotate`, `AllowScale`, `KeepUpright`, `MinScale` and `MaxScale` are exported (the core's defaults, starting
  points to tune on a device); `Config` holds them all, with the pinch and ray tuning. Signals `GrabStarted` and
  `GrabEnded`; state `State` (`ManipulationState`), `IsGrabbed`, `Box`; `Release()`.
- **Smoothing and padding (plugin 0.5).** `Smooth` (exported, off by default) smooths the held object's motion with
  the core's `ManipulationSmoothing` (a One-Euro filter, and a short tracking-loss grace); set `Smoothing` for your own
  tuning. `RayPaddingDeg` (exported, 0) lets a hand ray that passes within that angle of the bounds still hit them, for
  small or far objects; the arbitration and occlusion tests use the same padded test (`ObjectManipulator.RayHit`).
  Turn both on for real hands (`Smooth = true`, `RayPaddingDeg = 1.5`). Same semantics as Kotlin, checked by the
  `manip-*-smoothed` and `manip-far-padded` conformance cases ([manipulation: smoothing](manipulation.md#smoothing)).
- **Far-grab grace (plugin 0.5.1).** `FarGrabGraceMs` (exported, 200) and `FarGrabGraceDeg` (exported, 5): a far pinch
  grabs the object the ray was on just before, even when closing the fingers moved the ray off it; the node's
  arbitration keeps the hand during the grace (`ObjectManipulator.FarGrabGrace`). On by default, as in Kotlin; checked
  by the `manip-far-drift` conformance cases ([how a far grab starts](manipulation.md#how-a-far-grab-starts)).
- **Constraints.** `TransformConstraints` takes a list of the core's `TransformConstraint`s, run in order after the
  settings above, on every kind of grab: `MoveAxes`, `RotationAxes`, `FaceUser`, `FixedDistance`,
  `FixedRotationToUser`, `FixedRotationToWorld` and `OnlyIn(phases, constraint)`, or your own subclass. Give each
  manipulator its own instances (they keep per-grab state).
- **Handles.** `XrBoundsControl` draws the box and the handles the settings allow (no corners without scaling, no
  edges without turning, only the vertical edges with `KeepUpright`) and makes them grabbable, near or with the ray.
  The node's `Visible` is the switch. `NearRadiusM`, `FarRadiusM`, `ScaleHandles`, `RotateHandles`, `HandleSizeM`,
  `EdgeWidthM`. The meshes are made at run time.
- **App bar.** `XrAppBar` is an `XrButtonGroup` laid out by `XrAppBarLayout` and placed by `AppBarPlacement` just
  under the object, on the side facing the user. The labels are yours (`AdjustText`, `DoneText`, `RemoveText`; the
  plugin has no user-visible strings); `Removable`, `MetresPerDp` (half a card's 0.868 mm by default: buttons of
  about 31 mm), `TextHeightM`, `GapM` (keep it wider than `NearGrabM`). Signals `AdjustPressed`, `DonePressed`,
  `RemovePressed`; `Adjusting` sets the state from code. Remove removes nothing itself.
- **With other input.** A hand that presses a button, or whose ray meets a button group, its `Bounds`, a panel with
  `BlocksFarRay`, a shown hand menu or another manipulated object first, does not grab, and that pinch stays away
  from the object until it opens. A grab claims its hand (`XrHandClaims`), so a stick on it lets go; the object stops
  `XrFarPointer` rays, so a button behind it is not pressed. With several engines on one hand, set `Arbiter` (the
  core's `InputArbiter`) and `ArbiterPriority`, as on the other hand nodes (see
  [Input modality and arbitration](#input-modality-and-arbitration)): the manipulator then claims a hand near the
  object or pointing at it, keeps it while it holds the object, and a hand another owner has is lost to it (a pinch
  made meanwhile never grabs). Without `Arbiter` nothing changes.
- **Not included.** Physics pickup, throwing and grab points: use Godot XR Tools' `function_pickup` for those. The
  object is placed in the world; there is no system move as on Android XR.

## Accessibility

The plugin has no screen-reader support for 3D content yet, because Godot offers none to build on:

- Godot 4.8's screen-reader support (AccessKit) is on `Control` nodes only: `accessibility_name`,
  `accessibility_description`, `accessibility_live` and the relation properties. `Node3D` and its subclasses have
  no accessibility members.
- The lower-level `DisplayServer.accessibility_*` functions create elements inside a window. The headset's OpenXR
  view is not a window the screen reader sees, so elements for 3D buttons would have nowhere to live.
- Whether AccessKit works in a Godot app on Android at all has not been checked on a device.

On the desktop, `Control` nodes (for example the `XrVoiceCommands` text box, or your own 2D menus) can use those
properties as in any Godot app. The plugin will add descriptions and announcements for its 3D nodes once Godot has
3D or XR accessibility support to attach them to.

## Simulated hands and replay

`XrHandSim` registers fake `XRHandTracker`s with `XRServer.AddTracker`, so the read path is exactly the one a headset
uses: code written against real hands runs unchanged in the editor, on the desktop and headless. It takes poses from
code or the keyboard and replays recordings in the toolkit's [recording format](recording.md), either on the clock
or frame by frame with the recorded times (the conformance rule). `FixedStepMs` gives a virtual clock for repeatable
runs. It also registers a `head` tracker when there is none (the palm-up gesture and the hand ray need a head pose),
poses a palm-up hand (`HandPose.PalmUp`) and aims a hand's ray at a point (`AimAt`).

## Input modality and arbitration

The core has the Kotlin toolkit's `InputModality`, `ModalityConfig`, `InputModalityTracker` and `InputArbiter`, with
the same rules and defaults (see [input modality](input-modality.md) and
[far interaction](far-interaction.md#several-engines-on-one-hand-inputarbiter)). The only difference in shape: the
tracker's `active` is a `StateFlow` in Kotlin and an `Active` property plus an `ActiveChanged` event in C#, which fires
only when the value changes. The clock is the caller's, as in Kotlin: `new InputModalityTracker(config, clock)`.

**`XrInputModality`** feeds a tracker from Godot's input and from the add-on's nodes. Add one to the scene and read
`Active`, or connect `ActiveChanged` (an `int`: the `InputModality`, or -1 for none):

```csharp
var modality = new XrInputModality();
AddChild(modality);
modality.ActiveChanged += m => dock.Visible = m == (int)InputModality.Controller || m == (int)InputModality.Mouse;
```

| Source | Modality |
|---|---|
| Mouse buttons and motion | `Mouse` |
| Screen touches and drags | `SurfaceTouch` |
| Keys bound to `ui_*` actions, the gamepad D-pad | `Focus` |
| Other gamepad buttons and sticks, XR controller tracker buttons | `Controller` |
| `XrButtonGroup` and `XrHandMenu` buttons a hand is near or pressing | `HandPoke` |
| `XrFarPointer` ray on a target | `HandRaycast` |
| `XrVoiceCommands.Submit` | `Voice` |

Events the engine emulates (mouse from touch, touch from mouse) are skipped. A headset that registers itself as a
gamepad (`XrDevice.IsHeadsetGamepad`, XREAL) and the hand-interaction profile (hands shown as controller trackers) are
not counted as controllers. A hand tracker whose `HandTrackingSource` is `Controller` (joints made up from a
controller) reports `Controller` instead of a hand modality. Report anything else with `Report`; `Override` fixes the
choice until `Override(null)`. While an `XrHandSim` drives hands from the keyboard, key events are not counted as
focus input (its Tab and Space are also `ui_*` keys). `HoldMs` (800) and `Config` are the tracker's settings; the clock is
`XrHandSource.Clock`, so the simulator's virtual clock applies too. Without the node the add-on's nodes report
nothing and behave as before.

**Arbiter.** `XrHandMenu`, `XrFarPointer`, `XrObjectManipulator` and `XrPinchStick` have an optional `Arbiter`
property (an `InputArbiter`) and an exported `ArbiterPriority` (10, 0, 0 and -10). Set the same arbiter on the nodes, and use it from your own code
for your own engines. Once per frame, before the first of them updates, each node claims or releases its hand from the
whole frame and its previous result (the current owners first, as the Kotlin recipe asks): the menu claims the
selecting hand while it is over the menu (or, with `FarSelect`, while its ray is on it) and keeps it while it presses;
the far pointer claims while its ray is on a button group (distance: the hit's) and keeps it while it presses or while
the hand it owns pinches; the manipulator claims a hand near the object or whose ray meets it and keeps it while it
holds the object; a placed stick holds its hand until it ends. Each node then sees the hands another owner
has as lost. Without an arbiter (the default) nothing changes.

```csharp
var arbiter = new InputArbiter();
pointer.Arbiter = arbiter;
stick.Arbiter = arbiter;
// Your own object, grabbed by the right hand: the pointer and the stick no longer see that hand.
if (arbiter.Claim(HandSide.Right, myObject, priority: 5, distanceM: hitM, engaged: grabbing)) { /* use the hand */ }
```

`XrHandClaims` stays as it is and is a different thing: a same-frame convention between the add-on's own nodes (a
pressed button makes a pinch stick let go). `InputArbiter` is the app-level owner, with a priority and a distance,
across engines (the add-on's nodes and your own).

## UI descriptions

`DataMesh.Xr.Spec` reads the [UI description format](spec/ui.md) `datamesh-xr-ui/1.0`, the same JSON the Kotlin
`toolkit-spec` module reads, with the same checks: strict JSON and UTF-8, the size, depth, node and text limits, the
closed node set and where each node may go, IDs, placeholders, kits, anchors and versions. The type names are the
Kotlin ones, with C# casing (`XrUiDoc.Parse`, `XrUiParseResult.Issues`, `XrUiSlot.BesideAnchor`); the enums' JSON
values come from `ToJson()`.

```csharp
using DataMesh.Xr.Spec;

XrUiParseResult result = XrUiDoc.Parse(json); // a string, or UTF-8 bytes
if (!result.Ok)
{
    foreach (XrUiIssue issue in result.Errors) GD.PrintErr(issue); // error limit.text at root.children[0].text (3:20): ...
    return;
}
XrUiDoc view = result.Doc!;
IReadOnlyList<string> actions = view.ActionIds(), data = view.DataIds();
```

It never throws for bad input: every issue has the code, the path, the line and column and the English message the
Kotlin parser gives, sorted the same way, so an app or an AI gets the same report on both. `ToJson()` writes the
same canonical form (numbers that are not whole are compared by value, as the spec says). The parse cases in
`conformance/ui` (subject `ui-parse`) check this in `dotnet test`; the parser is pure C#, not per frame.

### Validation

A game uses the same checks: the [Godot game example](godot-game.md) shows its HUD under `MixedRealityGame@1`.

The [validator](spec/validation.md) is ported too, with the rule profiles, device profiles and their intersection:
`RuleProfiles.IndustrialGlasses`, `RuleProfiles.ImmersiveVR` and `RuleProfiles.MixedRealityGame`, custom profiles from JSON (`RuleProfile.FromJson`),
`DeviceProfile.Builder`, `LayoutLimits.Of(rule, device)` and `XrUiValidator`. A view gets the same findings (rule,
severity, path and message), in the same order, and the same report hash as on Kotlin:

```csharp
LayoutLimits limits = LayoutLimits.Of(RuleProfiles.IndustrialGlasses, device).OrThrow();
var actions = new Dictionary<string, XrUiConfirm> { ["view.sensor"] = XrUiConfirm.None, ["record.submit"] = XrUiConfirm.Hold };
var validator = new XrUiValidator(limits, actions, data.Contains, audit: true);
ValidationReport report = validator.Validate(json);
if (!report.Ok) foreach (Finding f in report.Errors) GD.PrintErr(f); // error V-ACT-001 at root.children[1].action: ...
```

`LayoutLimits.Of` returns `LimitsResult.Incompatible` when the profiles do not intersect; then no generated view can
be shown. The layout estimate (`XrUiLayout.SizeDp`) is the Kotlin one. The `ui-validate` cases in `conformance/ui`
check all of it in `dotnet test`.

C# has no kit sizes yet: Kotlin's `XrUiKitSizes` (`XrUiValidator(..., kitSizes)`, a kit's own estimate of its nodes)
is not ported, so an installed kit's nodes always get the nominal 320 by 160 dp here. Without an installed kit the two
give the same findings and hash, and no conformance case depends on kit sizes.

Kotlin's `XrUi` builder is not ported: write the JSON. To show a description, see [Showing a view](#showing-a-view).

### Agent tool schemas

The [agent tool export](spec/agent-tools.md) is ported too: `XrToolSchema.Export(actions, catalog, limits)` writes the
document a program that generates views is handed (the node catalog, the registered actions and the confirmation each
gets, the effective limits and the `validate_ui` tool definition), and `XrToolSchema.ValidateUi(validator, arguments)`
runs a `validate_ui` call. For the same inputs both give the Kotlin text byte for byte; see
[the spec's Godot section](spec/agent-tools.md#godot) for an example. `dotnet test` compares the export with the pinned
`docs/spec/agent-tools.example.json` and runs `validate_ui` on every `ui-validate` case. No action is exported as a
tool a model can call. Kotlin's `IndustrialToolKit` is not ported: describe kit nodes with your own `XrToolKit`.

### Slot poses

`DataMesh.Xr.Render.XrUiPlacement` is the C# port of Kotlin's [slot poses](render.md#slot-poses): where each card of a
view goes, from the layout limits (rule profile and device profile), the head pose and the anchored entities' fixes.
It is pure C# (no engine types), with the same rules and numbers: the `below` and `dock` row under the keep-out,
centred on the line of sight to the view's anchored entity when it has a fix (`XrUiPlacementConfig.Reference`), a
`beside-anchor` card beside its entity by `BesideAnchor` within the field of view (in the row as a `below` card
instead, the keep-out applied, when its entity is not found or it fits on neither side, with a note), `hand` cards not placed, `world` cards ahead where the limits
allow them. `XrUiCards.Of` lists a view's cards as the renderer shows them, with the default slot filled in and every
kit node without a fallback reported (`render.unsupported`).

```csharp
using DataMesh.Xr.Render;

XrUiPlacement placement = XrUiPlacement.Place(view, limits, head, anchor => locator.Locate(anchor.EntityId));
foreach (XrUiCardPose card in placement.Cards)
    if (card.Pose is Pose3 pose) GD.Print($"card {card.Index} ({card.Slot.ToJson()}) at {pose.Position}, {card.WidthM} m wide");
```

Take the head pose once, when the view is shown, not every frame, so the cards do not follow the head. Poses are in the
space of the head pose you pass (the XROrigin3D's local space for `XRServer`'s head pose). The `ui-place` cases in
`conformance/ui`, written by the Kotlin renderer, check every number in `dotnet test`.

### Showing a view

`XrUiHost` (in `Nodes/`) is the plugin's renderer, the counterpart of toolkit-render's [`XrUiHost`](render.md): it
shows a description with the add-on's own nodes, runs only the actions the app registered and reads only the data the
app supplies. It covers the core node set; a kit node shows its fallback.

```csharp
using DataMesh.Xr.Render;

var actions = new XrActionRegistry()
    .Register(new XrAction("view.sensor", XrUiConfirm.None, _ => ShowSensorView()))
    // The name is what the wearer confirms: shown beside the button and in the prompt, whatever the label says.
    .Register(new XrAction("record.submit", XrUiConfirm.Hold, "Submit record", call => SubmitRecord(call)));
var data = new MutableXrUiData();
var host = new XrUiHost();
AddChild(host);
host.Configure(actions, data, LayoutLimits.Of(RuleProfiles.IndustrialGlasses, XrDeviceProfiles.Current).OrThrow(), audit: true);
host.OnRejected += r => GD.PrintErr(r);          // why a description was refused
await host.Submit(viewJson);                     // parsed and checked on the thread pool, shown on the main thread
data.Set("pump-b.temp", new XrUiDatum("86.4", XrUiLevel.Alarm));   // values change; the view redraws
```

![Godot: the pump overview drawn by XrUiHost on the XREAL Aura's limits, below the line of sight](images/godot-ui-pump-overview.png)

- **Checks.** A description is shown only if it passes the parser, the renderer's own check (`render.unsupported`
  for a kit node without a fallback) and the pre-display check: with layout limits, `XrUiPreDisplayCheck` (the
  validator under the limits, with the registry's actions and the data source's IDs) unless `Configure` is given
  another `XrUiCheck`. A refused description changes nothing: the current view stays and `Rejected` (a signal) and
  `OnRejected` (an event with the `XrUiRejection`) say why. When descriptions arrive faster than they are checked,
  only the last one submitted is shown. After the validator passes, `XrUiProbe` (the geometry probe) places the
  cards as the renderer does and checks them against the field of view (`probe.fov`; without one, the view budget:
  each card within half the horizontal budget plus 1 % for the bulge of a tilted card, all the cards within the
  vertical budget as a span, with the note `fov unknown, used view budget`) and the central keep-out
  (`probe.keep-out`), at the levels of `V-LAYOUT-001` and `V-LAYOUT-002`. `XrUiPreDisplayCheck(probe: new
  XrUiProbeConfig(BelowTopDeg: ...))` tells it where your app puts the `below` row; `Last.Probe` and
  `Last.ProbeNanos` report what it found. With a scene, `new XrUiProbeConfig { Scene = () => scene }` (an
  `XrUiProbeScene`: the head pose the view is placed from and the entities' fixes, in the host's parent's space, read
  once per view on the worker), the probe also runs the rough [cover check](render.md#the-cover-check)
  (`XrUiPlacement.Covers`, `probe.cover`, always a warning), and the validator is told the scene has entities
  (`V-ANCHOR-001`). As in Kotlin, the app owns the snapshot: `XrUiHost` does not build one. The
  [godot-arcade example](godot-game.md) passes its rings so. Kotlin's checks of each control
  (`probe.size`) and its runs of the input engines over each control (`probe.reach`, `probe.missed`,
  `probe.wrong-target`, `probe.repeated`) are not ported. The `ui-probe` conformance cases pin the card checks to
  Kotlin's.
- **Switching views.** `host.Transition` is an `XrUiViewTransition`, as in Kotlin's [switching
  views](render.md#switching-views), and is on by default. *Wait for the hands*: a checked view waits while a finger
  or pinch holds one of the current view's controls down, and, with `new XrUiViewTransition(arbiter: arbiter)`, while
  a hand has an owner in the app's `InputArbiter` (a hand menu, a stick, an object being moved). Only the latest
  waiting view is kept. Waiting on the host's own held buttons without an arbiter is an intentional difference from
  Kotlin, whose host without an arbiter never waits (the system pointer claims nothing there): here the buttons are
  the toolkit's own engines, so a press on them counts as a busy hand. It is swapped in when the hands are free, or
  after `deferMaxMs` (2000 ms) anyway
  (`Transition.Forced`). `Submit` returns true when the view is swapped in, false when a later view or `Clear`
  replaces it; `PendingViewId` names the waiting view, and `ViewShown` is emitted at the swap. *Release*: the swap
  releases every owner registered with `Transition.Own` from both hands (the host's own buttons claim nothing in the
  arbiter, so register any engine of yours that belongs to the view). *Same IDs*: a card with the same [node
  ID](render.md#node-ids), slot and size in both views, placed from the same head pose, that moved no more than
  `maxJumpDeg` (2 degrees) and overlaps no card placed anew, keeps its pose and does not fade (`KeptCards`); a head
  pose taken from the tracked head changes between views, so this happens mostly with `HeadOverride`. *Fade*: the
  other cards fade in over `fadeMs` (200 ms) and take no pointer input until they have (`FadingIn`); the first view
  after `Configure` or `Clear` shows at once. The arm delay below is the only arm delay.
  `XrUiViewTransition.None` swaps every view in at once, without a fade. The `view-transition` conformance cases pin
  the logic to Kotlin's.
- **Placement.** With layout limits, each card goes to its [slot pose](#slot-poses), taken once from the head when
  the view is shown (`HeadOverride` replaces the tracked head; `EntityPose` gives the anchored entities' fixes). The
  head, the fixes and the cards are in the host's parent space, so moving the host does not move the cards. A
  `hand` card, and a `world` card the limits refuse, is not drawn: a hand card's commands are in `host.Commands` for an
  `XrHandMenu`. Without limits, the cards stand
  one above the other a metre in front of the node and there is no check unless one is given.
- **Nodes.** Each card is an `XrPanel` at the layout estimate's size, its controls in one `XrButtonGroup` (so poke,
  pinch and an `XrFarPointer` reach them) and each node in the box `XrUiBoxes` gives it: `text`, `value` and
  `status` as `XrLabel`s wrapped to their width; a status level as a circle, a triangle (warning) or a diamond
  (alarm) besides its colour; `button` as `XrButton3D`; `toggle` as an `XrButton3D` with a switch track; `hint` as a
  pill of one line (a longer text is cut with an ellipsis, as in Kotlin); `divider` as a hairline; `icon` as a ring
  (the add-on has no icon glyphs). Text is never shrunk below its size, and is shown as it is (never looked up as a
  translation key). Placeholders show the value or a dash, never stale data.
- **A new view waits for the hands.** Its controls ignore presses for `ArmDelayMs` (250 ms), and after that until no
  finger or pinch holds one of them down (`Arming` says when it is waiting), so a pinch that was held when the view
  changed never presses, or holds, the new view's button under it.
- **Actions.** An unregistered action is drawn disabled and never runs. An action whose confirmation (the stronger of
  its registered consequence and the description's `confirm`, at least the rule profile's) is not `None` is an
  `XrButton3D` with `Hold`: it runs only after the hold completes (by a hand, or the confirm key below), with
  `XrActionCall.ConfirmedBy` `Hold` (the strength) and `ConfirmedWith` saying how: `PointerHold`, `KeyHold`,
  `Accessibility` or `Voice`. Every path goes through `XrActionRegistry`, which refuses a weaker confirmation, and
  such an action is never in `host.Commands`.
- **A press that slips.** Closing a pinch moves the hand ray a little
  ([gotchas](android-xr-gotchas.md#closing-a-pinch-moves-the-ray)). A far pinch that started on a button keeps holding
  or tapping it while the ray stays within the button's face plus `XrFarPointer.PressSlopDeg`: an angle seen from the
  eye, 1 degree by default (about 11 mm at 0.6 m). 1 degree is a starting value to tune on a device, not a precision
  figure; 0 gives the face alone. Beyond it the press is cancelled until the pinch is released, even if the ray comes
  back. Only the button the pinch started on is ever held or clicked: a slide onto a neighbour never fires the
  neighbour, and a slip onto a neighbour's edge within the margin still belongs to the first button. The arm delay,
  the view transition and a list's scroll drag (which suppresses its buttons) apply as before, and a short press still
  runs nothing. The same rule is in the Kotlin renderer ([a press that slips](render.md#a-press-that-slips)); poke and
  pinch-at-button are unchanged. Tested headless with the simulated hands; expected to work, not yet tested on a device.
- **A card's hit margin** (the Kotlin renderer's `XrUiHost.cardHitMarginDeg`, [a press that slips](render.md#a-press-that-slips))
  is not ported: the plugin draws its own far ray and hit-tests the button faces itself, so a slip past a card's edge
  never reaches a panel behind it the way the system's pointer on Android XR does.
- **Only the toolkit runs an action.** As in Kotlin ([actions](render.md#actions)): code that shows its own controls
  (a radial menu, a dock) runs a `None` action through `registry.ToCommand(id, label)`, and puts an action that
  needs a confirmation in a view the host shows. `XrAction`'s `OnInvoke`, the `XrActionCall` constructor,
  `XrActionRegistry.Invoke` and the host state's `Tap`, `Held`, `SetToggle`, `ConfirmPending` and
  `AccessibilityActions` are internal, and a call cannot be copied with another confirmation. `Held` runs only a
  button of the shown view. The one input your code feeds in is speech (`host.OnUnmatchedSpeech`, which the host
  also calls with the unmatched speech of `XrVoiceCommands`): a confirm word runs a button only after its phrase
  armed it, so pass it only what the recognizer heard. In a Godot game this is a rule, not a wall: the add-on is
  compiled into the game's own assembly, so `internal` does not stop the game's code, and the compiler will not
  refuse such a call. Do not make one. In this repository `scripts/check-action-calls.py` (run by CI) refuses it in
  the examples, the demo, the docs and the skill.
- **Names.** As in Kotlin ([names](render.md#names)): `new XrAction(id, consequence, name, onInvoke)` registers what
  the wearer confirms. A button that needs a confirmation shows the name beside its face (caption size in the body text colour, at most
  200 dp, outside the face), and the voice prompt, the screen reader's actions and prompt and `AwaitingConfirmation`
  use it instead of the label. Without one,
  `IndustrialGlasses` refuses the view (`V-ACT-004`). `XrUiBoxes.Layout` and `XrUiPlacement.Place` take the registry's
  levels and names, and size the button with its name.
- **Voice.** Set `host.Voice` to an `XrVoiceCommands` node: the host gives it `VoiceCommands` (the buttons and
  switches that need no confirmation, and the description's `voice` phrases). With `host.VoiceConfirm` set, a
  button's phrase arms a button that needs a confirmation, its prompt shows in an `XrMessageBar` under its card, and a
  confirm word said on its own runs it (`ConfirmedWith` `Voice`); anything else, the timeout and a new view cancel.
- **Focus and the confirm key.** Godot's UI focus belongs to `Control` nodes and the view's controls are 3D nodes, so
  the host keeps its own key focus over the view's buttons and switches, in document order, from Godot's input
  actions: `ui_down`, `ui_right` and `ui_focus_next` move it forward, `ui_up`, `ui_left` and `ui_focus_prev` back
  (wrapping, skipping disabled controls). Nothing has focus until the first of these keys; a new view starts with
  none, also when its card is kept in place by the transition (as in Kotlin, each view's controls are new). The focused control has a full, wider accent border (`host.FocusedControl`; `host.MoveFocus(step)` moves it
  from code). `ui_accept` (Enter, the keypad's Enter and Space in Godot's default input map) clicks a control on its
  release. On a hold button it holds the button down for the same `HoldMs`, with the same bar, and runs it once
  (`ConfirmedWith` `KeyHold`); one press never runs it. Releasing early, any other key or game-pad button, a focus
  move, the window losing focus and a new view cancel the hold. Only a new press starts one: a key already down
  before the button had focus, or before the view was shown, repeats (echo events) and is ignored. Focus moving to a
  list item scrolls it into view. The host takes `ui_accept` only while one of its controls has focus, and a focus
  key only when it moves the focus; with several hosts showing views, each moves its own focus on the same key, so
  show one view with controls at a time. Whether a device's D-pad centre reaches `ui_accept` depends on how Godot
  maps it on that device; add it to `ui_accept` in the input map if it does not. Tested headless with synthetic key
  events; not yet tested with a device's D-pad.
- **Screen reader.** With `host.AccessibilityConfirm` set (`XrUiAccessibilityConfirm(arm, confirm, cancel, prompt,
  timeoutMs)`, your words), a hold button offers the action `arm`; it arms the button and shows its prompt under the
  card, as voice does, and the button then offers `confirm` (tied to that arming) and `cancel`. `confirm` runs it
  (`ConfirmedWith` `Accessibility`); the timeout (10 s by default), `cancel`, any other control and a new view
  disarm it, and a voice confirm word does not run a button the screen reader armed. A plain activation (a click)
  never arms or runs it. Each control also gets a node (`Accessible`) that fills its element in Godot's accessibility
  tree (`AccessibilityServer`) as a button with its label, its click and these actions as custom actions. That engine
  side is unverified: Godot 4.8's screen-reader support (AccessKit) is built around `Control` nodes, its Android
  support is new in 4.8, and whether a screen reader reaches a 3D scene's elements inside an XR session is not known.
  In a windowed run on macOS with `--accessibility always` the elements exist, but Godot asks for their contents only
  while a screen reader is running, so the code that fills them has not run yet; headless,
  `AccessibilityServer.IsSupported()` is false. The two steps themselves are covered by `dotnet test` and the
  headless tests.
- **Lists.** A `list` taller than its 280 dp box scrolls, with an `XrFarPointer`'s hand ray and a pinch: a pinch that
  starts on the list and moves along it past `ScrollConfig.SlopDp` (8 dp) scrolls it, the content following the hand,
  and presses nothing until the pinch is released, even a hold button held still afterwards; a pinch that does not
  move is a press as before. While a pinch that began on the list is held, the hand is claimed, so it never starts a
  pinch stick. Label3D has no clip rectangle, so an item is drawn whole or hidden (a hidden item cannot be pressed),
  and a thin bar beside the list shows where the box is. A hidden button takes no hits at all, so the items scrolled
  out of the box never block the controls drawn where they would be. Poke and pinch-at-button do not scroll. `host.Scrolls` gives
  each list's `XrUiScroll` (`OffsetDp`, `Set`, `EnsureVisible`). A new view's lists start at the top, also in a card
  kept in place (as in Kotlin, where a kept card keeps only its pose).
- **Not ported yet**: the geometry probe's checks of each control (`probe.size` and the engine runs) and kit
  renderers. On Meta Quest, Pico and Android XR the renderer is expected to work and is untested on a device.

`XrUiHostState` holds the same logic without the engine (the checks, which actions run on what, commands, voice and
screen-reader confirmation), so `dotnet test` covers it, and `XrUiScroll` the scrolling.

Kotlin's latency guard ([from submit to swap](performance.md#from-submit-to-swap): `SubmitLatencyTest`, the time
from submit to the swap and a test that nothing of it runs on the main thread) is not ported yet. The plugin's
`Submit` parses and checks on the thread pool too, but there is no test of its time or its threads.

### Device profiles

The five built-in [device profiles](spec/device-profiles.md) are in `BuiltInDeviceProfiles`, with the same values and
sources as Kotlin. Every value says where it comes from (`Sourced<T>.Source`), and `UnverifiedValues()` lists the
ones that are press figures or our own starting points. `XrDeviceProfiles.Current` (in `Nodes/`) picks the profile
for the headset the app runs on:

1. `XrDeviceProfiles.Override`, when set.
2. The existing `XrDevice.Family`: Meta Quest is `MetaQuest3`. Android XR is the model table's profile (matched on
   the runtime, system and model names) or `GenericAndroidXr`. Pico and anything else is `GenericOpenXr` (there is no
   Pico profile yet).
3. The OpenXR blend mode replaces the display kind: `Additive` is optical see-through, `AlphaBlend` video
   passthrough, `Opaque` VR.
4. The field of view from `XRInterface.GetCameraProjections` for the head camera (both eyes) fills `FovHDeg` and
   `FovVDeg`.

Values read at run time have the source `MeasuredRuntime`. `XrDeviceProfiles.Detected` also gives how the profile
was chosen and the evidence, for a diagnostics readout. `XrDeviceFamily` gets no new values: tell profiles apart by
`Id`. `XrHandMenuProfile.For(family)` and `XrDevice.IsHeadsetGamepad` behave as before and read the profiles' system
gestures and gamepad flag; `XrHandMenuProfile.For(profile)` is new.

```csharp
LayoutLimits limits = LayoutLimits.Of(RuleProfiles.IndustrialGlasses, XrDeviceProfiles.Current).OrThrow();
GD.Print(XrDeviceProfiles.Detected.Summary); // for example "meta-quest-3 (Family)"
```

Detection, the blend modes and the projection's field of view are expected to work and untested on a device: until
they are checked there, log `XrDeviceProfiles.Detected.Evidence` on your headset and set `Override` when it is wrong.

## Session set-up

`XrSession` does the set-up that every app repeats, and `XrText.MissingGlyphs` checks that the fonts can draw every
message. Both are in the plugin's core, for games and other apps alike.

```csharp
public override void _Ready()
{
    // Passthrough: AlphaBlend, else Additive, with a transparent background. False for an immersive app.
    bool xr = XrSession.Start(GetViewport(), new XrSessionOptions(PreferPassthrough: true));
    XrSession.Paused += OnPaused;
    XrSession.Resumed += OnResumed;
#if DEBUG
    AddChild(new XrDeviceCheck());   // debug builds only: adb keys 0, 7 and 8
#endif
}

// The events are static: unsubscribe when the node leaves, or they call a freed node after a scene change.
public override void _ExitTree()
{
    XrSession.Paused -= OnPaused;
    XrSession.Resumed -= OnResumed;
}

private void OnPaused() => GetTree().Paused = true;
private void OnResumed() => GetTree().Paused = false;
```

- **`XrSession.Start(view, options)`.** It enters XR only when an OpenXR runtime is running, and returns whether it
  did. Without a runtime (the editor, a desktop, headless tests) it returns false and leaves the viewport alone.
  - With `PreferPassthrough`, it picks the `AlphaBlend` blend mode (video passthrough), else `Additive` (optical
    see-through glasses), else `Opaque`, and makes the background transparent when the room shows through
    (`XrSession.Passthrough`). `XrSession.PickBlendMode` is the choice on its own.
  - On Android it asks for the hand-tracking permission (`XrSession.HandTrackingPermission`) unless it is granted.
    `XrSession.HandTrackingPermitted` tells you whether it is, for example to explain why the hands do nothing.
  - `RenderScale` sets the OpenXR render target size multiplier. The toolkit has no default for it: choose it per
    device (see [render size](#devices)).
- **Pause and resume.** `XrSession.Paused` is raised when the session loses the focus (the system shows its own UI
  over the app), when it stops, or when the app goes to the background. `XrSession.Resumed` is raised once the
  session has the focus again and the app is in the foreground. Each is raised once per change, however many of these
  report it at once. `XrSession.IsPaused` is the current state. The app decides what pausing means: the arcade
  example pauses its scene tree.
- **Missing glyphs.** `XrText.MissingGlyphs(text, font, locale)` returns the characters a font, with its fallbacks,
  cannot draw. `XrText.MissingGlyphs(locales)` shapes every translated message of each locale with the default font,
  with the CJK fallback that `UseCjkFallback` sets for that locale, and returns each message with missing characters.
  Fonts differ between devices, so run it on each device you ship on.
- **`XrDeviceCheck`** (debug builds only). It is a node that answers keys sent with `adb shell input keyevent`, and
  writes its results to the log, each line starting with `XRCHECK`.
  - `0` runs the glyph check over the loaded locales.
  - `7` and `8` lower and raise the render target size multiplier by 0.1 and log the render size, the runtime and the
    gamepads.
  - The class is compiled only where `DEBUG` is defined (the editor and debug exports). A release export does not
    contain it, and `tests/check-release-build.sh` checks this. Add it from code inside `#if DEBUG`, not in a scene.

Tested headless (`test_session`, `test_text`): the blend-mode choice and the viewport set-up against a stand-in for
the runtime, the pause and resume rules, and the glyph check. Headless has no OpenXR runtime, so entering XR, the
permission prompt and the OpenXR focus signals are only exercised on a device. Expected to work on devices, not yet
tested on one.

## Tests

`godot/tests/run.sh <godot binary>` builds the project, imports it and runs every `godot/tests/test_*.tscn` headless.
Each test prints one `XRTEST <name> PASS|FAIL` line and exits non-zero on failure; an exception or a hang (frame
watchdog) also fails. From the end of each test to its exit, `run.sh` has a thread run garbage collections with the
finalizer thread kept busy (`XRTEST_GC_STRESS=1`; set it to 0 to turn this off), and a test whose log shows a
"Leaked unsafe reference" fails. Such a leak is a C# wrapper of a resource that nothing disposed. Its finalizer can
free the resource after the rendering server is gone and crash the process at exit. A node that makes a mesh,
material or tracker in code disposes the wrapper when the node is freed (`XrPanel._Notification`), or as soon as
the engine holds the resource. The tests run on the simulated hands with a 16 ms virtual clock:

| Test | Checks |
|---|---|
| `test_button` | Poke click on release; pinch click; a pinch between neighbours presses one; aim grace and its expiry; disabled buttons; a short hold does nothing, a long one fires once while held and the release adds nothing; a button pinch never starts a stick |
| `test_flight_sticks` | The game kit's flight sticks on simulated hands: slanted climbs and descents and a drifting hand do not yaw, a sideways push only yaws, letting go does not twist; a lost hand gives 0 at once, a short loss carries on, after a long one a new pinch is needed; a button pinch starts no stick; the right hand radial and per axis, and in the frame `RightFrame` gives; `Release()` |
| `test_stick` | Axes while dragging; short loss keeps the stick, long loss releases it; a new stick needs the fingers to open; `Release()`; axes follow the stick's frame |
| `test_replay` | A scripted click recorded, written as text, read back and replayed (frame by frame and timed) clicks on the same frame; the `poke-or-pinch`, `pinch-drag-stick`, `hand-menu` and `far-pointer` conformance cases replayed through the nodes give the Kotlin clicks, stick activity and axes, menu visibility and side, and far pinches |
| `test_hand_menu` | Palm up shows the menu beside the palm after the dwell, facing the eye; a poke clicks once and runs the command; a pinch at a menu button and a disabled button do nothing; it hides after the grace; the system-gesture profile limits it to the left hand, ignores a pinching palm, hides on a pinch and waits 500 ms; eight buttons at most; device families and their profiles |
| `test_far_pointer` | Hover; pinch clicks once on release; a pinch held before reaching the button does nothing; leaving the button cancels; a far press never starts a stick; a group's bounds and a blocking panel stop the ray; a moving, rotated group still clicks; near input wins (a pinch at a button clicks once); a ray that slips within the press slop still completes a hold and a tap once, beyond it both cancel (also when it comes back), a slide onto the neighbour fires neither, and no slop cancels the small slip |
| `test_manipulation` | A near grab moves the cube and emits the grab signals once; a grab is not a stick; the app bar sits under the cube, Adjust shows the 20 handles and Done hides them, and pinching the bar never grabs the cube; a corner drag scales it about its centre; the cube stops a far pointer's ray (a button behind it is not clicked); a far grab follows the ray; a blocking panel stops a far grab, also after it goes away mid-pinch; two hands scale it; a transform set while idle is the new start; `MoveAxes` from code keeps the height; Remove only signals; an arbiter that gives the hand to another owner keeps the cube still, and disabling mid-grab frees the hand; a far press on a button survives an object flickering in and out of the ray behind it |
| `test_voice` | A transcript runs the matching command once and shows the app's heard text, which clears after the heard time; aliases; unmatched and disabled commands; the desktop text box submits through the same path; the simulated hands ignore the keyboard while it has the focus |
| `test_solvers` | Follow rests ahead and below the gaze, stays inside the view cone and catches up after a turn; a pinned near menu stays, unpinned it follows; a solver chain places content and follows the head; the hand constraint holds content beside a raised palm (not the other one), hides when the palm goes down, follows a tracked hand without the palm-up rule |
| `test_theme` | Additive for an additive display, Passthrough for alpha blend and opaque, Additive without XR; override; buttons paint with the theme in effect |
| `test_text` | Labels shrink to their width, right to left for Arabic and Hebrew, CJK variants, the CJK fallback hook (set when the system has a CJK font, cleared otherwise); the message bar's priorities and two-line limit, and its timed messages (gone at their time, the next one shows, a new post starts the time over, a post without a time keeps it); panel progress |
| `test_synth` | Looping streams carry the 8-sample pad repeating the loop's start; loop noise is seamless with an RMS of 1; cue lengths and silent ends |
| `test_sim` | The simulator registers and removes the hand and head trackers, poses them from code (including palm up) and the keyboard |
| `test_input_modality` | Synthetic mouse and `ui_*` key events: the mouse is active at once, the keys take over after the hold, one `ActiveChanged` per change; touch, D-pad, gamepad, emulated and headset-gamepad events; a fingertip near a button is a poke, a controller-driven hand a controller, a far ray a ray, a transcript voice; override. An arbiter shared by a far pointer, a pinch stick and the app: the hovering pointer owns the hand, a stick placed off target holds it while dragged over a button, the pointer takes it back, the app takes it over with a higher priority, and unset arbiters behave as before; the hand menu owns the selecting hand over it, so a pinch there places no stick |
| `test_spec` | In the engine's .NET runtime, the pump example's three UI descriptions parse without issues to the fixtures' canonical forms; a card inside a card is refused with its line and column |
| `test_device_profiles` | Headless detection falls back to `generic-openxr`; an override wins; each family maps to its built-in profile (XREAL names to `xreal-aura`); the blend mode and a plausible field of view become runtime values; the field of view of symmetric, asymmetric two-eye and orthographic projections; limits and the hand menu profile from a detected profile |
| `test_entity_anchoring` | The highlight sits at the entity's near side facing the eye, sized to its box; its line is 0.2 degrees as seen at 2.2 and 6 m; an approximate fix is dashed with a 0.5 degree caption; a glow doubles the line and keeps the stroke's dashes; the alert tone is the theme's failure colour; a lost fix, no fix and the `None` style draw nothing; a locator feeds it. The arrow hides in view, shows on the right edge pointing right when the head turns away, head-locked; a lost fix hides it, an approximate one keeps it, an entity behind on the left points left. A moved `XRServer.WorldOrigin` moves the highlight with the head |
| `test_ui_host` | The pump views on the XREAL Aura's limits: the card at its slot pose, clear of the keep-out and drawn at the layout estimate's size, no text shrunk; a new view's controls wait for the arm delay, and a pinch held across a view change runs nothing; a poke runs a registered action once; a new value redraws its placeholder; a refused description keeps the view; only the last description submitted is shown; a held action: its registered name beside it, a short hold runs nothing, a full one runs it once, confirmed, and no command runs it; voice arms, prompts with the registered name and a confirm word runs it; without limits the cards stand one above the other and an unregistered action is disabled; every core node (values with their unit or a dash, markers, switches bound to data, a held action); a moved and turned host puts the cards at their poses in its parent's space |
| `test_ui_focus_scroll` | A long list shows the items that fit and a scroll bar; a pinch without a drag clicks an item; a pinch dragged along it scrolls (clamped to the content), clicks nothing and starts no stick; a drag on a hold button, also at the end of the list where nothing moves, never fires it, and a still pinch does; the focus keys focus the first control, move in document order and scroll the focused item into view; the confirm key clicks on release; on a hold button a short press runs nothing and a full hold runs it once (`KeyHold`); a key held across a focus move or a new view, another key and the window losing focus run nothing; the screen reader's arm and confirm run a hold button once (`Accessibility`), a click and a voice confirm word do not; hidden items never block a far pinch or a poke on the controls under or above them; a card kept across a view change keeps its pose, and its list is back at the top with no focus |
| `test_demo` | The demo scene loads and its scripted hands press a button, use the stick, complete the hold, poke the hand menu and click the far panel, and a transcript runs a command; then they grab the cube near, press Adjust, scale it by a corner, press Done and pull it with the ray (and nothing grabs it before); the second loop repeats the first |

`tests/ui_shots.tscn` renders the pump views with `XrUiHost` (it needs a display:
`godot --path godot --resolution 1280x720 res://tests/ui_shots.tscn -- --out=<dir>`), to compare them with
toolkit-render's `PumpShotTest`.

CI (`.github/workflows/godot.yml`): `godot-core` runs the core tests and conformance cases; `godot-headless` downloads
the official Godot 4.8-stable .NET Linux build, checks it against the release's `SHA512-SUMS.txt`, caches it and runs
`run.sh`.

## Verified and pending

| What | Status |
|---|---|
| Core logic and conformance cases (Kotlin results) | Verified: `dotnet test`, CI |
| Nodes on simulated hands, headless (Linux CI, macOS) | Verified: `run.sh`, CI |
| UI description parsing (Kotlin issues, positions and canonical forms) | Verified: `dotnet test`, `test_spec`, CI |
| Desktop rendering of the demo (buttons, hold fill, stick, RTL and CJK labels) | Checked by eye on macOS (Movie Maker frames) |
| Desktop rendering of the hand menu, far ray and manipulation (cube, handles, app bar) | Checked by eye on macOS (`screenshots.sh`) |
| Entity anchoring: the arrow's and the highlight's decisions (Kotlin results, `anchor-arrow`) | Verified: `dotnet test`, CI |
| Entity highlight and arrow nodes | Headless (`test_entity_anchoring`); the outline, dashes, glow and arrow checked by eye on macOS |
| Entity highlight and arrow on a device | Pending: the angles and half angles are starting points |
| Rendering UI descriptions (`XrUiHost`) on the desktop | Checked by eye on macOS (`tests/ui_shots.tscn`): the same nodes and order as toolkit-render's pump shots, at the layout estimate's size (those shots use a narrower card, so text wraps differently) |
| `XrUiHost` on a device (Quest 3, Pico, Galaxy XR) | Pending: expected to work, untested |
| Object manipulation on a device (near, far, two hands, handles, app bar) | Pending: thresholds are the shared starting points |
| Screen reader with a Godot app on Android | Pending: not checked (see [Accessibility](#accessibility)) |
| Hand menu, far ray and system gestures on a device | Pending: the per-device profiles are starting points |
| Device-family detection (OpenXR runtime and system names) | Pending: the names each runtime reports are not checked yet |
| Device profiles: blend mode and field of view from the projection on a device | Pending: headless only (`test_device_profiles`) |
| Android XR export and hands on a device | Pending: no device run yet |
| Meta Quest export and hands on a device | Pending |
| Pico export and hands on a device | Pending |
| Input modality from real controllers, gamepads and touch screens; arbiter with real hands | Pending: headless with synthetic events and simulated hands only |
| Thresholds per device (pinch, poke depth, aim margin, stick travel) | Pending: defaults are the shared starting points |
| Flight sticks (`XrFlightSticks`, `Mode2Hands`) on a device | Pending: expected to work, untested; the preset's values are starting points |
| `XrSession` (blend mode, hand-tracking permission, pause on focus loss) | Headless (`test_session`); on a device pending: expected to work, untested |
| `XrText.MissingGlyphs` and `XrDeviceCheck` on a device | Headless (`test_text`); the fonts on each device pending |
| Game kit: `XrConsole`, `XrGameCues`, `XrFeedback`, `XrRadialMenu` | Headless (`test_console`, `test_game_kit`, the arcade's test); on a device pending, including gamepad vibration on a headset |

## Devices

Support tier on all three: **expected to work, untested on a device** (the toolkit's
[device tiers](../README.md#devices)). The table below is taken from the platforms' documentation and the vendors
plugin, not from runs of this plugin.

All three device families use Godot's core OpenXR interface and `XR_EXT_hand_tracking`; the add-on has no
vendor-specific code. Export each with the official [Godot OpenXR Vendors plugin](https://github.com/GodotVR/godot_openxr_vendors)
(its Android XR, Meta and Pico export presets and manifests). Godot 4.6 and later ship the Khronos OpenXR loader, so
no vendor loader is needed. The add-on does not bundle the vendors plugin.

| | Android XR | Meta Quest | Pico |
|---|---|---|---|
| Display | Optical see-through (additive) on some devices, video see-through on others | Video see-through (alpha blend) | Video see-through (alpha blend) |
| Theme picked | Additive or Passthrough, from the blend mode | Passthrough | Passthrough |
| Hand tracking | `XR_EXT_hand_tracking`, plus `XR_EXT_hand_interaction` | `XR_EXT_hand_tracking`; the vendors plugin adds Meta's aim and mesh extensions | `XR_EXT_hand_tracking` (extension coverage not checked yet) |
| System gesture | Palm toward the face, then pinch: opens the launcher | Look at the palm, then pinch: opens the system menu | Similar gesture (not checked yet) |

Notes:

- **System gestures.** A pinch with the palm facing the user can open the system UI on all three. Place buttons and
  sticks where the hand is palm down or sideways, and keep this in mind when tuning. The hand menu's trigger (an
  open palm toward the eye) is the first half of that gesture, so `XrHandMenu` picks a profile per device family
  (`XrDevice.Family`, from the OpenXR runtime and system names and the device model; override with
  `XrDevice.Override`): on Android XR, Meta Quest and Pico it raises the menu on the left hand only, ignores a
  pinching palm (35 mm) and waits 500 ms before showing; elsewhere it keeps the shared defaults (both hands, no
  suppression, 300 ms). These are starting points to tune on each device; see the
  [add-on README](../godot/addons/datamesh_xr_toolkit/README.md#xrhandmenu). The far ray is hidden while the palm faces
  the user or up, so the menu hand never points.
- **Pinch threshold on the XREAL Aura.** The plugin keeps the 20 mm default (`PinchConfig.PinchM`). A game on the
  Aura starts its pinch at 25 mm; this is not yet confirmed on a device with the plugin, so the default stays until
  recorded data says otherwise. To try it, pass `new PinchConfig(PinchM: 0.025f)` in the stick's config.
- **Controllers.** Some headsets register themselves as a gamepad (XREAL devices show up in
  `Input.GetConnectedJoypads()` with "XREAL" in the name). When deciding whether a real controller is connected,
  skip such devices instead of counting joypads.
- **Foveated rendering.** On an optical see-through device the engine reported foveation as unsupported, and turning
  it on anyway lowered the frame rate (about 63 instead of 72 fps). Leave it off there; measure before enabling it
  elsewhere.
- **Render size.** Raising `RenderTargetSizeMultiplier` sharpens text but costs GPU time quickly; compare the same
  view back and forth and keep a margin under the frame budget. `XrDeviceCheck`'s keys 7 and 8 change it on a debug
  build, and `XrSessionOptions.RenderScale` sets the value you pick.
- **CJK text.** Call `XrText.UseCjkFallback()` at start-up and after a locale change, so Chinese, Japanese and Korean
  text next to Latin punctuation does not render as boxes. On Android the system's Noto CJK collection is used. When
  the engine cannot read the system's pick (some recent macOS versions ship their CJK UI font in a newer format), it
  tries common CJK families by name. Whether a device needs the fallback is still to be checked on each device:
  `XrText.MissingGlyphs` (or `XrDeviceCheck`'s key 0) lists the messages it cannot draw.
- **Thresholds.** The defaults (pinch 20 mm on and 35 mm off, poke travel 12 mm, aim margin 20 mm, stick travel
  60 mm) are shared starting points. Recordings from each device kept apart will be used to tune per-device values.
