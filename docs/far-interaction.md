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

`pointer.pressSlopDeg` (0 by default) lets a press survive the small slip of the ray as a pinch closes and opens
([gotchas](android-xr-gotchas.md#closing-a-pinch-moves-the-ray)): the ray counts as on the pressed button while it is
within that angle of the button's edges, seen from the head (from the ray's origin with `update(ray, ...)`). About
1 degree is a starting value to tune on a device, not a precision figure. The Godot plugin's `XrFarPointer` uses 1.

Semantics:

| Situation | Result |
|---|---|
| The ray is on an enabled button | NEAR, proximity 1 (hover glow) |
| A pinch starts on it | PRESSED, depth 1 |
| Released while still on it | Click, once |
| The ray leaves the pressed button while pinched | Cancelled: no click, even if it comes back. With `pressSlopDeg` above 0, only once it is beyond that angle (seen from the head) of the button's edges; within it the button stays pressed and the release clicks it, never a neighbour the ray crossed onto |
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
`FarPointer` over all of a hand's targets does this for you. Across different engines, use an `InputArbiter`
(below).

### System panels as occluders

The toolkit does not know where system panels are (a `SpatialPanel`, another app's window), so a ray can pass through
one and press a toolkit target behind it. Register each such panel as a target with no buttons and its bounds:

```kotlin
val systemPanel = FarTarget(pose = panelPose, buttons = emptyList(), bounds = RectM(-0.3f, -0.2f, 0.3f, 0.2f))
pointer.update(frame.right, frame.head, listOf(myPanel, systemPanel), frame.timeMs)
```

The ray stops at its face (`hit.button` is null) and nothing behind it hovers or presses. The system still delivers its
own input to that panel. The sample's **Far pinch** tab hangs such a stand-in where its script drags the ray off the
third button.

## Several engines on one hand: InputArbiter

A hand can be in several independent engines at once: the hand menu, a `FarPointer` over your panels, an
`ObjectManipulator`. Each decides presses and grabs inside its own `update`, so one pinch can press a menu button and
grab the object behind it in the same frame. `InputArbiter` (toolkit-core, package `interaction`) gives each hand to
one owner:

- A free hand goes to the first claim. Another owner takes it with a higher `priority`, or the same priority and a
  shorter `distanceM`, so a hand menu beats an object behind it and of two overlapping panels the nearer one wins.
  Priority beats distance: give the panels and 3D objects of a scene the **same** priority, so that whichever is
  nearer along the ray wins (an object in front of a panel, a panel in front of an object). Keep higher priorities for
  UI that floats in front of everything.
- An owner that claims with `engaged = true` (it is pressing or holding) keeps the hand against every claim until it
  releases it or claims again with `engaged = false`.

The engines are not changed. The arbiter decides before the frame and hides the hand from every engine but its owner,
which every engine treats as a lost hand (a press is cancelled, a grab let go). Without the arbiter every engine sees
every hand, as before. Each frame, before the engines' updates:

1. Work out each engine's candidate from geometry on the whole frame (`FarPointer.hitTest` on the hand ray for panels
   and the hand menu, `ObjectManipulator.rayHit` for objects: the same test, with the same padding, that the
   manipulator uses for its far grab). Not from the engines' own results: an engine that
   does not own the hand sees no hand and reports nothing, so it could never win the hand back.
2. Handle the current owner first. It claims with `engaged = true` while its last result pressed or held with the
   hand (one frame behind) or while the hand pinches, so a new owner never receives a pinch it did not see start.
   It releases when it has neither a hit nor an engagement.
3. Claim for every other engine with a hit; release for those without.
4. Give each engine `arbiter.frameFor(engine, frame)`.

```kotlin
val arbiter = InputArbiter()
val handPinch = PinchRecognizer()     // the whole frame's pinch, separate from the engines' own

val handRay = HandRay.compute(frame.right, frame.head)
val pinching = handPinch.update(frame.right)
val panelHit = handRay?.let { FarPointer.hitTest(it, panels) }
// On the object, or just off it while the fingers close (its far-grab grace, 0.9.1), so it still sees the pinch.
val objectM = handRay?.let { manipulator.rayHit(it) ?: manipulator.farGrabGrace(HandSide.RIGHT, it, frame.timeMs) }
val owner = arbiter.owner(HandSide.RIGHT)

fun panelTurn() {
    val engaged = lastPanels.targets.any { t -> t.visuals.any { it.phase == PressPhase.PRESSED } } ||
        (owner == pointer && pinching)
    // The same priority as the object: the nearer of the two along the ray wins.
    if (panelHit != null || engaged) arbiter.claim(HandSide.RIGHT, pointer, priority = 0, distanceM = panelHit?.distanceM ?: 0f, engaged = engaged)
    else arbiter.release(HandSide.RIGHT, pointer)
}
fun objectTurn() {
    val engaged = HandSide.RIGHT in lastObject.grabbing || (owner == manipulator && pinching)
    if (objectM != null || engaged) arbiter.claim(HandSide.RIGHT, manipulator, priority = 0, distanceM = objectM ?: 0f, engaged = engaged)
    else arbiter.release(HandSide.RIGHT, manipulator)
}
if (owner == manipulator) { objectTurn(); panelTurn() } else { panelTurn(); objectTurn() }

lastPanels = pointer.update(arbiter.frameFor(pointer, frame).right, frame.head, panels, frame.timeMs)
lastObject = manipulator.update(arbiter.frameFor(manipulator, frame))
```

Priorities are yours to choose; give UI that floats in front of content (the hand menu, dialogs) a higher one.
`ArbitrationTest` in toolkit-solvers runs this recipe with a `FarPointer` over a panel and an `ObjectManipulator`
behind it: without the arbiter one pinch clicks the panel and grabs the object; with it, the panel in front wins (also
when it appears in front of an object already hovered), an object in front of the panel wins at the same priority (a
panel given a higher priority takes the hand through it), a held object keeps the hand, a pinch held across a change of
owner reaches nobody, and a system panel stand-in stops the ray. `FarGrabAcquisitionTest.anArbitratedObjectKeepsTheHandThroughTheGrace`
runs it with a panel behind the object and the ray slipping onto the panel as the fingers close: without
`farGrabGrace` the panel takes the hand and the pinch presses it; with it the object is grabbed. The grace distance is
where the object's centre is along the ray, so a panel in front of the object still takes the hand
(`aPanelInFrontStillWinsDuringTheGrace`).

In the Godot plugin, `InputArbiter` is in the core with the same rules, and `XrHandMenu`, `XrFarPointer` and
`XrPinchStick` take one through an optional `Arbiter` property; see
[Godot plugin](godot.md#input-modality-and-arbitration).

## 3D objects and the system's cursor

The toolkit's far pointer and the system's pointer are separate rays from the same hand, and they point a few
degrees apart. If both can act on a 3D model the wearer sees two dots: the system's, which they aim with, and the
toolkit's, which grabs. On a device, keep **one pointer**: the system's.

- **On Android XR, let the system's ray grab the model.** Give the model's `ObjectManipulator` a `SystemRayInput`
  fed by an `InteractableComponent` on the entity (`entity.addComponent(input.interactableComponent(session))`,
  `manipulator.systemRay = input`). The component makes the system's ray stop at the model instead of passing
  through to the panel behind. Its events then drive the far grab: press, drag, push and pull, release. From the
  first event the toolkit's own ray no longer grabs or marks the model from afar
  ([manipulation: the system's pointer](manipulation.md#the-systems-pointer)).
- **Draw no dot of your own on the model.** The system draws its cursor there, and `ManipulationState.rayHits`
  leaves the model out while the system's pointer serves it, so an app that draws a dot at every `rayHits` entry
  shows one pointer. A dot of your own on the system's ray still shows as a second dot a few centimetres off. The app's
  dot would sit on the bounds and the system's on the mesh, along a ray that starts at the hand, not the eye.
- **Toolkit-only targets** (a panel that swallows the system's input, `FarPointer`, the hand menu's far select) are
  hit by the toolkit's ray only. The system does not see them as anything but panels, so draw the toolkit's cursor
  there (`FarPointerResult.hit`) and keep each control on one input path
  ([rule 1](#what-the-system-already-does-and-what-the-toolkit-adds)).
- **In the simulator, on the emulator's keyboard and in recordings** the system sends no events, and the toolkit's
  ray grabs as before. The emulator's mouse is a system pointer: it grabs through `SystemRayInput` like a hand (as the
  right hand).

Place grabbable models in front of panels and to one side of them, within arm's reach (about 0.6 m) where you can, so
that a near pinch works and neither ray has a panel right behind the model.

The Godot plugin needs none of this: Godot's OpenXR has no system cursor on an app's 3D content, so the toolkit's ray
is the only one there.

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
2. Drag off a third button while pinched, which cancels it. The ray lands on a system panel stand-in and stops there.
3. Select a hand-menu button.

Any simulator key stops the loop.

![The same loop pinching a hand-menu button](images/far-pinch-hand-menu.png)

## Not verified on a device

These were checked with unit tests and the simulator only:

- Ray steadiness and the MRTK3 pivot defaults with real ARCore hand joints.
- Pinch thresholds on real hands.
- How the system's own panel input coexists with the toolkit's pointer in one scene: whether the system draws its
  own ray and feedback there, and which panels receive system input in a given setup.
- That the wearer sees one dot with `SystemRayInput` and `drawCursor` off (the default) on the Aura, and whether `SystemRayConfig.hoverHoldMs` (100 ms)
  keeps the hover steady. The log there shows the system's presses grabbing, dragging, pushing, pulling and releasing
  the vice ([manipulation: the system's pointer](manipulation.md#the-systems-pointer)).
- That the system's hand pointer sends `InteractableComponent` events for a panel entity as its mouse pointer does on
  the Android XR emulator (where the sample's card is dragged that way).
- `ManipulationSmoothing`'s defaults and `rayPaddingDeg` with real hand tracking.
- How far the hand ray moves on a real device while the fingers close, and whether `farGrabGraceMs` (200 ms) and
  `farGrabGraceDeg` (5 degrees) cover it. The unit tests and the emulator check script that drift.

The sample's **Device** mode checks these on hardware (see "Testing on a device" in the README). Its Far pinch screen
puts the three-button panel in a SceneCore panel beside the main panel. By default the panel takes the system's input:
the system's cursor clicks its buttons and is the only cursor, as on any 2D panel. **Input: toolkit ray** switches to
either hand's `FarPointer`. The screen then shows each hand's ray, the pinch distance against `PinchConfig`, and the
hit. The panel follows rule 1 above from the other side: the sample makes it a toolkit target by swallowing the
system's pointer input on it, so only the toolkit clicks its buttons, and draws its own cursor at the hit point.
