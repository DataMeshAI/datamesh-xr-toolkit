# toolkit-kit-game

The game kit: input logic for games that are played with bare hands. It is optional and outside the core. For now it
holds the stick logic only: each stick axis gets its own travel, dead zone, cross cone and expo, and there are two-hand
flight sticks built on core's [`PinchDragStick`](core.md#pinch-drag-stick-tracking-grace-and-poke-or-pinch). The
package is `com.datamesh.xr.toolkit.kit.game`. It depends on `toolkit-core` only, and it is plain logic, with no
Compose and no Android types. The Godot plugin has the same types (see [Godot game example](godot-game.md#flight-sticks-game-kit)).
The Godot game kit also has a button console, game cues, feedback and a radial menu, which have no Kotlin
counterpart yet ([Godot game kit](godot-game.md#console-cues-feedback-and-radial-menu-game-kit)).

```kotlin
implementation("com.datamesh.xr:toolkit-kit-game:$xrToolkit")   // brings core
```

Not in a release yet. It is tested in the JVM tests and in the shared [conformance](../conformance/README.md#flight-sticks)
cases. It is expected to work on devices, but has not been tested on one yet. The axes are only approximate, like the
hand tracking they come from. The kit makes no precision claims.

## Shaping a stick

`PinchDragStick` shapes all of its axes alike: it has one travel, one dead zone and no expo. `StickShaping` shapes
the stick's drag (`StickState.offset`) again, with an `AxisShape` per axis:

| `AxisShape` property | Default | Meaning |
|---|---|---|
| `travelM` | 0.06 | The drag along the axis that gives a full axis (1), metres |
| `deadZoneM` | 0.008 | Shorter drags give 0, metres |
| `crossCone` | 0 | Widens the dead zone by this times the drag across the axis, so a hand moving mostly along another axis does not move this one |
| `expo` | 0 | 0 (linear) to 1 (cubic): `s` becomes `s * (1 - expo + expo * s * s)`, so small drags give less and full deflection stays 1 |

```kotlin
val stick = PinchDragStick()
val yaw = AxisShape(travelM = 0.07f, deadZoneM = 0.015f, crossCone = 0.45f, expo = 0.5f)
val lift = AxisShape(crossCone = 0.3f)
val out = FloatArray(3)

val s = stick.update(frame.left, frame.timeMs, heading)
if (s.active && PinchRecognizer.distance(frame.left) != null) {   // while the hand is lost, give 0
    StickShaping.shapeInto(s.offset, heading.rotation, yaw, lift, AxisShape(), out)
    turn(out[0]); climb(out[1])
}
```

- **Per axis** (`shape`, `shapeInto`): the drag is measured in the frame (x right, y up, z toward the user). The cones
  compare the other axis as `PinchDragStick` does: x's dead zone grows with |y|, y's with |x|, and z's with the larger
  of the two. With default shapes and no expo, the result equals the stick's own axes.
- **Radial** (`radial`, `radialInto`): y is dropped, and the shape's dead zone, travel and expo apply to the drag's
  length in the frame's horizontal plane. The direction is kept. Use it for a stick that steers in any direction,
  such as a hand flying over a map. A diagonal drift that is short as a whole stays in the dead zone, even where each
  component alone would pass it.
- `axis(along, across, shape)` is one axis on its own.
- `shapeInto`, `radialInto` and `axis` allocate nothing, and the budget test holds them at 0 B a frame
  ([performance](performance.md)). `shape` and `radial` return a new `Vec3`.

The stick still keeps its own state. After a short tracking loss its `offset` is the last drag, while its `axes` are
0. Shape the offset only on frames where the hand is tracked, as `FlightSticks` does.

## Flight sticks

`FlightSticks` gives "mode 2" flight with two hands. The left hand gives throttle (up is +) and yaw (right is +). The
right hand gives pitch (forward, away from the user, is +) and roll (right is +). Pinch anywhere to place a stick,
drag it to deflect it, and open the fingers to let go.

```kotlin
val sticks = FlightSticks()   // FlightSticks.Mode2Hands

val a = sticks.update(hands, leftFrame = heading, rightFrame = mapFrame)
if (a.active) drone.command(a.throttle, a.yaw, a.pitch, a.roll)
// On a reset, a crash or a pause:
sticks.release()   // a hand that still pinches must open before it gets a new stick
```

- While a hand is not tracked, its axes are 0 at once. Within the stick's loss grace (300 ms) the stick stays placed
  (`leftActive` stays true) and carries on when the hand comes back. After the grace, a new pinch is needed.
- The frames are yours to choose. For the left hand, use the head's level heading when the pinch started. For the
  right hand, use the same, or a map's direction when the player steers over a map.
- `FlightSticks.axes(left, leftTracked, leftFrame, right, rightTracked, rightFrame, config)` shapes the states of
  sticks you run yourself.
- **In a frame loop**, use `updateInto(hands, leftFrame, rightFrame, out)`. It writes throttle, yaw, pitch and roll
  into `out` (indices 0 to 3) and returns whether a hand holds a stick, and `leftActive` and `rightActive` tell which.
  It allocates nothing, and the budget test holds it at 0 B a frame. `update` allocates only its `FlightAxes`. Each
  stick keeps its state in scalars and gives the same results as `PinchDragStick`, to the bit. `left` and `right`
  build the sticks' `StickState`s when you read them.

```kotlin
val axes = FloatArray(4)
if (sticks.updateInto(hands, heading, mapFrame, axes)) drone.command(axes[0], axes[1], axes[2], axes[3])
```

`FlightSticks.Mode2Hands` (the defaults of `FlightSticksConfig`) holds the values a game uses on optical see-through
glasses. They are starting points to tune on your device:

| | Travel | Dead zone | Cross cone | Expo | Smoothing |
|---|---|---|---|---|---|
| Yaw (left x) | 7 cm | 15 mm | 0.45 | 0.5 | 3 Hz |
| Throttle (left y) | 6 cm | 8 mm | 0.3 | 0 | 3 Hz |
| Right hand, radial (`rightRadial`) | 6 cm | 8 mm | | 0 | 6 Hz |

Both sticks use the adaptive pinch release, and the toolkit's pinch thresholds (20 mm to start). With
`rightRadial = null`, the right hand is shaped per axis instead, by `roll` and `pitch` (6 cm and 8 mm each).

The cones keep a slanted push from yawing. Pushing the left hand up 6 cm and 2.2 cm to the side (20 degrees) climbs
without turning. A hovering hand that drifts 14 mm sideways moves nothing. A sideways push of 6 cm only yaws (about
0.68 with the expo). The [conformance cases](../conformance/README.md#flight-sticks) check each of these.
