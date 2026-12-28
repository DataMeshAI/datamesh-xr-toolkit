# Object manipulation

Grab, move, turn and scale an object with the hands, with a bounding box of handles and an app bar under it.
The maths and state machines are in toolkit-solvers (package `com.datamesh.xr.toolkit.solvers.manipulation`), pure
and unit-tested; `XrAppBar` is in toolkit-ui. Everything works in ActivitySpace poses and a uniform scale
(`ManipulationTransform`), so the same code drives a SceneCore entity on a device and a drawing in a test.

| Piece | What it does |
|---|---|
| `ObjectManipulator(transform, halfExtents, config)` | State machine over `HandsFrame`: near grab, far grab, two-handed, handle drags. `update(frame)` returns a `ManipulationState` |
| `ManipulationMath` | The stateless geometry: `oneHandNear`, `oneHandFar` with `farDistance`, `twoHands`, `grip`, `pinchPoint`, `yawOnly`, `fromTo` |
| `ManipulationConstraints` | What may change: `allowMove`, `allowRotate`, `allowScale`, `keepUpright`, `minScale = 0.25`, `maxScale = 4` |
| `TransformConstraints`, `ObjectManipulator.transformConstraints` | Finer limits run after them: axis locks, face the user, fixed distance, fixed rotation ([constraints](#constraints)) |
| `BoundsControl(config)` | Corner handles scale about the centre, edge handles turn about the edge's axis; `handles`, `hitTest` (point or ray), `begin` / `drag` / `end` |
| `OrientedBox` | An object's bounds: corners, point distance, ray hit |
| `AppBarPlacement.pose(box, eye)` | Where the app bar goes: under the bounds, at the front, facing the user |
| `Entity.applyManipulation(transform)` / `Entity.manipulationTransform()` | The SceneCore adapter: writes and reads an entity's ActivitySpace pose and scale |
| `XrAppBar(adjusting, onAdjustingChange, adjustLabel, doneLabel, ...)` | Adjust (or Done while adjusting) and an optional Remove; `XrAppBarLayout` has the button rectangles for a hit test |

## Grabbing

A grab always starts with a pinch (`PinchRecognizer`, thresholds in `PinchConfig`):

- **Near**: the pinch starts within `nearGrabM` (3 cm) of the bounds. The object follows the grip (the pinch point,
  turned like the palm): it moves with the hand and turns with the wrist, about the pinch point.
- **Far**: the pinch starts while the hand ray (`HandRay`) meets the bounds. The grabbed point stays on the ray, so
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

A pinch that starts away from the object never grabs it, even when the hand then moves onto it. When a hand lets go
of a two-handed grab, the other hand carries on from where the object is, without a jump; the same happens when the
app sets `transform` during a grab. Losing tracking of a hand lets go with that hand.

`keepUpright` limits every turn to the vertical axis and offers only the vertical edges as rotate handles. Use it for
content that should never tilt (cards, furniture, models standing on a table).

The defaults (3 cm grab, 8 cm hover, gain 2, scale 0.25 to 4) are starting points to tune on a device.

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
for the same script. In Device mode the same manipulator holds a card at arm's reach beside the main panel on the device's
hands, kept upright, with an app bar panel under it; in Adjust each handle is a small panel of its own at the handle's
place, and the card scales between half and twice its size.
