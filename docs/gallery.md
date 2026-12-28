# UX building blocks

Every component, recorded from the [sample app](getting-started.md#without-a-headset) on simulated hands: no headset,
no emulator. Each clip loops a few seconds of a demo's own script; the caption links to the component's page.

The clips are rendered on the JVM (Robolectric) from the demos' scripts on a virtual clock, so they show exactly what
the components draw, and `scripts/record-blocks.sh` regenerates them when a component's look changes (see
[releasing](releasing.md#building-block-previews)). Hand-menu and solver scenes are drawn through a simple perspective
or top-down view of the simulated space; on a device the same components appear in spatial panels.

## Buttons and menus

<div class="xr-blocks" markdown>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/pressable-button.poster.webp" title="PressableButton">
<source src="assets/blocks/pressable-button.webm" type="video/webm">
<source src="assets/blocks/pressable-button.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[PressableButton](ui.md)**<br>
Square button, icon above label: proximity glow as the fingertip nears, press depth as it pushes in, release. Driven here by the real poke state machine.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/hand-menu.poster.webp" title="HandMenu">
<source src="assets/blocks/hand-menu.webm" type="video/webm">
<source src="assets/blocks/hand-menu.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[HandMenu](commands.md)**<br>
Turn the palm toward your eyes and the menu appears beside it; poke a button with the other index finger; turn the palm away and it hides.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/near-menu.poster.webp" title="NearMenu">
<source src="assets/blocks/near-menu.webm" type="video/webm">
<source src="assets/blocks/near-menu.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[NearMenu](placement.md)**<br>
A floating menu that follows the wearer lazily, or stays where it was pinned while the wearer walks away (top-down view of a simulated room).
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/dialog.poster.webp" title="XrDialog">
<source src="assets/blocks/dialog.webm" type="video/webm">
<source src="assets/blocks/dialog.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[XrDialog](ui.md)**<br>
Title, body and up to three actions; the primary action is poked.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/focus-list.poster.webp" title="XrFocusList, XrFocusRow">
<source src="assets/blocks/focus-list.webm" type="video/webm">
<source src="assets/blocks/focus-list.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[XrFocusList, XrFocusRow](commands.md#focus-list)**<br>
Commands for a touchpad or D-pad on screens with no hands: focus moves with an accent outline, confirm runs the command, up leaves the list for the row above.
</figcaption>
</figure>

</div>

## Pointing and placement

<div class="xr-blocks" markdown>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/placement-3d.poster.webp" title="TapToPlace with a 3D model">
<source src="assets/blocks/placement-3d.webm" type="video/webm">
<source src="assets/blocks/placement-3d.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[TapToPlace with a 3D model](placement.md#3d-models)**<br>
Device mode on the Android XR emulator: the model previews on the floor plane under the hand ray, a pinch anchors it on a Jetpack AnchorSpace.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/far-pinch.poster.webp" title="HandRay, FarPointer">
<source src="assets/blocks/far-pinch.webm" type="video/webm">
<source src="assets/blocks/far-pinch.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[HandRay, FarPointer](far-interaction.md)**<br>
A hand ray aims at targets out of reach; pinch presses, release selects. Works on a far panel and on the hand menu.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/tap-to-place.poster.webp" title="TapToPlace, WorldLock">
<source src="assets/blocks/tap-to-place.webm" type="video/webm">
<source src="assets/blocks/tap-to-place.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[TapToPlace, WorldLock](placement.md)**<br>
The ray previews a spot on the floor, a table or a wall; confirm anchors the content there, and it stays put as the wearer walks around it.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/dwell-ring.poster.webp" title="HeadGazeDwell, XrDwellRing">
<source src="assets/blocks/dwell-ring.webm" type="video/webm">
<source src="assets/blocks/dwell-ring.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[HeadGazeDwell, XrDwellRing](dwell.md)**<br>
Look at a button and the ring fills; when it completes, the button is selected. No hands needed.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/directional-arrow.poster.webp" title="DirectionalIndicator, XrDirectionalArrow">
<source src="assets/blocks/directional-arrow.webm" type="video/webm">
<source src="assets/blocks/directional-arrow.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[DirectionalIndicator, XrDirectionalArrow](solvers.md)**<br>
An arrow at the edge of view points back to a target that is out of sight.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/surface-magnetism.poster.webp" title="SurfaceMagnetism">
<source src="assets/blocks/surface-magnetism.webm" type="video/webm">
<source src="assets/blocks/surface-magnetism.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[SurfaceMagnetism](solvers.md)**<br>
Content snaps onto the floor, table or wall the gaze ray meets, aligned to the surface.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/constant-view-size.poster.webp" title="ConstantViewSize">
<source src="assets/blocks/constant-view-size.webm" type="video/webm">
<source src="assets/blocks/constant-view-size.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[ConstantViewSize](solvers.md)**<br>
A label that keeps its apparent size as it moves from 1 m to 4 m away, beside one that shrinks.
</figcaption>
</figure>

</div>

## Manipulation

<div class="xr-blocks" markdown>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/manipulation-3d.poster.webp" title="A 3D model: ObjectManipulator, BoundsControl, ModelBounds">
<source src="assets/blocks/manipulation-3d.webm" type="video/webm">
<source src="assets/blocks/manipulation-3d.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[A 3D model: ObjectManipulator, BoundsControl, ModelBounds](manipulation.md#3d-models)**<br>
A glTF model in Device mode on the Android XR emulator (simulated hands, time lapse): a far grab, Adjust, a corner scales it, an edge turns it, Done, two hands scale it.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/object-manipulation.poster.webp" title="ObjectManipulator, BoundsControl, XrAppBar">
<source src="assets/blocks/object-manipulation.webm" type="video/webm">
<source src="assets/blocks/object-manipulation.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[ObjectManipulator, BoundsControl, XrAppBar](manipulation.md)**<br>
Grab, move and turn a cube with one hand; Adjust on the app bar shows the bounds handles (a corner scales, an edge turns); two hands scale it.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/manipulation-grab.poster.webp" title="ObjectManipulator: one hand">
<source src="assets/blocks/manipulation-grab.webm" type="video/webm">
<source src="assets/blocks/manipulation-grab.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[ObjectManipulator: one hand](manipulation.md)**<br>
A pinch at the cube grabs it, and it moves and turns with the hand.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/bounds-control.poster.webp" title="BoundsControl and XrAppBar">
<source src="assets/blocks/bounds-control.webm" type="video/webm">
<source src="assets/blocks/bounds-control.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[BoundsControl and XrAppBar](manipulation.md)**<br>
Adjust shows the handles: drag a corner to scale, an edge to turn; Done hides them.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/two-hand-scale.poster.webp" title="ObjectManipulator: two hands">
<source src="assets/blocks/two-hand-scale.webm" type="video/webm">
<source src="assets/blocks/two-hand-scale.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[ObjectManipulator: two hands](manipulation.md)**<br>
Pinch with both hands and pull apart to scale; the cube moves and turns between them.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/manipulation-constraints.poster.webp" title="TransformConstraints">
<source src="assets/blocks/manipulation-constraints.webm" type="video/webm">
<source src="assets/blocks/manipulation-constraints.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[TransformConstraints](manipulation.md)**<br>
Constraints switched on during the same grab: slide flat (height locked) and turn upright (about the vertical only).
</figcaption>
</figure>

</div>

## Controls

<div class="xr-blocks" markdown>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/controls.poster.webp" title="XrToggleButton, XrCheckbox, XrSwitch, XrSlider, XrProgress">
<source src="assets/blocks/controls.webm" type="video/webm">
<source src="assets/blocks/controls.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[XrToggleButton, XrCheckbox, XrSwitch, XrSlider, XrProgress](controls.md)**<br>
Common controls for poke, far pointer, touch, voice and TalkBack: a poked toggle, a checkbox, a switch, a slider and a progress bar.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/lists-flick.poster.webp" title="XrToggleCollection, XrList with flick">
<source src="assets/blocks/lists-flick.webm" type="video/webm">
<source src="assets/blocks/lists-flick.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[XrToggleCollection, XrList with flick](controls.md#flick-scrolling)**<br>
A ray hovers and selects a segment of a toggle collection; a list is flicked by a pinch drag, glides and springs back.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/pinch-drag-stick.poster.webp" title="PinchDragStick">
<source src="assets/blocks/pinch-drag-stick.webm" type="video/webm">
<source src="assets/blocks/pinch-drag-stick.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[PinchDragStick](core.md#pinch-drag-stick-tracking-grace-and-poke-or-pinch)**<br>
Pinch anywhere and drag: a virtual stick with an anchor, a range, a dead zone and direction cones.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/hold-to-confirm.poster.webp" title="HoldToConfirm">
<source src="assets/blocks/hold-to-confirm.webm" type="video/webm">
<source src="assets/blocks/hold-to-confirm.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[HoldToConfirm](interaction-state.md)**<br>
Hold a pinch on the button past its time and it fires; a shorter press cancels.
</figcaption>
</figure>

</div>

## Feedback, voice and tools

<div class="xr-blocks" markdown>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/hand-coach.poster.webp" title="XrHandCoach">
<source src="assets/blocks/hand-coach.webm" type="video/webm">
<source src="assets/blocks/hand-coach.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[XrHandCoach](hand-coach.md)**<br>
An animated hand loops the gesture to try, with your hint, on first use or after the hands have been idle.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/say-it-heard.poster.webp" title="XrSayIt, XrHeardChip">
<source src="assets/blocks/say-it-heard.webm" type="video/webm">
<source src="assets/blocks/say-it-heard.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[XrSayIt, XrHeardChip](voice-feedback.md)**<br>
See it, say it: the voice phrase above the hovered control, and a chip confirming the command that was heard.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/diagnostics.poster.webp" title="XrDiagnosticsPanel">
<source src="assets/blocks/diagnostics.webm" type="video/webm">
<source src="assets/blocks/diagnostics.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[XrDiagnosticsPanel](diagnostics.md)**<br>
Frame rate, frame time (mean, p95), heap and thermal status, as an overlay on any screen.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/recording-replay.poster.webp" title="RecordedHandSource">
<source src="assets/blocks/recording-replay.webm" type="video/webm">
<source src="assets/blocks/recording-replay.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[RecordedHandSource](recording.md)**<br>
A bundled hand recording (palm up, then a poke) replayed on loop through the hand menu; record your own takes over adb.
</figcaption>
</figure>

</div>

## Themes

Five presets: Additive (optical see-through: black is transparent, light is the ink), MRTK3-style (retuned so it does
not fog), High contrast (WCAG AAA text, thicker edges), Passthrough (video see-through, shown over a bright room) and
Display glasses. See [themes](themes.md).

![The five theme presets side by side: Additive, MRTK3-style on grey, High contrast, Passthrough over a bright room, Display glasses](assets/blocks/themes.webp)

## Godot plugin

The same interactions in the [Godot plugin](godot.md), recorded from its self-playing demo on the 16 ms virtual clock
(desktop rendering on simulated hands).

<div class="xr-blocks" markdown>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/godot-hand-menu.poster.webp" title="XrHandMenu (Godot)">
<source src="assets/blocks/godot-hand-menu.webm" type="video/webm">
<source src="assets/blocks/godot-hand-menu.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[XrHandMenu (Godot)](godot.md)**<br>
The palm-up hand menu: the right index finger pokes Next.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/godot-far-ray.poster.webp" title="XrFarPointer (Godot)">
<source src="assets/blocks/godot-far-ray.webm" type="video/webm">
<source src="assets/blocks/godot-far-ray.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[XrFarPointer (Godot)](godot.md)**<br>
The right hand's far ray aims at a panel a metre away and pinches a button.
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/godot-manipulation.poster.webp" title="XrObjectManipulator, XrBoundsControl, XrAppBar (Godot)">
<source src="assets/blocks/godot-manipulation.webm" type="video/webm">
<source src="assets/blocks/godot-manipulation.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[XrObjectManipulator, XrBoundsControl, XrAppBar (Godot)](godot.md)**<br>
Grab the cube, Adjust shows the handles, a corner scales it, Done, then a far grab moves it (time lapse).
</figcaption>
</figure>

<figure class="xr-block" markdown>
<video autoplay loop muted playsinline preload="metadata" poster="assets/blocks/godot-stick-buttons.poster.webp" title="XrButton, XrPinchStick (Godot)">
<source src="assets/blocks/godot-stick-buttons.webm" type="video/webm">
<source src="assets/blocks/godot-stick-buttons.mp4" type="video/mp4">
</video>
<figcaption markdown>
**[XrButton, XrPinchStick (Godot)](godot.md)**<br>
A pinched button, the pinch-drag stick, then a hold-to-confirm button filling.
</figcaption>
</figure>

</div>
