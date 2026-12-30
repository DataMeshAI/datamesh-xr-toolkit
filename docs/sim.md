# toolkit-sim

Simulated hands for the emulator and for tests. Package `com.datamesh.xr.toolkit.sim`. Add it with
`debugImplementation`: it is not meant for release builds.

## SimulatedHandSource

Implements `HandSource`, so it drops in wherever `ArCoreHandSource` goes. Hands are posed in the head frame and
follow the head pose you pass in.

| Call | Effect |
|---|---|
| `palmUp(side)` / `palmAway(side)` | Open hand at the palm-up spot, palm toward or away from the eye |
| `pointer(side)` / `pointerAt(side, worldPoint)` | Index finger out, at the default spot or at a world point |
| `pokeTo(side, worldPoint, durationMs)` | Moves the fingertip smoothly |
| `press(side, surfacePoint, normal, depthM, approachM, durationMs)` | A full press: approach, push in, come back out |
| `nudge(side, dx, dy, dz)` | A small move in the head frame |
| `aimAt(side, worldPoint, durationMs)` / `aim(side)` | Aims the far ray: the hand is posed so that `HandRay` (with `SimHandConfig.ray`) passes through the point, or through `SimHandConfig.aimAt` |
| `pinch(side, down)` / `pinching(side)` | Thumb tip onto the index tip (or off it) over `SimHandConfig.pinchMs`, without moving the ray. A hand that is not aiming aims first |
| `hide(side)` / `hideAll()` | Untracked |

`SimHandConfig` holds the placements and timings. The model (`SimHandModel`) is a plausible 26-joint adult hand with
per-finger curls (`FingerCurls`); it delegates to `HandShapeModel` in toolkit-core, which the hand coach also draws.
`FingerCurls.pinch` bends the thumb onto the index tip. `FingerCurls.AIMING` and `FingerCurls.PINCHING` are the far-pointing hand shapes. The aiming hand keeps its knuckle at most `aimReachM` from
the ray's shoulder pivot, and at most halfway to the aimed point, so it stays out of poke range of near targets.

## Keyboard

Forward key-down events to `SimKeyboard.handle(keyCode, source)`:

| Key | Action |
|---|---|
| H | Left palm up; press again for palm away |
| J | Right hand pointing; press again to hide |
| Arrow keys | Right index 1 cm left / right / up / down |
| I / K | 1 cm ahead / back |
| U / O | 2 mm ahead / back (fine depth for a press) |
| F | Right hand aiming its far ray ahead; press again to hide. The arrow keys then steer the ray |
| P | Right hand pinch; press again to release |
| 0 | Hide both hands |

## Text commands (adb)

`SimCommand.parse(text)?.apply(source)`. The side is `left` or `right`. Points are in ActivitySpace metres and offsets
in head-frame metres:

```
palm_up:<side>            palm_away:<side>
hide:<side>               hide:all
pointer:<side>            point:<side>:x,y,z
poke:<side>:x,y,z:<ms>    nudge:<side>:dx,dy,dz
poke_button:<side>:<index>[:<ms>]
aim:<side>                aim:<side>:x,y,z
pinch:<side>              release:<side>
```

`aim` without a point aims at the default spot ahead. For example, to select a far button:

```bash
adb shell am broadcast -a your.app.SIM_HAND --es cmd "aim:right:0.25,1.5,-1.5"
adb shell am broadcast -a your.app.SIM_HAND --es cmd "pinch:right"
adb shell am broadcast -a your.app.SIM_HAND --es cmd "release:right"
```

`poke_button` needs your app to find button `<index>` of the visible menu, so `apply` returns false for it. A typical
debug-only receiver:

```bash
adb shell am broadcast -a your.app.SIM_HAND --es cmd "palm_up:left"
```

## Sweeping targets

`SimTargetSweep(head, config).run(targets) { frame -> ... }` presses each `SimTarget` (an ID, a `SimTargetKind` and
where it is now) in virtual time: `POKE` a press along the face's normal, `FAR` an aim, a pinch and a release, and
`HAND_MENU` a left palm up, then a press. Feed each frame to your engines and return the ID of what it triggered; each
result is `ONCE`, `MISSED`, `WRONG_TARGET`, `REPEATED` or `NOT_SHOWN`. The hands start away from the targets for
500 ms, as when a view is shown, so engines that wait for the hands (`XrUiTargetEngines`) are ready. It is the full form of the renderer's
[pre-display checks](render.md#the-full-check-ci-and-debug-only), for unit tests and debug builds only.

## Recording and replay

`SimulatedHandSource.play(recording, loop, speed)` plays a `HandRecording` (toolkit-core) instead of the posed hands;
any hand control or `stopPlayback()` ends it. `SimRecordingCommand` adds recording commands to the adb grammar, run by
`SimRecordings(source, dir, scope)` with files relative to `dir`. It is a separate type, so `when` expressions over
`SimCommand` keep compiling; parse with `SimRecordingCommand.parse(text) ?: SimCommand.parse(text)`:

```
record_start:<file>[:<max_ms>]   record_stop
replay:<file>[:loop]             replay_stop
```

```bash
adb shell am broadcast -a your.app.SIM_HAND --es cmd "record_start:take1.jsonl"
adb shell am broadcast -a your.app.SIM_HAND --es cmd "palm_up:left"
adb shell am broadcast -a your.app.SIM_HAND --es cmd "record_stop"
adb shell am broadcast -a your.app.SIM_HAND --es cmd "replay:take1.jsonl:loop"
```

The format, the replay rules and the sample's Replay tab are in [recording.md](recording.md).

## Debug overlay

`projectToPanel(joints, panelPose, metresPerDp)` and `SimHandOverlay(joints, caption)` draw the simulated hand flat
over a panel, so you can see where the fingertip is on the emulator. To draw a far ray too, project its origin and
end with `projectToPanel(point, panelPose, metresPerDp)` and pass them as `SimHandOverlay(..., ray = start to end)`.
