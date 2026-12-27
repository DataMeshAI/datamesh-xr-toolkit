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
| `ArPlacement` | Converts between dp and degrees for head-anchored panels (0.868 mm per dp at 1 m) |
| `FollowSolver(FollowConfig)` | Lazy head follow for content within reach: stays put inside a view cone and distance band, glides to its rest spot once it leaves either. `FollowConfig(distanceM = 0.45, minDistanceM = 0.3, maxDistanceM = 0.65, belowGazeDeg = 15, maxYawDeg = 30, maxPitchDeg = 25, halfLifeMs = 120)` |
| `NearMenuPlacement` | A near menu that follows (`FollowSolver`) or is pinned; `togglePin()`, `moveTo(pose)` pins where dropped |
| `TapToPlace(anchors)` | Idle, placing (preview where a `Ray3` meets a surface, or at a fixed distance), placed (anchored). `TapToPlaceConfig(defaultDistanceM = 1.5, maxHitDistanceM = 8, surfaceOffsetM = 0.01, floorMaxTiltDeg = 30)` |
| `WorldLock(WorldLockConfig)` | Holds content at an anchor's pose; eases small corrections, snaps big ones, holds the last pose while tracking is lost. `WorldLockConfig(halfLifeMs = 80, snapM = 0.25)` |

Anchors (`com.datamesh.xr.toolkit.anchors`, same module): the `WorldAnchors` interface with `InMemoryWorldAnchors`
(tests, no XR session) and `ArCoreWorldAnchors` (ARCore for Jetpack XR). See [placement](placement.md).

Object manipulation (`com.datamesh.xr.toolkit.solvers.manipulation`, same module): `ObjectManipulator` (near and far
grab, two-handed move, turn and scale), `BoundsControl` (scale and rotate handles), `ManipulationConstraints`,
`AppBarPlacement` and a SceneCore adapter (`Entity.applyManipulation`). See [manipulation](manipulation.md).

```kotlin
val pose = HandConstraintSolver.solve(palm, HandSide.LEFT, eye, menuWidthM = 0.11f, menuHeightM = 0.11f)
smoothed = HandConstraintSolver.smooth(smoothed, pose, dtMs = 16)
```
