# Default thresholds (spec version 1)

Every threshold of the interaction logic, with its default in spec version 1. Both implementations use these
defaults; the conformance fixtures rely on them (a case lists only the values it overrides). Units are in the names:
`M` metres, `Ms` milliseconds, `Deg` degrees; plain numbers are ratios.

The defaults are starting points. Hand tracking differs between devices (joint noise, latency, how the system's own
gestures are triggered), so the **Device profile** column is for per-device starting values once they are measured on
real hardware. "same" means the default applies; it is "same" everywhere in version 1.
Layout values per device (view budget, target and text sizes) are in the [device profiles](device-profiles.md), not
here.

Kotlin names are shown; C# uses the same names in PascalCase (`pinchM` is `PinchM`).

## Hand recognizers (toolkit-core, `input`)

| Config | Property | Default | Meaning | Device profile |
|---|---|---|---|---|
| `PalmUpConfig` | `facingAngleDeg` | 45 | Palm counts as facing the eye within this angle | same |
| | `hideAngleDeg` | 60 | Once shown, it stays shown up to this angle | same |
| | `openDistanceM` | 0.07 | Fingers count as open when the index, middle and ring tips are this far from the palm on average | same |
| | `dwellMs` | 300 | The pose must hold this long to show | same |
| | `graceMs` | 500 | Once shown, the pose may fail this long before it hides | same |
| `PinchConfig` | `pinchM` | 0.02 | A pinch starts below this thumb-to-index gap | same |
| | `releaseM` | 0.035 | It ends beyond this gap | same |
| `AdaptivePinchRelease` (optional, off by default) | `openM` | 0.015 | Release when the gap opens this far from its closest | same |
| | `minAboveStartM` | 0.003 | The release distance stays at least this far above `pinchM` (and at most `releaseM`) | same |
| `PokeConfig` | `nearDistanceM` | 0.05 | A fingertip this close in front of a button makes it glow | same |
| | `startPushM` | 0 | The face's rest position: the push starts past it | same |
| | `pressTravelM` | 0.012 | Full push depth | same |
| | `pressThreshold` | 0.6 | Depth (fraction of the travel) that latches the press | same |
| | `releaseThreshold` | 0.3 | A latched button clicks when the depth falls below this | same |
| | `debounceMs` | 250 | No new press this long after a click | same |
| `PinchDragStickConfig` | `pinch` | `PinchConfig()` | The pinch that holds the stick | same |
| | `adaptive` | none | Optional adaptive release | same |
| | `travelM` | 0.06 | Drag for a full axis | same |
| | `deadZoneM` | 0.008 | Drags shorter than this along an axis give 0 | same |
| | `crossConeY` | 0 | Y dead zone grows to this times the X drag (0 = off) | same |
| | `crossConeX` | 0 | X dead zone grows to this times the Y drag (0 = off) | same |
| | `smoothingHz` | 6 | Corner frequency of the drag smoothing at rest | same |
| | `smoothingSpeedGain` | 30 | The corner frequency grows by this times the speed of the change | same |
| | `openingFreezeSpeed` | 0.08 | Fingers opening faster than this (m/s) freeze the drag | same |
| | `openingFreezeMs` | 120 | The longest freeze | same |
| | `lostGraceMs` | 300 | A lost hand keeps the stick this long | same |
| `TrackingGrace` | `graceMs` | 300 | A lost hand still counts as tracked this long | same |
| `NearPinchConfig` | `pinch` | `PinchConfig()` | The pinch that presses a button | same |
| | `aimMarginM` | 0.02 | A fingertip or pinch point this far outside a button still aims at it | same |
| | `aimDepthM` | 0.06 | And only this close to the panel's face | same |
| | `aimGraceMs` | 200 | A pinch this soon after the last aim still presses that button | same |
| `HandRayConfig` | `pivotBaseX` | 0.03 | Shoulder pivot: sideways offset before the hand's contribution (right hand) | same |
| | `pivotGainX` | 0.65 | How much of the hand's sideways position the pivot follows | same |
| | `pivotMinX`, `pivotMaxX` | 0.08, 0.15 | Pivot's sideways range | same |
| | `pivotBaseY` | -0.1 | Pivot's height below the eye before the hand's contribution | same |
| | `pivotGainY` | 0.65 | How much of the hand's height below the eye the pivot follows | same |
| | `pivotMinY`, `pivotMaxY` | -0.6, -0.2 | Pivot's height range | same |
| | `pivotAheadM` | 0.08 | Pivot's distance ahead of the eye | same |
| | `palmTowardHeadMax` | 0.5 | No ray while the palm faces the user more than this (dot product) | same |
| | `palmUpMax` | 0.8 | No ray while the palm faces up more than this (dot product) | same |
| | `smoothingHalfLifeMs` | 10 | Ray smoothing half-life | same |
| `FarPointerConfig` | `maxDistanceM` | 10 | Targets farther along the ray are ignored | same |
| | `debounceMs` | 250 | No new press this long after a click | same |
| | `ray` | `HandRayConfig()` | The hand ray | same |
| | `pinch` | `PinchConfig()` | The selecting pinch | same |
| `DwellConfig` | `dwellMs` | 1000 | Look this long to select | same |
| | `cooldownMs` | 500 | No new dwell this long after a selection | same |
| | `graceMs` | 150 | Looking off this briefly keeps the progress | same |
| | `hitRadiusM` | 0.01 | The look stays on a button while within this distance of its edge | same |
| | `maxDistanceM` | 10 | Targets farther along the ray are ignored | same |

## Interaction (toolkit-core, `interaction`)

| Config | Property | Default | Meaning | Device profile |
|---|---|---|---|---|
| `HoldConfig` | `holdMs` | 600 | Hold this long to confirm | same |

## Solvers (toolkit-solvers)

| Config | Property | Default | Meaning | Device profile |
|---|---|---|---|---|
| `HandConstraintConfig` | `palmHalfWidthM` | 0.04 | From the palm joint to the edge of the hand | same |
| | `gapM` | 0.03 | Air between the hand's edge and the hand menu | same |
| | `raiseM` | 0.02 | How far the menu sits above the palm | same |
