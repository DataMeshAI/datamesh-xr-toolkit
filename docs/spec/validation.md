# Validation: rule profiles, device profiles and layout limits

A generated view is shown only after a deterministic check says it may be. The check has three inputs: the
[UI description](ui.md), a **rule profile** (the policy: what a kind of app allows) and a **device profile** (what the
device can do and our comfort starting points for it). Both profiles are plain data. They are intersected into one set
of **layout limits**, which the [validator](#the-validator), the renderer's slots and placement all read.

The Kotlin implementation is in `toolkit-spec` (package `com.datamesh.xr.toolkit.spec`, plain Kotlin/JVM): it runs in
CI, on the command line and on a server as well as in an app.

**Status: released in 0.12.0.** `MixedRealityGame@1` is new in 0.12.1, and `V-ANCHOR-001` in 0.13.0.

## Rule profiles

A rule profile is a name with a version (`IndustrialGlasses@1`), parameters, three switches and a level for each
configurable rule. Angles are degrees unless a name says arcminutes; distances are metres.

| Parameter | Kind | `IndustrialGlasses@1` | `ImmersiveVR@1` | `MixedRealityGame@1` |
|---|---|---|---|---|
| `viewBudgetHDeg`, `viewBudgetVDeg` | Upper limits: the widest and tallest one view may span | 60, 35 | 100, 80 | 100, 80 |
| `maxCards` | Upper limit: cards one view shows at once | 2 | 6 | 4 |
| `minTargetDeg` | Lower limit: the smallest target | 2.0 | 1.5 | 1.5 |
| `minTargetGapDeg` | Lower limit: the smallest gap between two targets | 0.5 | 0.25 | 0.25 |
| `minTextArcmin` | Lower limit: the smallest text (em height) | 30 | 24 | 24 |
| `minStrokeArcmin` | Lower limit: the thinnest stroke | 2.0 | 1.5 | 1.5 |
| `panelDistanceM` | Range: where panels may be | 0.6 to 2.5 | 0.5 to 3.0 | 0.5 to 3.0 |
| `nearReachM` | Upper limit: the farthest comfortable reach | 0.65 | 0.7 | 0.7 |
| `centralKeepOutDeg` | Rule only: radius of the keep-out at the centre of view | 10 | 10 (its rule is off) | 10 |
| `belowBandDeg` | Rule only: the `below` slot's band, degrees below the centre of view | 10 to 30 | 10 to 30 | 10 to 30 |
| `largePanelFraction` | Rule only: a card wider *and* taller than this fraction of the budget is a full-view panel | 0.5 | 0.5 | 0.5 |
| `defaultSlot` | Rule only: where a card without a slot goes | `below` | `below` | `below` |
| `allowFullscreen` | Switch: full-view panels | no | yes | no |
| `allowOpaque` | Switch: opaque backgrounds | no | yes | yes |
| `allowWorld` | Switch: the `world` slot (UI in the scene) | no | yes | yes |
| `consequentialConfirm` | Rule only: the least confirmation of a consequential action | `hold` | `confirm` | `confirm` |

An action is consequential when the app registers it as `CONFIRM` or `HOLD`. The renderer gives it the strongest of
its registered level, the description's `confirm` and `consequentialConfirm` (`LayoutLimits.confirmationFor`): under
`IndustrialGlasses` every consequential action is held to confirm.

`MixedRealityGame@1` is for games that mix the scene with the room on a video-passthrough headset: the player moves
and has to see the way. UI in the scene (the `world` slot) and opaque backgrounds are allowed, as in `ImmersiveVR`;
unlike it, full-view panels are refused in every slot, the `world` slot included (`V-LAYOUT-003`), cards in the view
must stay clear of the keep-out at the centre (`V-LAYOUT-002` is an error), and a view shows at most 4 cards. As in `ImmersiveVR`, an audit sink and registered action names are optional (`V-ACT-003` and
`V-ACT-004` are warnings). Its comfort values are those of `ImmersiveVR`. The validator does not check a `world` card against the keep-out: the card
is in the scene and the player walks around it, so where it ends up in view is not known when the view is checked.
The renderer places `world` cards above the keep-out from the head pose at the moment the view is shown
([slot poses](../render.md#slot-poses)); after that they stay where they are in the scene. The
[godot-arcade example](../godot-game.md) uses it.

The values are starting points the toolkit chose, not measurements. The built-in profiles are never relaxed: a looser
policy is a custom profile with its own name.

### Custom profiles

A custom profile is JSON. It `extends` another profile (by default one of the built-in ones) and overrides what it
lists; without `extends` every key is required.

```json
{
  "schema": "datamesh-xr-rules/1.0",
  "id": "SiteGlasses",
  "version": 1,
  "extends": "IndustrialGlasses@1",
  "maxCards": 1,
  "rules": {"V-TGT-002": "warning"}
}
```

- Keys are the parameters above; ranges are `[min, max]`; `rules` maps rule IDs to `error`, `warning` or `off`.
- The rule set is closed: a profile cannot add a rule, and an unknown key or rule is an error.
- The structure, reference and confirmation rules (`V-SCHEMA-*`, `V-KIT-001`, `V-ACT-001`, `V-ACT-002`,
  `V-DATA-001`) are always errors and cannot be listed. `V-CLAIM-001` is a heuristic: `warning` or `off`, never `error`.
- `V-ACT-004` came after the format: a profile without `extends` that does not list it gets `error`.
- `V-ANCHOR-001` is a reminder: `warning` or `off`, never `error`. It came after the format too: a profile without
  `extends` that does not list it gets `warning`.
- `id` is a letter, then letters and digits, and cannot be the name of a built-in profile.
- `maxCards` is at least 1, `consequentialConfirm` is `confirm` or `hold`, and `defaultSlot` is not `beside-anchor`.

```kotlin
val site = RuleProfile.fromJson(jsonText)             // throws IllegalArgumentException with the reason
val again = RuleProfile.fromJson(site.toJson())       // toJson writes every parameter and level
```

## Device profiles

A `DeviceProfile` holds what the toolkit knows about one device, every value with its source (`Sourced`: the value, a
`Source` and a reference). The sources are `MEASURED` (on the device, by the maintainers), `MEASURED_RUNTIME` (read
from the runtime), `PLATFORM_DOC`, `VENDOR_SPEC`, `PRESS` and `ASSUMED` (a starting point we chose). A value without a
source is left out.

| Part | Fields the intersection reads |
|---|---|
| `display` | `kind` (`OPTICAL_SEE_THROUGH`, `VIDEO_PASSTHROUGH`, `OPAQUE_VR`), `additiveBlack` |
| `comfort` | `viewBudgetHDeg`, `viewBudgetVDeg`, `minTargetDeg`, `minTargetGapDeg`, `minTextArcmin`, `minStrokeArcmin`, `panelDistanceM`, `nearReachM`, `fontScale`, `indicatorHalfFovHDeg`, `indicatorHalfFovVDeg` |
| `platform` | `fullSpaceScale` |

`display` also holds the field of view (`fovHDeg`, `fovVDeg` and, separately, `fovDiagDeg`), `resolutionPerEye`, `ppd`
and `refreshHz`. The view budgets are layout budgets, not the field of view. A profile is built with
`DeviceProfile.Builder(id)`; the display kind defaults to optical see-through (`ASSUMED`), the most conservative.
The five built-in profiles, their sources and detection on Android are in [Device profiles](device-profiles.md).

## Intersecting profiles

`LayoutLimits.of(rule, device)` gives `LimitsResult.Ok(limits, notes)` or `LimitsResult.Incompatible(reasons)`.

| Quantity | Rule |
|---|---|
| Upper limits (`viewBudgetHDeg`, `viewBudgetVDeg`, `nearReachM`; `maxCards` comes from the rule profile only) | The smaller value; a value only one side gives is used as it is |
| Lower limits (`minTargetDeg`, `minTargetGapDeg`, `minTextArcmin`, `minStrokeArcmin`) | The larger value |
| Ranges (`panelDistanceM`) | `[max(lower bounds), min(upper bounds)]` |
| Switches (`allowFullscreen`, `allowOpaque`, `allowWorld`) | On when the rule profile allows it **and** the device can do it. An optical see-through display cannot show full-view panels or opaque backgrounds |
| The `below` band (`belowBandDeg`) | The rule profile's band; when the device gives a vertical field of view (`fovVDeg`), its lower edge is kept `FOV_EDGE_MARGIN_DEG` (1 degree) inside the bottom of it, that is at most `fovVDeg / 2 - 1` degrees below the centre, with a note (`band clamped to the device FOV ...`) |
| Rule only (`centralKeepOutDeg`, `largePanelFraction`, `defaultSlot`, `consequentialConfirm`, the rule levels) | Copied |
| Device only (`fontScale`, `fullSpaceScale`, `indicatorHalfFovHDeg`, `indicatorHalfFovVDeg`, `additiveBlack`, the display kind) | Copied; `fontScale` and `fullSpaceScale` are 1 when unknown |

All sizes are angles. Metres appear only in `panelDistanceM` and `nearReachM`.

- **Empty.** When the distance ranges do not overlap, a view budget is smaller than the smallest view (one card
  with one line of text and one button, by the layout estimate), or the clamped `below` band leaves less room below
  the keep-out than the smallest view is tall, the result is `Incompatible`. A host then refuses
  every generated view and shows the app's own static fallback, or voice only, and its diagnostics give the reasons.
- **A downgrade is not empty.** `ImmersiveVR` on an optical see-through device turns `allowFullscreen` and
  `allowOpaque` off and records a note (`fullscreen not possible on optical see-through ...`). The result is `Ok`:
  views that need a full-view panel are refused by `V-LAYOUT-003`, every other view is shown.
- **Unverified values.** `limits.unverified` names each limit whose value comes from a device value with a `PRESS` or
  `ASSUMED` source, so diagnostics never present a starting point as a measurement.
- **Without a device** (`device = null`, in CI and tools) the rule profile's values apply, the display kind is unknown,
  and nothing is downgraded.

For example, a horizontal budget of 60 degrees (`IndustrialGlasses`) and 55 (a glasses profile) gives 55; with 80 (a
headset profile) it gives 60. The same view may be wider on the headset than on the glasses.

On the XREAL Aura (vertical field of view about 40.7 degrees, derived from the press diagonal) the `below` band of
`IndustrialGlasses` becomes 10 to 19.35 degrees instead of 10 to 30: a `below` or `beside-anchor` card may be at most 9.35 degrees tall. The
pump example's cards are made for that: at the Aura's text scale (1.3) the overview card is one row, about 5.6 degrees
tall and 41 wide; the record card and the note card are about 8.1 tall. The earlier overview, with the value, the trend
and a hint in the same card (about 18.9 degrees), is refused with `V-LAYOUT-002` (the `pump-overview-tall` case), and so
is a `beside-anchor` card with a value, a caption and a row of two buttons (about 12.6 degrees, the
`validate-beside-tall` case).

```kotlin
when (val r = LayoutLimits.of(RuleProfiles.IndustrialGlasses, device)) {
    is LimitsResult.Ok -> useLimits(r.limits, r.notes)
    is LimitsResult.Incompatible -> showStaticFallback(r.reasons)
}
```

## The validator

```kotlin
val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, device).orThrow()
val validator = XrUiValidator(
    limits,
    actions = mapOf("view.sensor" to XrUiConfirm.NONE, "record.submit" to XrUiConfirm.HOLD),   // the app's registry
    names = mapOf("record.submit" to "Submit record"),   // the names the app registered (XrAction.name)
    data = { id -> dataSource.has(id) },
    audit = true,                       // an audit sink is configured
    kits = listOf("industrial/1.0"),    // installed kits
    lightFills = false,                 // whether the renderer's theme draws light fills
    kitSizes = industrialKit.sizes,     // the installed kits' own estimate of their nodes; null for the nominal size
    sceneEntities = true,               // the scene has entities a view may be about (V-ANCHOR-001)
)
val report = validator.validate(jsonBytes)   // or a String, or a parsed XrUiDoc
if (!report.ok) for (f in report.errors) log(f.toString())   // rule, path and a message an AI can act on
```

`ValidationReport` holds the findings, `ok` (no error) and a `hash`. Each `Finding` has a rule ID, a severity (`ERROR`:
the view is refused; `WARNING`: it is shown and the finding logged), a path as in the
[UI description format](ui.md#issues) and an English message. Findings are sorted: errors first, then by path
(comparing UTF-16 code units), then by rule. Rules, severities and paths are specified; messages are not.

The validator works in three stages:

1. **Structure.** The parser's checks. Its issues become `V-SCHEMA-*` findings, with the parser's code at the start
   of the message; a description with a structure error gets no further.
2. **References**, over every node, fallbacks included, since either may show: actions, data and kits.
3. **Rules**, over what shows: a kit node whose kit is not installed is replaced by its fallback.

Nothing is fixed up. Text is never cut and nothing is clamped: a description with an error is refused as a whole, and
the host falls back to the last valid view, the app's static template, or voice only. The validator is not a sandbox
either: the renderer checks references and limits again.

`hash` is a SHA-256 of the canonical description, the limits, the other inputs and every registry answer the
validation used. The same inputs always give the same hash, so a verdict can be cached.

## Rules

| Rule | Checks | `IndustrialGlasses@1` | `ImmersiveVR@1` | `MixedRealityGame@1` |
|---|---|---|---|---|
| `V-SCHEMA-001` | Not a description of the format: JSON, `schema`, fields, values, nodes, kits, anchors (parse codes `json.*`, `schema.name`, `field.*`, `value.*`, `node.*`, `kit.undeclared`, `ref.anchor`) | error | error | error |
| `V-SCHEMA-002` | Another major version (`schema.major`) | error | error | error |
| `V-SCHEMA-003` | Over the size, depth or node limit (`limit.size`, `limit.depth`, `limit.nodes`) | error | error | error |
| `V-SCHEMA-004` | A string over 200 code points (`limit.text`) | error | error | error |
| `V-KIT-001` | A kit node whose kit is not installed and that has no `fallback` | error | error | error |
| `V-ACT-001` | An action that is not registered (buttons, toggles, kit `action` properties, voice aliases) | error | error | error |
| `V-ACT-002` | A button's `confirm` weaker than the action's registered level | error | error | error |
| `V-ACT-003` | A consequential action (registered `CONFIRM` or `HOLD`) and no audit sink; one finding, at the first | error | warning | warning |
| `V-ACT-004` | A button whose confirmation (the stronger of its action's registered level and its `confirm`) is `confirm` or `hold`, and whose action has no registered name (`XrAction.name`); one finding per button, at its `action` | error | warning | warning |
| `V-DATA-001` | A `bind` or `{data:<id>}` placeholder the data source does not have | error | error | error |
| `V-VOICE-001` | Two voice phrases (button and toggle labels, voice aliases) of one view, for different actions, that are the same or one edit apart (see below) | error | error | error |
| `V-LAYOUT-001` | The view spans more than `viewBudgetHDeg` or `viewBudgetVDeg` (path `root`) | error | error | error |
| `V-LAYOUT-002` | A `below`, `dock` or `beside-anchor` card too tall for the band below the keep-out (`centralKeepOutDeg`) | error | off | error |
| `V-LAYOUT-003` | A full-view panel where `allowFullscreen` is off, or the `world` slot where `allowWorld` is off | error | error (only on optical see-through, where full-view panels are off) | error (full-view panels are off everywhere) |
| `V-LAYOUT-004` | More cards than `maxCards` (path `root`) | error | error | error |
| `V-TEXT-001` | Text whose em height is below `minTextArcmin` | error | error | error |
| `V-TGT-001` | A button or toggle smaller than `minTargetDeg` | error | error | error |
| `V-TGT-002` | Two neighbouring targets closer than `minTargetGapDeg` | error | warning | warning |
| `V-SEE-001` | A theme with light fills on an optical see-through display | error | error | error |
| `V-CLAIM-001` | Text that sounds like a measurement or precision claim | warning | warning | warning |
| `V-ANCHOR-001` | The app says the scene has entities (`sceneEntities`), the view has no `anchors`, and at least one card is in a `below` or `dock` slot (path `root`) | warning | warning | off |

The first eight rules are fixed: a rule profile cannot change them.

- **Voice phrases** are compared after trimming, folding runs of white space to one space and ASCII letters to lower
  case, by Levenshtein distance over code points. Two phrases for different actions are too close when they are the
  same, or one edit apart where the edit is inside a word of at least 3 code points (`Stop` and `Shop`, `Record` and
  `Records`) or joins or splits words (`Start up` and `Startup`). A different short word is told apart: `Pump A` and
  `Pump B`, `Valve 1` and `Valve 2`. The same phrase for the same action is not ambiguous.
- **`V-CLAIM-001` is a heuristic reminder, not a safety guarantee.** It looks for `±` and for words starting with
  `accura`, `precis`, `measur`, `align`, `toleran` or `calibrat` (English only), in text, labels and voice phrases.
  Passing it does not mean a view makes no claim; overlays are approximate whatever the wording
  ([anchor to an entity](../entity-anchoring.md)).
- **`V-SEE-001`** checks only the theme, because a description cannot hold colours.
- **`V-ACT-004`**: a button's label is the description's (a model's) text. The wearer confirms a consequential button
  by the name the app registered for its action, shown beside the button and used in every confirmation prompt
  ([names](../render.md#names)); without one, the wearer would confirm by the label alone. The validator constructor
  that takes `names` sets them; the one without them has none, so every consequential button is a finding.
- **`V-ANCHOR-001`** is a reminder, never an error. A view without an anchor has its row placed from the heading, so
  it may cover the machines in front of the wearer ([slot poses](../render.md#slot-poses)); the message tells the
  model to anchor the view to the entity it is about. Some views are about no machine (a line's status, a game's
  score), so it cannot be an error; it is off under `MixedRealityGame@1`, where a HUD is often such a view. Whether a
  card covers an entity is the probe's rough cover check (`probe.cover`, [the cover check](../render.md#the-cover-check)):
  the validator does not know where the head and the entities are. The validator learns that the scene has entities
  from its `sceneEntities` input, false unless the constructor that takes it sets it (in C#, the `SceneEntities`
  property); `XrUiPreDisplayCheck` sets it when the probe's scene has a found fix. It is part of the `hash` only when
  true, so a verdict cached without it keeps its hash. Adding the rule to the rule profiles did change every hash
  once, as `V-ACT-004` did: a profile's JSON lists every rule.

## Layout estimate

The angular rules (`V-LAYOUT-*`, `V-TEXT-001`, `V-TGT-*`) read a layout estimate: a fixed formula per node, in dp,
that needs no rendering and no device (`XrUiLayout.sizeDp`). The estimate is a contract in both directions: a
renderer draws each node, card and view **no larger** than its estimate (for the span, keep-out and full-view rules),
and draws text, targets and the gaps between targets **no smaller** than the estimate's text sizes, targets and gaps
(for `V-TEXT-001`, `V-TGT-001` and `V-TGT-002`). The formulas describe the toolkit-ui components that toolkit-render
draws (`XrSlate`, `DockButton`, `XrSwitch`, `XrSayItHint`, the `XrType` text styles), which are sized for glasses;
toolkit-render's `RenderedSizeTest` measures what it draws against them.
On Android XR a dp is an angle: one dp covers 0.868 mm at 1 m, so `XrUiLayout.DEG_PER_DP` is about 0.0497 degrees. The
estimate works at that nominal size; in Full Space, where the platform draws a panel `fullSpaceScale` times larger, the
renderer draws it smaller by that factor.

Text sizes and line heights are fixed per role and multiplied by the device's `fontScale`: title 22 on 28, body 17 on
25 and caption 14 on 20 (sp). A button's label is 14 sp (its width is estimated at body size, which leaves room for the
semibold face), a `value`'s label is caption text and its value title text.

| Node | Width | Height |
|---|---|---|
| `text` | Its longest paragraph, at most 320 | Lines: per paragraph, ceil(width / 288), at least one |
| `value` | The larger of its `label` as caption text and 12 (marker) + 8 + eight title characters for the value (+ 8 + `unit` as body text), at most 320 | A caption line, 2, and a title line |
| `status` | 12 (dot) + 10 + body text wrapped at 298 | The larger of 12 and the text |
| `hint` | 24 + caption text on one line, at most 320 (a longer text is cut with an ellipsis, never wrapped) | 12 + a caption line |
| `icon` | 24 | 24 |
| `button` | Its face: the larger of 64 and 32 + the label on one line as body text (+ 32 with an icon); and, beside a button that shows its action's registered name, 8 + the name as caption text, at most 200 | 64, and 76 with an icon (room for the hold bar); with a name, at least a caption line |
| `toggle` | 24 + the label + 16 + 44 (switch) | 48 |
| `divider` | 0 | 1 |
| `row` | The children's widths plus the gaps; its buttons' faces and its toggles share the width evenly, so each counts as the widest of them, and a button's name beside it adds its own width | The tallest child |
| `column` (in a card) | The widest child | The children's heights plus 12 between them |
| `list` | The widest item | The items plus 8 between them, at most 280 (it scrolls) |
| `card` | The larger of 120 and its children as a column, plus 24 on each side | Its children as a column, plus 24 above and below |
| Kit node | Its fallback; a nominal 320 when its kit is installed | Its fallback; 160 when installed |

- **Kit nodes.** A kit gives the estimate of its own nodes with `XrUiKitSizes` (`kitSizes`; `XrUiLayout.sizeDp` takes
  it too): a node of an installed kit is the size the kit gives it, or the nominal 320 by 160 when the kit gives none.
  The kit's renderer draws each node no larger than that. The sizes a kit gave are an input of the `hash`; without
  `kitSizes` the hash is as before. The validator does not look inside a kit node: its own text and targets are the
  kit's to keep within the profile's limits.
- **Text width** is 0.6 em per code point, and 1 em for wide ones (U+1100 to U+115F, U+2E80 to U+A4CF, U+AC00 to
  U+D7A3, U+F900 to U+FAFF, U+FE30 to U+FE4F, U+FF00 to U+FF60, U+FFE0 to U+FFE6, U+1F300 to U+1FAFF, U+20000 to
  U+3FFFD). A `{data:<id>}` placeholder counts as eight code points.
- **Gaps** between the children of a card or column are 12. In a row they are 8, and 12 when both neighbours hold a
  target (a button, a toggle, or a row, column or card with one). List items are 8 apart.
- **Targets.** A button's target is its face, inside a 3 dp glow ring: the smaller of its face's width and 64, less 6.
  A toggle's target is the smaller side of its row.
- **Names.** A button shows its action's registered name when the action is registered, its confirmation (the
  stronger of the registered level and the button's `confirm`) is `confirm` or `hold`, and the app registered a name.
  The estimate knows the names only from the validator's `names` (or `XrUiLayout.sizeDp` with `actions` and `names`);
  without them no button has one. The name sits beside the face, so it never makes a face narrower: a row with a name
  is wider, and when that makes the view too wide the view is refused (`V-LAYOUT-001`), never shown without the name.
- **Cards.** A root `card` is one card. In a root `column`, each card is one; a kit node whose kit is installed is 3D
  content and no card; any other child shows its fallback as a card in the default slot.

The slots, for the rules:

| Slot | Keep-out (`V-LAYOUT-002`) | In the view span (`V-LAYOUT-001`) |
|---|---|---|
| `below`, `dock` | The card's top sits at the larger of the band's top and `centralKeepOutDeg`; a card taller than the room down to the band's bottom would reach into the keep-out | Yes |
| `beside-anchor` | As `below`: the renderer puts it in the `below` row when its entity is lost or not found, or when it fits beside it on neither side | Yes |
| `hand` | Exempt: it moves with the hand | No |
| `world` | Exempt: it is in the scene | No |

The view span puts the cards in view side by side, 24 apart: its width is their widths plus the gaps, its height the
tallest card. A card is a full-view panel when it is wider than `largePanelFraction` of `viewBudgetHDeg` and taller
than that fraction of `viewBudgetVDeg`.

The validator stops at the estimate. Before a host shows a view it also runs the geometry probe, which places the
view in front of the head and runs the toolkit's input engines over its controls: see
[pre-display checks](../render.md#pre-display-checks). Where the device profile has no horizontal and vertical field of view,
the probe checks the cards as placed against the view budget instead: **vertically, the cards' total span at most
`viewBudgetVDeg`; horizontally, each card within half of `viewBudgetHDeg` of the line of sight**. The vertical budget is
a span, not a window centred on the line of sight, because the `below` band starts under the central keep-out.

The probe places the cards where the renderer does ([slot poses](../render.md#slot-poses)): flat cards, each tilted to
face the eye. Such a card reaches a little farther across at its lower corners than at its edges' middles, where the
estimate measures its width, so a placed view can measure up to about 1 % wider than its estimate. The probe's
horizontal check allows that much (`SPAN_BULGE`, 1 % of half the budget); the validator's own check is unchanged.

## Conformance fixtures

`conformance/ui/` holds `ui-validate` cases next to the parse cases: the input, a rule profile, an inline device, the
registries and the expected findings. Their format is in
[UI validation cases](../../conformance/README.md#ui-validation-cases).
