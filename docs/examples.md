# Example apps

[examples/maintenance-app](https://github.com/DataMeshAI/datamesh-xr-toolkit/tree/main/examples/maintenance-app) is a
native Android XR maintenance app that an AI coding agent generated with the toolkit's
[agent skill](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/skills/datamesh-xr-toolkit/SKILL.md),
starting from the [starter template](https://github.com/DataMeshAI/datamesh-xr-toolkit/tree/main/templates/starter)
at toolkit 0.8.0, and since upgraded to 0.10.1. It is kept as generated, apart from the hand fixes and the upgrade its
README lists, so that anyone can reproduce it, read the code and run it.

The prompt:

> Build a native Android XR maintenance app using DataMesh XR Toolkit. Load a 3D mechanical assembly, add a palm-up
> menu with Next, Back and Confirm commands, support voice input, and write a simulated-hand test for the Confirm
> button.

What the app has:

- A five-step procedure card, with Confirm, Next and Back defined once as `XrCommand`s and shown as a `CommandDock`,
  a palm-up `HandMenu` in its own spatial panel, and voice phrases.
- A glTF bench vice (CC0) in Full Space beside the card: grab and move it with one hand, scale it with two
  (`ObjectManipulator`).
- The device's hands (`ArCoreHandSource`), or simulated hands driven over adb in debug builds (`--ez sim true`).
- Unit tests with simulated hands on a virtual clock, among them `ConfirmPokeTest` (pokes Confirm on the palm-up menu)
  and `TwoHandScaleTest`, and a test that runs the README's adb sequences.

The example's
[README](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/examples/maintenance-app/README.md) lists the
starting point, every follow-up prompt and every manual change, and how to build, run and test the app. CI builds the
example and runs its tests against the toolkit modules of the same commit, as it does for the starter.

## Run 2

[examples/maintenance-app-run2](https://github.com/DataMeshAI/datamesh-xr-toolkit/tree/main/examples/maintenance-app-run2)
is the same prompt, run again at toolkit 0.10.1 with the current skill. The skill's "On a real device" section came out
of run 1's testing on glasses, and in run 2 the agent applied it without being asked: device tracking on, the model
within arm's reach with the eye taken once, the system's cursor for far grabs, and smoothing for real hands. Run 2
needed one follow-up prompt (grabbing and an emulator layout fix) and a few small changes by hand. Its
[README](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/examples/maintenance-app-run2/README.md) has the
details and a short history of run 1.

## Pump alarm

![Three pumps on concrete pads, pump B outlined in red, and one row below them: "Pump B temperature high: 86.4 °C", Details, Fill in record](images/pump-alarm.png)

[examples/pump-alarm](https://github.com/DataMeshAI/datamesh-xr-toolkit/tree/main/examples/pump-alarm) is written by
hand, to show generated views end to end: [UI descriptions](spec/ui.md), checked before they are shown (the
[validator](spec/validation.md) and the [geometry probe](render.md#pre-display-checks)) for the `IndustrialGlasses`
rule profile and the device profile detected at start, and drawn by [toolkit-render](render.md). Its data is
synthetic: three identical pumps, and pump B's outlet temperature is in alarm. One row below the line of sight says
so; Details, Sensor location and Fill in record lead to the other views of the pump fixtures, drawn with the
[industrial kit](kit-industrial.md): the trend, pump B cut open with the temperature sensor highlighted on it, and an
inspection record whose reading and note are spoken, read back and confirmed, submitted with a hold (an empty record is
refused). On Android XR three generic pump models (CC0 PBR textures) stand at full size on low concrete pads in front
of the wearer, placed once from the head pose, and pump B is [outlined](entity-anchoring.md) in the alarm colour. The
cutaway is a second model the app ships, illustrative and not to scale.

Its tests check every view under both rule profiles and all five built-in device profiles, with the kit and without
it, the kit's decisions (one highlight on the sensor, the cutaway with the sensor view only, the record from
dictation to the held submit), run the full check with simulated hands, and draw the whole app with Robolectric. Its
[README](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/examples/pump-alarm/README.md) says how to build
and run it.

## Target toss (Godot)

[examples/godot-arcade](https://github.com/DataMeshAI/datamesh-xr-toolkit/tree/main/examples/godot-arcade) is a small
Godot game made with the Godot plugin: a radial menu whose entries are actions that need no confirmation, an inventory grid to drag balls out
of, throwing with Godot XR Tools' pickup (for bare hands too) and a HUD under the `MixedRealityGame@1` rule profile.
It runs in the editor with simulated hands; see [Godot game example](godot-game.md).
