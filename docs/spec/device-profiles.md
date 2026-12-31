# Device profiles

A device profile says what one device can do: how wide its view is, whether its display adds light to the room or
shows a camera image, what input it has, and our comfortable starting values for laying out content on it. A rule
profile says what a scene allows; the validator intersects the two (`LayoutLimits.of(rule, device)`, see
[Validation](validation.md)).

The types and the five built-in profiles are in `toolkit-spec` (package `com.datamesh.xr.toolkit.spec`, plain
Kotlin/JVM). Detection on Android is in `toolkit-core` (package `com.datamesh.xr.toolkit.device`).

**Status: released in 0.12.0.**

## Every value has a source

Each value is a `Sourced<T>`: the value, a `Source` and a reference (a URL, a page in these docs, or what it rests on).
A value nobody has a source for is left out (null) rather than guessed.

| `Source` | Meaning |
|---|---|
| `MEASURED` | We measured it on the device |
| `MEASURED_RUNTIME` | The device's runtime reported it when the app ran (see [Detection](#detection)) |
| `PLATFORM_DOC` | The platform's documentation (for example [Android XR devices](https://developer.android.com/develop/xr/devices)) |
| `VENDOR_SPEC` | The maker's specification page |
| `PRESS` | Press reports only; not confirmed by the maker |
| `ASSUMED` | Our starting value, to tune on the device |

`Sourced.unverified` is true for `PRESS` and `ASSUMED`; `DeviceProfile.unverifiedValues()` names every such value of a
profile, and `LayoutLimits.unverified` every limit that comes from one. Show them as such in a diagnostics readout or a
validation report, so an untested number is never read as a tested one.

**View budgets are not fields of view.** `viewBudgetHDeg` and `viewBudgetVDeg` are how wide one screen's content may
span, which we choose; `fovHDeg` and `fovVDeg` are what the display shows.

## Fields

| Part | Fields |
|---|---|
| `id`, `stack`, `tier(stack)` | The profile's ID; the toolkit implementations that can run on it (`JETPACK_XR`, `OPENXR_GODOT`) and the [support tier](#support-tiers) of each |
| `display: DisplaySpec` | `kind` (`OPTICAL_SEE_THROUGH`, `VIDEO_PASSTHROUGH`, `OPAQUE_VR`), `additiveBlack` (black is transparent), `fovHDeg`, `fovVDeg`, `fovDiagDeg`, `resolutionPerEye`, `ppd`, `refreshHz` |
| `input: InputSpec` | `hands` (`NONE`, `BASIC`, `GOOD`), `controllers` (`NONE`, `OPTIONAL`, `STANDARD`), `eyeTracking`, `systemPointerOnPanels`, `systemPointerOn3dNeedsInteractable`, `systemGestures`, `headsetRegistersAsGamepad`, `touchpad` |
| `comfort: ComfortSpec` | `viewBudgetHDeg`, `viewBudgetVDeg`, `nearReachM`, `panelDistanceM`, `minTargetDeg`, `minTargetGapDeg`, `minTextArcmin`, `minStrokeArcmin`, `fontScale`, `indicatorHalfFovHDeg`, `indicatorHalfFovVDeg` |
| `platform: PlatformSpec` | `anchors`, `planes`, `sceneMeshes`, `passthroughControl`, `cameraAccess`, `fullSpaceScale` (how much larger Full Space draws a panel) |
| `gotchas` | Anchors of headings in [Android XR gotchas](../android-xr-gotchas.md) that apply |

## Support tiers

A device is **tested** only once the toolkit has run on it. **Expected to work (untested)** means the platform's
documentation says it should run, but we have not run it on that device. These are the same tiers as in the
[README](../../README.md#devices).

| Profile | Device | Kotlin libraries (Jetpack XR) | Godot plugin (OpenXR) |
|---|---|---|---|
| `xreal-aura` (`XrealAura`) | XREAL Aura, wired Android XR glasses | **Tested** | Expected to work (untested) |
| `galaxy-xr` (`GalaxyXr`) | Samsung Galaxy XR, Android XR headset | Expected to work (untested) | Expected to work (untested) |
| `meta-quest-3` (`MetaQuest3`) | Meta Quest 3 / 3S | Not available (inferred from the Jetpack XR docs, not tried) | Expected to work (untested) |
| `generic-android-xr` (`GenericAndroidXr`) | An Android XR device the model table does not know | Expected to work (untested) | Expected to work (untested) |
| `generic-openxr` (`GenericOpenXr`) | An OpenXR device the Godot plugin does not know; Pico 4 Ultra for now | Not available | Expected to work (untested) |

In code, "not available" is `SupportTier.NOT_SUPPORTED`. Android XR display glasses (projected from a phone) are not
supported by the spatial core and have no profile.

## The built-in profiles

The main values, with their sources. `BuiltInDeviceProfiles` has all of them, with references.

| | XREAL Aura | Galaxy XR | Meta Quest 3 | Generic Android XR | Generic OpenXR |
|---|---|---|---|---|---|
| Display | Optical see-through, additive (platform doc) | Video passthrough (platform doc) | Video passthrough (vendor) | Optical see-through (assumed: the most conservative) | Optical see-through (assumed) until the runtime says otherwise |
| Field of view | 70° diagonal (press; that it is diagonal is not confirmed); about 61° x 41° derived from it and the 16:10 panels (assumed) | 109° x 100° (press; Samsung's page not read) | 110° x 96° (vendor; Meta's US page gives 104° horizontally) | From the runtime | From the runtime |
| Per eye | 1920 x 1200, 120 Hz (press) | 3552 x 3840, 72 Hz by default (press; total pixels reported as 27 and as 29 million) | 2064 x 2208, 25 ppd (vendor; passthrough about 18 ppd) | | |
| Hands, controllers | Hands (measured); no controllers, but the glasses register as a gamepad (measured) | Hands (platform doc); controllers optional, eye tracking (press) | Hands, controllers (assumed) | | |
| View budget | 55° x 30° (assumed: only that the panels stay in view was checked) | 80° (assumed) | 80° (assumed) | 40° x 30° (assumed) | 40° x 30° (assumed) |
| Smallest target | 2.0° (assumed) | 1.5° (assumed) | 1.5° (assumed) | 2.0° (assumed) | 2.0° (assumed) |
| Other | Font scale 1.3, Full Space draws panels about 1.75x larger (measured); near reach left to the rule profile (grabbing at about 0.6 m worked, the limit was not measured) | | | | |

- **Pinch threshold.** No profile carries one: the toolkit's default pinch start is 20 mm (`PinchConfig`) on every
  device. A game on the XREAL Aura starts its pinch at 25 mm; that value is not yet confirmed on a device with the
  toolkit, so the default stays 20 mm until recorded data says otherwise. To try it, pass `PinchConfig(pinchM = 0.025f)`.
- **Generic Android XR**'s 40° budget scales the Aura's budget-to-view ratio (about 55/70) to 50°, the low end of
  the 50° to 70° that Android's documentation gives for wired XR glasses.
- **Generic OpenXR** and the other generic values take the most conservative value of the built-in profiles.
- Profile values are data: a minor release may change one, and the changelog says which value changed and from what
  source to what (for example from press to measured).

## Detection

On Android, `DeviceProfiles.detect(activity, session)` returns a `DetectedDevice`: the `profile`, how it was chosen
(`matchedBy`) and the `evidence`, one line each, to show in a diagnostics readout or log.

```kotlin
val detected = DeviceProfiles.detect(activity, session)   // session may be null; detect again once frames arrive
Log.i("Device", detected.summary() + "\n" + detected.evidence.joinToString("\n"))
val budgetDeg = detected.profile?.comfort?.viewBudgetHDeg?.value
```

The order:

1. **Override.** When `DeviceProfiles.override` is set, it is used (`OVERRIDE`). Use it in tests, demos and on a
   device the table gets wrong.
2. **Android XR?** Without the system feature `android.software.xr.api.spatial` there is no profile
   (`NOT_ANDROID_XR`); don't create an XR session.
3. **Model table.** `DeviceModelTable` maps `Build.MANUFACTURER` and `Build.MODEL` to a profile (`MODEL_TABLE`),
   otherwise `GenericAndroidXr`. The table gives the comfort values and gotchas. The strings an Aura and a Galaxy XR
   really report have not been recorded yet, so its rows match on the manufacturer only and are marked `ASSUMED`.
4. **Runtime.** What the Jetpack XR runtime reports replaces the profile's display kind and horizontal and vertical
   field of view, marked `MEASURED_RUNTIME`. On an unknown device this gives `GenericAndroidXr` with the runtime's
   display (`RUNTIME`).
5. **Evidence only.** SceneCore's spatial capabilities (such as `PASSTHROUGH_CONTROL`) and the runtime's hand and eye
   tracking support are listed in the evidence, not used to decide the display.
6. Otherwise `GenericAndroidXr` as it is (`FALLBACK`).

`DeviceProfiles.resolve(signals)` is the same decision as a pure function. Tests pass `DeviceSignals` built by hand,
or a `DeviceSignalSource` to `detect`.

### What the runtime reports

`AndroidDeviceSignals` reads these Jetpack XR APIs (runtime 1.0.0, ARCore for Jetpack XR 1.0.0, SceneCore 1.0.1).
**What they return on a real device has not been checked yet.**

| API | Gives | Notes |
|---|---|---|
| `XrDevice.getCurrentDevice(activity).getPreferredDisplayBlendMode()` | `DisplayBlendMode`: `ADDITIVE` is optical see-through, `ALPHA_BLEND` video passthrough | A class with three constants (`NO_DISPLAY`, `ADDITIVE`, `ALPHA_BLEND`), not an enum; there is no "unknown". `NO_DISPLAY` is ignored. `getCurrentDevice` throws `IllegalArgumentException` for an unsupported context |
| `XrDevice.isHandTrackingModeSupported`, `isEyeTrackingModeSupported` | Evidence | |
| `RenderViewpoint.mono(session).state.value.fieldOfView` | `FieldOfView` with `angleLeft`, `angleRight`, `angleUp`, `angleDown` | **Radians**; the sign convention is not documented, so the toolkit adds the edges' magnitudes. `left` and `right` throw without stereo rendering, so the mono viewpoint is read. Before its first update the state may hold the default `FieldOfView()`, pi/3 on every edge (120°), which is ignored |
| `session.scene.spatialCapabilities` | Evidence | |

## Godot

The Godot plugin keeps its device family (`XrDevice.Family`) and reads the display from the OpenXR blend mode. Its
device profiles use the same IDs and values as the Kotlin ones; until they are in the plugin, this page describes the
Kotlin libraries only.
