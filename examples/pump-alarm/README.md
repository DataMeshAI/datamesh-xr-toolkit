# Pump alarm (example)

A native Android XR app that shows **generated views**: UI descriptions, checked before they are shown for the device
it runs on and drawn by the toolkit's renderer (`toolkit-render`). The scene is synthetic: three identical pumps, A,
B and C, on low concrete pads, and pump B's outlet temperature is high. Pump B is outlined in the alarm colour, and one row
below the line of sight says so, with Details and Fill in record.

![Three pumps on concrete pads, pump B outlined in red, and one row below them: "Pump B temperature high: 86.4 °C", Details, Fill in record](../../docs/images/pump-alarm.png)

| View | Shows | Buttons |
|---|---|---|
| Overview (`pump-overview`) | Pump B's alarm and temperature, in one row below the line of sight | Details, Fill in record |
| Details (`pump-details`) | The temperature and its trend, beside pump B | Sensor location, Back |
| Sensor (`pump-sensor`) | Where the temperature sensor is (an approximate spot, outlined dashed) | Back |
| Record (`pump-record`) | The gauge reading | Submit (held to confirm), Add note, Back |
| Note (`pump-note`) | An observation, spoken | Done |

The industrial kit (the trend chart, the cutaway, the spoken and confirmed input fields) is not in the toolkit yet,
so those nodes show their fallbacks: a line of text or a "say" hint. A record therefore has no fields yet, and Submit
refuses an empty record. In Full Space each card is in a panel of its own at its slot's pose (`XrUiSpatialPanels`),
the row centred on the line of sight to the view's anchored entity, pump B, so it sits below the pump rather than over
it.

Nothing in it comes from a real plant: the data is generated, the pump model is generic and the names are "Pump A",
"Pump B" and "Pump C". The sensor's spot and the outlines only show roughly where things are.

## What it shows

- **Views as data.** The cards are the JSON files in [app/src/main/assets/views](app/src/main/assets/views), the
  same descriptions as the pump fixtures of [conformance/ui](../../conformance/README.md). An app could get them from
  a generator (an AI, a server) instead; they are checked the same way.
- **Checked before they are shown.** The host's default pre-display check (`XrUiPreDisplayCheck`: the
  [validator](../../docs/spec/validation.md), then the [geometry probe](../../docs/render.md#pre-display-checks)) runs
  for the `IndustrialGlasses` rule profile and the device profile detected at start (`DeviceProfiles.detect`; the
  Aura's profile off Android XR). A view that fails is not shown at all. On the glasses the cards' buttons are
  pressed with the system's pointer, which the probe reports as not probed.
- **The app owns actions and data.** `PumpActions` registers the navigation actions without a confirmation and
  `record.submit` as held to confirm; a description can make a confirmation stronger, never weaker. `PumpAudit` logs
  every action (industrial glasses allow consequential actions only with an audit store). `FakeDataSource` supplies
  each pump's temperature and trend as a pure function of the time; the overview's text takes the value through a
  `{data:pump-b.temp}` placeholder.
- **Anchors and highlights.** The overview and the details anchor to `entity:pump-b` with an outline, the sensor view
  to the sensor with a glow. The app puts its pumps' poses in a `FixedPoseLocator` and draws each anchored entity's
  highlight ([anchor to an entity](../../docs/entity-anchoring.md)), sized in angle so it stays visible a few metres
  away, in the alarm colour for a pump in alarm.
- **Voice.** The buttons' labels are their voice phrases (`host.voiceCommands`); turn on Listen and say "Details".
- **On a headset.** The three pumps, a CC0 model with PBR materials ([model](model/README.md)), stand at full size
  on low concrete pads on the floor 5 m ahead, with a label above each. They are placed once, in Full Space, from the first head
  pose ([device tracking](../../docs/android-xr-gotchas.md#no-head-pose-without-device-tracking) is turned on); the
  renderer places the cards from the same pose ([slot poses](../../docs/render.md#slot-poses)).
- **The theme follows the display.** Additive on optical see-through glasses, Passthrough (nearly opaque dark plates)
  on video see-through headsets and the emulator; the cards' panels take it too.
- **No empty main panel.** Until the cards have panels of their own, the main panel shows them, sized once per
  process. Then it is hidden ([gotcha](../../docs/android-xr-gotchas.md#dont-leave-an-empty-main-panel); the app is
  closed from the system's UI), and the status strip (Listen and the detected device) is a small panel of its own
  beside the cards, at their distance, its text a little smaller than theirs. Off Android XR the cards are drawn in
  the main panel.

## Build and run

The example needs `toolkit-render`, which is first released with toolkit 0.11.0. Until then, build it against a local
build of the toolkit, as CI does:

```bash
# In the repository root: publish the toolkit to the local Maven repository.
./gradlew publishToMavenLocal
# Then here:
cd examples/pump-alarm
version=$(grep '^VERSION_NAME=' ../../gradle.properties | cut -d= -f2)
./gradlew assembleDebug testDebugUnitTest -PxrToolkitVersion="$version" -PuseMavenLocal=true
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On a headset, allow hand and head tracking when asked: the pumps are placed from the head pose. On the Android XR
emulator, whose head pose is fixed and is not where its camera is, start it with an eye estimated in front of the main
panel instead:

```bash
adb shell am start -n com.example.pumpalarm/.MainActivity --ez eye_from_panel true
```

`--es view pump-details` (or `pump-sensor`, `pump-record`, `pump-note`) starts on another view.

## Tests

`./gradlew testDebugUnitTest` (on the JVM, no device):

| Test | What it checks |
|---|---|
| `ViewsValidationTest` | Every view under both built-in rule profiles and all five built-in device profiles, each with its expected result; the app's data and actions cover what the views name; the views equal the conformance fixtures |
| `FullCheckTest` | The default pre-display check passes every view on the Aura's profile; the full check (CI only): simulated hands press every button of every view once, as poke buttons |
| `PumpDataTest` | Pump B is in alarm and rising at every minute of eight hours; A and C run steadily; the data is a pure function of the time |
| `PumpActionsTest` | Navigation runs without a confirmation, Submit is held, an empty record is refused |
| `PumpLayoutTest` | The row on its pads from a head pose, within the Aura's view budget; every view's cards placed by the renderer below pump B, in the budget and clear of the keep-out; the status card under them; pump B's outline |
| `PumpModelTest` | The pump and the pad are binary glTF 2.0 files with textured PBR materials, the pump under 2 MB |
| `PumpAppTest` | The whole app off Android XR (Robolectric): the views pass the check and are drawn with the data, the buttons move between them, and a tap does not submit. Writes `pump-alarm*.png` to `app/build/screenshots` |

## Devices

Run on the Android XR emulator. On XREAL Aura glasses, Samsung Galaxy XR and other Android XR devices it is expected to
work, not yet tested ([support tiers](../../docs/spec/device-profiles.md#support-tiers)). What to look at on a device:
the detected profile (the "Device" line under the card, and the evidence in logcat under `PumpAlarm`), the card below
the line of sight with the centre of view clear, text that reads without effort at arm's length, and each button hit
once, without triggering its neighbour.
