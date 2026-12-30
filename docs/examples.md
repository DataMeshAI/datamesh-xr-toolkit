# Example app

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
