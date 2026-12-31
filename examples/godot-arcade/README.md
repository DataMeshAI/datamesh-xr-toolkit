# Target toss: a Godot game example

A small mixed-reality game in Godot 4.8 .NET, made with the [Godot plugin](../../docs/godot.md) of DataMesh XR Toolkit.
Take a ball out of the bag at your left, throw it into one of three rings on the floor: the near ring scores 1, the
others 2 and 3, and gold balls score double. A round has six balls. Everything you see is made of Godot primitives
(spheres, tori, panels, text), a procedural sky and a small ground shader (`game/ground.gdshader`); there are no
imported models, textures or sounds. One directional light casts short, soft shadows, with no post-processing. With
passthrough the sky, fog and ground are not drawn.

What it shows, and where it is:

| Piece | File | What it does |
|---|---|---|
| Radial menu | the plugin's game kit (`XrRadialMenu`), opened by `game/Arcade.cs` | A ring of buttons whose entries are the app's registered `XrAction`s. The left palm turned up opens it beside the palm, above it on its outer side, clear of the rings, the HUD and the hand's fingers when the palm is held in front of the body, and turning the palm down closes it (on the left controller, the Y button). Poke or pinch an entry; on a controller, point the stick and pull the trigger. Entries run on one press through the registry, so the menu takes only actions that need no confirmation and refuses the others |
| Inventory | `game/Bag.cs` | A grid with one slot per ball, held low at the left hand's side. One slot has the focus (stick on a controller, trigger takes the ball). With a bare hand, pinch a ball and drag it out of the grid; let go close to the grid and it goes back |
| Throwing | `game/HandGripTracker.cs` | Godot XR Tools' `function_pickup`, unchanged. Controllers use it directly. For bare hands, simulated or tracked, a controller tracker of the example's own follows the pinch point, with its `grip` input on while the hand pinches, so XR Tools grabs, carries and throws with its own release velocity |
| Haptics | the plugin's game kit (`XrFeedback`) | `XRController3D.TriggerHapticPulse` on a controller; a bare hand cannot vibrate, so it hears a synthesised cue (`XrSynth`) instead |
| HUD | `game/views/hud.json` | A [UI description](../../docs/spec/ui.md) shown by the plugin's `XrUiHost`: one card in the `below` slot, placed by the toolkit below the line of sight: score, balls and "New round". In the desktop window the game's own device profile (`Arcade.DesktopPreview`) scales the text by 1.75, because a window has far fewer pixels a degree than a headset. "New round" is consequential (registered `CONFIRM`): the host runs it only after hold to confirm. Its pre-display check is given the rings as the scene's entities, so the toolkit's rough cover check (`probe.cover`, a warning) reports a HUD card that may cover one |
| Targets | `game/Arcade.cs` | Three rings, each with its number above the far rim. A scoring ball makes its ring glow and ripple and shows the points |
| Rules | `game/ArcadeRules.cs` | Score, rounds and the bag, in plain C# |

## Rule profiles

The HUD is checked and placed under the [`MixedRealityGame@1`](../../docs/spec/validation.md#rule-profiles) rule
profile: UI in the scene is allowed, nothing opaque may cover the centre of view (the player has to see the way), at
most four cards, and consequential actions at least confirmed. Set `Immersive` on the `Arcade` node to use
`ImmersiveVR@1` and an opaque sky instead of passthrough. The HUD is the conformance case `game-hud`, which passes
both profiles in Kotlin and C#.

## Run it

```sh
cd examples/godot-arcade
./setup.sh                 # copies the toolkit add-on from ../../godot/addons, downloads Godot XR Tools 4.5.2
```

`setup.sh` checks the XR Tools archive against a pinned SHA-256 and stops without unpacking anything if it does not
match. Then open the folder in the Godot 4.8 .NET editor and press Play. Without an OpenXR runtime the game starts
simulated hands; the keys are those of the add-on's `XrHandSim` (Tab switches the hand, W A S D Q E move it, Space
pinches, P turns the palm up, F points).

The headless test drives the radial menu, the bag and a throw with simulated hands. It also checks, from the
simulated head, that the HUD is in view and that neither the HUD, the bag nor a menu entry covers a ring or its number
(for the HUD and the rings, by the toolkit's cover check; the bag, the menu and the numbers, by their rectangles on
the screen):

```sh
examples/godot-arcade/tests/run.sh <path to the Godot 4.8 .NET binary>
```

It runs at a fixed 60 frames a second, because XR Tools measures the throw from frame times. CI runs it.

## Devices

Tested in the editor and headless with simulated hands. On Meta Quest 3 and Samsung Galaxy XR it is expected to work,
not yet tested on a device. OpenXR starts on Android only (`xr/openxr/enabled.android`); export with the OpenXR
vendor plugin for your headset. The session is set up by the plugin's `XrSession`: in the mixed-reality version the
game asks for alpha-blend passthrough when the runtime offers it, else additive (optical see-through glasses), and draws
its own room only when neither is offered. It asks for the hand-tracking permission on Android and pauses while the
system UI has the focus or the app is in the background. Expected to work on devices, not yet tested on one. Debug
builds add the plugin's `XrDeviceCheck` (adb keys 7 and 8 change the render scale).

## Credits

[Godot XR Tools](https://github.com/GodotVR/godot-xr-tools) 4.5.2, Copyright (c) 2018-2023 Bastiaan Olij and
Contributors, MIT License. It is downloaded by `setup.sh`, not included in this repository; see the
[NOTICE](../../NOTICE) file.
