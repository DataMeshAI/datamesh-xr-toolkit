# Object manipulation

Grab, move, turn and scale an object with the hands, with a bounding box of handles and an app bar under it.
The maths and state machines are in toolkit-solvers (package `com.datamesh.xr.toolkit.solvers.manipulation`), pure
and unit-tested; `XrAppBar` is in toolkit-ui. Everything works in ActivitySpace poses and a uniform scale
(`ManipulationTransform`), so the same code drives a SceneCore entity on a device and a drawing in a test.

| Piece | What it does |
|---|---|
| `ObjectManipulator(transform, halfExtents, config)` | State machine over `HandsFrame`: near grab, far grab, two-handed, handle drags. `update(frame)` returns a `ManipulationState` |
| `ObjectManipulator.smoothing`, `ManipulationSmoothing` (0.9) | One-Euro smoothing of the held object and a short tracking-loss grace; off by default, recommended on a device ([smoothing](#smoothing)) |
| `ObjectManipulator.rayPaddingDeg`, `ObjectManipulator.rayHit(ray)` (0.9) | A hand ray that passes within this angle of the bounds still hits them; `rayHit` is that test, for arbitration ([pointing at 3D objects](#pointing-at-3d-objects)) |
| `ObjectManipulator.farGrabGraceMs`, `farGrabGraceDeg`, `farGrabGrace(side, ray, timeMs)` (0.9.1) | A far pinch grabs the object the ray was on just before, even when closing the fingers moved the ray off it ([how a far grab starts](#how-a-far-grab-starts)) |
| `ManipulationMath` | The stateless geometry: `oneHandNear`, `oneHandFar` with `farDistance`, `twoHands`, `grip`, `pinchPoint`, `yawOnly`, `fromTo` |
| `ManipulationConstraints` | What may change: `allowMove`, `allowRotate`, `allowScale`, `keepUpright`, `minScale = 0.25`, `maxScale = 4` |
| `TransformConstraints`, `ObjectManipulator.transformConstraints` | Finer limits run after them: axis locks, face the user, fixed distance, fixed rotation ([constraints](#constraints)) |
| `BoundsControl(config)` | Corner handles scale about the centre, edge handles turn about the edge's axis; `handles`, `hitTest` (point or ray), `begin` / `drag` / `end` |
| `OrientedBox` | An object's bounds: corners, point distance, ray hit |
| `AppBarPlacement.pose(box, eye)` | Where the app bar goes: under the bounds, at the front, facing the user |
| `Entity.applyManipulation(transform)` / `Entity.manipulationTransform()` | The SceneCore adapter: writes and reads an entity's ActivitySpace pose and scale |
| `ModelBounds`, `GltfModelEntity.modelBounds()`, `Entity.applyManipulation(transform, bounds)` / `Entity.manipulationTransform(bounds)` | 3D models whose origin is not the centre of their bounds ([3D models](#3d-models)) |
| `XrAppBar(adjusting, onAdjustingChange, adjustLabel, doneLabel, ...)` | Adjust (or Done while adjusting) and an optional Remove; `XrAppBarLayout` has the button rectangles for a hit test |

## Grabbing

A grab always starts with a pinch (`PinchRecognizer`, thresholds in `PinchConfig`):

- **Near**: the pinch starts within `nearGrabM` (3 cm) of the bounds. The object follows the grip (the pinch point,
  turned like the palm): it moves with the hand and turns with the wrist, about the pinch point.
- **Far**: the pinch starts while the hand ray (`HandRay`) meets the bounds, or just after it did
  ([how a far grab starts](#how-a-far-grab-starts)). The grabbed point stays on the ray, so
  sweeping the ray carries the object; pulling the hand toward the eye or pushing it out moves the object nearer or
  farther by `farDistanceGain` (2) times the hand's movement, never nearer than `minFarDistanceM`. The object keeps its
  rotation. Turn it off with `farGrab = false`.
- **Two hands**: with both hands holding it, the object follows the point between the hands, turns as the line
  between them turns and scales by the change in their distance (clamped to `minScale` / `maxScale`).
- **Handles**: while `bounds` is set and `bounds.visible`, a pinch at a handle (within `nearRadiusM`, or a ray within
  `farRadiusM`) drags that handle instead of grabbing the object. A handle drag is exclusive. A ray grabs the handle
  it passes nearest (a tie, within a fifth of the radius, goes to the one nearer along the ray), so the handle drawn
  under the ray is the one dragged even where two handles' reach overlaps. Each reach is capped at
  `BoundsControl.MaxRadiusFraction` (0.4) of the object's middle side, so a small or scaled-down object can still be
  grabbed between its handles; `bounds.nearRadius(box)` and `bounds.farRadius(box)` give the reach in use, for
  drawing it.
- **Handles from afar**: a handle a metre or more away is a small target for a jittery hand ray (a 1.2 cm handle is
  under 1 degree at 1 m). Set `bounds.farRadiusDeg` (0 by default; 2.5 is a starting point on a device) and a ray
  within that angle of a handle grabs and hovers it, up to `BoundsControl.MaxAngularReachFraction` (0.45) of the
  middle side, so the middle of each face still grabs the object. The nearest handle wins, as a fraction of each
  handle's reach. `bounds.farRadius(box, distanceM)` gives the reach at a distance. A press of the system's pointer
  ([the system's pointer](#the-systems-pointer)) goes through the same test, and `ManipulationState.hoveredHandle`
  shows the handle it would take.

A pinch that starts away from the object never grabs it, even when the hand then moves onto it. When a hand lets go
of a two-handed grab, the other hand carries on from where the object is, without a jump; the same happens when the
app sets `transform` during a grab. Losing tracking of a hand lets go with that hand.

`keepUpright` limits every turn to the vertical axis and offers only the vertical edges as rotate handles. Use it for
content that should never tilt (cards, furniture, models standing on a table).

The defaults (3 cm grab, 8 cm hover, gain 2, scale 0.25 to 4) are starting points to tune on a device.

## Smoothing

By default the object follows the hands exactly, frame by frame. Real hand tracking jitters by a few millimetres and
a degree or so, and the manipulator passes that on: a held model trembles, and a two-handed scale twitches as the
distance between the hands wavers. Turn smoothing on for real hands:

```kotlin
val manipulator = ObjectManipulator(entity.manipulationTransform(bounds), bounds.halfExtents).also {
    it.smoothing = ManipulationSmoothing()   // the defaults; tune on your device
    it.rayPaddingDeg = 1.5f                  // see "Pointing at 3D objects"
}
```

`ManipulationSmoothing` runs a One-Euro filter (Casiez, Roussel and Vogel, CHI 2012) on the object's position,
rotation and scale while it is held. Its cut-off frequency rises with speed: slow, careful moves are filtered hard,
quick ones pass with little lag. It runs on the frames' timestamps, so it behaves the same at 30, 60 or 90 Hz.

| Property | Default | What it does |
|---|---|---|
| `positionMinCutoffHz`, `positionBeta` | 1 Hz, 10 per m/s | The position's cut-off at rest, and how much it rises with speed |
| `rotationMinCutoffHz`, `rotationBeta` | 1 Hz, 1.5 per rad/s | The same for rotation |
| `scaleMinCutoffHz`, `scaleBeta` | 1 Hz, 3 per (relative change)/s | The same for the scale of a two-handed grab |
| `derivativeCutoffHz` | 1 Hz | How the speeds themselves are smoothed |
| `trackingGraceMs` | 150 ms | A holding hand that loses tracking for at most this long keeps holding (with its last grip) instead of letting go |

What it does in the unit tests (`ManipulationSmoothingTest`), on hands with 3 mm of random jitter per frame at 60 Hz:
the held object's spread drops to about a quarter, a two-handed scale's spread to about a third, and a hand moving at
1 m/s is followed about 1 cm behind, which closes within a few frames of the hand stopping. Lower the min cut-offs for
steadier, slower motion; raise the betas for less lag on quick moves.

When the last hand lets go, the object stays where it was drawn (the smoothed transform), so the small motion of the
fingers opening does not throw it. Setting `transform` from code is taken as it is, and smoothing starts again from
there. The pinch itself already has hysteresis (`PinchConfig.pinchM` 2 cm to start, `releaseM` 3.5 cm to end), so a
grab does not flicker on and off with the fingers' jitter.

Smoothing is off by default so that the manipulator stays exact for scripted and simulated hands (tests, conformance,
recordings) and existing apps keep their behaviour; the sample's Device mode, the skill and the Godot node's `Smooth`
switch turn it on for real hands.

## Pointing at 3D objects

A far grab starts when the hand ray meets the object's bounds. A small object at a distance is a small target: a
17 cm model at 1.5 m is about 6 degrees across, and the ray's own jitter is a good part of a degree.
`rayPaddingDeg` lets a ray that passes within that many degrees of the bounds (seen from the ray's origin) still hit
them, for far grabs, hover and `ManipulationState.rayHits`. A hit in the padding is drawn on the bounds, at the point
nearest the ray, so the cursor stays on the object. 1.5 to 2 degrees works for objects a few tens of centimetres
apart; 0 (the default) hits the bounds only.

### How a far grab starts

A far grab starts on the frame the pinch is recognised (the thumb-to-index gap drops below `PinchConfig.pinchM`). The
fingers close over a tenth of a second or so, and closing them can move the hand, and with it the ray, by a few
degrees. Aimed at the edge of a small object at 1.5 m, the dot is then on the object while the fingers are open and off
it on the frame the pinch counts. Testing only that frame missed the object the
wearer was pointing at ("the dot is on it, but it does not grab"). This is sometimes called the Heisenberg effect.

So a pinch also grabs the object from afar when the ray was on it (the hover drawn, with `rayPaddingDeg`) within
`farGrabGraceMs` before the pinch, as long as the ray is still within `farGrabGraceDeg` beyond the padding:

| Property | Default | What it does |
|---|---|---|
| `farGrabGraceMs` | 200 ms | How long after the ray was last on the object a pinch still grabs it. 0 tests only the pinch's first frame (the behaviour before 0.9.1) |
| `farGrabGraceDeg` | 5 degrees | How far beyond `rayPaddingDeg` the ray may then be. A flick of the ray to something else does not grab the object it left |

The grab starts from the ray as it is on the pinch's frame, so the object does not jump; it then follows the ray as
usual. A pinch that starts with the ray away from the object, or after the grace, still never grabs it. Both are
starting points: if far grabs still miss, look at the sample's `pinch start` log lines (below) before raising them.
The same 200 ms is the near pinch's `NearPinchConfig.aimGraceMs` for buttons.

`farGrabGrace(side, ray, timeMs)` answers "would a pinch now grab through the grace alone" with the object's distance
along the ray (the projection of its centre), or null. An app that arbitrates the hand with an `InputArbiter` claims
with `rayHit(ray) ?: farGrabGrace(side, ray, timeMs)`, so the object keeps the hand while the ray slips off it (else a
panel behind it takes the hand and the pinch presses the panel) and a panel in front of it still wins ([several engines on one hand](far-interaction.md#several-engines-on-one-hand-inputarbiter)).
With several `ObjectManipulator`s and no arbiter, a ray swept from one object to a neighbour within the grace and
angle can grab both with one pinch: arbitrate the hand (or set `farGrabGraceMs = 0`).

The sample logs one line per pinch start under `XrToolkitHands` on its manipulation pages, for example
`pinch start manipulation-3d right: phase far, grabbing true, ray on it false, last on 33 ms ago, gap 0.018 m`: a
grab through the grace. `phase idle ... ray on it false, last on never` is a pinch that started away from the object;
a pinch that never logs is one the hand tracking did not close below `pinchM` (the grace cannot help there: look at
the pinch gap in the readout and `PinchConfig`).

When the object competes with panels or other targets on the same ray, compare `manipulator.rayHit(ray)` (the padded
test) with the others' distances and let the nearest win, at the same `InputArbiter` priority
([several engines on one hand](far-interaction.md#several-engines-on-one-hand-inputarbiter)). A panel behind the object
must not get a higher priority than the object, or it takes the hand through the object.

### The system's pointer

On Android XR the system draws its own cursor for its own hand ray: the big dot the wearer aims with on panels. The
toolkit's `HandRay` is computed from the hand joints and points a little elsewhere. A 3D model grabbed only with the
toolkit's ray therefore gets two pointers: the system's dot, which the wearer aims with and which does nothing on the
model, and the toolkit's dot, somewhere else, which grabs. Since 0.10 the system's pointer can do the far grab:

```kotlin
val systemRay = SystemRayInput()
entity.addComponent(systemRay.interactableComponent(session))   // the system's ray stops at the model and grabs it
manipulator.systemRay = systemRay
```

How it works:

- The `InteractableComponent` gives the entity a hit area for the system's ray. Without one, the ray passes through
  a glTF model and its cursor lands on whatever panel is behind it, so the model looks unselectable.
- Its events go to `SystemRayInput`: hover enter, move and exit; down, move and up while pinched; cancel. Each event
  has the ray (origin between thumb and index finger, direction, in ActivitySpace like the hand frames) and the hand
  (`InputEvent.Pointer.LEFT` or `RIGHT`; a mouse, or gaze and pinch, counts as the right hand).
- From its first event the manipulator takes its far grabs from the system. A press on the entity grabs it far
  (or drags a handle of `bounds` if the ray is on one). The object follows the system's ray, and moving the hand
  away from or toward the eye pushes or pulls it, as with the toolkit's ray. The release ends the grab, whatever the
  hand's own pinch recognizer says. The system keeps sending moves to the pressed entity even when its ray is off it.
- The toolkit's own ray no longer grabs, hovers or marks the model from afar, so the two sources never both start a
  grab. `rays` is the system's ray; `rayHits` leaves out where it meets the model, because the system draws its own
  cursor there.
- Near grabs, near hover and the second hand of a two-handed grab still come from the hand frames. A system press
  while the same hand's pinch point is within `nearGrabM` of the bounds is left to the near grab. One grab per hand:
  whichever source starts it holds it. Two-handed works with two system presses (both hands can be pressed at once)
  or with one system press and a near pinch of the other hand.
- The system decides which entity its ray is on (the nearest it hits), so a far grab by the system's pointer does
  not go through an `InputArbiter`: a panel in front of the model gets the system's pointer instead.
- `interactableComponent` makes the input active at once, so the toolkit's own ray never marks the model, not even
  before the system's pointer first reaches it. A `SystemRayInput` fed by hand with `onEvent` becomes active at its
  first event or on `activate()`. Until then (simulated hands, the emulator's keyboard, a recording) the toolkit's ray
  works as before.

The system draws its own cursor on an entity with an `InteractableComponent`, so draw no dot of your own there. The
sample draws a dot at every `rayHits` entry, and with `systemRay` there is none for the vice: one pointer, the
system's. In the 0.10.0 development build the sample also drew its dot where the system's ray met the vice's bounds.
On an XREAL Aura the wearer then saw two dots, close together but apart: the system's cursor on the mesh, and the
app's on the bounds a few centimetres in front, both on a ray that starts at the hand, not the eye.
`SystemRayConfig(drawCursor = true)` puts those hits back, for comparing the two. `SystemRayConfig` also has
`hoverHoldMs` (100), which keeps the hover through the exit-and-enter pairs the system sends as its ray crosses a
mesh's edges, and `pressTimeoutMs` (0, off), which releases a press whose events stop.

What the Aura showed (the sample's log, 0.10.0 development builds):
- The system sent hover, down, move and up on the model, from `HANDS`, with `LEFT` and `RIGHT` pointers. Moves came
  about every 7 ms while pinched.
- The ray's origin was within a few centimetres of the toolkit's pinch point, and its hits within a few centimetres of
  the model's centre, both in ActivitySpace. While the system's ray was on the model, the toolkit's own ray was not.
- With `systemRay`, each of eight presses grabbed the vice. Six were far grabs; the others were a near grab and a
  handle drag. The vice was pulled from 1.4 m to 0.5 m and pushed back.
- Each release let go, including one cancel. A near pinch of the other hand made it two-handed and scaled it.

The system's pointer works on SceneCore entities only. Godot's OpenXR has no system cursor on an app's 3D content, so
the Godot plugin has nothing like it and needs nothing: there the toolkit's ray is the only one.

## Usage

```kotlin
val manipulator = remember {
    ObjectManipulator(entity.manipulationTransform(), halfExtents = Vec3(0.1f, 0.1f, 0.1f))
        .also { it.bounds = BoundsControl() }
}
var adjusting by remember { mutableStateOf(false) }

LaunchedEffect(hands) {
    hands.frames.collect { frame ->
        manipulator.bounds?.visible = adjusting
        val state = manipulator.update(frame)
        entity.applyManipulation(state.transform)
        // state.phase, state.hovered, state.rayHits, state.handle: draw highlights, a cursor, the handles.
    }
}

// In a panel placed at AppBarPlacement.pose(state.bounds, head.position):
XrAppBar(adjusting, { adjusting = it }, adjustLabel = "Adjust", doneLabel = "Done",
    removeLabel = "Remove", onRemove = { remove() })
```

`halfExtents` is the object's unscaled half size along its local axes; the bounds are `halfExtents * scale`.
`applyManipulation` sets the pose and scale relative to ActivitySpace, whatever the entity's parent.

**Panels on a device.** When the object, its handles or its app bar are SceneCore panels (`PanelEntity`), set each
panel's `cornerRadius` to 0 and draw rounded corners in the content. SceneCore rounds a panel's corners by 4 cm by
default (at most half its shorter side), which on a card-sized panel cuts away the corners, where the corner handles
are, and turns a small app bar panel into a circle. Draw each handle at its `BoundsHandle.position` (for example as a
small panel of its own), so what is drawn is where `hitTest` looks. To scale a panel, scale the entity
(`applyManipulation` or `Entity.setScale`) instead of resizing the panel: the content is not laid out again and the
centre stays put.

## 3D models

A SceneCore `GltfModelEntity` is manipulated like any entity, with one difference: `ObjectManipulator` and
`BoundsControl` treat the transform's pose as the **centre of the object's bounds**, and a glTF model's origin is
usually elsewhere (a machine or a piece of furniture has it at the middle of its base, so it stands where it is put).
`ModelBounds` (toolkit-solvers, 0.7) holds a model's bounding box in its own model space, its `centre` and its
`halfExtents`, and converts between the two poses:

```kotlin
val model = GltfModel.create(session, Paths.get("models/part.glb"))
// Give a glTF entity a parent: one created without a parent has none, and reading its ActivitySpace pose throws.
val entity = GltfModelEntity.create(session, model, Pose.Identity, session.scene.activitySpace)
val bounds = entity.modelBounds()                      // SceneCore's bounding box, model space, unscaled

val manipulator = ObjectManipulator(entity.manipulationTransform(bounds), bounds.halfExtents)
    .also { it.bounds = BoundsControl() }

LaunchedEffect(hands) {
    hands.frames.collect { frame ->
        val state = manipulator.update(frame)
        entity.applyManipulation(state.transform, bounds)    // the centre of the bounds at the manipulated pose
    }
}
```

Set the start transform once (on a device, from the first non-null `HandsFrame.head`:
[place from the head pose](android-xr-gotchas.md#place-from-the-head-pose-not-the-main-panel)), then write only the
manipulator's result each frame. Computing a new placement for the entity every frame, while it is grabbed or could
be, fights the grab and moves the object back.

`entity.modelBounds()` is SceneCore's `getGltfModelBoundingBox()` as `ModelBounds`; it is available as soon as the
entity exists. `ModelBounds.of(min, max)` builds one from known corners, and `bounds.entityPose(transform)` /
`bounds.transformOf(entityPose, scale)` do the conversion without an entity (for a child of an `AnchorSpace`, for
example). What the toolkit hit tests is then exactly the model's bounding box: `bounds.box(transform)` is the
manipulator's `box`.

Drawing the handles and the cursor:

- **Handles.** A 3D object is seen from any side, so draw every handle `BoundsControl.handles` returns (eight corners
  and twelve edges, or the four vertical edges with `keepUpright`), each at its `position` and turned to face the
  eye. Panels turned with the object go edge-on as it turns. Small panels with `cornerRadius = 0` work, or small glTF
  models. Keep them about the same size in view (the sample keeps them about 2 degrees wide, 1.2 to 5 cm), and on a
  device make each handle's panel larger than the handle (the sample's are twice its size, the margin clear) and give
  it the model's `SystemRayInput` component, so the system's pointer has a target its size (see the sample's
  `DeviceModelManipulation.kt`).
- **Cursor.** Without `systemRay` the toolkit's `HandRay` is the only pointer on the model: draw a marker at
  `ManipulationState.rayHits` so the wearer sees where the ray meets the bounds. With it, the system draws its own.
- **Bounds.** Drawing the box itself (`state.bounds`) while adjusting or while a hand is on the model shows what the
  handles belong to and what a grab will hit.
- **Size.** glTF entities are drawn in real metres. Keep the model small enough to stay in the glasses' view with its
  handles at the largest scale you allow (the sample's 17 cm model at 0.6 m spans about 16 degrees; at twice the size
  about 32).
- **Loading.** `GltfModel.create` is cancelled when the renderer restarts, which happens when the app enters Full
  Space. Load after `requestFullSpace()`, and try again on a `CancellationException` (the sample's `SampleModel.load`).

## Constraints

`ManipulationConstraints` covers what a grab may change at all (move, rotate, scale), `keepUpright` and the scale
limits. For finer limits, give the manipulator a list of `TransformConstraint`s:

```kotlin
manipulator.transformConstraints = listOf(
    TransformConstraints.moveAxes(x = true, y = false, z = true),   // slide across the floor plane only
    TransformConstraints.faceUser(),                                // and always face the wearer
)
```

They run in list order after `ManipulationConstraints`, on near, far, two-handed and handle drags, each on the
previous one's result. A later entry overrides an earlier one where they disagree; nothing detects conflicts. Each
constraint's `start` is called when a grab begins, whenever the set of holding hands changes, and when the list is
replaced during a grab. An empty list (the default) changes nothing. Setting `transform` from code is not constrained:
the value is taken as it is and a grab in progress restarts from it. The built-in constraints remember the start of
the grab, so give each manipulator its own instances.

| `TransformConstraints` | What it does | MRTK3 counterpart |
|---|---|---|
| `moveAxes(x, y, z, space)` | Movement only along the allowed axes; a locked axis keeps its value from the start of the grab. `space = LOCAL` uses the object's axes at the start of the grab | `MoveAxisConstraint` (its flags name the *locked* axes; here the flags name the *allowed* axes) |
| `rotationAxes(x, y, z)` | Turning only about the allowed world axes, measured from the start of the grab. `rotationAxes(false, true, false)` gives the same rotation as `keepUpright` (the position is not re-pivoted, and the rotate handles are not limited) | `RotationAxisConstraint` (same polarity note; world axes only here) |
| `faceUser(yawOnly, back)` | The face (+Z) turns toward the eye, upright by default; `back` turns the back toward it | `FaceUserConstraint` (`faceAway` is `back`, `gravityAlign` is `yawOnly`) |
| `fixedDistance()` | Stays as far from the eye as at the start of the grab: it moves round the head | `FixedDistanceConstraint` |
| `fixedRotationToUser()` | Keeps its rotation relative to the head: turns as the head turns | `FixedRotationToUserConstraint` |
| `fixedRotationToWorld()` | Keeps its rotation from the start of the grab: only moves and scales | `FixedRotationToWorldConstraint` |
| `onlyIn(phases, constraint)` | `constraint` only in the given `ManipulationPhase`s, for example only two-handed | The per-constraint hand-type and proximity flags |
| `ManipulationConstraints.minScale` / `maxScale` | Scale limits (already there) | `MinMaxScaleConstraint` |
| `ConstantViewSize` (toolkit-solvers) | Keeps the apparent size (a solver, not a constraint) | `MaintainApparentSizeConstraint` |

There is no constraint manager or execution priority: the list is the order. A constraint changes the transform after
the grab geometry has run, so removing part of a turn does not move the pivot back; a near grab still carries the
object along the arc the hand made. `TransformConstraint` is a `fun interface`, so an app's own rule is a lambda:

```kotlin
val aboveTable = TransformConstraint { proposed, _ ->
    val p = proposed.pose.position
    if (p.y >= tableTopY) proposed else proposed.copy(pose = proposed.pose.copy(position = p.copy(y = tableTopY)))
}
```

### With the system move gesture

Panels moved by Jetpack XR's own gesture (Compose for XR `SubspaceModifier.movable`) do not go through
`ObjectManipulator`. With `MovePolicy.custom` the app places the panel itself, so it can run the same constraints with
`ManipulationMath.applyConstraints`. This sketch is **not verified on a device**: in particular, check which frame
`SpatialMoveEvent.pose` is in before relying on it.

```kotlin
val constraints = remember { listOf(TransformConstraints.moveAxes(x = true, y = false, z = true)) }
SpatialPanel(
    SubspaceModifier.movable(movePolicy = MovePolicy.custom { event ->
        val eye = headPose() // the head pose in the same frame as event.pose, as a Pose3
        val t = event.pose.translation; val r = event.pose.rotation
        val proposed = ManipulationTransform(Pose3(Vec3(t.x, t.y, t.z), Quat(r.x, r.y, r.z, r.w)), event.scale)
        val context = ConstraintContext(eye, ManipulationPhase.FAR)
        if (event.type == SpatialMoveEventType.Start) constraints.forEach { it.start(proposed, context) }
        val placed = ManipulationMath.applyConstraints(proposed, constraints, context)
        // Apply placed.pose to the panel (for example through its offset or the entity's pose).
    }),
) { /* ... */ }
```

## App bar

`XrAppBar` is a row of pressable buttons on a glass plate: Adjust while not adjusting, Done while adjusting, and
Remove when `onRemove` is given. The caller holds the `adjusting` state (usually mirrored into `BoundsControl.visible`)
and supplies every label and icon. Touch and the system pointer press the buttons; for poke or a far pointer pass
`visuals` in `XrAppBarLayout.rects` order. TalkBack reads each as a button named by its visible label.

## Sample

The sample's Manipulation tab plays a loop with simulated hands: one hand grabs the cube, moves and turns it; Adjust
shows the handles, a corner is dragged in to scale it down and an edge round to turn it; Done hides them; two hands
pull it apart to scale it up. The checkboxes switch constraints on (Slide flat, Turn upright, Keep distance, Face me)
for the same script. The simulated hands are exact, so the tab runs without smoothing. To see what smoothing does,
launch it with simulated tracking jitter, once without and once with smoothing, and compare the held cube's motion it
logs under `XrToolkitHands` (about 3 to 4.5 mm per frame without, 0.3 to 1.9 mm with, on the Android XR emulator):

```bash
adb shell am start -n com.datamesh.xr.toolkit.sample/.MainActivity --ei tab 7 --es mode simulated --ef manipJitterMm 3 --ez manipSmooth true
```

In Device mode (Android XR, real hands) the tab shows a **3D model**: a bench vice (a `GltfModelEntity`, 17 cm long)
at arm's reach beside the main panel, about 0.6 m from the eye, with smoothing on, 1.5 degrees of ray padding and an
`InteractableComponent` feeding a `SystemRayInput`, so the system's pointer stops at it and grabs it. Pinch it, or
point at it with the system's cursor and pinch (the system's cursor is the only one on it), to move and turn it; pinch it with both hands to scale it. The app bar under it has
Adjust (the handles round its bounding box, and the box drawn as a thin outline), Done and Reset. Buttons on the page
switch the constraints: turning about the vertical axis only (`keepUpright`, on by default), scale limits (half to
twice its starting size, or a quarter to four times) and face me (`TransformConstraints.faceUser`). The outline turns
amber while the model is held. A switch on the page shows the earlier flat card instead (a panel scaled as an entity,
for content that is a panel). The card and its handle panels each have an `InteractableComponent` feeding the same
`SystemRayInput`, so the system's cursor grabs the card too and is the only cursor on it (a panel entity delivers
these events as a glTF entity does; SceneCore's own movable panels use the same listener). On the Android XR emulator
the system's mouse pointer drags the vice and the card this way. The sample's code is in `DeviceModelManipulation.kt` and `WorldModel.kt`.

![The 3D model in Device mode with its bounds handles, on the Android XR emulator](assets/blocks/manipulation-3d.poster.webp)

The model is "Bench Vice 01" from [Poly Haven](https://polyhaven.com/a/bench_vice_01) (modelled and textured by
Antanas Kep, rigged by Yann Kervran), under CC0. For the sample its rig was removed, it was scaled to 17 cm and its
textures reduced (a 1024 px base colour, made a little brighter for additive displays, and 512 px normal and
roughness-metallic maps), to 0.77 MB. The outline round it is a glTF model the sample writes in code
(`OutlineGlb`).
