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

```kotlin
val pose = HandConstraintSolver.solve(palm, HandSide.LEFT, eye, menuWidthM = 0.11f, menuHeightM = 0.11f)
smoothed = HandConstraintSolver.smooth(smoothed, pose, dtMs = 16)
```
