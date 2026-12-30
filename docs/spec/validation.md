# Validation: rule profiles, device profiles and layout limits

A generated view is shown only after a deterministic check says it may be. The check has three inputs: the
[UI description](ui.md), a **rule profile** (the policy: what a kind of app allows) and a **device profile** (what the
device can do and our comfort starting points for it). Both profiles are plain data. They are intersected into one set
of **layout limits**, which the validator, the renderer's slots and placement all read.

The Kotlin implementation is in `toolkit-spec` (package `com.datamesh.xr.toolkit.spec`, plain Kotlin/JVM): it runs in
CI, on the command line and on a server as well as in an app.

**Status: Unreleased** (with 0.11).

## Rule profiles

A rule profile is a name with a version (`IndustrialGlasses@1`), parameters, three switches and a level for each
configurable rule. Angles are degrees unless a name says arcminutes; distances are metres.

| Parameter | Kind | `IndustrialGlasses@1` | `ImmersiveVR@1` |
|---|---|---|---|
| `viewBudgetHDeg`, `viewBudgetVDeg` | Upper limits: the widest and tallest one view may span | 60, 35 | 100, 80 |
| `maxCards` | Upper limit: cards one view shows at once | 2 | 6 |
| `minTargetDeg` | Lower limit: the smallest target | 2.0 | 1.5 |
| `minTargetGapDeg` | Lower limit: the smallest gap between two targets | 0.5 | 0.25 |
| `minTextArcmin` | Lower limit: the smallest text (em height) | 30 | 24 |
| `minStrokeArcmin` | Lower limit: the thinnest stroke | 2.0 | 1.5 |
| `panelDistanceM` | Range: where panels may be | 0.6 to 2.5 | 0.5 to 3.0 |
| `nearReachM` | Upper limit: the farthest comfortable reach | 0.65 | 0.7 |
| `centralKeepOutDeg` | Rule only: radius of the keep-out at the centre of view | 10 | 10 (its rule is off) |
| `belowBandDeg` | Rule only: the `below` slot's band, degrees below the centre of view | 10 to 30 | 10 to 30 |
| `largePanelFraction` | Rule only: a card wider *and* taller than this fraction of the budget is a full-view panel | 0.5 | 0.5 |
| `defaultSlot` | Rule only: where a card without a slot goes | `below` | `below` |
| `allowFullscreen` | Switch: full-view panels | no | yes |
| `allowOpaque` | Switch: opaque backgrounds | no | yes |
| `allowWorld` | Switch: the `world` slot (UI in the scene) | no | yes |
| `consequentialConfirm` | Rule only: the least confirmation of a consequential action | `hold` | `confirm` |

An action is consequential when the app registers it as `CONFIRM` or `HOLD`. The renderer gives it the strongest of
its registered level, the description's `confirm` and `consequentialConfirm` (`LayoutLimits.confirmationFor`): under
`IndustrialGlasses` every consequential action is held to confirm.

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

## Intersecting profiles

`LayoutLimits.of(rule, device)` gives `LimitsResult.Ok(limits, notes)` or `LimitsResult.Incompatible(reasons)`.

| Quantity | Rule |
|---|---|
| Upper limits (`viewBudgetHDeg`, `viewBudgetVDeg`, `nearReachM`; `maxCards` comes from the rule profile only) | The smaller value; a value only one side gives is used as it is |
| Lower limits (`minTargetDeg`, `minTargetGapDeg`, `minTextArcmin`, `minStrokeArcmin`) | The larger value |
| Ranges (`panelDistanceM`) | `[max(lower bounds), min(upper bounds)]` |
| Switches (`allowFullscreen`, `allowOpaque`, `allowWorld`) | On when the rule profile allows it **and** the device can do it. An optical see-through display cannot show full-view panels or opaque backgrounds |
| Rule only (`centralKeepOutDeg`, `belowBandDeg`, `largePanelFraction`, `defaultSlot`, `consequentialConfirm`, the rule levels) | Copied |
| Device only (`fontScale`, `fullSpaceScale`, `indicatorHalfFovHDeg`, `indicatorHalfFovVDeg`, `additiveBlack`, the display kind) | Copied; `fontScale` and `fullSpaceScale` are 1 when unknown |

All sizes are angles. Metres appear only in `panelDistanceM` and `nearReachM`.

- **Empty.** When the distance ranges do not overlap, or a view budget is smaller than the smallest view (one card
  with one line of text and one button, by the layout estimate), the result is `Incompatible`. A host then refuses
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

```kotlin
when (val r = LayoutLimits.of(RuleProfiles.IndustrialGlasses, device)) {
    is LimitsResult.Ok -> useLimits(r.limits, r.notes)
    is LimitsResult.Incompatible -> showStaticFallback(r.reasons)
}
```
