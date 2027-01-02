# Anchor to an entity

To point a wearer at one machine in a row of identical ones, two things must happen: something must work out **which**
one is meant and where it is, and the UI must be **put** there. The first is your app's job (or a connector's): reading
a marker or code, visual recognition, the pose from a digital twin. The second is the toolkit's: a highlight on the
entity, an arrow toward it when it is out of view, and a card beside it.

!!! warning "Overlays are approximate"
    A highlight, an arrow or a card beside an entity only shows **roughly** where the entity is. The toolkit makes no
    precision claim: no centimetre accuracy, no error budget, no check of how well an overlay lines up with the real
    thing. A locked fix is drawn solid, but that is not a measurement. Do not use an overlay to decide where to drill,
    cut or reach. The validator's `V-CLAIM-001` warns about view text that sounds like a precision claim
    ([validation](spec/validation.md#rules)).
    The probe's [cover check](render.md#the-cover-check), whether a card may cover an entity, is just as rough.

## Locators

`EntityLocator` (toolkit-core, package `com.datamesh.xr.toolkit.entity`) is the one interface between the two sides:

```kotlin
public interface EntityLocator {
    public val kind: String                          // "marker", "visual", "twin", "manual"...: for logs and audit only
    public fun locate(entity: String): Flow<EntityFix>
}
```

An entity is an opaque ID, the `entity` of a UI description's anchor; the toolkit never interprets it. `locate` never
ends on its own, and an entity it cannot find emits a lost fix rather than nothing.

`EntityFix` is a plain class (fields can be added later): `pose` (the entity's centre in ActivitySpace, metres, or null
when not found), `extentM` (its rough size along its own axes, or null), `confidence` and `timeMs` (the caller's clock).

| `FixConfidence` | Meaning | Drawn |
|---|---|---|
| `LOCKED` | The locator tracks the entity now | Solid |
| `APPROXIMATE` | A rough position: placed by hand, estimated, or held from a while ago | Dashed, with an "Approximate position" caption |
| `LOST` | Not found now (always the case without a pose) | Nothing: no highlight, no arrow |

The toolkit ships two locators and no recognition:

| Locator | Module | Use |
|---|---|---|
| `FixedPoseLocator(fixes)` | toolkit-core | Fixes you set with `set(entity, fix)` and `remove(entity)`: samples, tests, the emulator, or a game that knows where its scene nodes are |
| `ManualLocator(anchors)` | toolkit-solvers | A person places the entity with [tap to place](placement.md#tap-to-place): `start(entity, extentM)`, `aim(ray)` every frame, `confirm(nowMs)` or `cancel()`, then `update(nowMs)` every frame. A spot placed by eye is never more than `APPROXIMATE`; while its anchor tracks or is paused the fix is approximate, and once the anchor stops the entity is lost |

There is no marker or code locator in the toolkit: whether an app on the glasses can read the camera image is not
verified yet. Write your own `EntityLocator` for that, with the APIs your device offers.

## Highlight

`EntityHighlight.of(style, confidence)` (toolkit-solvers) decides what to draw: `HighlightStyle.OUTLINE` (a thin
accent line, the default on optical see-through glasses), `GLOW` (a wider soft line) or `NONE`. `visible`, `dashed`
and `captioned` follow the table above; an approximate fix is never drawn like a locked one.

`HighlightFrame.of(eye, fix)` gives a flat frame at the near side of the entity's box, facing the eye about +Y, sized
to the box as seen from the eye (plus a margin): put a panel there and fill it with `XrEntityHighlight` (toolkit-ui).
Size the panel from what is drawn, not from what the panel reports ([beside a panel](solvers.md#beside-a-panel)).

```kotlin
val fix by locator.locate("entity:unit-3").collectAsState(EntityFix.lost(0))
val highlight = EntityHighlight.of(HighlightStyle.OUTLINE, fix)
val frame = HighlightFrame.of(head.position, fix)   // null while lost: hide the panel
XrEntityHighlight(highlight, Modifier.fillMaxSize(), contentDescription = "Unit 3")
// The panel's entity: enabled only while there is something to draw.
panel.setEnabled(frame != null && highlight.visible)
```

**Disable the panel while `highlight.visible` is false** (style `NONE`, a lost fix) or there is no frame: an enabled
panel takes the system's pointer over its whole rectangle even where it draws nothing, so a highlight left enabled is
an invisible target in front of whatever is behind it, and can sit beside a card the wearer is aiming at
([an empty panel still takes the pointer](android-xr-gotchas.md#an-empty-panel-still-takes-the-pointer)). The industrial kit's
`IndustrialScene` does this, and the pump example shows each outline's panel only while its pump is highlighted.

`XrEntityHighlight` takes the caption as a parameter (`approximateCaption`) for other languages, and is decorative
unless given a `contentDescription`.

### Sized in angle

The highlight panel is drawn at its size in metres, so a line a fixed number of dp wide gets thinner the farther away
the entity is: at 3 or 4 m a 2 dp outline is a few millimetres, too faint on see-through glasses. Pass the frame, and
the line, its corners and the caption are sized as angles seen from the eye, the same at any distance:

```kotlin
XrEntityHighlight(
    highlight, frame, Modifier.fillMaxSize(),
    tone = if (inAlarm) HighlightTone.ALERT else HighlightTone.NORMAL,   // ALERT: the theme's failure colour
    contentDescription = "Unit 3",
)
```

| Parameter | Default | |
|---|---|---|
| `strokeDeg` | `DefaultStrokeDeg`, 0.2 degrees (about 3.5 dp at 1 m) | The line's width; a glow's line is twice that |
| `cornerDeg` | `DefaultCornerDeg`, 0.7 degrees | The corner radius |
| `captionDeg` | `DefaultCaptionDeg`, 0.5 degrees (30 arcminutes) | The approximate caption's text size |
| `tone` | `HighlightTone.NORMAL` (the accent) | `ALERT` for an entity in alarm: the theme's failure colour. Colour is never the only cue: the view says why too |

`HighlightFrame.distanceM` is the frame's distance from the eye and `sizeForAngleM(deg)` the size in metres that an
angle covers there. The defaults are starting points to check on a device.

### A small part far away

Sized in angle, the line and the caption need room that a small part's frame does not have: a temperature sensor
0.1 m across, 6 m away, is about 1 degree, while the caption "Approximate position" is about 6 degrees wide. Drawn on
the bare frame, the caption would be cut off and the corners would round the line into arcs. Make the panel with
`xrHighlightPanel` instead and draw on it:

```kotlin
val panel = xrHighlightPanel(frame, highlight, topCaption = null)   // the same captions and angles as below
// Put the panel at panel.pose, panel.widthM x panel.heightM, and fill it with:
XrEntityHighlight(highlight, panel, Modifier.fillMaxSize(), contentDescription = "Temperature sensor")
```

- **The line stays on the part's frame**, centred on the panel. The panel is larger only by what the line's halo
  needs, and by the captions when they go outside, so the highlight never looks larger than the part.
- **The corners** are never rounder than half the frame's smaller side, and a glow is never wider than half of it.
  A dashed line has at least eight dashes round the frame.
- **The captions are never cut off.** They go inside the frame when it holds them with room to spare, and otherwise
  outside it: the approximate caption below the frame, a `topCaption` above it (the industrial kit's cutaway puts
  "Cutaway model, not to scale" there). Their text is never smaller than `captionDeg` (0.5 degrees), the readability
  floor on see-through glasses: the panel is as wide as a caption needs, and one longer than `CaptionMaxLineEm`
  (24 ems, 12 degrees at 0.5) wraps to two lines.

A part inside a larger entity, a sensor on a pump, sits behind the entity's nearer geometry. `frame.toward(eye,
distanceM)` moves the frame along the line of sight to that distance and scales it so it covers the same angle: put it
just in front of the entity's own frame (`HighlightFrame.of(eye, entityFix).distanceM`) and the part's highlight is
never hidden by the entity. It looks the same from the eye; only its depth changes.

The frame overload (`XrEntityHighlight(highlight, frame, ...)`) still fills a panel sized to the frame: its corners are
clamped the same way and its caption wraps to two lines rather than shrink, but on a small part the caption covers the
part and may not fit. Use the
panel for parts that may be small or far away. The Godot node does the same on its own: its quad has room for the
halo, and its caption goes below a frame too small to hold it (`CaptionOutside`).

### An outline behind the cards

A SceneCore panel takes the system's pointer wherever it is, drawn or not, and an entity's highlight panel is as
large as the entity. When a row of cards sits below the entity, a hand's ray on a card passes behind the panel's
lower part on its way up. On an XREAL Aura the system's pointer then went from the card to the outline's bottom row
while the ray stayed still on the card. A glTF model takes no pointer (on the Aura, a ray crossing a glTF bar in front
of a card stayed on the card), so draw the line as a model and keep only the captions on panels:

```kotlin
val models = XrHighlightModels(session)              // close() when done
val panel = xrHighlightPanel(frame, highlight)
models.show("pump-b", xrHighlightGlb(highlight, frame, colors.accent), frame.pose)   // suspends while a new look is made
for (caption in xrHighlightCaptions(panel, highlight)) {
    // A small panel at caption.pose, caption.widthM x caption.heightM, filled with:
    XrHighlightCaptionContent(caption)
}
```

- **The line is a model.** `xrHighlightGlb` writes the line as a glb at run time: flat, unlit, double-sided bands
  along the frame's rounded rectangle, the same widths in angle as `XrEntityHighlight` (a glow's two fainter, wider
  bands under the line; dashes, at least eight, for an approximate fix). Nothing binary ships with the library.
  `XrHighlightModels` shows one model per key and keeps each look it has made, so switching to the alarm colour and
  back is immediate.
- **Captions stay on panels**, as small as their text: the approximate caption below the line, a top caption above
  it, inside the frame or outside a small one ([a small part far away](#a-small-part-far-away)). A caption panel takes
  the pointer; enable it only while it shows.

The pump example's `PanelHitTest` replays the recorded case, rays on the card's lower half that meet the outline's
bottom row: none meets anything of the outline that takes the pointer. Of all the rays on the overview card, none
does either (270 of 1224 met the outline's panel). In the sensor view, the sensor's caption below its small frame
catches 4 of 1224 rays from the lowest hand origins. Not ported to the Godot plugin, which hit-tests its own ray.

## Arrow

`EntityIndicator` feeds an existing `DirectionalIndicator` from the fixes, and `XrDirectionalArrow` draws it as before
([directional indicator](solvers.md#directional-indicator)). A lost fix hides the arrow and resets its memory, so it
never points at a stale spot; an approximate fix still shows the direction.

Its half angles should be the device's, not the 30 by 20 degree defaults. toolkit-solvers does not read profiles, so
toolkit-render bridges them: `limits.directionalIndicatorConfig()` takes the device profile's `indicatorHalfFovHDeg`
and `indicatorHalfFovVDeg` from the [layout limits](spec/validation.md#intersecting-profiles) and keeps the defaults for any the device does
not give.

```kotlin
val arrow = remember(limits) { EntityIndicator(limits.directionalIndicatorConfig()) }
val state = arrow.update(head, fix)
XrDirectionalArrow(state, Modifier.fillMaxSize(), contentDescription = "Unit 3")
```

For an entity in alarm, pass `HighlightTone.ALERT`: the arrow is filled with the theme's failure colour, as the
highlight is. Colour is not the only cue: the arrow showing is the cue, and the view says why.

```kotlin
XrDirectionalArrow(state, HighlightTone.ALERT, Modifier.fillMaxSize(), contentDescription = "Unit 3")
```

## A card beside it

`BesideAnchor` places a card for the `beside-anchor` slot: level with the entity's centre, just past its left or right
edge as seen from the eye, facing the eye, so it does not cover the entity. The gap is an angle, so a card nearer than
the entity does not cover it either. The card keeps its side until that side would take it too far from the gaze while
the other would not, so it does not sweep across the entity as the head moves. When neither side keeps it within
`maxYawFromGazeDeg` across and `maxPitchFromGazeDeg` up and down (give the card's height with
`update(head, fix, cardWidthM, cardHeightM)`), it stays on its side and `fits` is false: put the card elsewhere.

`BesideAnchorConfig(gapDeg = 2, minDistanceM = 0.8, maxDistanceM = 2.5, maxYawFromGazeDeg = 27.5, preferRight = true,
defaultExtentM = 0.3, maxPitchFromGazeDeg = 90)`; `limits.besideAnchorConfig()` (toolkit-render) fills the distances
from the layout limits' panel distances and both angles with `BesideAnchorConfig.halfLimitDeg`: half the device's
field of view less 1 degree where the device profile gives it, half the view budget where it does not (29.7 by 19.35
degrees on the XREAL Aura). The renderer's [slot poses](render.md#slot-poses) place `beside-anchor` cards this way,
from the fix `entityPose` returns, and put a card that fits on neither side in the `below` row.

```kotlin
val beside = BesideAnchor(limits.besideAnchorConfig())
val chain = SolverChain(listOf(beside.step(cardWidthM = 0.4f) { latestFix }))   // smoothed once, at the end
val pose = chain.update(SolverFrame(head, nowMs))
```

## Coordinates

Kotlin poses are in ActivitySpace, in metres, with +Y up and -Z forward. The conformance subject
[`anchor-arrow`](../conformance/README.md#anchor-arrow) fixes
the arrow's and the highlight's decisions for a scripted head and fix, and
[`beside-anchor`](../conformance/README.md#beside-anchor) the card's pose, side and fallback to the row, so a port
gives the same results. The Godot plugin's runner passes the cases of both subjects.

## Godot

The Godot plugin's C# core has the same types, with C# casing, in `DataMesh.Xr.Entity` (`FixConfidence`, `EntityFix`,
`IEntityLocator`, `FixedPoseLocator`) and `DataMesh.Xr.Solvers` (`HighlightStyle`, `HighlightTone`, `EntityHighlight`,
`HighlightFrame`, `DirectionalIndicator`, `EntityIndicator`, `BesideAnchor` and their configs). Poses are in
the `XROrigin3D`'s local space, in metres, with +Y up and -Z forward. `IEntityLocator.Locate(entity)` returns the
current fix (read it every frame) and `FixChanged` fires when a fix changes, in place of Kotlin's `Flow`.
`BesideAnchor` has the same field-of-view rule as Kotlin: `BesideAnchorConfig.HalfLimitDeg(fovDeg, viewBudgetDeg)` for
`MaxYawFromGazeDeg` and `MaxPitchFromGazeDeg`, `Update(head, fix, cardWidthM, cardHeightM)`, and `Fits`, false when the
card fits on neither side. `ManualLocator` is not ported: the core has no tap to place or world anchors, so write a locator from a Godot ray
cast if you need one. The same rule holds as on Kotlin: an overlay only shows roughly where the entity is.

```csharp
var locator = new FixedPoseLocator();
locator.Set("entity:unit-3", new EntityFix(new Pose3(new Vec3(0f, 1f, -2.5f)), new Vec3(0.6f, 0.9f, 0.6f), FixConfidence.Locked, nowMs));
var beside = new BesideAnchor(new BesideAnchorConfig());
Pose3? card = beside.Update(head, locator.Locate("entity:unit-3"), cardWidthM: 0.4f);   // null while lost
```

Two nodes draw the highlight and the arrow. They take a fix (`Fix`) or a locator and an entity (`Locator`, `Entity`),
convert it to world space with `XRServer.WorldOrigin`, and read the head from `XrHandSource`:

- `XrEntityHighlight`: the Godot `XrEntityHighlight`. It draws the decision of `EntityHighlight.Of(Style, fix)` on
  `HighlightFrame.Of(eye, fix)`, sized in angle like the Kotlin one: `StrokeDeg` (0.2 degrees; a glow's line is twice
  that), `CornerDeg` (0.7) and `CaptionDeg` (0.5) as seen from the eye, so a far entity's line is as visible as a near
  one's. A locked fix is solid, an approximate one dashed with `ApproximateCaption`, a lost one draws nothing.
  `Tone = HighlightTone.Alert` uses the theme's failure colour; colour is never the only cue.
- `XrDirectionalArrow`: a head-locked arrowhead at the view edge, from `EntityIndicator`. Set `Config` to the device's
  indicator half angles; `DistanceM` and `SizeDeg` set where and how large it is drawn.

```csharp
AddChild(new XrEntityHighlight { Locator = locator, Entity = "entity:unit-3", Tone = HighlightTone.Alert });
AddChild(new XrDirectionalArrow { Locator = locator, Entity = "entity:unit-3", Config = new DirectionalIndicatorConfig(25f, 15f) });
```

`dotnet test` covers the core and passes every `anchor-arrow` case; `test_entity_anchoring` runs the nodes headless.
On a device: not checked yet.

## Tests

`FixedPoseLocatorTest` (core), `EntityAnchoringTest` and `ManualLocatorTest` (solvers) run on a plain JVM with a fixed
locator and a turning head. `EntityAnchoringLimitsTest` (render) covers the bridge, `SolverWidgetsTest` (ui) the
highlight's semantics, and `EntityHighlightShotTest` (render) renders the highlight styles and the arrow in the Additive
and Passthrough themes to `toolkit-render/build/screenshots`, and `DirectionalArrowToneShotTest` (render) the arrow's
two tones. The [pump-alarm example](../examples/pump-alarm/README.md) draws the arrow toward pump B with the device's
half angles; `PumpArrowTest` turns the head away and back. On a device: not checked yet; expected to work wherever
the toolkit's solvers do.
