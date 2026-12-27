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
  `farRadiusM`) drags that handle instead of grabbing the object. A handle drag is exclusive.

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

## App bar

`XrAppBar` is a row of pressable buttons on a glass plate: Adjust while not adjusting, Done while adjusting, and
Remove when `onRemove` is given. The caller holds the `adjusting` state (usually mirrored into `BoundsControl.visible`)
and supplies every label and icon. Touch and the system pointer press the buttons; for poke or a far pointer pass
`visuals` in `XrAppBarLayout.rects` order. TalkBack reads each as a button named by its visible label.

## Sample

The sample's Manipulation tab plays a loop with simulated hands: one hand grabs the cube, moves and turns it; Adjust
shows the handles, a corner is dragged in to scale it down and an edge round to turn it; Done hides them; two hands
pull it apart to scale it up. In Device mode the same manipulator holds a card about 0.6 m ahead on the device's
hands, kept upright, with an app bar panel under it.
