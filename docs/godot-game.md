# Godot game example

[examples/godot-arcade](https://github.com/DataMeshAI/datamesh-xr-toolkit/tree/main/examples/godot-arcade) is a small
mixed-reality game made with the [Godot plugin](godot.md): target toss. Take a ball out of the bag, throw it into one of
three rings on the floor; the near ring scores 1, the others 2 and 3, gold balls double. It shows that the same core
that serves industrial glasses also serves a game: the same hand input, simulated hands, UI descriptions, validator
and renderer, with a rule profile made for games.

Everything in it is drawn from Godot primitives; it has no imported models, textures or sounds. On a desktop or in
the immersive version, the room is a Godot `ProceduralSkyMaterial` sky with light depth fog, and a ground drawn by a
small shader of its own (`game/ground.gdshader`: tiles and a lighter play area, no textures). One directional light
casts short, soft shadows, and there is no post-processing, so it stays light for a standalone headset. With
passthrough the background stays clear: no sky, fog or ground.

## What it uses

- **A radial menu** (the game kit's `XrRadialMenu`): a ring of buttons, each entry an `XrAction` from the app's
  `XrActionRegistry`. The left palm turned up opens it beside the palm; on the left controller, the Y button. Poke or
  pinch an entry, or point the right stick at it and pull the trigger. It opens above the hand, on its outer side and
  away from the line of sight, so that with the palm held in front of the body it stands clear of the rings and the
  HUD, and of the summoning hand's fingers. It closes when the palm turns down. Entries run through the registry
  (`XrActionRegistry.ToCommand`) on one press, so the menu takes only actions that need no confirmation: it refuses
  one registered as `CONFIRM` or `HOLD`, or raised to it by the rule profile (`LayoutLimits.ConfirmationFor`).
  "New round", which throws the score away, is consequential, so it is on the HUD, where `XrUiHost` holds it to
  confirm.
- **An inventory** (`game/Bag.cs`): a grid with one slot per ball and a focused slot, held low at the left hand's
  side, clear of the rings. A controller's stick moves the
  focus and the trigger takes the ball out. A bare hand pinches a ball and drags it out; let go close to the grid and
  it goes back.
- **Throwing with Godot XR Tools.** Grabbing, carrying and throwing are XR Tools' `function_pickup` and `pickable`,
  unchanged. Controllers use them as they are. For bare hands, simulated or tracked, the example registers a
  controller tracker of its own (`game/HandGripTracker.cs`) whose pose follows the toolkit's pinch point and whose
  `grip` input is on while the hand pinches; an `XRController3D` bound to it carries the pickup, so the release
  velocity is XR Tools' own. A controller's pickup rests while the same hand is tracked bare.
- **Haptics** (the game kit's `XrFeedback`): `XRController3D.TriggerHapticPulse` on a controller. A hand cannot vibrate, so it
  hears a synthesised cue (`XrSynth`) where it is.
- **A HUD** (`game/views/hud.json`): a [UI description](spec/ui.md) shown by `XrUiHost`: one card in the `below`
  slot, which `XrUiPlacement` puts below the line of sight at its default 1 m, clear of the centre of view. In the
  desktop window, with about 8 pixels a degree where a headset has 20 or more, the game passes a device profile of its
  own (`Arcade.DesktopPreview`) whose `fontScale` of 1.75 makes the text readable. The validator and the placement
  use the same limits. It holds
  the score, the balls left, and "New round" (registered `CONFIRM`, so held to confirm). The menu's actions are not
  repeated on it.
- **Targets and hits**: each ring's number stands above its far rim, so it is above the ring from the player's side.
  A faint disc fills each ring. A ball that scores makes its ring glow, sends out a ripple and shows the points
  rising.

- **The session** (`XrSession`, in the plugin): passthrough with `AlphaBlend`, else `Additive`, and the room drawn
  only when neither is offered; the hand-tracking permission on Android; the scene tree paused while the system UI
  has the focus or the app is in the background. Debug builds add `XrDeviceCheck`. See
  [session set-up](godot.md#session-set-up).

The radial menu and the haptics are the plugin's game kit (see [below](#console-cues-feedback-and-radial-menu-game-kit)).
The other pieces live in the example, not in the plugin.

## Rule profiles

The game checks and places its HUD under [`MixedRealityGame@1`](spec/validation.md#rule-profiles): UI in the scene is
allowed, no full-view panel and no card in the view over the centre of view (the player has to see the way), at most 4
cards, consequential actions at least confirmed. With `Immersive` set on the `Arcade` node it uses `ImmersiveVR@1` and
an opaque sky instead. The HUD is the [conformance](../conformance/README.md#ui-validation-cases) case `game-hud`, which passes
both profiles in Kotlin and C#.

## Running and testing

```sh
cd examples/godot-arcade
./setup.sh                 # the toolkit add-on from ../../godot/addons, Godot XR Tools 4.5.2 (SHA-256 checked)
tests/run.sh <path to the Godot 4.8 .NET binary>
```

Open the folder in the Godot 4.8 .NET editor and press Play: without an OpenXR runtime the game starts simulated hands,
moved with the keyboard (see `XrHandSim`). The headless test holds the HUD's "New round" (a short pinch runs
nothing), and checks from the simulated head that the HUD is in view, and that neither the HUD, the bag nor a menu entry
covers a ring or its number (for the palm pose it opens the menu with); for the HUD and the rings it uses the toolkit's
rough [cover check](render.md#the-cover-check), the rings given to the HUD's pre-display check as the scene's entities. It checks that the radial menu refuses a consequential action, opens it with the palm, pokes and
pinches entries, closes it with the palm turned down, drives the stick and trigger, moves the bag's focus, drags a ball out and one
back, picks a ball up with XR Tools' pickup, throws it into a ring and checks the score, the cues and the hit effect. It runs at a
fixed 60 frames a second, because XR Tools measures the throw from frame times. CI runs it next to the plugin's tests.

## Flight sticks (game kit)

The plugin's game kit (`Kit/Game/`, namespace `DataMesh.Xr.Kit.Game`) has two-hand flight sticks for games that are
flown with bare hands. It is not in a release yet, and the arcade example does not use the sticks. `XrFlightSticks` gives "mode
2" flight. The left hand gives throttle (up) and yaw (right), and the right hand gives pitch (forward, away from the
user) and roll (right). It is built on two `XrPinchStick`s: pinch anywhere to place a stick, drag to deflect it, and
open the fingers to let go.

```csharp
var sticks = new XrFlightSticks();   // FlightSticks.Mode2Hands
AddChild(sticks);
// Optional: the right hand steers in a map's direction instead of the heading.
sticks.RightFrame = () => map.GlobalBasis;

public override void _Process(double delta)
{
    FlightAxes a = sticks.Axes;
    if (a.Active) drone.Command(a.Throttle, a.Yaw, a.Pitch, a.Roll);
}
// On a reset, a crash or a pause: a hand that still pinches must open before it gets a new stick.
sticks.Release();
```

Each axis has its own shape (`AxisShape`: travel, dead zone, cross cone and expo), where `XrPinchStick` shapes all
its axes alike. `StickShaping.Shape` (per axis) and `StickShaping.Radial` (by the drag's length, keeping its
direction) are pure functions in the core. They allocate nothing, and the Kotlin game kit
([toolkit-kit-game](kit-game.md)) gives the same results. The `Mode2Hands` preset holds the values a game uses on
optical see-through glasses. They are starting points to tune on your device:

| | Travel | Dead zone | Cross cone | Expo | Smoothing |
|---|---|---|---|---|---|
| Yaw (left x) | 7 cm | 15 mm | 0.45 | 0.5 | 3 Hz |
| Throttle (left y) | 6 cm | 8 mm | 0.3 | 0 | 3 Hz |
| Right hand, radial | 6 cm | 8 mm | | 0 | 6 Hz |

- **What it guarantees.** These rules are checked in `test_flight_sticks` on simulated hands and in the shared
  [conformance cases](../conformance/README.md#flight-sticks):
  - A push 20 degrees off vertical climbs or descends without yawing.
  - A hovering hand that drifts 14 mm moves nothing.
  - A sideways push only yaws.
  - Letting go while the pinch point slides does not twist the stick.
  - While a hand is lost its axes are 0 at once. A short loss (up to 300 ms) carries on; after a longer one, a new
    pinch is needed.
  - A pinch that presses a button starts no stick (`XrHandClaims`).
- **Pinch threshold.** Both sticks use the toolkit's 20 mm pinch start and the adaptive release. A game on the XREAL
  Aura uses 25 mm, but that is not confirmed on a device with the plugin (see [Godot devices](godot.md#devices)).
- **Visuals.** The left ring stands upright and shows the throttle's travel; the right one lies flat. The axes are
  approximate, like the hand tracking they come from.
- **Timed hints.** `XrMessageBar.Post(id, text, priority, durationMs)` shows a hint that goes away after its time,
  for example "Crashed" for 2 s over the lower-priority control hints.

Expected to work on devices, not yet tested on one.

## Console, cues, feedback and radial menu (game kit)

The rest of the game kit, also in `Kit/Game/` and not in a release yet. Expected to work on devices, not yet tested
on one.

- **`XrConsole`**: a button console whose slots change role with the game's state, for example take off and land in
  the same place. It is an `XrButtonGroup`, and its slots are ordinary `XrButton3D`s: poke or pinch them.
  - `SetSlot(index, role, text, hold, visible)` sets a slot. `Ran(role)` reports the slot that ran.
  - When a slot takes a new role, or is shown again after being hidden, it stays hidden for `SwapArmMs` (2 s, a
    starting point), and a press or hold in progress on it is dropped. A finger that was tapping the old role then
    cannot run the new one, even if it stays in the slot through the wait, and neither can a pinch held there. A
    slot's first role, and the same role with new text, apply at once.
  - A slot with `hold` must be held down (`XrButton3D.Hold`, 600 ms) for actions that are hard to undo, such as land
    or reset. The slots run the game's own code, not registered actions, so the console takes no registry.
  - Size slots by angle: at about 0.5 m, an 11.5 x 5 cm slot is about 13 x 6 degrees, well above the 1.5 degree
    minimum target.
- **`XrGameCues`**: multi-note cues, synthesised at run time. Each note decays on its own and rings on under the
  next, and the cue ends in silence. The presets `Start`, `Gate`, `Finish` and `Record` are starting points;
  `Stream(cue)` caches a preset, and `Tones(eachS, notes...)` makes your own. Mixing (for example ducking an engine
  sound under a cue) is left to the game.
- **`XrFeedback`**: `Pulse(target, cue, amplitude, durationS)`.
  - An XR controller (`XrFeedbackTarget.Controller`) vibrates with `TriggerHapticPulse`.
  - An ordinary gamepad (`XrFeedbackTarget.Gamepad`; `XrFeedback.FirstGamepad()` finds one) vibrates with
    `Input.StartJoyVibration`. A headset that registers itself as a gamepad does not vibrate; it gets the cue.
  - A bare hand (`XrFeedbackTarget.Hand`) cannot vibrate, so it hears the cue where it is.
  - Whether a gamepad paired with a headset vibrates is not checked on a device yet.
- **`XrRadialMenu`**: the arcade's ring of `XrAction` entries, moved into the kit (see [What it uses](#what-it-uses)).
  `Setup` refuses an action that is not registered, or that is registered as (or raised by the rule profile to)
  `CONFIRM` or `HOLD`. The app opens it with `Open(centre, eye)`. On headsets whose system gesture starts with the
  palm up, follow `XrHandMenuProfile`'s limits.

```csharp
var console = new XrConsole { Position = new Vector3(0, -0.3f, -0.45f) };   // fixed in the XR origin's space, below the line of sight
origin.AddChild(console);
console.AddSlot(new Vector3(-0.06f, 0, 0));
console.Ran += role => { if (role == "land") drone.Land(); else if (role == "takeoff") drone.TakeOff(); };
// Each frame, from the game's state:
console.SetSlot(0, flying ? "land" : "takeoff", flying ? "Land" : "Take off", hold: flying, visible: true);
feedback.Pulse(XrFeedbackTarget.Gamepad(XrFeedback.FirstGamepad()), XrGameCues.Stream(XrGameCues.Gate));
```

Tested headless (`test_console`, `test_game_kit`, and the arcade's test).

## Devices

Tested in the editor and headless with simulated hands. On Meta Quest 3 and Samsung Galaxy XR it is expected to work,
not yet tested on a device.

Godot XR Tools 4.5.2 is MIT licensed (Copyright (c) 2018-2023 Bastiaan Olij and Contributors). The repository does not
include it: `setup.sh` downloads it.
