# Head-gaze dwell

Look at a button and keep looking: a ring fills, and the button selects. Hands-free selection for when the hands are
busy or not tracked. The gaze is the head's forward ray (`HeadPose`); the toolkit uses no eye-tracking API. Package
`com.datamesh.xr.toolkit.input` (toolkit-core), with the ring in toolkit-ui.

## DwellTimer

The timing on its own, over any keys (a button, an entity, a list row). Feed it what the look is on each frame, or
null:

- Progress runs from 0 to 1 over `dwellMs` while the same key is fed. A different key starts over at once.
- Nothing for less than `graceMs` (head tremor, a tracking blip) holds the progress without advancing it; longer drops
  it.
- At 1 it fires once (`State.fired`). It does not fire again on the same key until the look leaves and comes back, and
  nothing starts a new dwell within `cooldownMs` of a fire.

```kotlin
val timer = DwellTimer(DwellConfig(dwellMs = 800))
val s = timer.update(entityUnderGaze?.id, nowMs)
if (s.fired) select(s.key)
```

## HeadGazeDwell

`HeadGazeDwell` runs the timer on the same `FarTarget` list as `FarPointer`, with the same hit test (nearest front
face; a target's bounds block what is behind them), and returns the same `PokeResult` per target. The button under the
look is NEAR with proximity 1 and its depth is the dwell progress, so `PressableButton` and `HandMenu` draw it as they
are. A disabled button stops the ray but never dwells. Once the look is on a button, it stays on it while the ray is
within `hitRadiusM` of its edge, so small head tremor does not drop it. A changed button list drops the dwell.

```kotlin
val dwell = remember { HeadGazeDwell() }
// Every frame:
val result = dwell.update(frame.head, listOf(FarTarget(panelPose, buttons)), frame.timeMs)
result.clicked?.let { (target, button) -> run(target, button) }
PressableButton(command, result.targets[0].visuals[i])
if (result.dwelling == 0 to i) XrDwellRing(result.progress)
```

| `DwellConfig` | Default | Meaning |
|---|---|---|
| `dwellMs` | 1000 | Look this long to select |
| `cooldownMs` | 500 | No new dwell this long after a selection |
| `graceMs` | 150 | Looking off this briefly keeps the progress |
| `hitRadiusM` | 0.01 | The look stays on a button this far outside its edge |
| `maxDistanceM` | 10 | Targets farther along the ray are ignored |

The defaults are starting points to tune on a device. Dwell selects whatever is looked at long enough, so keep it for
targets where an accidental selection is harmless or can be undone, or ask for a confirmation.

## As an interaction state source

Dwell is the `GAZE_DWELL` source of the shared [interaction state](interaction-state.md):
`DwellResult.toInteractionStates()` gives, per target and button, the button looked at as hovered by
`GazeDwellInteractor` with proximity 1 and `selectedness` = dwell progress, and also selected on the update that
selects it. Dwell never latches a press. `DwellTimer.State.toInteractionState()` does the same for your own keys. Report
it to an `InteractionRegistry` like any other source:

```kotlin
val states = dwell.update(frame.head, targets, frame.timeMs).toInteractionStates()
registry.report(GazeDwellInteractor, buttonKeys.zip(states[0]).toMap())
```

## XrDwellRing

`XrDwellRing(progress)` draws an accent arc filling clockwise from the top over a faint track; nothing at 0. Draw it
over or around the button being looked at. It is decorative: the button carries the semantics.

The sample's **Solvers** tab shows a ring filling on three buttons as a simulated gaze moves across them.
