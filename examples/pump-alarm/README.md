# Pump alarm (example)

A native Android XR app that shows **generated views**: UI descriptions, checked before they are shown for the device
it runs on and drawn by the toolkit's renderer (`toolkit-render`) with the industrial kit (`toolkit-kit-industrial`).
The scene is synthetic: three identical pumps, A, B and C, on low concrete pads, and pump B's outlet temperature is
high. Pump B is outlined in the alarm colour, and one row below the line of sight says so, with Details and Fill in
record. The whole flow runs: the alarm, then where the temperature sensor is (pump B cut open, the sensor highlighted
on it), then an inspection record, the reading and a note spoken and confirmed, submitted with a hold.

![Three pumps on concrete pads, pump B outlined in red, and one row below them: "Pump B temperature high: 86.4 °C", Details, Fill in record](../../docs/images/pump-alarm.png)

| View | Shows | Buttons |
|---|---|---|
| Overview (`pump-overview`) | Pump B's alarm and temperature, in one row below the line of sight | Details, Fill in record |
| Details (`pump-details`) | The temperature and its trend (`industrial.trend`: the last 30 minutes and the alarm line) | Sensor location, Back |
| Sensor (`pump-sensor`) | Pump B cut open (`industrial.cutaway`), the temperature sensor highlighted on it, and a compact card: "Temp sensor", "Shown on the pump; indicative" | Back |
| Record (`pump-record`) | The gauge reading, said and confirmed digit by digit (`industrial.numberConfirm`), tagged as a manual reading | Submit (held to confirm, "Submit record" beside it), Add note, Back |
| Note (`pump-note`) | An observation, dictated, read back and confirmed by "Done" (`industrial.voiceField`) | Save note |

The kit draws its nodes in place of their fallbacks; a host without it (the Godot plugin's renderer, an older app)
shows the fallbacks, a line of text or a "say" hint, and the views pass the checks either way. In Full Space each card
is in a panel of its own at its slot's pose (`XrUiSpatialPanels`), the row centred on the line of sight to the view's
anchored entity, pump B, so it sits below the pump rather than over it.

Nothing in it comes from a real plant: the data is generated, the pump model is generic and the names are "Pump A",
"Pump B" and "Pump C". The sensor's spot, the cutaway and the outlines only show roughly where things are: the cutaway
is illustrative and not to scale, and a reading is what the wearer read by hand, never a measurement.

## What it shows

- **Views as data.** The cards are the JSON files in [app/src/main/assets/views](app/src/main/assets/views), the
  same descriptions as the pump fixtures of [conformance/ui](../../conformance/README.md). An app could get them from
  a generator (an AI, a server) instead; they are checked the same way.
- **Checked before they are shown.** The host's pre-display check (`XrUiPreDisplayCheck`: the
  [validator](../../docs/spec/validation.md), then the [geometry probe](../../docs/render.md#pre-display-checks)) runs
  for the `IndustrialGlasses` rule profile and the device profile detected at start (`DeviceProfiles.detect`; the
  Aura's profile off Android XR). A view that fails is not shown at all. On the glasses the cards' buttons are
  pressed with the system's pointer, which the probe reports as not probed. The check is given the scene (the eye the
  cards are placed from and the locator's fixes of the pumps and the sensor), so the probe's rough
  [cover check](../../docs/render.md#the-cover-check) runs too: a card that may cover a pump (`probe.cover`) or a view
  without an anchor (`V-ANCHOR-001`) is logged as a warning, and the view is still shown. With the pumps 5 m ahead,
  as the example always places them, no view is reported.
- **The app owns actions and data.** `PumpActions` registers the navigation actions without a confirmation and
  `record.submit` as held to confirm, with the name "Submit record"; a description can make a confirmation stronger,
  never weaker. The name is the app's: it shows beside the held button and in every confirmation prompt ("Say
  "Confirm" to Submit record"), whatever the view labels the button, and industrial glasses refuse a view with a held
  button whose action has no name (`V-ACT-004`). Submit refuses a
  record with no confirmed field; a record submitted clears the fields and goes back to the overview, so the next
  record starts empty. Hands-free, Submit is confirmed in two steps: say "Submit", then "Confirm". `PumpAudit` logs
  every action with how it was confirmed (`confirmedWith`: a pointer or key hold, TalkBack or voice; industrial
  glasses allow consequential actions only with an audit store). A completed hold on Submit runs the action either
  way, so its line also says how it ended: `outcome=submitted` or `outcome=refused: empty record`. A refusal is also
  shown in the status strip, in the body text colour: "Not submitted: confirm a reading or a note first". `FakeDataSource` supplies each pump's temperature and
  its 30 minutes of points as a pure function of the time; the overview's text takes the value through a
  `{data:pump-b.temp}` placeholder.
- **The industrial kit** ([toolkit-kit-industrial](../../docs/kit-industrial.md)). `IndustrialKit` gets the trend's
  points (`MutableIndustrialTrendData`), the app's cutaway model (`PumpCutaways`) and the system's text-to-speech for
  read-backs. The cutaway is a model the app ships (`pump-cutaway.glb`, built by [the same script](model/README.md)):
  while the sensor view is shown the kit asks for it, and `PumpScene` swaps pump B's whole model for it in place;
  `IndustrialScene` highlights the sensor on it, dashed and captioned, since its spot is approximate. Where the kit
  highlights a part (the cutaway's focus), the app does not draw the anchor's own glow there too: one overlay per
  part. Dictation reaches the fields through `host.onUnmatchedSpeech`.
- **Anchors and highlights.** The overview and the details anchor to `entity:pump-b` with an outline, the sensor view
  to the sensor with a glow. The app puts its pumps' and the sensor's poses in a `FixedPoseLocator` and draws each
  anchored entity's highlight ([anchor to an entity](../../docs/entity-anchoring.md)), sized in angle so it stays
  visible a few metres away, in the alarm colour for a pump in alarm, on a panel with room for its caption
  (`xrHighlightPanel`). An outline's panel is shown only while its entity is highlighted: a panel takes the system's
  pointer even where it draws nothing ([gotcha](../../docs/android-xr-gotchas.md#an-empty-panel-still-takes-the-pointer)),
  and `PanelHitTest` checks that no outline, label, arrow or the status strip is nearer than a card along a ray through
  it, from the eye and from a hand.
- **The arrow toward pump B** (device check D6). Turn away from the pumps and a small arrow at the edge of view
  points back toward pump B: `EntityIndicator` on pump B's fix from the `FixedPoseLocator`, with the device's
  indicator half angles (`limits.directionalIndicatorConfig()`: 25 by 15 degrees on the XREAL Aura), drawn by
  `XrDirectionalArrow` on a small panel of its own, head-locked 1.3 m ahead at the view edge (`PumpArrow`), behind the cards' row so a card it overlaps still takes the pointer. It shows
  only while pump B is outside those half angles, hides again 1 degree inside them (the app sets the indicator's
  hysteresis to 1 degree rather than the default 3: pump B's centre is about 13 degrees below a level gaze, close to
  the Aura's 15, and with 3 the arrow would stay while pump B is plainly in view), and hides while pump B's fix is
  lost. It only shows roughly which way the pump is. The arrow is in
  the theme's alarm colour (`tone = HighlightTone.ALERT`), as pump B's outline is.
- **Switching views.** The host's view transition has the app's `InputArbiter`. The cards are pressed with the
  system's pointer, which claims nothing in the arbiter, so views swap at once and fade in; a press that began on the
  old view never reaches the new one. "Swap view in 2 s (test)", in the status strip, swaps between the overview and
  the details two seconds after it is pressed: for device check D5, pinch on a button and hold while the view changes.
- **Voice.** The buttons' labels are their voice phrases (`host.voiceCommands`); turn on Listen and say "Details".
  While a field is dictated it captures speech, so a remark with a button's label in it is dictated, not run.
  Listen is the wearer's choice, not the recogniser's moment-to-moment state: the platform recogniser hears one
  utterance at a time, and `ContinuousListening` ([voice](../../docs/voice.md#keeping-a-listen-switch-on)) starts it
  again after each one, so the switch stays on. It listens only while the app is in front. Listen is off at first
  launch (the microphone is opt-in); the wearer's choice is then kept across launches (`ListenChoice`, in shared
  preferences), and turned back off if the recording permission is refused or missing (`PumpListen`). The
  recogniser on the glasses plays a short sound at every start and stop, so after a silent attempt the gaps grow to
  10 s, doubling up to 30 s, and only a final result shortens them again (one quick attempt after a command). It does not listen while a read-back is
  spoken, and what it hears meanwhile is dropped (`ReadBackGate`): otherwise it hears the app's own voice.
- **On a headset.** The three pumps, a CC0 model with PBR materials ([model](model/README.md)), stand at full size
  on low concrete pads on the floor 5 m ahead, with a label just above each one's highlight (0.5 degrees clear of the frame and its glow, as seen from the eye), its text twice the profile's smallest text as seen from the eye (`PumpLayout.label`), low enough to be in view with the cards (hidden while that pump's cutaway shows, whose caption goes there). They are placed once, in Full Space, from the head
  pose once it has been tracked for several frames in a row (`XrUiHeadLatch`; [device
  tracking](../../docs/android-xr-gotchas.md#no-head-pose-without-device-tracking) is turned on), and stay there; the
  renderer places the cards from the same pose ([slot poses](../../docs/render.md#slot-poses)). When the wearer
  changes posture (sits down, stands up or steps aside: 0.25 m for 2 s; looking around does not count) the cards and
  the status strip are placed again from the live eye, about the same pumps, fading in ([when the wearer moves
  on](../../docs/render.md#when-the-wearer-moves-on)); never during a hold or a view swap. Once a second, while the
  wearer faces the cards, `PumpCoverWatch` checks them against the pumps from where the eye is and logs a `COVER:`
  warning when a card starts to cover one, and a line when none does any more (a rough check).
- **The theme follows the display.** Additive on optical see-through glasses, Passthrough (nearly opaque dark plates)
  on video see-through headsets and the emulator; the cards' panels take it too.
- **No empty main panel.** Until the cards have panels of their own, the main panel shows them, sized once per
  process. Then it is hidden ([gotcha](../../docs/android-xr-gotchas.md#dont-leave-an-empty-main-panel); the app is
  closed from the system's UI), and the status strip (Listen and the detected device) is a small panel of its own
  beside the cards, at their distance, its text a little smaller than theirs. Off Android XR the cards are drawn in
  the main panel.

## Build and run

The example needs `toolkit-render` and `toolkit-kit-industrial` from Maven Central (`xrToolkitVersion` in
`gradle.properties`), at toolkit 0.13.0 or later: it registers the name of its held action (`XrAction(id,
consequence, name) { }`, since 0.12.1) and gives its pre-display check the scene (`XrUiProbeScene`, since 0.13.0).
CI builds it against a local build of the toolkit instead:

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
emulator, whose head pose is not where its camera is, start it with an eye estimated in front of the main panel
instead:

```bash
adb shell am start -n com.example.pumpalarm/.MainActivity --ez eye_from_panel true
```

The emulator's head pose does turn with its view, so the arrow toward pump B can be checked there: turn the view
away from the pumps with the emulator's own view controls (or the head rotation input event of its gRPC API,
`xr_head_rotation_event`), and back.

`--es view pump-details` (or `pump-sensor`, `pump-record`, `pump-note`) starts on another view.

The emulator's microphone hears nothing useful, so a **debug build** also takes speech typed in with adb, through the
same path as heard speech (a release build has none of this; `PumpKitTest` checks it):

```bash
adb shell "am broadcast -a com.example.pumpalarm.SAY --es text 'Sensor location'"
adb shell "am broadcast -a com.example.pumpalarm.SAY --es text 'eight six point four'"   # then 'Correct', three times
```

To try the Listen switch on the emulator, make the typed speech stand in for the recogniser, one utterance per start
as on a device: the switch appears, typed text is heard only while listening, and logcat logs `debug speech: start`
for each restart.

```bash
adb shell am broadcast -a com.example.pumpalarm.ONE_SHOT_SPEECH
```

A debug build also has adb hooks for device checks (`DebugHooks`; a release build has none):

```bash
adb shell am broadcast -a com.example.pumpalarm.SWAP_LATER                              # "Swap view in 2 s (test)" (D5)
adb shell am broadcast -a com.example.pumpalarm.RULE_PROFILE --es profile ImmersiveVR   # or IndustrialGlasses (D9)
adb shell am broadcast -a com.example.pumpalarm.RULE_PROFILE                            # switch to the other one
```

The rule profile switch makes new layout limits and a new host, so the current view is checked and shown again
under that profile; the status strip says which profile was switched to until the next message, and logcat logs it
under `PumpAlarm`. `XrUiSpatialPanels` draws each card with the current host, so the new view's kit nodes show
with the new host.

On the emulator the buttons are pressed with its pointer (`adb emu event mouse <x> <y> 0 1`, then `0 0` to let go; a
hold is the two a second apart).

## Tests

`./gradlew testDebugUnitTest` (on the JVM, no device):

| Test | What it checks |
|---|---|
| `ViewsValidationTest` | Every view under both built-in rule profiles and all five built-in device profiles, with the industrial kit and without it (the fallbacks), each with its expected result; the app's data and actions cover what the views name; the views equal the conformance fixtures |
| `FullCheckTest` | The default pre-display check passes every view on the Aura's profile; the app's check with its scene (the eye and the locator's fixes) reports no cover at 5 m, and logs a rough `probe.cover` warning in a made-up layout 3 m ahead; the full check (CI only): simulated hands press every button of every view once, as poke buttons |
| `PumpDataTest` | Pump B is in alarm and rising at every minute of eight hours; A and C run steadily; the data is a pure function of the time |
| `PumpActionsTest` | Navigation runs without a confirmation, Submit is held, an empty record is refused |
| `PumpKitTest` | The app with the kit on the JVM: every view shown; one highlight on the sensor (the cutaway's focus, dashed), the anchor's glow skipped there; pump B's cutaway shown with the sensor view only; a note dictated and confirmed, a reading confirmed digit by digit, and the record submitted only at the second step; an empty record refused; typed speech and the other adb hooks in debug builds only; the rule profile hook |
| `PumpArrowTest` | The arrow toward pump B with the Aura's limits: the head turned away and back shows it outside the Aura's 25 degrees (not the default 30), on the side pump B is and pointing toward it, with 1 degree of hysteresis on the way back; hidden on a level-head return, with pump B 13.2 degrees down; looking up points it down; a lost fix hides it and resets it; its panel head-locked at the view edge. Allocations per frame: 248 B while it turns (the indicator's state and the pose; budget plus 10 %), none with the fix lost (the test JVM runs with `-XX:-DoEscapeAnalysis`) |
| `PumpLayoutTest` | The row on its pads from a head pose, within the Aura's view budget; every view's cards placed by the renderer below pump B, in the budget and clear of the keep-out; the status card under them; pump B's outline; the toolkit's rough cover check (`XrUiPlacement.covers`) finds no card over a pump at 5 m, and reports the overview's row over pump B in a made-up layout 3 m ahead (the cards are placed once from the head pose taken, so a wearer that near when it is taken would see it); seen from a live eye 0.3 m lower than the one they were placed from, the check reports the row over pump B, and placed again from that eye it is clear; each label is above its pump's highlight as drawn, projected along the lines of sight |
| `PumpModelTest` | The pump, its cutaway and the pad are binary glTF 2.0 files with textured PBR materials, the pump under 2 MB and the cutaway under 3 MB |
| `PumpAppTest` | The whole app off Android XR (Robolectric): the views pass the check and are drawn with the data and the kit's nodes, the buttons move between them, a tap does not submit, and a held Submit of an empty record is refused; the debug hooks swap the view and switch the rule profile, the kit's trend still drawn. Writes `pump-alarm*.png` to `app/build/screenshots` |

## Devices

Run on the Android XR emulator: the alarm, the arrow toward pump B with the view turned away, the sensor view with pump B's cutaway and the sensor highlighted, and a
record dictated and submitted with a hold. On XREAL Aura glasses, Samsung Galaxy XR and other Android XR devices it is
expected to work, not yet tested ([support tiers](../../docs/spec/device-profiles.md#support-tiers)). What to look at on
a device: the detected profile (the "Device" line under the card, and the evidence in logcat under `PumpAlarm`), the
card below the line of sight with the centre of view clear, text and the trend that read without effort at arm's
length, each button hit once without triggering its neighbour, nothing fired on the new view when it comes while you
pinch ("Swap view in 2 s (test)"), the arrow at the edge of view pointing back to pump B when you turn away, gone
when pump B is back in view (D6), and the read-backs and the held Submit of a spoken record.
