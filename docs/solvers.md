# toolkit-solvers

Placement maths, pure and unit-tested. Package `com.datamesh.xr.toolkit.solvers`.

| Solver | What it does |
|---|---|
| `HandConstraintSolver.solve(palm, side, eye, menuWidthM, menuHeightM, config)` | Places a menu beside the raised palm on the ulnar side, so the other hand reaches it without crossing. It faces the eye with no wrist roll. `HandConstraintConfig(palmHalfWidthM = 0.04, gapM = 0.03, raiseM = 0.02)` |
| `HandConstraintSolver.smooth(prev, next, dtMs, halfLifeMs = 60)` | Exponential smoothing for following the hand |
| `CardPlacement` | Yaw-only head follow for a card. It rests 1.75 m away and 5 degrees below the horizon, stays inside a -20 to +10 degree band, follows the standing eye height (crouch-aware), clamps drags, and measures out-of-view offsets |
| `OffViewWatch` | Decides when to show an edge arrow, speak a hint and play an earcon for a card that has left the view |
| `OrbiterSolver.attach(...)` | Places a child just outside an edge of a parent panel, like Jetpack XR's Orbiter |
| `PanelFrame.toPanel / toWorld` | Converts between ActivitySpace and a panel's Compose frame (dp, top-left origin) |
| `RenderedPanelProbe(session, panel).read()` | A panel's centre and size as the wearer sees them (`RenderedPanel`), including the scale Android XR applies in Full Space ([beside a panel](#beside-a-panel)) |
| `ArPlacement` | Converts between dp and degrees for head-anchored panels (0.868 mm per dp at 1 m) |
| `FollowSolver(FollowConfig)` | Lazy head follow for content within reach: stays put inside a view cone and distance band, glides to its rest spot once it leaves either. `FollowConfig(distanceM = 0.45, minDistanceM = 0.3, maxDistanceM = 0.65, belowGazeDeg = 15, maxYawDeg = 30, maxPitchDeg = 25, halfLifeMs = 120)` |
| `NearMenuPlacement` | A near menu that follows (`FollowSolver`) or is pinned; `togglePin()`, `moveTo(pose)` pins where dropped |
| `TapToPlace(anchors)` | Idle, placing (preview where a `Ray3` meets a surface, or at a fixed distance), placed (anchored). `TapToPlaceConfig(defaultDistanceM = 1.5, maxHitDistanceM = 8, surfaceOffsetM = 0.01, floorMaxTiltDeg = 30)` |
| `WorldLock(WorldLockConfig)` | Holds content at an anchor's pose; eases small corrections, snaps big ones, holds the last pose while tracking is lost. `WorldLockConfig(halfLifeMs = 80, snapM = 0.25)` |
| `ConstantViewSize(ConstantViewSizeConfig)` | Scales content in proportion to its distance from the eye so it keeps its apparent size, with clamps and smoothing. `ConstantViewSizeConfig(referenceDistanceM = 1, minScale = 0.5, maxScale = 4, halfLifeMs = 100)` |
| `DirectionalIndicator(DirectionalIndicatorConfig)` | Whether a target is out of view (with hysteresis), where on the view edge an arrow goes and which way it points. `DirectionalIndicatorConfig(halfFovHorizontalDeg = 30, halfFovVerticalDeg = 20, hysteresisDeg = 3, edgeInset = 0.1)`. Draw it with `XrDirectionalArrow` (toolkit-ui) |
| `SurfaceMagnetism(anchors, SurfaceMagnetismConfig)` | Snaps content onto the surface a ray meets, every frame, with an offset, an orientation (`AUTO`, `FACE_USER`, `KEEP_UPRIGHT`, `ALIGN_TO_SURFACE`) and smoothing. `SurfaceMagnetismConfig(surfaceOffsetM = 0.01, maxDistanceM = 8, missDistanceM = null, halfLifeMs = 60)` |
| `SolverChain(steps, halfLifeMs = 80)` | Runs `PoseStep`s in order and smooths once at the end: `PoseSteps.followTarget`, `fixedDistance`, `faceUser`, `surface` ([solver chain](#solver-chain)) |
| `BesideAnchor(BesideAnchorConfig)` (0.12 preview) | A card beside an anchored entity (the `beside-anchor` slot): past its edge as seen from the eye, level with it, facing the eye, never covering it; `step(cardWidthM) { fix }` for a `SolverChain` ([anchor to an entity](entity-anchoring.md#a-card-beside-it)) |
| `EntityIndicator`, `EntityHighlight`, `HighlightFrame`, `ManualLocator` (0.12 preview) | The edge arrow toward an entity's fix, what its highlight draws for each confidence, where the highlight panel goes (and its distance, for sizes in angle), and a locator a person places by hand ([anchor to an entity](entity-anchoring.md)) |

Follow: Compose for XR has a follow of its own, `Subspace(follow = FollowTarget...)` (it replaces the deprecated
`FollowingSubspace`), still marked `ExperimentalFollowingSubspaceApi` in compose 1.0. `FollowSolver` stays the toolkit's
follow, pure and testable; delegating to Jetpack's is on the roadmap for when that API is stable.

Anchors (`com.datamesh.xr.toolkit.anchors`, same module): the `WorldAnchors` interface with `InMemoryWorldAnchors`
(tests, no XR session) and `ArCoreWorldAnchors` (ARCore for Jetpack XR). See [placement](placement.md).

Object manipulation (`com.datamesh.xr.toolkit.solvers.manipulation`, same module): `ObjectManipulator` (near and far
grab, two-handed move, turn and scale), `BoundsControl` (scale and rotate handles), `ManipulationConstraints`,
`AppBarPlacement` and a SceneCore adapter (`Entity.applyManipulation`). See [manipulation](manipulation.md).

```kotlin
val pose = HandConstraintSolver.solve(palm, HandSide.LEFT, eye, menuWidthM = 0.11f, menuHeightM = 0.11f)
smoothed = HandConstraintSolver.smooth(smoothed, pose, dtMs = 16)
```

## Constant view size

`ConstantViewSize` keeps labels, tooltips and cursors readable at any distance: the scale is the distance from the eye
divided by `referenceDistanceM` (where the content has its authored size), clamped to `minScale .. maxScale`, and
eased with a half-life. To keep content of a given width at a given angular size, derive the reference distance:

```kotlin
val size = ConstantViewSize(ConstantViewSizeConfig(referenceDistanceM = ConstantViewSize.referenceDistance(sizeM = 0.2f, angleDeg = 8f)))
// Every frame:
entity.setScale(size.update(head.position, entity.position, nowMs))
```

For panels the system moves, Jetpack XR scales them itself: SceneCore's `MovableComponent.createSystemMovable(session,
scaleInZ = true)`, and Compose for XR's anchorable panels scale with distance on their own. Use `ConstantViewSize` for 3D
entities, custom-drawn content and content your app moves.

## Directional indicator

`DirectionalIndicator` tells you whether a target is outside the view cone and where an arrow at the view edge goes.
Angles are measured in the head's own frame (the arrow is head-locked, so it follows head roll) with
`CardPlacement.offset`. A target counts as out of view beyond `halfFovHorizontalDeg` / `halfFovVerticalDeg` and as back
in view only `hysteresisDeg` inside them. A target behind the wearer keeps the arrow on the side it was last on, so it
does not jump between edges near 180 degrees.

The result, `IndicatorState`, has the arrow's position normalised over the view (x -1 left .. 1 right, y -1 bottom .. 1
top, inset by `edgeInset`) and its direction in degrees counter-clockwise from pointing right. `XrDirectionalArrow`
(toolkit-ui) draws it as an overlay. For a delay before the arrow shows, a spoken hint or an earcon, feed
`state.outOfView` into `OffViewWatch`.

```kotlin
val indicator = remember { DirectionalIndicator() }
val state = indicator.update(head, target.position)
XrDirectionalArrow(state, Modifier.fillMaxSize(), contentDescription = "Report panel")
```

The defaults (30 by 20 degrees) are a comfortable working area, not the display's field of view: tune them on a device,
or take the device profile's half angles with toolkit-render's `limits.directionalIndicatorConfig()`. To point at an
entity found by an `EntityLocator`, use `EntityIndicator` ([anchor to an entity](entity-anchoring.md#arrow)).

## Surface magnetism

`SurfaceMagnetism` puts content where a ray (a head-gaze ray, a hand ray) meets a surface, every frame: a cursor that
slides over tables, a label stuck to the wall you look at. Surfaces come from the anchors layer
(`WorldAnchors.hitTest`): ARCore planes on a device, `InMemoryWorldAnchors` with `SimPlane`s in tests and the sample.
The content sits `surfaceOffsetM` off the surface on the side the ray came from, turned by `orientation`:

| `MagnetismOrientation` | On a floor or table | On a wall |
|---|---|---|
| `AUTO` (default) | Upright, facing the ray's origin (as `TapToPlace`) | Flat against the wall |
| `FACE_USER` | Facing the ray's origin, tilted to look at it | Same |
| `KEEP_UPRIGHT` | Facing the ray's origin, turned about +Y only | Same |
| `ALIGN_TO_SURFACE` | Lying flat, its top away from the viewer | Flat against the wall |

With no hit within `maxDistanceM`, the content stays where it was (`missDistanceM = null`) or floats that far along
the ray. It makes no anchors: to fix content where it is, use `TapToPlace` or `WorldAnchors.create`.

For a panel on a real wall or table, prefer Jetpack XR's anchorable placement (SceneCore
`MovableComponent.createAnchorable` with `AnchorPlacement.createForPlanes`): the wearer drags the panel with the system
gesture and the system snaps and anchors it. `SurfaceMagnetism` is for 3D entities, custom-drawn content and content
that slides over surfaces after a ray. See [placement](placement.md#jetpack-xr-or-the-toolkit).

```kotlin
val magnet = SurfaceMagnetism(anchors, SurfaceMagnetismConfig(orientation = MagnetismOrientation.ALIGN_TO_SURFACE))
// Every frame:
val pose = magnet.update(Ray3.of(head.position, head.forward), nowMs) // null until the first hit
```

The sample's **Solvers** tab shows all three on simulated heads. In Device mode the sample's 3D model (a glTF entity)
snaps where you look, standing on a floor or a table (on a wall, pushed out by half its depth so it does not sink in);
a label above it keeps its apparent size, and once held, an arrow points back to the model when you look away.

## Solver chain

`SolverChain` runs placement rules one after another, each on the previous one's goal pose, and smooths only the
final result: for example "the follow rest spot, snapped onto the wall in that direction, facing the user". Smoothing
once at the end avoids the extra lag that smoothing in every step would add up to.

| `PoseSteps` | The goal after this step |
|---|---|
| `followTarget(config)` | `FollowSolver`'s rest spot for the head (`FollowSolver.target`); it ignores the goal so far |
| `fixedDistance(distanceM)` | Moved along the line from the eye through the goal to `distanceM` from the eye; rotation kept |
| `faceUser(yawOnly = true)` | Turned so its face (+Z) points at the eye; position kept |
| `surface(anchors, config)` | Snapped onto the surface a ray from the eye toward the goal meets (`SurfaceMagnetism.target`); unchanged when nothing is hit within `maxDistanceM` |

A step is a `fun interface` with no smoothing (`PoseStep { goal, frame -> ... }`), and `a then b` runs `a`, then `b`.
`update(frame, start)` starts from the head pose unless given a `start`. The first update, and the first after
`reset()`, snaps; after that the gap to the goal halves every `halfLifeMs` (0 snaps every frame).

```kotlin
val chain = SolverChain(listOf(
    PoseSteps.followTarget(FollowConfig(distanceM = 1.2f, belowGazeDeg = 0f)),
    PoseSteps.surface(anchors, SurfaceMagnetismConfig(orientation = MagnetismOrientation.ALIGN_TO_SURFACE)),
    PoseSteps.faceUser(),
))
// Every frame:
val pose = chain.update(SolverFrame(head, nowMs))
```

Order matters: `fixedDistance` then `surface` ends on the surface, `surface` then `fixedDistance` ends at the fixed
distance. The existing solvers are unchanged and keep their own smoothing; use `FollowSolver` itself for the lazy
follow (stay put until the content drifts out of view). `ConstantViewSize` returns a scale, not a pose, so call it on
its own beside the chain. The Solvers tab's **Chained** button shows the example above on a turning head.

## Beside a panel

In Full Space Android XR can draw a panel larger than it reports: about 1.75 times on the Android XR emulator and on
an XREAL Aura, while the panel's `getPose()`, `getScale()` and `size` stay unscaled
([gotcha](android-xr-gotchas.md#full-space-draws-a-panel-larger-than-it-reports)). Content placed from those values
lands on the panel. `RenderedPanelProbe` reads the panel as it is drawn: it adds one empty child entity at the
panel's centre (a child's ActivitySpace pose and scale include the system's scale), on the first `read()`, and reuses
it after that.

```kotlin
val panel = session.scene.mainPanelEntity
val probe = RenderedPanelProbe(session, panel)  // keep one per panel

val main = probe.read()  // RenderedPanel: pose (centre, ActivitySpace), widthM, heightM, scale
val hinge = main.pose.transformPoint(Vec3(main.widthM / 2 + 0.08f, 0f, 0f))  // 8 cm right of its right edge
panel.size = FloatSize2d(main.toSize(1.2f), panel.size.height)                // 1.2 m wide as the wearer sees it
```

`RenderedPanel` is pure (no Android types); `RenderedPanel.of(childPose, childScale, sizeWidthM, sizeHeightM)` builds
one from values you read yourself. `scale` multiplies every scale between the panel's `size` and ActivitySpace, the
panel's own `setScale` included. Read the probe when you place something, or each frame to follow the panel: only
the first `read()` makes an entity. Each later `read()` allocates the `RenderedPanel` it returns (32 B on the JVM,
budgeted in [performance](performance.md#baseline)) plus whatever SceneCore allocates for `getPose` and `getScale`, which
the JVM tests cannot measure. The sample's Device mode places every side panel from it (`DeviceXr.mainPanel`,
`SidePanels`).
