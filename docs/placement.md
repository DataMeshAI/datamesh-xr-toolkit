# Placement: follow, pin, world anchors, tap to place

Part of `toolkit-solvers`. The behaviour is pure Kotlin on your clock (`update(head, nowMs)`), unit-tested with
virtual time. Anchors sit behind a small interface with an in-memory version for tests and screens with no XR session,
and a thin ARCore for Jetpack XR adapter. All poses are ActivitySpace (metres, +Y up, -Z ahead). Every threshold is
in a public config class, and the defaults are starting points to tune on a device.

![Placement demo: a simulated head seen from above, a near menu, and a tap-to-place preview on a table](images/placement-demo.png)

## Near menu: follow or pin

`NearMenuPlacement` holds a near menu that either follows the wearer (`FollowSolver`) or is pinned in place.

- **Following** is lazy, like MRTK3's Follow solver on a near menu. While the menu stays inside a view cone around its
  rest direction (`maxYawDeg`, `maxPitchDeg`) and inside a distance band from the eye (`minDistanceM` ..
  `maxDistanceM`), it does not move. Once it leaves either, it glides (`halfLifeMs`) to its rest spot (`distanceM`
  ahead, `belowGazeDeg` down) and stops there. It always faces the eye, turning about +Y only. With `yawOnly = false`
  the rest spot follows the head's pitch too.
- **Pinned** keeps the menu where it is. Unpinning lets it follow again from there, so it moves only once it is out of
  bounds. `moveTo(pose)` (the end of a drag) puts it somewhere and pins it.

```kotlin
val placement = NearMenuPlacement()               // FollowConfig() defaults
// every frame:
val pose = placement.update(head, nowMs)          // put the menu's panel here
// in Compose:
NearMenu(commands, visuals,
    pinned = placement.pinned,
    onPinnedChange = { placement.setPinned(it) },
    pinLabel = stringResource(R.string.pin_menu),         // your strings: the library ships none
    pinnedState = stringResource(R.string.pinned),
    followingState = stringResource(R.string.following))
```

The pin glyph in the grab bar becomes a switch (`Role.Switch`, with your state texts for TalkBack). Its touch target
is at least `XrTargetSize.Minimum`, reaching above the panel rather than over the buttons, and the glyph stays small:
a ring while following, a filled disc while pinned.

## World anchors

```kotlin
interface WorldAnchors {
    fun create(pose: Pose3): WorldAnchor?   // null: tracking unavailable, or too many anchors
    fun hitTest(ray: Ray3): SurfaceHit?     // the nearest surface, or null
}
interface WorldAnchor {
    val state: StateFlow<AnchorState>       // AnchorState(tracking: TRACKING | PAUSED | STOPPED, pose)
    fun release()
}
```

- `InMemoryWorldAnchors(planes)`: anchors stay where they were made, and hit tests run against `SimPlane`s (a floor,
  a table, a wall). `move(anchor, pose)` and `setTracking(anchor, ...)` simulate the runtime re-posing an anchor or
  losing it.
- `ArCoreWorldAnchors(session, scope)` uses ARCore for Jetpack XR 1.0: `Anchor.create(session, pose)`,
  `Anchor.state` (tracking state and pose), `Anchor.detach()`, and `hitTest(session, ray)` filtered to tracked
  `Plane`s. It converts poses between perception space and ActivitySpace. Hit tests need plane tracking:
  call `enablePlaneTracking()` or configure the session yourself. On a plane hit, the surface normal is taken as the
  hit pose's +Y.

`WorldLock` turns an anchor's state into a content pose. While the anchor is tracked, the content follows it: small
corrections are eased in (`halfLifeMs`), and jumps larger than `snapM` (a relocalisation) are applied at once. When
tracking is lost, the content stays at the last good pose. `tracking`, `lost` and `lostSinceMs` say so, so the app can
dim the content or show a hint. An `offset` puts the content somewhere relative to the anchor.

## Tap to place

`TapToPlace(anchors)` is a small state machine. Its only input is a `Ray3` (from a hand, the head or a controller) and
a confirm call, so any pointer or gesture can drive it.

| Phase | Call | Then |
|---|---|---|
| `IDLE` | `start()` | `PLACING` |
| `PLACING` | `aim(ray)` every frame | the preview pose: where the ray meets a surface, or `defaultDistanceM` along it |
| `PLACING` | `confirm(nowMs)` | anchors at the preview, `PLACED` (false and still placing if no anchor could be made) |
| `PLACING` | `cancel()` | back to the previous anchor (`PLACED`) or `IDLE` |
| `PLACED` | `update(nowMs)` every frame | the world-locked pose; `tracking` reports lost tracking |
| any | `clear()` | releases the anchor, `IDLE` |

On a floor or table top (normal within `floorMaxTiltDeg` of +Y), the preview stands upright and faces the ray's origin.
On a wall, it lies flat against the wall. Starting again from `PLACED` keeps the old anchor until the new one is
confirmed.

```kotlin
val tap = TapToPlace(ArCoreWorldAnchors(session, lifecycleScope).apply { enablePlaneTracking() })
tap.start()
// every frame while placing:
tap.aim(ray)?.let { showPreviewAt(it) }
// on the confirm gesture:
tap.confirm(nowMs)
// every frame after:
tap.update(nowMs)?.let { showContentAt(it, dimmed = tap.tracking != AnchorTracking.TRACKING) }
```

### Pinch to place

With [far interaction](far-interaction.md), the hand ray aims and the start of a pinch confirms. Confirm on the
frame the pinch starts, not while it is held, so a pinch already held when placing begins does nothing:

```kotlin
val ray = HandRay(); val pinch = PinchRecognizer(); var wasPinching = true
// every frame:
ray.update(frame.right, frame.head, frame.timeMs)?.let { tap.aim(it) }
val pinching = pinch.update(frame.right)
if (pinching && !wasPinching) tap.confirm(frame.timeMs)
wasPinching = pinching
```

`PinchToPlaceTest` in the sample runs exactly this against the simulated hand and a simulated floor.

## Sample

The sample's **Placement** tab shows a room from above with no XR session (`InMemoryWorldAnchors`). A simulated head
turns inside its view cone (the menu stays), turns out of it (the menu catches up), pins the menu and walks away (the
menu stays), unpins it, sweeps a placement ray across the floor and the table, confirms, and walks around while the
anchored content stays put. It also loses tracking for a moment (the content greys and holds). It loops by itself for
hands-free recording, and any button takes over. `PlacementShotTest` renders it on the JVM.

## On a device

Not verified on hardware yet. Worth checking first: how the defaults feel (distances, cone, glide speed), the hit
pose's normal axis on planes, and how often anchors re-pose while the wearer walks.

The sample's **Device** mode is made for this (see "Testing on a device" in the README). Its Placement screen runs
`NearMenuPlacement` on the real head pose and `TapToPlace` on `ArCoreWorldAnchors`. It shows the near menu's state and
distance, the aim (right-hand ray, or gaze when no hand is seen), the plane hit with its normal and whether it counts as
a floor or a wall, and the anchor's tracking, including how long it has been lost. Without planes the preview floats
`TapToPlaceConfig.defaultDistanceM` along the ray. If the runtime cannot make an anchor, the screen says so.

The pin switch's touch target reaches 16 dp above the menu and 6 dp past its right edge, so it does not cover the
buttons. In a spatial panel sized exactly to the menu, only the part inside the panel (about 42 x 32 dp) can be hit.
Give the panel a little room above and to the right of the menu to keep the full target.
