# DataMesh XR Toolkit

Interaction and UI building blocks for **native Android XR apps** (Kotlin, Jetpack Compose, Jetpack XR), and a
**Godot plugin** with the same interaction semantics. Hand input and gesture recognizers (palm up, poke, far pinch,
head-gaze dwell), one shared interaction state for every input, placement (follow, pin, tap to place on Jetpack XR
anchors), object manipulation with bounds and an app bar for panels and glTF 3D models, a hand menu, controls, near menus and dialogs, a pluggable
voice layer with "Say it" hints and heard feedback, synthesised audio cues and themes, plus a hand simulator and hand
recording and replay, so all of it can be developed and tested without a headset.

The design is inspired by [MRTK3](https://github.com/MixedRealityToolkit/MixedRealityToolkit-Unity) and built for
AI-assisted development: no game engine, all plain Kotlin, testable from the command line. It is a pre-release (0.x):
the API may still change between versions, and default thresholds are starting points to tune on your device.

<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/manipulation-3d.poster.webp" title="Grabbing, scaling and turning a 3D model with bounds handles" style="width:100%;max-width:720px">
  <source src="assets/blocks/manipulation-3d.webm" type="video/webm">
  <source src="assets/blocks/manipulation-3d.mp4" type="video/mp4">
</video>

A glTF model grabbed, scaled and turned with `ObjectManipulator` and `BoundsControl`, from the sample app in Device mode on the Android XR emulator.

<div class="grid cards" markdown>

-   **See the components**

    ---

    Every building block as a short looping clip, recorded from the sample app on simulated hands and on the Android XR emulator.

    [UX building blocks](gallery.md)

-   **Add it to an app**

    ---

    Gradle coordinates, the modules, and a hand menu in a few lines.

    [Getting started](getting-started.md)

-   **Learn step by step**

    ---

    Tutorials with a check at the end of each step; none needs a headset.

    [Tutorials](tutorials/README.md)

-   **Building in Godot?**

    ---

    A Godot 4.8 .NET add-on for OpenXR hand tracking that replays the same conformance fixtures.

    [Godot plugin](godot.md)

</div>

![Component gallery: the Additive and MRTK3-style presets side by side](images/gallery.png)

## Why this exists

MRTK gave mixed-reality developers a shared vocabulary for interaction: hand menus, near menus, pressable buttons and
solvers. More and more XR code is now written together with AI coding assistants, and they work best on top of a
**stable, well-specified interaction layer**, not when every app reinvents hand menus and button feedback from
scratch. DataMesh XR Toolkit brings MRTK3's proven interaction patterns to native Android XR as a small, plain Kotlin
library that both people and AI assistants can understand, extend and verify.

- **No engine.** Kotlin, Jetpack Compose and Jetpack XR: an app built with it is an ordinary Android app, and every
  change is a readable text diff.
- **Verifiable without a headset.** Recognizers and solvers are pure functions with unit tests; `SimulatedHandSource`
  produces the palm-up, poke, aim and pinch gestures the emulator cannot; Robolectric renders the components on CI.
- **A stable surface.** Explicit API mode and binary-compatibility checks in CI; one `XrCommand` appears as a dock
  button, a hand-menu button and a voice phrase.
- **Made for the field.** Voice first, presets for optical see-through displays (Additive, MRTK3-style, High contrast,
  Passthrough, Display glasses), TalkBack semantics and 48 dp targets on every component.
- **Open.** Apache-2.0, published on Maven Central as `com.datamesh.xr`.

## Scope

- Android XR native: Kotlin, Jetpack Compose and Jetpack XR 1.0, `minSdk` 30. Apps need `compileSdk` 37.1, the
  Android Gradle Plugin 9.1 or later, and Kotlin 2.2 or later.
- A [Godot plugin](godot.md) (C#, Godot 4.8 .NET, OpenXR hand tracking), kept in step with the Kotlin libraries by
  shared [conformance fixtures](../conformance/README.md). No Unity.
- Devices: the Kotlin libraries are tested on an XREAL Aura; other Android XR devices, and the Godot plugin on Android
  XR, Meta Quest and Pico, are expected to work but untested on a device (see the
  [device tiers](../README.md#devices)).
- Input and placement the system already provides (ray and pinch on 2D panels, dragging a panel onto a wall) is not
  re-implemented; see [placement](placement.md#jetpack-xr-or-the-toolkit) and
  [far interaction](far-interaction.md).
- Not a port of MRTK3: there is no keyboard or editor tooling, and the diagnostics overlay is a readout, not a
  profiler.

The source, issues and releases are on [GitHub](https://github.com/DataMeshAI/datamesh-xr-toolkit); what changed in
each release is in the [changelog](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/CHANGELOG.md).
