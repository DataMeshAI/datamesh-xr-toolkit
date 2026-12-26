# Far interaction

Selecting the toolkit's own targets from a distance with a hand ray and a pinch. Package
`com.datamesh.xr.toolkit.input` (toolkit-core), plus far select on the hand menu (toolkit-commands) and aim and
pinch in the simulator (toolkit-sim). Gaze is not covered: Android XR has no eye-tracking API for apps yet.

![Far-pinch demo: the simulated right hand's ray pinches the second button of a panel 1.5 m away](images/far-pinch-demo.png)

## What the system already does, and what the toolkit adds

Android XR gives 2D panels (`SpatialPanel` content) hand-ray and pinch input on its own. The toolkit does not
rebuild that:

- **System input on panels.** A pinch on a panel clicks Compose `clickable`s, including `PressableButton` (it is a
  `clickable` with `Role.Button`). The toolkit does not see that input, so it draws no hover glow for it.
- **The toolkit's far pointer** is for targets whose hit test the toolkit owns:
  - the hand menu's button rectangles (`HandMenuLayout`), when far select is on;
  - app-defined targets that the system does not make interactive: SceneCore entities, or regions of a panel that
    your app registers itself as flat targets.

  It produces the same `PressVisual`s as poke, so hover glows and a pinch presses the button visibly. Because it is
  pure Kotlin on `HandsFrame`, it works in the simulator and in unit tests.

### One activation per button

A button must never fire twice from one pinch (the system's click plus the toolkit's far click). The rule:

1. **Never register a target that already gets system input.** Compose buttons on an interactive `SpatialPanel` are
   clicked by the system. Do not also give them to a `FarPointer`.
2. **Far select on the hand menu is opt-in and off by default** (`HandMenuEngine(farSelect = null)`). Turn it on
   (`farSelect = FarPointerConfig()`) only when the menu's panel does not get the system's ray and pinch: for
   example, when you draw the menu somewhere the system does not route input to, or in the simulator and tests.
   With far select off, the hand menu is poked. A pinch from a distance reaches it only through the system, if its
   panel receives system input.
3. **Poke wins over far select.** While the poking hand's index tip is over the menu and within
   `pokeWinsWithinM` (default 7 cm, the poke's near distance plus 2 cm) of its face, far select is suspended, and a
   far press in progress is cancelled. A fingertip push therefore never also produces a far click.

Why off by default: if the menu is drawn as `HandMenu` inside a panel that receives system input, its buttons are
already pinch-clickable through the system. Far select on by default would fire them twice in that setup. Leaving it
off costs only the toolkit's hover glow on a far pinch.

## HandRay

`HandRay` turns a hand into a ray, following MRTK3's hand ray:

- **Origin**: the index knuckle (`INDEX_PROXIMAL`), else the palm. The knuckle barely moves when the fingers pinch,
  so the ray stays on target through the pinch.
- **Direction**: from an estimated shoulder pivot through the knuckle. The pivot sits in the head frame, below the
  eye, on the hand's side and a little ahead. It follows the hand's position slightly, within clamps
  (`HandRayConfig.pivot*`).
- **No ray** while the palm faces the user (`palmTowardHeadMax`) or faces up (`palmUpMax`). The palm-up hand that
  holds the hand menu therefore does not point.
- **Smoothing**: `update(hand, head, timeMs)` smooths the origin and direction with a half-life
  (`smoothingHalfLifeMs`, default 10 ms), driven by the frame time. `HandRay.compute(hand, head)` is the raw,
  stateless ray.

```kotlin
val ray = HandRay()                                   // one per hand
val r: Ray3? = ray.update(frame.right, frame.head, frame.timeMs)
```

The defaults are MRTK3's. Tune them on your device.

## FarPointer

`FarPointer` (one per hand) runs ray plus pinch over any list of flat targets:

```kotlin
val pointer = FarPointer(FarPointerConfig(maxDistanceM = 10f, debounceMs = 250))
val panel = FarTarget(
    pose = panelPose,                                  // centre, +Z out of the face (SceneCore's convention)
    buttons = PanelMapping(widthDp, heightDp, metresPerDp).buttons(rects) { enabled[it] },
    bounds = PanelMapping(widthDp, heightDp, metresPerDp).toLocal(RectDp(0f, 0f, widthDp, heightDp)),
)
val result = pointer.update(frame.right, frame.head, listOf(panel), frame.timeMs)
result.targets[0].visuals    // List<PressVisual> for PressableButton, as from poke
result.clicked               // (target index, button index) or null
result.ray; result.hit       // for drawing the ray and a cursor
```

There is also `update(ray, pinching, targets, timeMs)` for a ray and pinch from elsewhere, for example a placement
tool or a test.

Semantics:

| Situation | Result |
|---|---|
| The ray is on an enabled button | NEAR, proximity 1 (hover glow) |
| A pinch starts on it | PRESSED, depth 1 |
| Released while still on it | Click, once |
| The ray leaves the pressed button while pinched | Cancelled: no click, even if it comes back |
| A pinch already held when the ray arrives | Nothing, until it is released and pinched again |
| Hand or ray lost, or the button list changes | Cancelled (losing the hand is not a release) |
| Within `debounceMs` of a click | No new press |
| A target moves (pose change) | The press continues |
| Disabled button | IDLE, but it still stops the ray |

**Nearest hit wins** across all targets. Only front faces count: the ray must start in front of a face and travel
into it. A target with `bounds` blocks targets behind it, also between its buttons. Without `bounds`, the ray passes
between buttons. `FarPointer.hitTest(ray, targets)` is the geometry alone.

If two pointers serve the same hand (for example the hand menu's built-in one and your own for a scene), let the
nearer one win. The sample feeds its panel pointer no ray while the hand menu reports a far hit. A single
`FarPointer` over all of a hand's targets does this for you.

## Hand menu far select

```kotlin
val engine = HandMenuEngine(farSelect = FarPointerConfig())   // off by default: see "One activation per button"
val state = engine.update(frame, commands.size, { commands[it].enabled }, metresPerDp)
state.visuals; state.clicked          // poke or far, the same as before
state.farRay; state.farHit            // the other hand's ray while far select is active
```

The ray comes from the hand that does not hold the menu (the same hand that pokes).

## In the simulator

`SimulatedHandSource.aimAt(side, worldPoint)` poses the hand so that its `HandRay` passes through the point.
`pinch(side, down)` closes or opens the thumb on the index tip without moving the ray. The keys are F (aim) and
P (pinch). The text commands are `aim:<side>[:x,y,z]`, `pinch:<side>` and `release:<side>`. See [sim.md](sim.md).

The sample's **Far pinch** tab plays a loop on its own:

1. Hover and select two panel buttons.
2. Drag off a third button while pinched, which cancels it.
3. Select a hand-menu button.

Any simulator key stops the loop.

![The same loop pinching a hand-menu button](images/far-pinch-hand-menu.png)

## Not verified on a device

These were checked with unit tests and the simulator only:

- Ray steadiness and the MRTK3 pivot defaults with real ARCore hand joints.
- Pinch thresholds on real hands.
- How the system's own panel input coexists with the toolkit's pointer in one scene: whether the system draws its
  own ray and feedback there, and which panels receive system input in a given setup.

The sample's **Device** mode checks these on hardware (see "Testing on a device" in the README). Its Far pinch screen
puts the three-button panel 1.5 m ahead in a SceneCore panel and selects with either hand's `FarPointer`. It shows each
hand's ray, the pinch distance against `PinchConfig`, and the hit. The panel follows rule 1 above from the other side:
the sample makes it a toolkit target by swallowing the system's pointer input on it, so only the toolkit clicks its
buttons, and draws its own cursor at the hit point.
