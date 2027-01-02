# Android XR gotchas

Things that cost us time on real Android XR hardware (an XREAL Aura and the Android XR emulator) and that will catch
anyone building spatial panels with Jetpack XR. One section is for apps made with Godot. Each item says what happens,
how to recognise it and what the sample app does about it. Versions: SceneCore 1.0.1, Compose for XR 1.0.0-rc02, ARCore
for Jetpack XR 1.0.0.

## Panels

### Small panels lose their corners

**What happens.** A `PanelEntity` gets a default corner radius of 4 cm, capped at half of its shorter side. On a
large panel that is a gentle rounding; on a small one it cuts the content away. A 4.6 cm tall app bar becomes a circle,
and anything drawn near the corners of a 10 cm card (bounds handles, buttons, labels) disappears.

**How to recognise it.** The panel shows "only part" of its content, corners first. Handles or buttons in a corner
cannot be seen or hit.

**Fix.** Set `cornerRadius = 0f` on every panel you create and draw any rounding yourself, inside the content. The
sample does this in one place, `WorldPanel` (`sample/.../WorldPanel.kt`), so no panel can forget it.

### Full Space draws a panel larger than it reports

**What happens.** In Full Space the system can draw the main panel scaled up (we measured about 1.75x on the emulator
and on the Aura), while the panel's `getPose()`, `getScale()` and `size` still report the unscaled values. Anything you
place relative to the reported rectangle lands in the wrong place: side panels end up in front of the main panel, and
a main panel sized 1.6 m wide is drawn about 2.8 m wide, far outside a glasses' field of view.

**How to recognise it.** Content you placed "next to" a panel overlaps it on the device; the panel looks much larger
than the size you set.

**Fix.** Read the panel's real frame with `RenderedPanelProbe` (toolkit-solvers, [beside a panel](solvers.md#beside-a-panel)):
it keeps an empty child entity of the panel, whose pose and scale in the activity space include the scale the system
applied, and returns a `RenderedPanel` (centre, width and height as drawn, and that scale). The sample's `DeviceXr`
reads the main panel through it and builds every side slot from it (`SidePanels`). Size panels from what the wearer
actually sees, not from the configured metres: `RenderedPanel.toSize(drawnM)` gives the `size` to set.

### Resizing every frame

**What happens.** A panel's size read back from SceneCore is rounded to whole pixels, so comparing it with the size you
want (in metres or dp) is never equal. Code that "resizes if different" ends up resizing the surface every frame; the
view lags the surface and the content is cropped from its origin while it moves.

**Fix.** Remember the size you last set, in your own units, and resize only when that changes.

### Keep a screen's panels inside the field of view

Glasses have a much narrower field of view than a headset. On the Aura, aim for all of a screen's panels to span at
most about 55° horizontally from the starting view. The sample lays out the main panel once per session, narrow
enough that the widest tab's side panels fit in one column next to it. It never resizes or turns the main panel on a tab
change: a window that changes size and turns at every tab reads as unstable. `SidePanelsTest` checks the span for every
tab.

### Content enlarged for the headset overflows fixed panels

Raising font size and touch targets for a headset (the sample uses about 1.3x on the Aura) makes content taller than a
panel sized in fixed metres, and it is clipped from the top-left. Measure the content, size the panel from it, or scale
the content down to fit and centre it (`FitDp` in the sample). `PanelFitTest` checks this at 1.0x, 1.2x and 1.3x.

### Entities you can't remove

`Entity.dispose()` is flagged as a restricted API by lint in SceneCore 1.0, and an `AnchorSpace` cannot be re-parented
or re-anchored. Plan for it: hide entities you no longer need, release ARCore anchors with `Anchor.detach()`, and
reuse entities where you can. [Placement](placement.md) describes how the toolkit handles anchors.

### Resizing the main panel can restart the activity

**What happens.** Changing the main panel's size changes the window's configuration. When the shape changes enough
(on the emulator, a landscape window made square or portrait), the activity is restarted. Code that sizes the main
panel up in `onCreate` or on entering Full Space, and fits it narrower later, then restarts the activity, sizes it up,
fits it again, and so on, about once a second.

On an XREAL Aura a main panel fitted narrower than tall crashed instead, in the system's layout
(`NullPointerException` in `DecorView.onMeasure`).

**Fix.** Declare the size and layout changes on the activity, so a resize reaches the running activity as a
configuration change instead of a restart (Compose lays it out again):

```xml
<activity
    android:name=".MainActivity"
    android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize"
    android:exported="true">
```

Also size the main panel once per process, not once per activity, and never make it square or portrait:
`configChanges` stops the restart, not the crash on the Aura (the sample's `DeviceXr.layOutMainPanel` and
`landscapeWidth`; the [maintenance app example](examples.md) sizes its main panel to its content and declares
`configChanges`).

### Don't leave an empty main panel

**What happens.** In Full Space the app's main panel stays, and the system draws it larger than it reports (see
above). An app that shows its UI in spatial panels of its own and leaves the main panel large and empty puts a grey
rectangle behind everything. On glasses the system's bar that moves the window was then out of view, so the wearer
could not drag the window either.

**How to recognise it.** A blank rectangle behind your panels; the window's move bar is not visible without looking
down.

**Fix.** Pick one:

- Put the UI in the main panel, and use spatial panels only for what sits beside it.
- Size the main panel to its content, in Full Space and once per process (landscape, never square or portrait), and
  declare `configChanges` as above. `session.scene.mainPanelEntity.size` takes metres as SceneCore reports them; use
  `RenderedPanel.toSize(drawnM)` for a size you want as drawn. The maintenance app example's `MainPanelSize.kt` does
  this.
- Hide it (`mainPanelEntity.setEnabled(false)`) only if the app has another way to be moved and closed.

Whichever you pick, keep the main panel's move bar in the field of view.

## 3D models

### Nothing but the main panel is drawn in Home Space

SceneCore draws entities (glTF models, and panels other than the main panel) only in Full Space, when the scene's
`spatialCapabilities` include `SPATIAL_3D_CONTENT`. An app that asked for Full Space once can find itself in Home
Space later (we saw it after a system update on an XREAL Aura: `dumpsys activity` showed `xrDesktopMode=home-space`):
the models load and the poses are right, but nothing is seen. Listen with `addSpatialCapabilitiesChangedListener` and
ask for Full Space again when it goes, as the sample's `DeviceXr` does, and say so on the main panel.

### A glTF entity needs a parent

`GltfModelEntity.create(session, model, pose)` without a parent makes an entity with no parent at all, not a child of
ActivitySpace: it is not shown, and reading its pose in ActivitySpace throws `IllegalStateException`. Pass
`session.scene.activitySpace` (or an `AnchorSpace`) as the parent.

### Loading a model is cancelled when Full Space starts

`GltfModel.create` throws a `CancellationException` when the renderer restarts, which happens when the app enters Full
Space. Load models after `requestFullSpace()`, and try again when the load is cancelled while your own coroutine is
still active (the sample's `SampleModel.load`).

### Models are drawn in metres

Unlike the main panel in Full Space, glTF entities, and panels other than the main panel, are drawn at the size they
are given. A 17 cm model is 17 cm. Size models for the glasses' field of view at the largest scale you allow.

### Turning things to face the emulator's head

**Emulator only.** The emulator's head position is not where its camera is, and it does not follow the camera: content
turned to face the reported head (handle panels, a cursor) is seen edge-on there. Its head rotation does follow the
view: turning the view (with the emulator's view controls, or the `xr_head_rotation_event` input event of its gRPC
API) turns `HandsFrame.head`, so head-locked content and an edge arrow can be checked there. To make emulator screenshots readable you can turn such
content toward an eye estimated in front of the main panel, but only behind an explicit switch your app owns (an
emulator or simulated mode). On a device, always use the real head pose: see
[place from the head pose](#place-from-the-head-pose-not-the-main-panel). The sample's `SidePanels.eye` still picks the
estimate automatically when the head is not in front of the main panel; don't copy that into an app.

## Input

### No head pose without device tracking

**What happens.** ARCore for Jetpack XR reports the head pose only while device tracking is on, and a new session has
it off. `ArCoreHandSource` turns hand tracking on, not device tracking, so `HandsFrame.head` stays null. Everything
that is relative to the head then does nothing: the palm-up hand menu never appears (it checks that the palm faces the
eye), solvers that follow the head stay put, and content placed "in front of the wearer" has nowhere to go.

**How to recognise it.** Hands are tracked but the palm-up menu never shows. `ArCoreHandSource` logs
`head=false` once a second under the tag `XrToolkitHands`.

**Fix.** Turn device tracking on once the session exists (0.9):

```kotlin
// Once Session.create(...) has returned a SessionCreateSuccess with this session:
ArCoreHandSource.enableDeviceTracking(session)   // head pose for the hand menu, solvers and head-relative placement
```

It sets `DeviceTrackingMode.LAST_KNOWN` and keeps the other settings. The sample's `DeviceXr` also declares and requests
`android.permission.HEAD_TRACKING`; if the call returns false, check the log and that permission.

### Place from the head pose, not the main panel

**What happens.** An app placed its content from an eye estimated in front of the main panel, because it accepted
the real head pose only while the head looked at the main panel. On an XREAL Aura the main panel's reported pose can
sit at the ActivitySpace origin, so the estimated eye was far from the wearer's: the content appeared about a metre
below the head and in the wrong place. Far grabs then started at a steep angle and the object did not follow the
hand.

**How to recognise it.** Content is much lower than expected, or not where the wearer was looking when it appeared;
the distance from `HandsFrame.head` to the content is not the distance you placed it at.

**Fix.** On a device, the eye is `HandsFrame.head` (with [device tracking](#no-head-pose-without-device-tracking) on).
Wait for the first frame where it is non-null, take it once, and place from it, about 0.6 m ahead on its heading for
grabbable content. Don't gate it on where the head looks, and never derive an eye from the main panel's pose. An
estimate is for the emulator only, behind an explicit switch
([the emulator's head](#turning-things-to-face-the-emulators-head)).

```kotlin
var placed = false
hands.frames.collect { frame ->
    val head = frame.head ?: return@collect   // null until device tracking gives a pose
    if (!placed) {
        // Once, from the head: 0.6 m ahead on its heading, 25 cm to the right (off the panels), 15 cm below the eye.
        placed = true
        val ahead = Vec3(head.forward.x, 0f, head.forward.z).normalized()
        val right = Vec3(head.right.x, 0f, head.right.z).normalized()
        val at = head.position + ahead * 0.6f + right * 0.25f + Vec3(0f, -0.15f, 0f)
        manipulator.transform = ManipulationTransform(Pose3(at, Quat.lookRotation(ahead)))
    }
    entity.applyManipulation(manipulator.update(frame).transform, bounds)
}
```

### The system's cursor is not your ray

**What happens.** The system draws its own cursor for its own hand ray (the big dot on panels). A toolkit `HandRay` is
computed from the hand joints and points a few degrees elsewhere. On a 3D model both rays can land, so the wearer sees
two dots, aims with the system's, pinches, and nothing happens: only the toolkit's dot grabs. Reported on an XREAL
Aura with the 0.9 sample; its log showed the system's press on the model while the toolkit's ray had not been on the
model for 13 seconds.

**Fix.** Keep one pointer, the system's. For a grabbable SceneCore model, attach a `SystemRayInput`'s
`InteractableComponent` and set it as the manipulator's `systemRay`; the system's ray then grabs, and the toolkit's
ray no longer grabs or marks the model from afar. Draw no cursor of your own on the model: the system draws one there,
and a second dot on the same ray shows a few centimetres off it
([manipulation: the system's pointer](manipulation.md#the-systems-pointer)). For targets only the toolkit handles,
draw the toolkit's cursor and keep each control on one input path ([Far interaction](far-interaction.md)).

### The hand outline is the system's

On an XREAL Aura the system draws its own grey hand shape with a white outline over tracked hands. It is not the app's
and is drawn by the system's own rules, so it can look as if it sits in front of some content and not other content.
The toolkit and the sample draw no hand in Device mode (the real hand is seen through the glasses); they draw only
their own cursor, a dot where the toolkit's ray meets a toolkit target (on a 3D model with `systemRay`, the system's
cursor is the only one).

### The system's cursor passes through 3D models

**What happens.** The system hit tests panels, and entities that have an `InteractableComponent`. A glTF model
without one is invisible to the system's ray: its cursor goes through the model and lands on the panel behind it. The
wearer aims "at the model", sees the dot on the panel, and concludes the model cannot be selected.

**Fix.** Give every model the wearer should point at an `InteractableComponent`, and use its events: from 0.10,
`entity.addComponent(input.interactableComponent(session))` with `manipulator.systemRay = input` (a `SystemRayInput`),
so the system's pointer also grabs the model ([the system's cursor is not your ray](#the-systems-cursor-is-not-your-ray)).
A component whose events are ignored stops the ray but leaves two pointers. Give small models some `rayPaddingDeg`,
and keep them in front of and offset from panels
([3D objects and the system's cursor](far-interaction.md#3d-objects-and-the-systems-cursor)).

### An empty panel still takes the pointer

**What happens.** The system's pointer hit tests every enabled panel over its whole rectangle, whether or not anything
is drawn there. A panel that only decorates (an outline round an entity, a label, an arrow), or the transparent part
of one, takes the pointer like any other. If it is in the way of a card, the pinch goes to the decoration and the
card's button does nothing. On an XREAL Aura, the pump example's pointer log showed the system's pointer entering the
outline panels of pumps that were not highlighted (drawn empty) and the transparent margin of pump B's outline panel,
right beside the card the wearer was aiming at. A wearer had reported pinches on the card doing nothing at most head
angles; that the empty panels took those pinches is likely but was not caught in the log.

No API makes a panel ignore the pointer. SceneCore 1.0.1 (and 1.1.0-alpha03) `PanelEntity` and `Entity` have no input
switch; `InteractableComponent` only adds input to an entity. Compose for XR 1.0.0-rc02 `SpatialPanel` takes an
`InteractionPolicy`, but that only adds a listener for the panel's 3D input events; it does not stop the panel taking
the pointer.

**How to recognise it.** The cursor is on a button, the pinch does nothing, and it works only from some angles. Turn
on the toolkit's pointer log (`adb shell setprop log.tag.XrToolkitPointer DEBUG`, then restart the app). The card
panels then log every hover and press they get (`adb logcat -s XrToolkitPointer`). A pinch they do not log went to
another panel; wrap your own panels' views the same way to see which (the pump example does in debug builds,
`DebugPointerLog`).

**Fix.** Keep decorative panels out of the way of the ones the wearer presses:

- Draw decoration that need not be pressed as a glTF model rather than a panel: a model takes no system pointer. On
  an XREAL Aura, a ray crossing a glTF bar in front of a card stayed on the card. The toolkit draws entity outlines
  this way ([an outline behind the cards](entity-anchoring.md#an-outline-behind-the-cards)).
- Disable a decorative panel (`setEnabled(false)`) while it draws nothing, for example an outline whose entity is not
  highlighted in the current view ([entity anchoring](entity-anchoring.md)).
- Size it to what it draws, not larger.
- Put it farther from the eye than the cards it could overlap in view, so a ray through a card meets the card first.
  A head-locked arrow at 1.3 m is behind a card row at 1 m.
- Check it with rays from the eye and from where a hand ray starts, through every card: the pump example's
  `PanelHitTest` does this.

### Closing a pinch moves the ray

**What happens.** The wearer points at a small object a metre or more away, sees the cursor on it, pinches, and
nothing is grabbed. Closing the thumb on the index finger can move the hand, and the hand ray with it, by a few
degrees; by the frame the pinch is recognised the ray may have slipped off the object. The same slip cancels presses
on buttons: on an XREAL Aura, one hold to confirm through the system pointer lasted 1.2 s but was cancelled because the
pointer had moved about 29 px (about 5 % of the card's width) between the press and the release, and one tap of 35
slipped off its button. That is one session's observation, not a measurement of how far the ray moves.

**Fix.** Nothing to do from 0.9.1: `ObjectManipulator` grabs the object the ray was on within `farGrabGraceMs`
(200 ms) before the pinch. With an `InputArbiter`, claim for the object with `rayHit(ray) ?: farGrabGrace(side, ray, timeMs)` as
its distance ([how a far grab starts](manipulation.md#how-a-far-grab-starts)). For your own far targets, decide a pinch on
the target hovered just before it, not on the ray of the pinch's frame alone. For buttons, the Compose
renderer's taps and holds keep a press on its button within a margin of 1 degree (`XrUiHost.pressSlopDeg`;
[a press that slips](render.md#a-press-that-slips)); the Godot plugin's `XrFarPointer` does the same
([godot](godot.md#showing-a-view)), and the toolkit's `FarPointer` has it as `pressSlopDeg`, off by default
([far interaction](far-interaction.md#farpointer)).

### Objects out of reach

Near grab only works within arm's reach. Content placed at the depth of a main panel (1.5–2 m away) has to be grabbed
with a far pinch, and the aim of a far pinch is only visible if the app draws a cursor for the toolkit's ray. Put
grabbable content at about 0.6 m from the eye, offset from panels (the sample puts its vice beside the main panel).
The eye is `HandsFrame.head`, taken once when placing
([place from the head pose](#place-from-the-head-pose-not-the-main-panel)); don't follow the head. Parent the entity to
`session.scene.activitySpace`, give the manipulator its `ModelBounds`, and each frame write only the manipulator's
result with `applyManipulation(transform, bounds)`: an app that computes a fresh placement every frame moves the object
back while it is held. With `systemRay` the system draws the cursor; without it, draw one at
`ManipulationState.rayHits` for far grabs.

### The palm-up gesture is shared with the system

Android XR uses "palm towards you, then pinch" to open the system launcher. A palm-up hand menu can trigger it.
[Commands](commands.md#system-gestures) describes the options that reduce the conflict.

### XREAL glasses register as a gamepad

The glasses report themselves as a game controller (the name contains "XREAL"). Don't count connected gamepads to
decide whether the user has a controller; filter the headset out (`XrDevice.IsHeadsetGamepad` in the Godot plugin).

## Rendering in Godot

### Additive glows turn into black squares over passthrough

**What happens.** With a transparent background, the system shows the room wherever your frame's alpha is low. A
`blend_add` shader (or a material with `blend_mode = Add`) adds its light to the colour, but it also adds its `ALPHA` to
the frame's alpha, and `ALPHA` is 1 when a shader does not set it. A glow, flare or particle on a quad then makes the
whole quad opaque: its dark corners hide the room, so the glow sits in a black square. In front of opaque content the
same shader looks right, which is why this is easy to miss on a desktop.

**How to recognise it.** Dark rectangles around lights that face the user, only where the room is behind them. To test
for it without a headset, render with `transparent_bg = true` on the viewport, once with the glow and once without, and
compare the alpha of the two images: a glow must not raise it anywhere.

**Fix.** Use premultiplied blending with an alpha of zero, which adds light and leaves the frame's alpha alone:

```glsl
shader_type spatial;
render_mode unshaded, blend_premul_alpha, depth_draw_never, shadows_disabled;

void fragment() {
	float glow = pow(max(1.0 - length(UV - 0.5) * 2.0, 0.0), 2.0);
	ALBEDO = vec3(0.4, 0.8, 1.0) * glow;
	ALPHA = 0.0;
}
```

Checked with Godot 4.8 and the Mobile renderer. On displays that add light to the room (an additive blend mode) black is
transparent anyway, so the square does not show there.

## Tooling

- **Screenshots of what the wearer sees.** The Aura has two displays. `adb shell dumpsys SurfaceFlinger --display-id`
  lists them; capture the glasses display with `adb shell screencap -p -d <display id> /sdcard/shot.png`. The glasses
  sleep as soon as they are taken off (`dumpsys power` shows `mWakefulness=Asleep`), so captures only work while they
  are worn.
- **The emulator is not the device.** The Android XR emulator reports a head position that does not follow its
  camera (its rotation does follow the view's turns), gives no hand-joint data in its
  default input mode and draws panels at a different scale. Use the [simulated hands](sim.md) and
  [recordings](recording.md) for logic, and check layout and reach on a real device.
- **Reading the display and field of view from Jetpack XR.** From the API (runtime 1.0.0, ARCore 1.0.0), not yet
  seen on a device: `DisplayBlendMode` is a class with `NO_DISPLAY`, `ADDITIVE` and `ALPHA_BLEND` (no "unknown"), so
  compare with an `else` branch. `FieldOfView` angles are radians, with no documented sign. `RenderViewpoint.left` and
  `right` throw on a device without stereo rendering; `mono` does not. A viewpoint may hold the default
  `FieldOfView()` (pi/3 on every edge, 120 degrees) before its first update. `DeviceProfiles.detect` handles all of
  these ([device profiles](spec/device-profiles.md#what-the-runtime-reports)).
- **USB debugging after a restart.** If `adb devices` shows the device as `offline`, put the glasses on and accept the
  "Allow USB debugging" prompt, or reconnect the cable.
