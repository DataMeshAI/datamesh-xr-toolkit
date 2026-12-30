# Placement: follow, pin, world anchors, tap to place

Part of `toolkit-solvers`. The behaviour is pure Kotlin on your clock (`update(head, nowMs)`), unit-tested with
virtual time. Anchors sit behind a small interface with an in-memory version for tests and screens with no XR session,
and a thin ARCore for Jetpack XR adapter. All poses are ActivitySpace (metres, +Y up, -Z ahead). Every threshold is
in a public config class, and the defaults are starting points to tune on a device.

![Placement demo: a simulated head seen from above, a near menu, and a tap-to-place preview on a table](images/placement-demo.png)

## Jetpack XR or the toolkit

Jetpack XR already anchors and renders content on real surfaces. The toolkit does not duplicate that: it decides
*where* (hit tests, a preview along a ray, a confirm by pinch, voice or dwell), and Jetpack XR anchors and draws.

| You want | Use | Why |
|---|---|---|
| A panel the wearer drags onto a wall, floor or table | Jetpack XR's anchorable placement: SceneCore `MovableComponent.createAnchorable(session, setOf(AnchorPlacement.createForPlanes(orientations, semantics)))` on the panel's entity | The system move gesture, plane snapping and anchoring all come from the platform |
| Content placed by aiming and confirming, with no drag (hands busy, voice, dwell) | `TapToPlace`, then render on its Jetpack anchor ([below](#render-on-the-jetpack-anchor)) | The toolkit decides the spot; SceneCore keeps the content on the anchor |
| A 3D entity on a surface | `TapToPlace` or `SurfaceMagnetism`, then parent the entity to `ArCoreWorldAnchors.anchorSpace(anchor)` | Same split: toolkit picks, SceneCore holds |
| Custom-drawn content, the simulator, unit tests | `TapToPlace`, `WorldLock`, `InMemoryWorldAnchors` | Pure logic, no XR session needed |
| A panel that keeps its apparent size as it is moved | Jetpack XR (`MovableComponent.createSystemMovable(session, scaleInZ = true)`; Compose for XR's anchorable panels scale with distance by themselves) | `ConstantViewSize` stays for 3D entities and custom-drawn content |

Compose for XR has `SubspaceModifier.anchorable(enabled, stickyPose, anchorPlaneOrientations, anchorPlaneSemantics)`
for the same drag-to-anchor behaviour on a `SpatialPanel`. In the compose-xr versions published so far (1.0.0-rc01,
rc02 and 1.1.0-alpha01) it is declared `internal`, so apps cannot call it yet; the SceneCore component above is what it
is built on, and it is public and stable in SceneCore 1.0. Switch to the modifier once it is public.

![Device mode on the Android XR emulator: the placed card on its Jetpack AnchorSpace, with the readout](images/jetpack-anchor-emulator.png)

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

### Render on the Jetpack anchor

With `ArCoreWorldAnchors`, a confirmed placement is an ARCore for Jetpack XR `Anchor`. Hand it to SceneCore and let
SceneCore keep the content on it, instead of setting the content's pose every frame from `WorldLock`:

```kotlin
val anchors = ArCoreWorldAnchors(session, lifecycleScope).apply { enablePlaneTracking() }
val tap = TapToPlace(anchors)
// ... aim, then on the confirm (pinch, voice or dwell):
if (tap.confirm(nowMs)) {
    val space = tap.anchor?.let(anchors::anchorSpace)   // a SceneCore AnchorSpace at the preview pose
    card.parent = space                                  // a PanelEntity or any 3D entity
    card.setPose(Pose.Identity)                          // relative to the anchor: exactly where the preview was
}
```

- `ArCoreWorldAnchors.anchorSpace(anchor)` makes the `AnchorSpace` once per anchor (`AnchorSpace.create(session,
  anchor)`) and returns the same one after. `arCoreAnchor(anchor)` returns the ARCore `Anchor` itself, for APIs that take
  one, such as Compose for XR's follow target `FollowTarget.anchor(anchor)` (`Subspace(follow = ...)`, still
  experimental in compose 1.0).
- When `TapToPlace` replaces or clears the anchor, the old space's children are moved to ActivitySpace where they are,
  and the ARCore anchor is detached (the runtime stops tracking it). Re-parent the content to the new space.
- Limitation: the old `AnchorSpace` entity stays, empty, until the session ends. SceneCore 1.0 gives apps no way to
  remove it: `Entity.dispose` is restricted to SceneCore, a space's parent cannot be changed, and an `AnchorSpace`
  cannot be moved to another anchor. It is one small object per placement. Logcat tag `XrToolkitAnchors` prints the
  live anchors and the empty spaces on every create and release.
- `TapToPlace.tracking`, `WorldLock.lost` and `lostSinceMs` still report lost tracking, so the content can be dimmed
  or a hint shown. `WorldLock` remains the way to hold content in the simulator, in tests and for content you draw
  yourself.
- While placing, keep the preview a child of ActivitySpace and set its pose from `tap.aim(ray)` as before.

The sample's Device mode does exactly this on its Placement screen: once placed, the 3D model (or the card) is a
child of the anchor's `AnchorSpace`, and the readout shows the space's state and position.

### 3D models

A glTF model places the same way: while placing, a `GltfModelEntity` (a child of ActivitySpace) at the preview pose;
on confirm, a child of the `AnchorSpace` at `Pose.Identity`. Give the model its origin at the middle of its base (as
most glTF models of objects have it) and it stands on the floor or the table top where the ray met it, upright and
facing the wearer, with no offset. On a wall the preview pose's +Z is the wall's normal and the base is at the hit
point, so push the model out by half its depth (its `ModelBounds.halfExtents.z`) or it sinks into the wall:

```kotlin
val onWall = tap.surface?.let { (it.normal dot Vec3.UP) < cos(CardPlacement.rad(TapToPlaceConfig().floorMaxTiltDeg)) } == true
val local = if (onWall) Pose3(Vec3(0f, 0f, bounds.halfExtents.z)) else Pose3()
// Placing: the model's ActivitySpace pose is tap.pose!!.compose(local) (as a Jetpack Pose for setPose);
// placed: local, relative to the AnchorSpace.
```

Snapping to the plane is `TapToPlace` itself: the preview moves from surface to surface as the ray sweeps over them
(surface magnetism while placing), and the anchor keeps it there once confirmed (world lock). For content that keeps
following a gaze or a ray over surfaces without being anchored, use [`SurfaceMagnetism`](solvers.md#surface-magnetism).

![The 3D model placed on the Android XR emulator's floor](assets/blocks/placement-3d.poster.webp)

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

Checked on the Android XR emulator: tap to place on its simulated room's wall, the card on the Jetpack `AnchorSpace`
(anchored, its pose unchanged while the head stood still), placing again and clearing; and the 3D model previewed on
the emulator's floor plane and anchored there with a pinch. Not verified on hardware yet. Worth checking first: how the defaults feel (distances, cone, glide speed), the hit
pose's normal axis on planes, and how often anchors re-pose while the wearer walks.

Content placed in front of the wearer is placed from the real head pose, `HandsFrame.head` with device tracking on,
taken once at the first frame where it is non-null; never from an eye estimated from the main panel's pose
([place from the head pose](android-xr-gotchas.md#place-from-the-head-pose-not-the-main-panel)).

The sample's **Device** mode is made for this (see "Testing on a device" in the README). Its Placement screen runs
`NearMenuPlacement` on the real head pose and `TapToPlace` on `ArCoreWorldAnchors`. It shows the near menu's state and
distance, the aim (right-hand ray, or gaze when no hand is seen), the plane hit with its normal and whether it counts as
a floor or a wall, and the anchor's tracking, including how long it has been lost. It places the sample's 3D model by
default (see [3D models](#3d-models)); the "Placing:" button switches to a flat card. Without planes the preview floats
`TapToPlaceConfig.defaultDistanceM` along the ray. If the runtime cannot make an anchor, the screen says so.

The same screen's **Surface panel** button shows a panel with SceneCore's anchorable `MovableComponent`, limited to
walls and table tops: drag it with the system's move gesture and drop it near one, and the system anchors it there.

The pin switch's touch target reaches 16 dp above the menu and 6 dp past its right edge, so it does not cover the
buttons. In a spatial panel sized exactly to the menu, only the part inside the panel (about 42 x 32 dp) can be hit.
Give the panel a little room above and to the right of the menu to keep the full target.
