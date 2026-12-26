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
| `hide(side)` / `hideAll()` | Untracked |

`SimHandConfig` holds the placements and timings. The model (`SimHandModel`) is a plausible 26-joint adult hand with
per-finger curls (`FingerCurls`).

## Keyboard

Forward key-down events to `SimKeyboard.handle(keyCode, source)`:

| Key | Action |
|---|---|
| H | Left palm up; press again for palm away |
| J | Right hand pointing; press again to hide |
| Arrow keys | Right index 1 cm left / right / up / down |
| I / K | 1 cm ahead / back |
| U / O | 2 mm ahead / back (fine depth for a press) |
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
```

`poke_button` needs your app to find button `<index>` of the visible menu, so `apply` returns false for it. A typical
debug-only receiver:

```bash
adb shell am broadcast -a your.app.SIM_HAND --es cmd "palm_up:left"
```

## Debug overlay

`projectToPanel(joints, panelPose, metresPerDp)` and `SimHandOverlay(joints, caption)` draw the simulated hand flat
over a panel, so you can see where the fingertip is on the emulator.
