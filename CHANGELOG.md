# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the project uses [Semantic Versioning](https://semver.org/).
Before 1.0, minor versions may contain breaking API changes.

## [Unreleased]

### Added

- **Render**: an opt-in log of the system pointer's events on `XrUiSpatialPanels`' card panels, for finding out on a
  device where a pinch went. Turn it on with `adb shell setprop log.tag.XrToolkitPointer DEBUG` before starting the
  app. Each card panel then logs the pointer entering and leaving it, and every press, release and cancel, with
  whether its view took it. It is off by default and adds nothing to the view tree while off
  ([render](docs/render.md#slot-poses)).

- **Voice**: `ContinuousListening` keeps a `SpeechEngine` listening while a Listen switch is on
  ([voice](docs/voice.md#keeping-a-listen-switch-on)). `SystemSpeechEngine` hears one utterance per `start()`, so a
  switch bound to `SpeechState.LISTENING` turned itself off after every phrase. Bind the switch to `on` instead. While
  it is on, `run()` restarts the engine after each result, after nothing was heard and after a timeout. Errors back off
  (`ContinuousListeningConfig`: 1 s doubling to 15 s). After several silent attempts in a row the gap grows (5 s
  doubling to 15 s, reset by a final result; a partial alone, which noise gives, does not), since many recognition
  services play a sound at every start and stop. With `speaking` (for example `SystemTextToSpeech.speaking`) it does
  not listen while the app speaks, stops an attempt a read-back interrupts and listens again `afterSpeechMs` (500 ms)
  after. A missing recording permission turns it off (`stoppedBy`), and `pause()` / `resume()` follow the activity. It also adds `ListeningStatus`. Tested on the JVM with a fake engine and
  on the emulator with typed speech; expected to work, not yet tested on a device.

- **Render**: `rememberXrUiDriftingHead` and `XrUiHeadDrift`, an opt-in that places the cards again from the live
  head when the wearer changes posture: the neck (an approximate point below and behind the eye, so turning the head
  does not count) more than 0.25 m from where it was when the cards were placed, for 2 s (`XrUiHeadDriftConfig`,
  starting values). Looking around never moves the cards. Only the cards move; the view is submitted again, so the
  cards fade in through the view transition, and it never starts during a hold, an armed confirmation or a transition
  ([when the wearer moves on](docs/render.md#when-the-wearer-moves-on)). `XrUiPlacement.covers(entities, config,
  eyePosition)` runs the cover check from another eye position, such as the live head's. Tested on the JVM; an
  earlier version with a heading limit re-placed the cards on ordinary head turns on an XREAL Aura, this one is not yet
  tested on a device.
- **Render**: each card's panel in Full Space (`XrUiSpatialPanels`) has a hit margin, `XrUiHost.cardHitMarginDeg`
  (0.75 degrees by default, kept under half the gap to a neighbouring card), drawn empty, so a pointer ray that slips
  just past a card's edge stays on the card's panel instead of reaching a panel behind it. A press that goes down on
  the card's panel but on no control counts as a press on a button only when exactly one button is within
  `pressSlopDeg`, the nearest by a clear gap; a hold still needs its whole hold, and keys, TalkBack and voice are
  unchanged ([a press that slips](docs/render.md#a-press-that-slips)). On the pump example's overview, of 2240 rays
  slipping up to 1 degree past the card's edge, 22 now reach pump B's outline (140 without the margin). Not ported to
  the Godot plugin. Tested with Robolectric; expected to work, not yet tested on a device.
- **Core**: `FourFingerPalmUpRecognizer`, opt-in: index to little roughly extended and together, the palm facing up,
  the fingers pointing forward with the hand out in front, either hand, the thumb not checked. Lenient thresholds set
  from an XREAL Aura's hand tracking (a finger held out reads 0.97 to 1.00 straight, a curled one 0.45 to 0.72). It
  starts after 200 ms, ends 300 ms after the pose is lost, never starts during a pinch or while told it is blocked, and
  never in the palm-up menu's pose (the menu's recognizer can fire in some of its poses: see
  [four fingers forward, palm up](docs/commands.md#four-fingers-forward-palm-up)). Allocates nothing per frame. Meant as
  a hands-free "Hold to talk". Not ported to the Godot plugin. Tested on the JVM with synthetic hands; expected to
  work, not yet tested on a device.
- **Pump example**: four fingers forward, palm up, holds "Hold to talk" too, and the status strip shows a
  "Listening…" chip while the recognizer listens.
- **Voice**: `CommandMatcher.keywords` (and `keywordsByLabel`): app-declared whole-word keywords; a text that contains
  a command's keyword names it when no other enabled command of the view has a keyword in the text ("billion record",
  heard on an XREAL Aura for "fill in record", names "Fill in record" with the keyword "record"; "billion" alone names
  nothing). No fuzzy matching; commands that need a confirmation keep it
  ([matching](docs/voice.md#matching-text-to-commands)). Tested on the JVM with the recorded alternatives.
- **Pump example**: voice keywords (`PumpVoice.Keywords`): "record" for Fill in record, "sensor" and "location" for
  Sensor location, "note" for Add note, "save" for Save note; Submit has none.
- **UI**: `xrHighlightGlb`, `XrHighlightModels`, `xrHighlightCaptions` and `XrHighlightCaptionContent`: a highlight's
  line drawn as a glTF model, written at run time (flat, unlit bands along the frame; a glow's two faint bands under
  it; dashes for an approximate fix), and its captions on small panels of their own
  ([an outline behind the cards](docs/entity-anchoring.md#an-outline-behind-the-cards)). A panel takes the system's
  pointer wherever it is, drawn or not: on an XREAL Aura the pointer went from a card to pump B's outline panel behind
  it while the ray stayed still on the card. A model takes no pointer: on the Aura, a ray crossing a glTF bar in front
  of a card stayed on the card. The industrial kit's highlights are drawn this way (`IndustrialHighlightDraw.captions`).
  `XrHighlightModels` writes each model to the app's cache and loads it through the public `GltfModel.create(session,
  Uri)`, falling back to the restricted load from bytes (SceneCore 1.0.1) if that fails; which route worked is logged.
  Not ported to the Godot plugin. Tested on the JVM; the look of the new outline and the load from a file are not yet
  tested on a device.
- **Pump example**: each outline is a glTF model that follows the view's style, the fix and the alarm colour, with all
  four sides drawn; only the sensor's "Approximate position" caption is a panel. Of 1224 rays through the overview
  card, none meets anything of the outline that takes the pointer (270 met the outline's panel before).
- **Voice**: `CommandMatcher.prefixMatching` (and `CommandMatcher.forGlasses()`, which turns it on): an utterance
  that starts with a command's leading words names it ("fill", "fill in ..." or "fill in records" for "Fill in
  record"), whole words, plurals taken for their singular, at least the first word and three letters, and only when
  the prefix names one command of the view ([matching](docs/voice.md#matching-text-to-commands)). Off by default; the
  exact and contains rules still come first, and commands that need a confirmation keep it. Tested on the JVM.
- **Pump example**: voice matches by leading words (`CommandMatcher.forGlasses()`); speech that names no command is
  logged with every alternative the recogniser returned, and the status strip says "Didn't catch that".
- **Voice**: `PushToTalk`: the recognizer listens only while a button is held (`press()` / `release()`, with a short
  grace for the last words), or for one utterance (`tapToTalk()`, for a key or TalkBack), and never restarts by
  itself: one pair of start and stop sounds per utterance, only when the user means to speak. On Android XR the
  platform recognizer is one-shot and its service plays a sound at every start and stop, so push to talk is the
  recommended way there ([push to talk or keep listening](docs/voice.md#push-to-talk-or-keep-listening)). It waits
  for the app's read-backs (`speaking`) and stops on a missing permission (`stoppedBy`). Tested on the JVM; expected
  to work, not yet tested on a device.
- **Voice**: `SystemTextToSpeech.speaking`, and `ReadBackGate`, which drops the results a recogniser hears while the
  app speaks ([while the app speaks](docs/voice.md#keeping-a-listen-switch-on)).
- **Core**: `HeadTrackingSource` and `HandSource.isHeadTracked()`. `ArCoreHandSource` keeps the last head pose while
  device tracking is lost, and now says so: it was passed on as if current. (`HandsFrame` keeps its released shape.)

### Changed

- **Build**: `scripts/check-api-additive.py`, run in CI, fails when a signature of the last release's `api/` dumps is
  gone, which `apiCheck` cannot see once the dumps are regenerated: a property added to a released data class, a
  default parameter added to a released function, a removed or renamed member. Meant removals are listed in
  `scripts/api-removals-allowed.txt`.
- **Render**: `XrUiHeadLatch` takes the head from several tracked frames in a row (`offer(frame, headTracked, fullSpace)`,
  `XrUiHeadLatchConfig`: 5 frames, then the latest plausible head after 3 s, with `timedOut`), and never a pose at the
  origin of ActivitySpace or with values that are not finite ([slot poses](docs/render.md#slot-poses)).
  `offer(head, fullSpace)` still takes the first plausible pose.

### Fixed

- **Pump example**: on an XREAL Aura the overview's card row could sit over pump B after a while. The row was placed
  from the head pose taken at launch, where it cleared the pumps, but the wearer's eye was later about 0.3 m lower, and
  the pre-display cover check looked only from the eye the row was placed from (and the first check, at launch, had no
  scene at all). The head is now taken from tracked frames (`XrUiHeadLatch`); the pumps stay where they are, the cards
  and the status strip are placed again from the live eye when the wearer moves on (`rememberXrUiDriftingHead`); the
  view is checked again once the pumps are placed; and a watch logs a warning once a second while a card may cover a
  pump as seen from the live eye, logging only a change, while the wearer faces the cards. Tested on the JVM; expected
  to work, not yet tested on a device.
- **Pump example**: on an XREAL Aura some pinches meant for the overview's buttons landed on pump B's outline
  panel, logged as not taken: a ray that slips just past the card's edge goes on into the outline's panel 5 m away,
  and a panel takes the pointer wherever it is, drawn or not. The outline's panel was sized for a glow's halo whatever
  the view drew; it is now sized for the style the view asks for (an outline has no halo) and resized when the style
  changes. `PanelHitTest` casts rays that slip up to 1 degree past each card's edges from several origins: on the
  overview 140 of 2240 land on the outline, against 198 before. The rest is left to a hit margin on the card panels.
  Tested on the JVM; expected to work, not yet tested on a device.
- **Pump example**: a pump's temperature label sat on its outline's top edge, over the red frame of a pump in alarm.
  It now sits above the highlight as drawn, 0.5 degrees clear of it as seen from the eye.
- **Pump example**: "Hold to talk" on the status strip replaces the Listen switch (`PushToTalk`): the recognizer
  listens while it is held, and the spoken note is dictated the same way. TalkBack's double tap on it listens for one
  utterance.
- **Pump example**: with Listen on, the glasses beeped every few seconds: the platform recognizer on an XREAL Aura
  plays a sound at the start and the end of every attempt, and the app's own read-backs kept restarting it. Voice is
  now push to talk ("Hold to talk", above), which does not listen while a read-back is spoken and drops what it hears
  meanwhile. Tested on the JVM; expected to work, not yet tested on a device.
- **Render, Godot plugin, core**: a hold to confirm or a tap could be cancelled by the small slip of the ray as a
  pinch closes. On an XREAL Aura one hold through the system pointer lasted 1.2 s but was cancelled because the
  pointer moved about 29 px between press and release, and one tap of 35 slipped off its button. A press that went down
  on a button now counts as on it while the pointer stays within the button's bounds plus a margin, an angle seen from
  the eye: `XrUiHost.pressSlopDeg` for the Compose cards' taps and holds, and `XrFarPointer.PressSlopDeg` in the Godot
  plugin, 1 degree by default (a starting value to tune on a device, not a precision figure). Beyond the margin the
  press still cancels until it is lifted. Only the button the press started on is ever tapped or held, a short press
  still runs nothing, a drag that a list takes is still not a press, and the arm delay and the view transition are
  unchanged ([a press that slips](docs/render.md#a-press-that-slips)). The Compose hold no longer cancels at the touch
  slop within the button. The core's `FarPointer` gains `pressSlopDeg`, 0 by default, so its behaviour and the
  existing conformance cases are unchanged; four `far-pointer-slip` cases cover the margin in both implementations.
  Tested with Robolectric, `dotnet test` and Godot headless; expected to work, not yet tested on a device.
- **Pump example**: pinches on the overview card's buttons could do nothing on an XREAL Aura. The system's pointer
  takes any enabled panel, drawn or not. The pointer log on the Aura showed the pointer entering the empty outline
  panels of pumps that were not highlighted, and the transparent edge of pump B's outline panel right beside the card.
  That those panels took the missed pinches is likely, not confirmed. The fixes:
  - an outline's panel is now shown only while its pump is highlighted;
  - the head-locked arrow toward pump B moves to 1.3 m, behind the cards' row;
  - the new `PanelHitTest` casts rays from the eye and from a hand through every card of every view. It checks that
    no outline, label, arrow, kit highlight or the status strip is nearer than the card, at the 5 m layout and at
    nearer ones.
  - In debug builds the example also logs the pointer on its own panels (`DebugPointerLog`).
- **Pump example**: the pumps' labels were too small to read on the Aura and sat above the top of the view while the
  wearer looked at the card. They are now sized by angle: their text is twice the profile's smallest text as seen
  from the eye (about 1 degree on the Aura). They sit on the top edge of each pump's outline frame, about 2 degrees
  lower than before, and are checked to fit in the view budget together with the cards. Pump B's label is hidden
  while its cutaway shows, since the cutaway's caption goes there.
- **Docs**: a new gotcha, [an empty panel still takes the pointer](docs/android-xr-gotchas.md#an-empty-panel-still-takes-the-pointer).
  No SceneCore or Compose for XR API makes a panel ignore the pointer. [Entity anchoring](docs/entity-anchoring.md)
  now says to disable a highlight's panel while it has nothing to draw, as the industrial kit's `IndustrialScene`
  does (now tested).
- **Pump example**: a completed hold on Submit for an empty record was written to the audit log like a submit.
  The line now ends with `outcome=refused: empty record` (or `outcome=submitted`). The refusal shows in the status
  strip in the body text colour, on up to two lines: "Not submitted: confirm a reading or a note first".
- **Starter template and sample**: the Listen switch turned itself off after every phrase, because it showed the
  recognizer's state (`SpeechState.LISTENING`) and the platform recognizer hears one utterance per start. The starter
  (`AppTalk.kt`, tested in `TalkTest`) and the sample's Voice and Own controls tabs now have a "Hold to talk" button
  (`PushToTalk`) instead: the recognizer listens while it is held and stops a moment after it is let go, one start and
  stop per utterance, and TalkBack's double tap listens for one utterance. The first press asks for the recording
  permission. The [K2 tutorial](docs/tutorials/k2-voice-commands.md) and the skill follow. The starter on `main` now
  needs the toolkit built from the same commit until the next release. The maintenance examples are kept as
  generated. Tested with Robolectric; expected to work, not yet tested on a device.

## [0.14.0] - 2027-01-01

The game kit. New: the optional module `toolkit-kit-game` (on `toolkit-core` only) with the stick logic for games
flown with bare hands: each axis's own travel, dead zone, cross cone and expo (`AxisShape`, `StickShaping`), and
two-hand "mode 2" flight sticks on `PinchDragStick` (`FlightSticks`, preset `Mode2Hands`) that allocate nothing per
frame. The preset's values are starting points to tune on a device. The shared conformance subject `flight-sticks`
holds Kotlin and C# to the same results. No breaking changes: this release only adds API. Tested in the JVM and .NET
tests and in Godot headless on simulated hands; expected to work on devices, not yet tested on one.

Godot plugin 0.9.0 is released alongside (the **Godot plugin** entries below): the same stick logic in C# and the
node `XrFlightSticks`, and more of the game kit: `XrConsole`, `XrGameCues`, `XrFeedback` and `XrRadialMenu`. Also
new: `XrSession` to set up the XR session, `XrText.MissingGlyphs` with the debug-only `XrDeviceCheck`, and timed
messages in `XrMessageBar`.

### Added

- **Game kit**: a new optional module, `toolkit-kit-game` (`com.datamesh.xr:toolkit-kit-game`, package
  `com.datamesh.xr.toolkit.kit.game`, on `toolkit-core` only), with the stick logic for games flown with bare hands
  ([toolkit-kit-game](docs/kit-game.md)):
  - `AxisShape` gives each stick axis its own travel, dead zone, cross cone and expo.
  - `StickShaping` shapes a stick's drag per axis (`shape`) or by its length in the horizontal plane, keeping the
    direction (`radial`). The forms that write into a caller's array (`shapeInto`, `radialInto`, `axis`) allocate
    nothing, and the budget test holds them at 0 B a frame.
  - `FlightSticks` gives two-hand "mode 2" flight sticks that behave as two `PinchDragStick`s, to the bit: throttle
    and yaw on the left, pitch and roll on the right, 0 at once while a hand is lost. It reports `FlightAxes` and is
    tuned by `FlightSticksConfig`. `FlightSticks.updateInto` writes the axes into a caller's array and allocates
    nothing (0 B a frame in the budget test); `update` allocates only its result.
  - The preset `FlightSticks.Mode2Hands`: yaw 7 cm, 15 mm, cone 0.45, expo 0.5; throttle 6 cm, 8 mm, cone 0.3; the
    right hand radial, 6 cm, 8 mm; smoothing 3 and 6 Hz. These are starting points to tune on a device.
  - Tested in the JVM tests; expected to work on devices, not yet tested on one.
- **Godot plugin**: the same game kit in C# (`DataMesh.Xr.Kit.Game`):
  - `AxisShape`, `StickShaping`, `FlightSticks`, `FlightSticksConfig` and `FlightAxes` in the core. They allocate
    nothing per frame (`AllocationTest`).
  - The node `XrFlightSticks` (`Kit/Game/`) on two `XrPinchStick`s, with the `Mode2Hands` defaults and an optional
    `RightFrame` (for example a map's direction). See
    [flight sticks](docs/godot-game.md#flight-sticks-game-kit).
  - `XrPinchStick.TrackedNow` (tracked on this frame, no grace) and `XrPinchStick.Frame`, for shaping its offset
    yourself.
  - Tested headless on simulated hands (`test_flight_sticks`); expected to work on devices, not yet tested on one.
- **Godot plugin**: more of the game kit (`Kit/Game/`,
  [console, cues, feedback and radial menu](docs/godot-game.md#console-cues-feedback-and-radial-menu-game-kit)):
  - `XrConsole`, an `XrButtonGroup` whose slots change role. A slot with a new role, or shown again, stays hidden
    for `SwapArmMs` (2 s), and a press or hold in progress is dropped. Slots that must be held are plain `XrButton3D`s with `Hold`.
    `Ran(role)` reports a slot that ran; the console runs no registered actions.
  - `XrGameCues`: multi-note cues synthesised at run time (`XrToneCue`; the presets `Start`, `Gate`, `Finish` and
    `Record`; `Tones`).
  - `XrFeedback` and `XrFeedbackTarget`: XR controllers vibrate, ordinary gamepads vibrate with
    `Input.StartJoyVibration` (not a headset registered as a gamepad), and a bare hand hears the cue where it is.
  - `XrRadialMenu` and `RadialEntry`, moved from the godot-arcade example. It still refuses unregistered actions and
    `CONFIRM` or `HOLD` ones. The example now uses the kit's menu and `XrFeedback`.
  - Tested headless (`test_console`, `test_game_kit`); expected to work on devices, not yet tested on one.
- **Godot plugin**: `XrSession` sets up the XR session ([session set-up](docs/godot.md#session-set-up)):
  - `XrSession.Start(viewport, XrSessionOptions)` enters XR when an OpenXR runtime runs. It picks the `AlphaBlend`
    blend mode, else `Additive`, with a transparent background, asks for the hand-tracking permission on Android, and
    can set the render scale.
  - `XrSession.Paused` and `Resumed` are raised once per change when the session loses or regains the focus, stops,
    or the app goes to the background or comes back.
  - The godot-arcade example uses it: it now supports additive glasses, and it pauses its scene tree.
  - Tested headless (`test_session`); expected to work on devices, not yet tested on one.
- **Godot plugin**: `XrText.MissingGlyphs` returns the characters a font cannot draw, for one text or for every
  translated message of a list of locales. The debug-only node `XrDeviceCheck` runs it on a device from an adb key
  and changes the render scale with two others. It is compiled only into debug builds, and
  `godot/tests/check-release-build.sh` (run by `run.sh`) checks that a release build does not contain it. Tested
  headless (`test_text`); the fonts on each device are not yet checked.
- **Godot plugin**: `XrMessageBar.Post(id, text, priority, durationMs)` removes the message after its time, so the
  next one shows again; posting it again starts the time over. The three-argument `Post` is unchanged.
- **Conformance**: the subject `flight-sticks`, with 15 cases that Kotlin writes and both runners pass. The cases
  cover slanted pushes, drift, sideways pushes, letting go, tracking losses, and the right hand radial, per axis and
  in a turned frame. `ArchitectureTest` now tells the kits' packages apart (`kit.industrial`, `kit.game`).
- **Device profiles**: a note for the XREAL Aura's pinch threshold. The toolkit keeps its 20 mm default. A game on
  the Aura starts at 25 mm, which is not yet confirmed on a device with the toolkit. No profile field was added
  ([device profiles](docs/spec/device-profiles.md#the-built-in-profiles)).

### Fixed

- **Tests**: `IndustrialShotTest` no longer fails now and then with `CalledFromWrongThreadException`. Under the
  compose test rule, a host's submit coroutine does not hop back to the main thread after preparing a view on its
  worker. It carried on on a `Dispatchers.Default` thread, and the frame that set off recomposed and laid out views
  there. The compose-rule tests that show a host (the kit's screenshot and size tests and six of toolkit-render's)
  now use a test host that prepares views on the test's thread (`rememberTestHost`); the screenshots are unchanged.
  `ResumeThreadTest` checks that thread, and that an app's composition (main-dispatched) carries on on the main thread
  with the default worker. The library is unchanged: the host swaps views in on its scope's dispatcher, as documented.
- **Tests**: `CardViewHostTest` no longer fails now and then on a busy machine. After the rule profile changed, it
  checked for the new host's view right after the UI was idle, but the host prepares a view off the main thread,
  which idle does not wait for. It now waits for the view, up to 5 s.
- **Tests**: the Godot plugin's zero-allocation checks for `InputArbiter`, `InputModalityTracker` and the
  `HandJointMap` lookups no longer fail now and then on CI. `InputArbiterTest` once read 7800 B where it allocates
  nothing. Each check warmed up with a single call and counted one long window while other tests ran alongside, so
  a one-off on the test thread (most likely the runtime compiling the loop or a method it calls) landed in the
  count. They now run in the allocation collection, warm up every path first, and report the median of 21 passes,
  like `AllocationTest`. The budget is still 0: an allocation in every step is in every pass, and `FrameFor`
  copying the frame on each call still fails the check (72 B per step).

## [0.13.0] - 2026-12-31

Actions run only through the registry, and a rough cover check. **Breaking** (see Changed): app code can no longer run
an action itself, which skipped its registered consequence and confirmation. When upgrading, run a `NONE` action
through `XrActionRegistry.toCommand` and put `CONFIRM` and `HOLD` actions in a view the host shows. Also see Security:
a completed hold runs only a button of the view the host shows. New: given the head pose and the entities' fixes, the
geometry probe warns when a card may cover an entity (`probe.cover`), and the rule `V-ANCHOR-001` reminds a view
without an anchor that the scene has entities; both are warnings, and the check is conservative and approximate, with
no precision claims. The agent skill carries the practices of the last releases, and `scripts/check-action-calls.py`
checks the repository. Tested on the emulator and in the JVM, .NET and Godot headless tests; expected to work on
devices, not yet tested on one.

Godot plugin 0.8.0 is released alongside (the **Godot plugin** entries below), with the same breaking change in C#:
`XrAction.OnInvoke`, the `XrActionCall` constructor and the host state's `Tap`, `Held`, `SetToggle`, `ConfirmPending`
and `AccessibilityActions` are internal. When upgrading, run a `None` action through `registry.ToCommand(id, label)`
and put `Confirm` and `Hold` actions in a view. Also new: the same cover check and `V-ANCHOR-001`.

### Security

- **Render**, **Godot plugin**: a completed hold runs only a button of the view the host shows. Before, only the
  action's registration was checked, so in C# any button passed to the then public `Held` ran its action, also one
  from an earlier view or from a description the app parsed itself.

### Changed

- **Breaking:** **Render**: `XrAction.onInvoke` is internal. App code could read it and run an action itself, which
  skips the registered consequence and its confirmation. An action now runs only through the registry: from a view the
  host shows, or `XrActionRegistry.toCommand` for a `NONE` action. Migration: use `toCommand` for `NONE` actions, and
  put `CONFIRM` and `HOLD` actions in a view. The `onInvoke` argument of `XrAction(...)` is unchanged. Speech stays
  an input: `host.onUnmatchedSpeech` confirms a button only after its phrase armed it.
- **Breaking:** **Godot plugin**: the same in C#. `XrAction.OnInvoke` is internal. `XrActionCall` is a sealed class
  with an internal constructor and get-only properties instead of a positional record, so a call can no longer be
  made, or copied with `with`, with another `ConfirmedBy` or `ConfirmedWith`. In `XrUiHostState`, `Tap`, `Held`,
  `SetToggle`, `ConfirmPending` and `AccessibilityActions` are internal, and so is `XrUiHost.AccessibilityActions`.
  The host's own controls and screen-reader nodes still use them. Equality still compares the values. Migration: run a
  `None` action through `registry.ToCommand(id, label)`, and put `Confirm` and `Hold` actions in a view. In a Godot
  game the add-on compiles into the game's own assembly, where `internal` does not stop app code, so for Godot this is a
  rule that the compiler does not check (see docs/godot.md, "Only the toolkit runs an action").
- **Skill**: the agent skill (`skills/datamesh-xr-toolkit`) carries the practices of the last releases. New hard
  rules: UI never covers the equipment or targets it refers to (anchor every generated view to its entity; in a row
  of similar assets a compact `below` card, not a `beside-anchor` one); every consequential action has a short
  registered name, which is what the wearer confirms (`V-ACT-004`); actions run only through the host and
  `XrActionRegistry`, never by calling a handler, so a radial menu or shortcut takes only `NONE` actions. Sharpened:
  no sky, fog, floor or full-view background with passthrough or see-through; adb receivers and test buttons are
  debug-only, with a test that proves release has none; with kit voice fields, voice comes only from the host's
  commands. New verification steps: judge readability by angle on the target device, not by a desktop or emulator
  screenshot (a desktop-only preview profile for bigger text in the window), and place each view from a level head
  and one looking down to check that no card covers the equipment. `references/docs.md` points at entity anchoring.
  Overlays stay approximate: no precision claims. No API changed.

### Added

- `scripts/check-action-calls.py`, run by CI: fails when the examples, the docs, the skill or the templates run an
  action directly (`onInvoke` / `OnInvoke`, a new `XrActionCall`, the registry's `invoke`, or the host state's `Held`,
  `Tap`, `SetToggle`, `ConfirmPending` or `AccessibilityActions`), with `--self-test`.
- Agent skill: hard rule 10 (actions run only through the host and `XrActionRegistry`) names this check.
- **Render**: a rough cover check in the geometry probe. Given a scene, `XrUiProbeConfig(scene = { ... })` returning
  an `XrUiProbeScene` (the head pose the view is placed from and the entities' fixes at the same moment), the probe
  places the view from that head, finds anchors' fixes in it, and reports each card in view that may cover an entity
  as `probe.cover`, always a warning: the view is still shown. Every fix counts; a lost fix is skipped, a fix without
  an extent is taken as a 0.3 m cube, and `world` and `hand` cards are not checked, with notes. The pure helper
  `XrUiPlacement.covers(entities, config)` returns an `XrUiCoverReport` of `XrUiCover`s; `XrUiCoverConfig` holds the
  margins (1 degree for a locked fix, 1.5 for an approximate one; a 0.05 degree overlap counts). They are starting
  values, not measured on a device and not an error budget: the check is conservative and approximate.
  `XrUiPlacement` still places every card as before. Without a scene nothing changes but the report's note
  `no scene: cover not checked`. `XrUiPreDisplayCheck` reads the scene once per view. See docs/render.md, "The cover
  check".
- **Spec**: rule `V-ANCHOR-001`, a reminder that the scene has entities and the view has no anchor: a warning under
  `IndustrialGlasses@1` and `ImmersiveVR@1`, off under `MixedRealityGame@1`. A custom profile may set it to `warning`
  or `off`, never `error`; one without `extends` that leaves it out gets `warning`. The validator learns that the
  scene has entities from a new input, `sceneEntities`, in a new `XrUiValidator` constructor; `XrUiPreDisplayCheck`
  sets it when the probe's scene has a found fix. Validation hashes change once, because a rule profile's JSON now
  lists `V-ANCHOR-001`, as happened when `V-ACT-004` was added; `sceneEntities` enters the hash only when true.
- **Godot plugin**: the same in C#: `XrUiProbeConfig.Scene` and `Cover` (`init` properties), `XrUiProbeScene`,
  `XrUiCoverConfig`, `XrUiCover`, `XrUiCoverReport`, `XrUiPlacement.Covers`, `XrUiValidator.SceneEntities` (an `init`
  property) and `XrUiRules.Anchor001`.
- **Conformance**: `ui-probe` cases take an optional `"cover": true` (the entities are the probe's scene) and
  `ui-validate` cases an optional `"sceneEntities": true`; new cases for both, and new inputs
  `pump-record-unanchored` and `pump-details-beside`. Existing cases are unchanged. A runner older than this release
  fails the new cases.
- **Examples**: pump-alarm's pre-display check gets the scene (its latched eye and its `FixedPoseLocator`'s fixes)
  and logs `probe.cover` and `V-ANCHOR-001` warnings; with the pumps 5 m ahead no view is reported. Its tests check
  that, and that the overview's row is reported over pump B in a made-up layout 3 m ahead. godot-arcade gives the
  HUD's pre-display check its rings as the scene's entities and checks the HUD with `probe.cover` instead of its own
  screen rectangles; the bag, menu and number checks stay as they were.
- Agent skill: hard rule 8 links the cover check.

## [0.12.1] - 2026-12-31

Safer confirmations, and the Godot plugin catches up with Kotlin. The wearer now confirms an action by the name the
app registered for it, not by a label the UI description wrote (see Security): under `IndustrialGlasses@1` a view
with a consequential button whose action has no registered name is refused (`V-ACT-004`), so an app upgrading from
0.12.0 adds one argument per consequential action, `XrAction("record.submit", XrUiConfirm.HOLD, "Submit record") { ... }`.
Also new: the rule profile `MixedRealityGame@1`, an alert tone for `XrDirectionalArrow`, and the
[godot-arcade example](examples/godot-arcade/README.md). Overlays only show roughly where an entity is: no precision
claims. Tested on the emulator and in the JVM, .NET and Godot headless tests; expected to work on devices, not yet
tested on one.

Godot plugin 0.7.1 is released alongside (the **Godot plugin** entries below): the same action names and `V-ACT-004`,
the view transition, the geometry probe's card checks, head-gaze dwell, key focus, the screen reader's two steps,
scrolling lists, the agent tool schemas and a fix for a crash at exit. `XrUiHost` now swaps views with the transition
and its default check runs the probe (see Changed); `XrUiHost.Transition = XrUiViewTransition.None` restores the swap
at once.

### Security

- **Render**, **Spec**: the wearer now confirms an action by the name the app registered for it, not by the button's
  label. The risk: a button's `label` is text the UI description writes, often a model, and it is also the button's
  voice phrase and was the name every confirmation prompt used. A model given misleading input (an injected
  instruction in a work order or a note, say) could label a held `record.submit` button "View", and the wearer would
  hold to confirm, or say "Confirm" to, a submit they took for something harmless.
  - New: `XrAction(id, consequence, name, onInvoke)`, `XrActionRegistry.nameOf(id)`, and `XrAction.name`. A button whose
    confirmation (the stronger of the registered consequence and its `confirm`) is `CONFIRM` or `HOLD` shows the name
    beside its face, on one line at the secondary text size in the primary text colour, outside the face. The TalkBack actions and prompt, the
    voice prompt and `host.awaitingConfirmation` use the name instead of the label (`awaitingConfirmation` was the
    label). The label stays the voice phrase that arms the button. `NONE` buttons are unchanged.
  - New validator rule `V-ACT-004`: a button for an action that needs a confirmation and has no registered name. It
    is an error under `IndustrialGlasses@1`, so the view is refused, and a warning under `ImmersiveVR@1`. The validator
    takes the names with a new constructor, `XrUiValidator(limits, actions, names, data, ...)`, and the pre-display
    check reads them from the host's registry.
  - The layout estimate counts the name: the button is wider by an 8 dp gap and the name in caption text, at most
    200 dp (a longer name is cut with an ellipsis). In a row the faces still share the width evenly, so no target gets
    smaller; the card gets wider, and a view that then exceeds the budget is refused. New overloads
    `XrUiLayout.sizeDp(node, fontScale, installedKits, kitSizes, actions, names)` and
    `XrUiPlacement.place(doc, limits, head, entityPose, config, kits, actions)`. The probe sizes buttons the same way.
  - The agent tool export writes each action's `name` (`XrToolAction(id, consequence, description, name)`), so a
    model can label its buttons to match.
  - **Upgrading:** an app that registers no names has every view with a consequential button refused under
    `IndustrialGlasses@1` (`V-ACT-004`). The fix is one argument per consequential action:
    `XrAction("record.submit", XrUiConfirm.HOLD, "Submit record") { ... }`. `V-ACT-004` is a new configurable rule
    (`XrUiRules.ACT_004`, appended to `XrUiRules.configurable`); a custom profile without `extends` that does not list
    it gets `error`. The format and rule profile versions are unchanged.
  - Conformance: `ui-validate` scenarios take an optional `names`, and `ui-place` scenarios optional `actions` and
    `names`. The pump cases register "Submit record"; new cases `pump-record.industrial-no-name` (refused) and
    `pump-record.immersive-no-name` (a warning). The pump record view's cards are wider on every device.
  - **Godot plugin**: the same in C#: `new XrAction(id, consequence, name, onInvoke)`, `XrActionRegistry.NameOf` and
    `Names`, the validator overload with `names` and `V-ACT-004`, the estimate, `XrUiBoxes.Layout` and
    `XrUiPlacement.Place` and `XrUiProbe.Probe` overloads that take the registry, the name beside the button, and the
    voice prompt, the screen reader's actions and prompt and `AwaitingConfirmation` with the name, and the C# agent
    tool export writes `name` (`new XrToolAction(id, consequence, description, name)`). The C# runner
    passes the new cases.
  - Tested on the emulator and in the JVM, .NET and Godot headless tests; expected to work on devices, not yet tested
    on one.
- **Render**: `XrActionCall.confirmedBy` is documented as what it is, the strength of the confirmation (`HOLD` for
  every confirmation, a hold or a two-step one), not how it was given. `confirmedWith` says how (`POINTER_HOLD`,
  `KEY_HOLD`, `ACCESSIBILITY`, `VOICE`). An audit log that recorded only `confirmedBy` showed a voice confirmation as a
  hold. The pump example's audit log now records both; new tests check `confirmedWith` on every path, in Kotlin and C#.
  No behaviour changed.

### Added

- **Godot plugin**: the view transition of Kotlin's [switching views](docs/render.md#switching-views).
  `XrUiViewTransition` and `XrUiViewTransitionConfig` (`deferMaxMs` 2000, `fadeMs` 200, `maxJumpDeg` 2) are in the
  C# core. `XrUiHost.Transition` is on by default. A checked view waits while a finger or pinch holds one of the
  current view's controls, or, given the app's `InputArbiter`, while another engine has a hand, for up to
  `deferMaxMs`. The swap releases the old view's registered owners. A card with the same node ID (`action:`, `data:`,
  or the card's slot and anchor) that has not moved keeps its place. The other cards fade in over `fadeMs` and take
  no pointer input until they have; the 250 ms arm delay stays the only arm delay. `Submit` now completes when the
  view is swapped in, and returns false when a later view or `Clear` replaces it. New: `PendingViewId`, `FadingIn` and
  `KeptCards`. `XrPanel`'s shader has an `opacity` uniform, 1 by default. The C# runner now runs the
  `view-transition` conformance cases instead of skipping them. Tested on the desktop and headless; expected to work
  on Meta Quest, Pico and Android XR devices, not yet tested on one.
- **Godot plugin**: the geometry probe's card checks. `XrUiProbe` and `XrUiProbeConfig` place the cards with
  `XrUiPlacement` and check them against the field of view (`probe.fov`; without one, the view budget with the 1 %
  bulge allowance and the vertical span) and the central keep-out (`probe.keep-out`). `XrUiPreDisplayCheck` runs the
  probe after the validator, as in Kotlin, so `XrUiHost.Submit` refuses a view that fails it. It takes the probe's
  settings (`probe:`). Its report has `Probe` and `ProbeNanos`. Kotlin's checks of each control (`probe.size`, the
  engine runs) are not ported.
- **Conformance**: `ui-probe` cases in `conformance/ui` (`<input>.probe-<suffix>.expected.jsonl`): the probe's card
  checks on the XREAL Aura, the Meta Quest 3 and inline devices, written by Kotlin's `UiProbeConformanceTest` and read
  by both runners. The spec version is unchanged.
- **Godot plugin**: head-gaze dwell in the C# core: `DwellConfig`, `DwellTimer<TKey>`, `HeadGazeDwell` and
  `DwellResult`, with Kotlin's rules, defaults and test cases, and `HeadGazeTargetSource` (the `graceMs` hysteresis)
  with `FarHit.EntityIn`. `DwellTimer` and `HeadGazeTargetSource.Update` allocate nothing, as `AllocationTest`
  checks; `HeadGazeDwell.Update` has a ceiling of 255 B/frame.
- **Godot plugin**: key focus in `XrUiHost`. The view's buttons and switches take focus from Godot's `ui_*` input
  actions, in document order; `ui_accept` clicks on its release and holds a button that needs a confirmation for the
  same time and bar as a hand (`XrConfirmInput.KeyHold`). One press never runs it, and an echo, another key, a focus
  move, the window losing focus and a new view cancel the hold. New: `FocusedControl`, `FocusOrder`, `MoveFocus`.
- **Godot plugin**: the screen reader's two steps: `XrUiAccessibilityConfirm`, `host.AccessibilityConfirm`,
  `AccessibilityActions`, and in `XrUiHostState` `Arm(button, input)`, `ConfirmPending(input, token)`, `ArmedBy` and
  `ArmedToken`. Each control also gets an element in Godot's accessibility tree with these actions; that engine side
  has not been tested with a screen reader. A voice confirm word runs only a button armed by voice.
- **Godot plugin**: a `list` taller than its box scrolls with a far ray and a pinch past a slop (`XrUiScroll`,
  `XrUiScrollConfig`, `host.Scrolls`, `host.ScrollConfig`); a drag presses nothing. Items are shown whole or hidden.
  `XrUiBoxes.Layout(card, fontScale, allListItems, out size)` gives every item. A hidden `XrButton3D` in a group
  now takes no far-ray or poke hits (before, it stopped a far ray as a disabled button).
- **Godot plugin**: these are tested in `dotnet test` and headless with simulated hands and synthetic key events;
  expected to work on devices, not yet tested on one.
- **Godot plugin**: the C# port of the [agent tool schemas](docs/spec/agent-tools.md#godot) in `DataMesh.Xr.Spec`:
  `XrToolAction`, `XrNodeCatalog`, `XrToolKit`, `XrToolKitNode` and `XrToolSchema` (`Export`, `ValidateUi`,
  `Result`). A Godot app can hand a model the same node catalog and `validate_ui` tool as a Kotlin app: for the same
  inputs the export is the Kotlin text byte for byte, and `validate_ui` gives the same result. As on Kotlin, no action
  is exported as a tool. New test `XrToolSchemaTest` (`dotnet test`) compares the C# output with the pinned
  `docs/spec/ui.schema.json` and `docs/spec/agent-tools.example.json`, and runs `validate_ui` on every `ui-validate`
  case. Kotlin's `IndustrialToolKit` is not ported. All additions; nothing changed or removed.
- **toolkit-ui**: `XrDirectionalArrow(state, tone, ...)`, an overload that takes a `HighlightTone`: `ALERT` fills the
  arrow with the theme's failure colour, for an entity in alarm, as `XrEntityHighlight` and the Godot plugin's
  `XrDirectionalArrow.Tone` already do. The existing signature is unchanged and draws `NORMAL` (the accent).
  `DirectionalArrowToneShotTest` renders both tones in the Additive and Passthrough themes.
- **Examples**: the pump-alarm example draws the arrow toward pump B while it is out of view (device check D6):
  `EntityIndicator` on pump B's fix, with the device's indicator half angles (`limits.directionalIndicatorConfig()`),
  drawn by `XrDirectionalArrow` on a small head-locked panel at the view edge. It hides while pump B is in view (1
  degree of hysteresis rather than the default 3, since pump B is about 13 degrees below a level gaze) and while its
  fix is lost. It is in the alarm colour (`tone = HighlightTone.ALERT`, the tone above), as pump B's outline is.
  `PumpArrowTest` turns the head away and back on the JVM and holds its per-frame allocations to a budget. Tested on
  the emulator, whose head pose turns with its view; expected to work on a device, not yet tested on one.
- **Examples**: debug builds of the pump-alarm example take two more adb hooks for device checks:
  `com.example.pumpalarm.SWAP_LATER` runs "Swap view in 2 s (test)" (D5), and `com.example.pumpalarm.RULE_PROFILE`
  switches the rule profile between `IndustrialGlasses` and `ImmersiveVR` (D9): the new host checks the view and
  shows it again. A release build has neither hook; a test checks it, and `PumpAppTest` runs both.
- **Spec**: the rule profile `MixedRealityGame@1` (`RuleProfiles.MixedRealityGame`, also in the Godot plugin's C#
  core), for games that mix the scene with the room: UI in the scene (the `world` slot) and opaque backgrounds are
  allowed; full-view panels are refused in every slot (`V-LAYOUT-003`) and cards in the view must stay clear of the
  keep-out at the centre of view (`V-LAYOUT-002` an error), so the player can see the way; at most 4 cards;
  consequential actions at least confirmed; an audit sink is optional and so is a registered action name (`V-ACT-003`
  and `V-ACT-004` warnings). The validator does not check `world` cards
  against the keep-out (they are in the scene); the renderer places them above it when a view is shown. New
  `ui-validate` cases set it apart from the other two profiles (`game-hud`, `validate-world-panel`,
  `validate-four-cards`, `validate-five-cards` and existing inputs under it); both runners pass them. `RuleProfiles.all`
  has three profiles now, and a custom profile can extend `MixedRealityGame@1`. The format and rule profile versions
  are unchanged.
- **Examples**: [`examples/godot-arcade`](examples/godot-arcade/README.md), a small Godot 4.8 .NET game made with the
  Godot plugin: a radial menu whose entries are registered actions that need no confirmation (it refuses the others), an
  inventory grid with a focus and drag-out, throwing with Godot XR Tools 4.5.2's `function_pickup` for controllers and,
  through a controller tracker that follows the pinch, for bare hands, controller haptics with a synthesised cue for
  hands, and a HUD under `MixedRealityGame@1` whose consequential "New round" `XrUiHost` holds to confirm. XR Tools
  (MIT) is downloaded by the example's `setup.sh` and checked against a pinned SHA-256, not included. A headless test drives the menu, the inventory and a throw with simulated
  hands, and CI runs it. Tested in the editor with simulated hands; on Meta Quest 3 and Galaxy XR expected to work,
  not yet tested on a device. See [Godot game example](docs/godot-game.md).

### Changed

- **Render**: [performance](docs/performance.md#from-submit-to-swap) gives the time from `XrUiHost.submit` to the
  swap, measured on the JVM: 0.1 to 0.4 ms for the pump views, a 64-node view and 16 poked buttons. New test
  `SubmitLatencyTest` fails above 50 ms, and fails if parsing or a check runs on the main thread. Checked views are
  not cached and text changes are not checked incrementally: the checks take far less than one frame, and a cache
  key would have to track every input of the verdict. The 100 ms (pipeline) and 20 ms (probe) figures stay targets
  until they are measured on a device. No API or behaviour changed.

- **Spec**: the validator checks a `beside-anchor` card against the `below` band, as a `below` card
  (`V-LAYOUT-002`): the renderer puts it in the `below` row when its entity is lost or not found, and the pre-display
  probe, which has no entities unless given them, checks it there. A view the validator passed could be refused by
  the probe. On the XREAL Aura a `beside-anchor` card may now be at most 9.35 degrees tall. The message says why. The
  Godot plugin's C# validator does the same. New `ui-validate` cases: `validate-beside-tall` on the Aura (refused)
  and `gauge-beside` on the Aura (passes); no existing case changed. The format and rule profile versions are
  unchanged.
- **Godot plugin**: `XrUiHost` swaps views with the transition by default (see Added). `Submit` may now complete
  later than before (when the hands let go of the current view) and may return false for a checked view that a
  later one replaced while it waited; `ViewShown` comes at the swap. The default pre-display check now also refuses
  a view whose cards, as placed, reach past the field of view or into the keep-out (`probe.fov`, `probe.keep-out`).
  Set `host.Transition = XrUiViewTransition.None` for the previous swap at once.
- **Examples**: the godot-arcade example looks clearer. The HUD is one `below` card without the menu's Bag button
  (the `game-hud` conformance input changed with it). The menu opens beside the hand, the bag is held at the hand's
  side, the ring numbers stand above the rings. The room has a procedural sky, light fog, a shader ground and soft
  shadows, and a hit glows and ripples. There is no post-processing, and passthrough stays clear.

### Fixed

- **Render**: `XrUiSpatialPanels` draws each card with the current host. Its card panels, made once, kept drawing with
  the host they were made with, so after a host change (new layout limits, for example another rule profile) the new
  view's kit nodes showed their fallbacks. `CardViewHostTest` checks a card panel's view across a host change.
- **Docs**: [Android XR gotchas](docs/android-xr-gotchas.md): the emulator's head rotation follows its view (and the
  `xr_head_rotation_event` input event); only its position does not follow the camera. It said the head pose was
  fixed.
- **Godot plugin**: a scene could crash at exit (SIGSEGV or SIGABRT) after it had run normally; the headless tests
  hit it now and then after printing PASS. The cause: when a node is freed, the C# wrapper of a mesh, material or
  tracker it made in code can hold the last reference to it. Left to the garbage collector, its finalizer frees the
  resource at some later time, on the finalizer thread, and at exit that can be after the rendering server is gone
  (the log shows a "Leaked unsafe reference" for each). `XrPanel`, `XrBoundsControl`, `XrDirectionalArrow`,
  `XrEntityHighlight`, `XrFarPointer`, `XrPinchStick`, `XrUiHost` and `XrHandSim` now dispose those wrappers
  themselves, when the node is freed or as soon as the engine holds the resource, so it is freed on the main thread.
  The demo does the same for its environment. A material that `XrPanel.Material` made is disposed when the panel is
  freed. No API changed.
  - The headless tests (`godot/tests/run.sh`) run collections from the end of each test to its exit, with the
    finalizer thread kept busy, and fail a test whose log has a leaked reference. Before the fix nearly every scene
    failed that way; after it none does.
- **Tests**: the Godot plugin's `AllocationTest` reports the median pass, as the Kotlin helper has done since 0.12.0,
  instead of the average of all passes, so a one-off in one pass no longer moves the figure. The figures and
  ceilings are unchanged (the bounds case reads 569 B/frame, within its ceiling of 625).
- **CI**: the workflows use the current major versions of the GitHub actions, which run on Node.js 24:
  `actions/checkout@v7`, `actions/setup-java@v6`, `actions/setup-dotnet@v6`, `actions/cache@v6`,
  `actions/upload-artifact@v7`, `actions/setup-python@v7`, `actions/upload-pages-artifact@v5` and
  `actions/deploy-pages@v5`. `gradle/actions/setup-gradle` moves to v5, not v6: from v6 its caching component is
  proprietary, under separate terms of use.

## [0.12.0] - 2026-12-31

Generated views. A program or an AI can describe a view as JSON in the [UI description format](docs/spec/ui.md); the
toolkit checks it for the device before anything is shown, draws it with its own components and runs only the actions
the app registered. New modules: `toolkit-spec` (the format, its parser and validator, rule and device profiles),
`toolkit-render` (the renderer) and the optional `toolkit-kit-industrial` (the kit `industrial/1.0`). Also new: UI
anchored to an entity, context inputs and agent tool schemas. Overlays only show roughly where an entity is: no
precision claims. The existing modules only gained API; nothing in them changed or was removed. Tested on the
emulator; expected to work on Android XR devices, not yet tested on one, except where an entry says otherwise. 0.11.0
was never released: 0.12.0 holds everything since 0.10.1.

Godot plugin 0.7.0 is released alongside (the **Godot plugin** entries below): the C# port of the UI description
parser and validator, the built-in device profiles, slot poses, the renderer (`XrUiHost`), anchoring to an entity and
the context inputs. All its API changes are additions; nothing changed or removed. Godot plugin 0.6.0 was never
released: 0.7.0 holds everything since 0.5.1.

### Added

- **Spec**: a new module, `toolkit-spec`, and the [UI description format](docs/spec/ui.md) `datamesh-xr-ui/1.0`: one
  view as JSON that an AI can write and a program can check before anything is shown. It holds no code, coordinates or
  colours: a closed set of twelve nodes (`card`, `row`, `column`, `text`, `value`, `status`, `icon`, `button`,
  `toggle`, `list`, `hint`, `divider`), cards placed by slot (`below`, `beside-anchor`, `hand`, `dock`, `world`), data
  only as `data:<id>` bindings and `{data:<id>}` placeholders, actions only by ID, and kit nodes with a core fallback.
  - `XrUiDoc.parse(bytes or text)` reads strict JSON and checks the format: size, depth, node and text limits (64 KB,
    depth 8, 64 nodes, 200 characters), where each node may go, IDs, placeholders, declared anchors and kits, and
    versions (a newer minor version is read with warnings, another major version is refused). It never throws for bad
    input: `XrUiParseResult` lists every issue with a stable code, a path such as `root.children[3].label`, the line
    and column, and an English message an AI can act on.
  - `XrUiDoc.toJson()` writes a canonical form; parsing it gives the same description. `actionIds()` and `dataIds()`
    list what a view uses.
  - `XrUi` builds the same JSON in Kotlin and runs the same checks.
  - Plain Kotlin/JVM with only the standard library, so it runs in CI, on the command line and on a server.
    `toolkit-core` depends on it (`api`), so apps get it with core.
  - A [JSON Schema](docs/spec/ui.schema.json) (draft 2020-12). CI validates the spec's examples and the parse fixtures
    against it (`scripts/check-ui-schema.py`).
  - 67 parse fixtures in `conformance/ui` (subject `ui-parse`) for the Godot plugin's port, including the three views
    of a pump example with synthetic data.
- **Spec**: [rule profiles, device profiles and layout limits](docs/spec/validation.md), the inputs of the validator.
  - `RuleProfile`: the policy a view is checked against, as data. Two built-in ones, `RuleProfiles.IndustrialGlasses`
    (`IndustrialGlasses@1`: no full-view panels or `world` slot, a 10 degree keep-out at the centre of view, cards
    `below`, at most 2, consequential actions held to confirm) and `RuleProfiles.ImmersiveVR` (`ImmersiveVR@1`). Custom
    profiles are JSON (`RuleProfile.fromJson`) that `extends` another and overrides parameters and rule levels; the
    rule set (`XrUiRules`) is closed.
  - `DeviceProfile`: what the toolkit knows about a device (display, comfort starting points, platform), every value
    with its `Source`, built with `DeviceProfile.Builder`.
  - `LayoutLimits.of(rule, device)` intersects them: upper limits take the smaller value, lower limits the larger,
    ranges intersect, switches need both sides. An empty intersection is `LimitsResult.Incompatible`; `ImmersiveVR` on
    an optical see-through device is a downgrade (full-view panels and opaque backgrounds off, with a note).
- **Spec**: five built-in [device profiles](docs/spec/device-profiles.md) in `BuiltInDeviceProfiles`: `XrealAura`,
  `GalaxyXr`, `MetaQuest3`, `GenericAndroidXr` and `GenericOpenXr` (Pico 4 Ultra maps to the generic OpenXR profile
  for now). Every value names its source (measured, platform documentation, vendor page, press, or our starting
  value); a value without one is left out. Only the XREAL Aura is tested, and only with the Kotlin libraries: the
  others are expected to work, untested. Conflicting figures are noted (Quest 3: 110 or 104 degrees horizontally;
  Galaxy XR: 27 or 29 million pixels), and the Aura's only field-of-view figure (70 degrees, press) is kept as a
  diagonal.
  - `DeviceProfile` also has `input` (`InputSpec`: hands, controllers, eye tracking, the system's pointer and
    gestures, a headset that registers as a gamepad), more of `platform` (anchors, planes, scene meshes, passthrough
    control, camera access), `gotchas` (headings of the gotchas page), `tier(stack)` and `stack` (`XrStack`,
    `SupportTier`), `unverifiedValues()` and `toBuilder()`.
  - `DeviceModelTable` maps `Build.MANUFACTURER` and `Build.MODEL` to a profile. The strings an Aura and a Galaxy XR
    report are not recorded yet, so its rows match on the manufacturer and are marked as our assumption.
- **Spec**: `LayoutLimits.of` keeps the `below` band inside the device's vertical field of view: when the device gives
  `fovVDeg`, the band ends at most `FOV_EDGE_MARGIN_DEG` (1 degree) above its bottom edge, with a note, and an
  intersection whose band has less room below the keep-out than the smallest view is `Incompatible`. The same in the
  Godot plugin's C# core. On the XREAL Aura the `IndustrialGlasses` band becomes 10 to 19.35 degrees.
- **Spec**: the pump example's views fit that band. The overview is one compact row (the alarm with the current value,
  Details and Fill in record); the value, its trend and Sensor location move to a new `pump-details` view, a compact
  card in the `below` band (36 by 7.5 degrees on the Aura), so that it covers neither Pump B nor the pumps beside it.
  `pump-sensor` stays the `beside-anchor` example. The record card
  holds the gauge reading with Submit, Add note and Back; the observation is a further step, `pump-note`. The earlier
  overview is kept as `pump-overview-tall`, which the validator refuses on the Aura. `ui-validate` devices take
  `fovHDeg` and `fovVDeg`.
- **Spec**: the XREAL Aura profile gets a horizontal and vertical field of view, about 61 x 41 degrees, derived from
  the press's 70-degree diagonal and the 16:10 panels (our assumption, flagged as unverified), so checks that need
  them have values. Its near reach (0.6 m) is removed: it recorded that models at that distance were grabbed, not a
  reach limit, and as a limit it left no room for a poke panel at the rule profile's nearest distance. The rule
  profile's reach applies instead.
- **Core**: device detection, package `com.datamesh.xr.toolkit.device`. `DeviceProfiles.detect(activity, session)`
  returns a `DetectedDevice` (the profile, how it was matched and the evidence): `DeviceProfiles.override` first; no
  profile off Android XR; then the model table, else `GenericAndroidXr`; the Jetpack XR runtime's preferred blend
  mode and mono render viewpoint's field of view replace the profile's display kind and field of view
  (`MEASURED_RUNTIME`); spatial capabilities and tracking support are evidence only. `DeviceProfiles.resolve(signals)`
  is the same decision as a pure function, and `DeviceSignalSource` lets tests inject the signals. What the runtime
  returns on a device has not been checked yet; a field of view still at Jetpack XR's default (pi/3 on every edge) is
  ignored.
- **Godot plugin**: `DataMesh.Xr.Spec` in the core, the C# port of `toolkit-spec`'s parser. `XrUiDoc.Parse(text or
  bytes)` makes the same checks as Kotlin and reports the same issues (codes, paths, lines, columns and messages);
  `ToJson()` writes the same canonical form, and `ActionIds()` and `DataIds()` list what a view uses. It passes every
  `ui-parse` case. The runner also lists `conformance/ui` and skips a subject it does not implement.
  See [Godot: UI descriptions](docs/godot.md#ui-descriptions).
  - The validator too: `RuleProfiles`, `RuleProfile.FromJson`, `DeviceProfile.Builder`, `LayoutLimits.Of`,
    `XrUiLayout` and `XrUiValidator`, with the same findings, order and report hash as Kotlin. It passes every
    `ui-validate` case. Its layout estimate follows the Kotlin one, sizes of the toolkit-ui components included.
  - The built-in device profiles and the model table (`BuiltInDeviceProfiles`, `DeviceModelTable`, `InputSpec`,
    `XrStack`, `SupportTier`, `DeviceProfile.ToBuilder`), the same values and sources as Kotlin. `XrDeviceProfiles`
    picks the profile on the headset: `Override`, then `XrDevice.Family`, then the OpenXR blend mode and the field of
    view from the head camera's projections as runtime values (expected to work, untested on a device).
    `XrHandMenuProfile.For(profile)` is new; `XrHandMenuProfile.For(family)` and `XrDevice.IsHeadsetGamepad` behave as
    before.
  - Anchoring to an entity ([anchor to an entity](docs/entity-anchoring.md#godot)): `DataMesh.Xr.Entity` with
    `FixConfidence`, `EntityFix`, `IEntityLocator` (the current fix from `Locate`, and a `FixChanged` event instead of
    Kotlin's `Flow`) and `FixedPoseLocator`, in the XROrigin3D's local space; and `BesideAnchor` and
    `BesideAnchorConfig` with the same placement, side memory and `SolverChain` step as Kotlin. `ManualLocator` is not
    ported: the core has no tap to place or world anchors. Overlays only show roughly where an entity is.
  - The highlight and the arrow: `HighlightStyle`, `HighlightTone`, `EntityHighlight`, `HighlightFrame` (with
    `DistanceM` and `SizeForAngleM`), `DirectionalIndicator` (new in the C# core, with the part of `CardPlacement` it
    needs) and `EntityIndicator`. The conformance runner implements `anchor-arrow` and passes its 5 cases; script
    subjects can now have continuous keys. Two nodes draw them: `XrEntityHighlight` (outline or glow, solid or dashed
    with a caption, sized in angle as seen from the eye, `HighlightTone.Alert` in the theme's failure colour) and
    `XrDirectionalArrow` (a head-locked edge arrow). A headless test, `test_entity_anchoring`, runs both.
  - `BesideAnchor` follows the Kotlin field-of-view rule: `BesideAnchorConfig.MaxPitchFromGazeDeg` and
    `HalfLimitDeg(fovDeg, viewBudgetDeg)`, `Update(head, fix, cardWidthM, cardHeightM)` and `Fits` (false when the card
    fits on neither side, so it goes in the row). The runner implements `beside-anchor`.
  - Slot poses ([Godot: slot poses](docs/godot.md#slot-poses)): `DataMesh.Xr.Render.XrUiPlacement`, the port of
    toolkit-render's `XrUiPlacement`, with `XrUiPlacementConfig`, `XrUiPlacementReference` and `XrUiCardPose`, and
    `XrUiCards.Of`, a view's cards with the renderer's own check (`render.unsupported`). A `beside-anchor` card that
    fits on neither side of its entity within the field of view goes in the row (`XrUiCardPose.InRowInstead`,
    `XrUiPlacement.Notes`), as in Kotlin. New conformance subject
    `ui-place`: 33 cases in `conformance/ui`, written by the Kotlin renderer, which the C# port matches within 0.001.
  - The renderer ([Godot: showing a view](docs/godot.md#showing-a-view)):
    `XrUiHost`, a node that shows a UI
    description with `XrPanel`, `XrButton3D`, `XrLabel` and `XrMessageBar`, the core node set only (a kit node shows
    its fallback). `Submit(json)` parses and checks on the thread pool and swaps the view on the main thread; a refused
    description keeps the current view and is reported (`Rejected`, `OnRejected`); the last one submitted wins. With
    layout limits, cards go to their slot poses and `XrUiPreDisplayCheck` (the validator) must pass. In the core:
    `XrAction`, `XrActionRegistry` (actions by ID only; a weaker confirmation is refused), `XrActionCall`,
    `XrConfirmInput`, `XrUiDatum`, `IXrUiData`, `MutableXrUiData`, `XrUiPlaceholders`, `XrUiCheck`,
    `XrUiPreDisplayCheck`, `XrUiRejection`, `XrUiVoiceConfirm`, `XrUiHostState` (the host's logic without the
    engine) and `XrUiBoxes` (each node's box at the layout estimate's size). A button that needs a confirmation is
    held to confirm, or armed by its phrase and run by a confirm word with `XrVoiceCommands`. A new view's controls
    ignore presses for `ArmDelayMs` (250 ms) and until the hands let go, so a pinch held across a view change never
    presses the new view. Not ported yet: the confirm key, the screen reader's two steps, the geometry probe and the
    other view-change rules. Expected to work on Meta Quest, Pico and Android XR, untested on a device.
  - The context inputs ([context inputs](docs/context-inputs.md#godot)):
    `DataMesh.Xr.Context` with `IGazeTargetSource`, `IRecognisedPartSource`, `ITaskStepSource`, `PartGuess` and the
    settable `FixedGazeTargetSource`, `FixedRecognisedPartSource` and `FixedTaskStepSource`. Each interface has the
    current value and a changed event in place of Kotlin's `StateFlow`. No recognition. Kotlin's
    `HeadGazeTargetSource` and `FarHit.entityIn` are not ported yet (nor is `HeadGazeDwell`).
- **Render**: a new module, `toolkit-render`, the [renderer](docs/render.md) of UI descriptions. It depends on
  `toolkit-spec` and `toolkit-ui`.
  - `rememberXrUiHost(actions, data, check, onRejected)` and `XrUiHostContent(host)`: `host.submit(json)` parses and
    checks a description off the main thread and swaps it in when it passes. A description that fails is never shown,
    not even in part: the current view stays and `onRejected` receives every issue. When descriptions arrive faster
    than they are checked, only the last one is shown.
  - `rememberXrUiHost(limits, actions, data, ...)` takes the effective `LayoutLimits`: cards without a slot go to the
    rule profile's default slot, and consequential actions need at least its confirmation.
  - `XrUiCheck`, the pre-display check, which returns `XrUiIssue`s. A host with layout limits checks every
    description with `XrUiPreDisplayCheck` (below) unless it is given another check; `XrUiCheck.None` turns it off. The renderer itself refuses a kit node without a fallback (`render.unsupported`); every kit node shows its
    fallback for now.
  - `XrAction(id, consequence, onInvoke)` and `XrActionRegistry`: the app registers each action and its consequence
    (`XrUiConfirm.NONE`, `CONFIRM` or `HOLD`). A description can only make the confirmation stronger. An action that
    needs one runs only after a second step (hold to confirm, or the two steps below), never from one tap, key press or
    voice phrase; an unregistered action is a disabled control. `toCommand` turns a `NONE` action into an `XrCommand`,
    which is unchanged.
  - [Confirming without a pointer](docs/render.md#confirming-without-a-pointer): a button that needs a confirmation is
    held with the confirm key on the focused button (Enter, the D-pad centre: the same time and bar as a pointer;
    releasing early, another key or focus moving away cancels). With the app's words, TalkBack confirms it with two
    custom actions (`XrUiAccessibilityConfirm`: arm, then confirm, which exists only while armed) and voice with the
    button's phrase then a confirm word on its own (`XrUiVoiceConfirm`, `host.onUnmatchedSpeech` for `onUnmatched`).
    The prompt is shown under the armed button and announced; the timeout, another phrase or control and a new view
    disarm it. `XrActionCall.confirmedWith` (`XrConfirmInput`) says which input confirmed it.
  - `XrUiData`, `MutableXrUiData` and `XrUiDatum`: values by data ID, already formatted, with a status level. Views
    redraw when they change; a missing value is a dash. Text is always plain.
  - Each node maps to an existing component (`XrSlate`, `DockButton`, `XrSwitch`, `XrSayItHint`, the theme's text
    styles), in the current theme. `XrUiHostContent(host, slot)` draws one slot's cards, for an app that puts each
    slot in its own panel.
  - `host.voiceCommands` (labels and the description's `voice` phrases) feeds `VoiceCommands`, and `host.commands`
    the focus list or the hand menu.
  - Screenshots of the pump views of `conformance/ui` in the Additive and Passthrough themes (`PumpShotTest`).
  - A row puts 12 dp between neighbours that hold a control (the minimum target gap the validator checks) and 8 dp
    between others.
- **Render**: [pre-display checks](docs/render.md#pre-display-checks), in release builds as well as debug ones.
  - `XrUiPreDisplayCheck(audit, lightFills, probe, onReport)`, the default check of a host with layout limits: the
    validator (its findings become issues coded by rule ID), then, when it passes, the geometry probe.
  - `XrUiProbe(limits, config)`, the geometry probe: it places the view in front of the head from the layout estimate
    and checks each card and control against the device's field of view (or, when the profile lacks one, the view
    budget, noted in the report), the central keep-out and the smallest target. For each control the toolkit's own
    engines handle (`XrUiInput.POKE`, `FAR` and `HAND_MENU`, set per slot in `XrUiProbeConfig`), it feeds synthetic
    hand frames of core types to `PokeOrPinchButtons`, `FarPointer` or `HandMenuEngine` (`XrUiTargetEngines`) in
    virtual time, and checks that the control's action is triggered exactly once and no other is. Actions are only
    recorded. Issues: `probe.fov`, `probe.keep-out`, `probe.size`, `probe.reach`, `probe.missed`,
    `probe.wrong-target`, `probe.repeated`.
  - System-input controls (the default for every slot but `hand`: the system's pointer on a panel cannot be
    simulated) get the static checks and the geometry only, reported as `system-input target: not probed`. On the
    XREAL Aura that means a card's buttons are checked statically only.
  - `XrUiPreDisplayReport` and `XrUiProbeReport`: every control's outcome and the time each stage took. The probe
    proves that the engines reach each control with ideal hand data, not that real hands find it comfortable.
- **Sim**: `SimTargetSweep`, the full check for CI and debug builds: simulated hands press, aim at or open the hand
  menu for each `SimTarget` in virtual time and report `ONCE`, `MISSED`, `WRONG_TARGET`, `REPEATED` or `NOT_SHOWN`.
  With `XrUiTargetEngines` it runs over a rendered view. toolkit-sim stays out of release builds; `ArchitectureTest`
  now fails when a library depends on it outside test and debug configurations.
- **Spec**: the [validator](docs/spec/validation.md#the-validator), `XrUiValidator(limits, actions, data, ...)`: a
  deterministic check of a UI description before it is shown, the same in CI, on an emulator and on a device.
  - Three stages: structure (the parser's issues as `V-SCHEMA-*`), references (registered actions, data, installed
    kits or a fallback) and rules: the view budget, the central keep-out, full-view panels and the `world` slot, the
    card count, text and target sizes, target gaps, voice phrases too close to tell apart, light fills on
    optical see-through, a confirmation weaker than the registered one, consequential actions without an audit sink,
    and precision wording (`V-CLAIM-001`, a warning and a reminder only, not a safety guarantee).
  - `ValidationReport`: sorted `Finding`s (rule, severity, path, an English message an AI can act on), `ok`, and a
    `hash` that is the same for the same inputs. Nothing is cut or clamped: a view with an error is refused as a whole.
  - A layout estimate, `XrUiLayout.sizeDp`: a fixed formula per node, in dp (an angle on Android XR), with no
    rendering and no device. Its sizes are those of the toolkit-ui components the renderer draws (24 dp card
    padding, 64 dp buttons with a 58 dp face, the theme's text sizes, a two-line `value`, 12 dp between a card's
    children), and toolkit-render measures what it draws against it (`RenderedSizeTest`).
  - 44 `ui-validate` conformance fixtures in `conformance/ui` for the Godot plugin's port, including the pump views
    under both built-in profiles, `ImmersiveVR` on an optical see-through device and an empty intersection.
- **Render**: [slot poses](docs/render.md#slot-poses). `XrUiPlacement.place(doc, limits, head, entityPose, config)`
  (and `host.placement(...)`) computes each card's pose from its slot and the layout limits: the view budget, the
  central keep-out, the `below` band, arm's reach and the panel distance range. Pure math, so a pre-display probe and
  tests use the same poses.
  - `below` and `dock` cards share one row below the line of sight, lowered until clear of the keep-out; `beside-anchor` cards sit beside their entity's `EntityFix` with `BesideAnchor` (on the side that
    keeps the view in budget and off the row, or the row moves aside); `world` cards go ahead, above the keep-out, only where the rule profile allows them; `hand` cards are
    left to the hand menu.
  - `XrUiCardPose` gives each card's pose, distance, metres per dp, size and angles from the centre of view;
    `XrUiPlacement` the in-view span, `inBudget` and `clearOfKeepOut`. `XrUiPlacementConfig` holds the distances.
  - The row is centred on the line of sight to the view's anchored entity (`XrUiPlacementConfig.reference`,
    `XrUiPlacementReference.ANCHORED_ENTITY`, the default): from the eye to the first of the document's `anchors`
    whose entity has a found `EntityFix`, with its pitch, so a card goes below an entity on the floor rather than over
    it. The keep-out, the `below` band and the card angles are measured from that line. Without such a fix, and with
    `XrUiPlacementReference.HEADING`, it is centred on the head's heading, level. `XrUiPlacement.reference` says which
    was used. The geometry probe takes the same entities (`XrUiProbeConfig.entityPose`, `reference`) and checks the
    field of view and the keep-out about the same line.
  - `XrUiHeadLatch` takes the head pose once, the first one in Full Space, never from the main panel.
  - `XrUiSpatialPanels(host, session, head, ...)` shows the current view in Full Space, one SceneCore panel per card
    at its pose: square corners, the drawn scale read with `RenderedPanelProbe`, resized only when its size changes.
  - The sample shows the pump views this way in Device mode, with the `uiView` extra.
- **Render**: `beside-anchor` cards stay inside the field of view. `limits.besideAnchorConfig()` takes its limits from
  the device's field of view where the device profile gives it (half of it less 1 degree on each axis, 29.7 by 19.35
  degrees on the XREAL Aura), from half the view budget where it does not (`BesideAnchorConfig.halfLimitDeg`), and the
  slot poses measure them from the centre of view. The card takes the right side if it fits, then the left; when
  neither fits it goes in the `below` row as a `below` card (`XrUiCardPose.inRowInstead`, `XrUiPlacement.notes`).
  `BesideAnchor` gains `fits`, `BesideAnchorConfig.maxPitchFromGazeDeg` (90 by default: no change) and
  `update(head, fix, cardWidthM, cardHeightM)`. A conformance subject, `beside-anchor`, fixes the rule for the Godot
  plugin's port; the Godot plugin passes it too.
- **Spec**: `pump-details` is a compact `below` card (36 by 7.5 degrees on the Aura): beside Pump B it covered the
  pumps beside it. The sample's stand-in pump is on the floor 5 m ahead, as in the pump example, and its pre-display
  probe is given it.
- **Render**: a `beside-anchor` card whose entity is not found goes in the `below` row as a `below` card, with the
  keep-out applied, as one that fits beside its entity on neither side does (`XrUiCardPose.inRowInstead`, a note); it
  sat on the line of sight, exempt from the keep-out. A `beside-anchor` card must therefore fit the band too. The Godot
  plugin's C# `XrUiPlacement` follows the same rule, and the `ui-place` cases with a beside-anchor card use
  `gauge-beside`, adding one without a fix.
- **Spec**: `pump-sensor` is a compact `below` card (41 by 8.2 degrees on the Aura, with the kit's fallback): beside
  Pump B a card covers the pumps next to it, and the sensor is shown by the highlight on the pump. A new fixture,
  `gauge-beside`, keeps a card beside a single entity specified.
- **Skill**: hard rule 4 (no full-screen backgrounds) now names the rule profiles: it stays a hard rule on optical
  see-through glasses, over the room and under `IndustrialGlasses`; only immersive headset apps (`ImmersiveVR`) may use
  full-view panels.
- **Examples**: [examples/maintenance-app-run2](examples/maintenance-app-run2/README.md), the same prompt as the
  maintenance example, run again by an AI coding agent at 0.10.1 with the current skill. Its README lists the prompt,
  the follow-up prompt and the manual changes, and compares it with run 1. CI builds and tests it.
- **Anchor to an entity**: [anchor UI to an entity](docs/entity-anchoring.md) that the app or a connector finds.
  Overlays only show roughly where the entity is: no precision claim.
  - `EntityLocator` (toolkit-core, package `entity`): `locate(entity)` is a `Flow<EntityFix>`; `EntityFix` (a plain
    class) holds the pose in ActivitySpace, a rough extent, a `FixConfidence` (`LOCKED`, `APPROXIMATE`, `LOST`) and a
    time. The toolkit ships `FixedPoseLocator` (fixes you set: samples, tests, the emulator) and, in toolkit-solvers,
    `ManualLocator` (a person places the entity with tap to place; never more than approximate). Markers, codes,
    visual recognition and twin poses are for apps and connectors.
  - `EntityHighlight.of(style, confidence)`: `OUTLINE`, `GLOW` or `NONE`, solid when locked, dashed with an
    "Approximate position" caption when approximate, nothing when lost. `HighlightFrame.of(eye, fix)` places the
    highlight panel; `XrEntityHighlight` (toolkit-ui) draws it.
  - `XrEntityHighlight(highlight, frame, ...)` sizes the line, corners and caption **in angle** (`strokeDeg`, default
    `DefaultStrokeDeg` 0.2 degrees, about 3.5 dp at 1 m; `cornerDeg`; `captionDeg`, 30 arcminutes), so the highlight
    stays visible at any distance: a fixed 2 dp line on a panel several metres away is a few millimetres wide.
    `HighlightTone.ALERT` draws it in the theme's failure colour, for an entity in alarm. `HighlightFrame` gains
    `distanceM` and `sizeForAngleM(deg)`. The first overload is unchanged.
  - `EntityIndicator`: the existing `DirectionalIndicator`, fed from the fixes; a lost fix hides the arrow.
    `LayoutLimits.directionalIndicatorConfig()` (toolkit-render) takes the device profile's indicator half angles.
  - `BesideAnchor` and `BesideAnchorConfig`: a card for the `beside-anchor` slot, beside the entity as seen from the
    eye, facing the eye and never covering it, with a `SolverChain` step. `LayoutLimits.besideAnchorConfig()` fills its
    distances and yaw limit from the layout limits.
  - Conformance subject `anchor-arrow` (5 script cases). The Godot plugin passes them too.
  - A small part far away (a sensor of about 1 degree) is highlighted without cutting anything off
    ([a small part far away](docs/entity-anchoring.md#a-small-part-far-away)). `xrHighlightPanel(frame, highlight,
    approximateCaption, topCaption, strokeDeg, captionDeg)` gives an `XrHighlightPanel`: the frame grown about its
    centre for the line's halo and the captions, which go outside the frame (below it, a top caption above) when it is
    too small to hold them. `XrEntityHighlight(highlight, panel, ...)` draws on it, the line on the part's frame.
    Caption text never shrinks below `captionDeg`: the panel is as wide as a caption needs, and one longer than
    `CaptionMaxLineEm` (24 ems) wraps to two lines. In both overloads the corners are never rounder than half the
    frame's smaller side; on a panel a glow is never wider than half the frame, and a dashed line has at least eight
    dashes round it. `HighlightFrame.toward(eye, distanceM)` moves a frame along the line of sight, scaled to look
    the same. The industrial kit's highlights use the panel (`IndustrialHighlightDraw.panel`), with the cutaway's
    caption above the frame, and a part inside an entity of the view is drawn just in front of that entity, so the
    entity's own geometry never hides it. The Godot `XrEntityHighlight` does the same: a quad with room for the halo,
    clamped corners, and its caption below a small frame (`CaptionOutside`, `CaptionPosition`, `QuadSizeM`), wrapped at
    `CaptionMaxLineEm`, never smaller.
- **Kit renderers**: a host can install kits, which draw their nodes in place of the fallbacks
  ([kits](docs/render.md#kits)). Without kits every view is drawn, checked and placed as before.
  - `XrUiKitRenderer` (toolkit-render): a kit's name and version, its nodes' sizes, the node types it has, which are 3D
    content, a check before the view is shown, and an `XrUiKitBinding` per node of each view (its drawing, voice
    commands and dictated speech). `XrUiHost(..., kits)` and `rememberXrUiHost(..., kits = ...)` take them; a kit
    node is drawn by its kit when the description declares it at the renderer's major version and at most its minor.
    A node of the kit it does not have, or in the wrong place, refuses the view (`render.unsupported`).
  - 3D content (a kit node in a root `column`) is no card: `host.sceneContent` lists it for the kit's scene code.
  - `XrUiKitSizes` (toolkit-spec): a kit's own layout estimate of its nodes, in place of the nominal 320 by 160 dp,
    taken by `XrUiValidator(..., kitSizes)` and `XrUiLayout.sizeDp`. The pre-display check passes the installed kits
    and their sizes to the validator, and the probe and the slot poses size cards by them
    (`XrUiPlacement.place(..., kits)`, `XrUiProbe.probe(..., kits)`). Controls inside a kit node are not probed.
  - Fields: `host.fields` holds the confirmed values of input fields, set by kit nodes (`setField`) and passed to every
    action in `XrActionCall.fields`; they stay across views until `clearField` or `clearFields`. A kit node's voice
    commands come ahead of the view's, and speech that matched no command goes to its nodes when no button waits for a
    voice confirmation.
- **Render**: switching views without a stray action. A generated view that arrives while the wearer still pinches on
  the old one no longer appears under the hand ready to fire. [Switching views](docs/render.md#switching-views):
  - `XrUiViewTransition` and `XrUiViewTransitionConfig` (pure logic, the caller's millisecond clock). With the app's
    `InputArbiter`, a new view waits while a hand has an owner there, keeps only the latest, and swaps in when the hands
    are free or after `deferMaxMs` (2000 ms) anyway (`forced`). The swap releases the old view's claims (`own`) from
    both hands, and no other engine's. The new view's engines keep their own arm delay (`armDelayMs`, 250 ms), so a
    hand still held after a forced swap fires nothing when it lets go.
  - Nodes keep their identity by the IDs they carry (`nodeIds`: `action:`, `data:`, and cards by slot and anchor); a
    key two nodes of one view share identifies neither. A card in both views that moved no more than `maxJumpDeg`
    (2 degrees) keeps its pose (`XrUiSpatialPanels`) and does not fade; the other cards fade in over `fadeMs`
    (200 ms). A drawn card takes no pointer input until it has faded in.
  - On by default: `XrUiHost.transition`. Without an arbiter it swaps at once, fades the new cards in (no pointer input
    until then); give it the app's arbiter (and register the view's engines) to wait for the hands. The system
    pointer on drawn panels claims nothing in the arbiter, so there the host does not wait: a held pointer still never
    reaches the new view's controls, as before. `XrUiViewTransition.None` turns it off. The first view shows at once, so the
    screenshots are unchanged.
  - Conformance subject `view-transition` (4 script cases in `conformance/ui`): a press held while a new view is
    submitted, then released, fires nothing. The Godot plugin reports them as skipped; its port comes later.
  - Unit tests: the queue, the timeout, the arming with the real engines, node IDs and shared keys, kept cards, the
    released claims, the fade, the host, and an allocation budget (`update` allocates nothing while a view waits).
    Expected to work on Android XR devices; not yet tested on one.
- **Core**: [context inputs](docs/context-inputs.md), package `com.datamesh.xr.toolkit.context`: three interfaces that
  carry the wearer's context, each a `StateFlow` with a `kind` for logs. `GazeTargetSource.target` is the entity looked
  at, `RecognisedPartSource.part` a `PartGuess` (a plain class: an opaque part ID, the source's own score from 0 to 1,
  not calibrated, and a time) and `TaskStepSource.step` the current step. IDs are opaque. The toolkit ships the settable
  `FixedGazeTargetSource`, `FixedRecognisedPartSource` and `FixedTaskStepSource`, and no recognition or eye tracking:
  apps and connectors implement the sources.
  - `HeadGazeTargetSource` (kind `"head"`): the entity the head points at, from the hit the app already
    has each frame (`DwellResult.hit` of `HeadGazeDwell`, or `FarPointer.hitTest` with `HeadGazeDwell.ray`).
    `update(hit, entities, timeMs)` takes a list of entity IDs aligned with the targets. A new entity, or none,
    replaces the target only after the look has stayed on it for `DwellConfig.graceMs`, so jitter on an edge and
    short gaps do not flicker. Head gaze is approximate: where the head points, not where the eyes look. `update`
    allocates nothing (budget 0 B/frame). Unit tests simulate the head turning across three entities and off them
    all. Expected to work on Android XR devices; not yet tested on one.
  - `FarHit.entityIn(entities)`: the entity ID of a hit's target from a list aligned with the targets; null for a
    null entry or an index past the end. A new member function; `FarHit`'s constructor and properties are unchanged.
  - Not done yet: an eye-gaze `GazeTargetSource` (it needs a device with eye tracking). The Godot plugin's C#
    core has no `HeadGazeTargetSource` or `FarHit.EntityIn` yet, because `HeadGazeDwell` is not ported.
- **Spec**: [agent tool schemas](docs/spec/agent-tools.md). `XrToolSchema.export(actions, catalog, limits)` writes one
  JSON document for a program that generates views: the node catalog, the registered actions with the confirmation each
  gets, the effective layout limits and rule levels, and a `validate_ui` tool definition (plain JSON Schema
  `inputSchema` and `outputSchema`, no model SDK or vendor format). Its input schema is the description schema narrowed
  to the registered actions and the catalog's kits. `XrToolSchema.validateUi(validator, arguments)` runs a call and
  returns the findings as JSON. No action is exported as a tool a model can call: a model can only put an action in a
  view, where a person invokes and confirms it. Actions are plain data (`XrToolAction`), so `toolkit-spec` stays
  independent of the renderer; kits describe their nodes with `XrToolKit` and `XrToolKitNode` (`XrNodeCatalog.plus`),
  wired to no kit yet.
  - `docs/spec/ui.schema.json` is now generated from the Kotlin format (`XrToolSchemaTest` keeps it equal) and gains a
    description of each node and an `action` definition; what it accepts is unchanged.
  - `scripts/check-ui-schema.py` also checks the example export, `docs/spec/agent-tools.example.json`, against the
    spec's examples and every parse fixture.
- **Render**: `XrUiKitBinding.capturesSpeech`: while a kit node captures speech (a field being dictated),
  `host.voiceCommands` holds only its own commands and unmatched speech goes to it first.
- **Industrial kit**: a new optional module, `toolkit-kit-industrial`, the kit `industrial/1.0`
  ([toolkit-kit-industrial](docs/kit-industrial.md)), installed with `IndustrialKit(trends, cutaways, words, voice)`. It
  stays out of the core: a host without it shows every node's fallback as before. No precision claims: the trend shows
  only the data source's values, overlays are approximate, and a confirmed number is tagged as a manual reading.
  - `industrial.trend`: at most 2 lines and 1 threshold line, only the current value and the threshold labelled, no
    grid, cursor or error band; the stroke at least the device profile's `minStrokeArcmin`; the theme's additive
    palette. Points from `IndustrialTrendData` (`MutableIndustrialTrendData`), the current value from the host's data.
  - `industrial.highlight`: a part of an entity (`entity:<x>/part:<y>`), drawn as the entity highlight is.
  - `industrial.cutaway`, `mode: variant`: the app's own cutaway model in place of the whole one
    (`IndustrialCutaways`, `IndustrialCutawayController`). `mode: xray` is refused: SceneCore 1.0.1 has a translucent
    material override but no clip plane, and the override has not been checked on the emulator or a device.
  - `industrial.voiceField`: dictated, read back in full, confirmed by "Done" or its button, editable with "Change";
    "Stop" and "Dictate" stop and start listening. While it listens it captures speech, so a remark with a view's
    label in it ("runs back to normal") is dictated, never run as that command.
  - `industrial.numberConfirm`: a number read by hand, read back, confirmed digit by digit, refused out of `range`;
    it sets the host's field and never runs an action, so the record goes out through the view's held submit (a view
    with a number and no held button is refused). A comma is refused: "1,450" is ambiguous.
  - `IndustrialScene(host, cutaways, session, eye, entityPose)` draws the 3D content in Full Space;
    `IndustrialSizes` is the kit's layout estimate: low enough for the pump views on the XREAL Aura, wide enough that a
    field's text is never cut off.
  - `IndustrialToolKit.kit`: the kit's entry in the agent tools' node catalog (`XrNodeCatalog.core.plus(...)`), each
    node with a description and a JSON Schema of its properties.
  - Unit, size and screenshot tests for every node. Not yet checked on a device.
- **Examples**: [examples/pump-alarm](examples/pump-alarm/README.md), generated views on synthetic data: three
  identical pumps, pump B's temperature in alarm, and five views (the pump fixtures: overview, details, sensor,
  record, note) shown by `toolkit-render` once the default pre-display check has passed them for `IndustrialGlasses`
  and the detected device profile. The data is generated (`FakeDataSource`), the app registers the actions (Submit is
  held to confirm and refuses an empty record) and keeps an audit log, the buttons are voice phrases, and kit nodes
  use their fallbacks. On Android XR the pumps (a generic model with CC0 PBR textures, under 2 MB, with the scripts
  that build it) stand at full size on low concrete pads, placed once from the head pose; pump B is outlined in the
  alarm colour from the view's anchor, and the renderer puts the cards in their own panels at their slots' poses,
  below the line of sight to pump B. Its tests check every view under
  both rule profiles and all five device profiles, the full check with simulated hands, the data, the layout and the
  models, and draw the app with Robolectric. CI builds and tests it. Tested on the emulator; expected to work on
  Android XR devices, not yet tested on one.
- **Examples**: the pump-alarm example's full flow, with the [industrial kit](docs/kit-industrial.md): the details'
  trend is `industrial.trend` (30 minutes of synthetic points and the alarm line); the sensor view shows pump B's
  cutaway in place of the whole pump (`industrial.cutaway`, `mode: variant`: a second model, `pump-cutaway.glb`, built
  by `make_pump.py --cutaway`, 2.1 MB, the casing and discharge cut open to the sensor's probe) with the sensor
  highlighted on it, once, and the compact card that says its position is indicative; the record's reading is confirmed
  digit by digit and its note dictated and confirmed, and Submit is held (or confirmed in two steps by voice) and
  refuses an empty record; a record submitted clears the fields and goes back to the overview. The record and note views
  anchor to pump B, so their cards go below it, never over the pumps. Both pump models now have the temperature sensor.
  The pumps and the sensor are in a `FixedPoseLocator`, the view transition has the app's `InputArbiter`, and "Swap view
  in 2 s (test)" in the status strip is for the device check of a pinch held across a swap. A debug build takes speech
  typed in with adb for the emulator. The pump note's button is "Save note" (in the fixture too), no longer a second
  "Done" beside the voice field's. Tested on the emulator; the device checks (D1 to D10) are still to be run on the
  XREAL Aura.

### Changed

- **Build**: CI checks every committed text file and the new commits' messages for product-, deployment- or
  organisation-specific terms (`scripts/check-terms.py`). The term list is not in the repository: CI reads it from a
  secret, and a hit is reported by file, line and the term's number only. Pull requests from forks skip the check.
  See [Contributing](CONTRIBUTING.md#product-specific-terms).
- **Docs**: device support tiers, the same in the README, the Godot docs and the add-on README. The Kotlin libraries
  are **tested** on an XREAL Aura; other Android XR devices, and the Godot plugin on Android XR, Meta Quest and Pico,
  are **expected to work (untested)**; display glasses are not supported by the spatial core. The README no longer
  says the Godot plugin supports Quest and Pico, and that the Kotlin libraries do not run on Quest or Pico is marked
  as inferred from the platform documentation, not tried on those headsets.
- **Docs and agent skill**: three rules an app built with the skill got wrong on an XREAL Aura.
  - Place content from the head pose: on a device the eye is `HandsFrame.head` (device tracking on), taken once at the
    first frame where it is non-null. Never derive it from the main panel's pose, which can sit at the ActivitySpace
    origin and put content about a metre below the head. An eye estimated in front of the main panel is for the
    emulator only, behind an explicit switch. New gotcha: "Place from the head pose, not the main panel".
  - Don't leave a large empty main panel behind spatial panels: put the UI in it, size it to its content or hide it,
    and keep its move bar in view. Declare `android:configChanges` so a resize does not restart the activity. New
    gotcha: "Don't leave an empty main panel"; the restart gotcha now gives the `configChanges` line.
  - Grabbable models: parent them to ActivitySpace, manipulate them with `ModelBounds` and
    `applyManipulation(transform, bounds)`, set the start transform once and never compute a new placement every frame.
  - SKILL.md "On a real device" has six items and a snippet for placing a model from the head; `check-skill.py` allows
    the SceneCore names `GltfModelEntity`, `scene` and `activitySpace`.
- **Sample**: `SidePanels.ViewBudgetDeg` is the XREAL Aura profile's `viewBudgetHDeg` (still 55 degrees). In Device
  mode with Diagnostics on, the status line shows the detected device profile, and the log has its evidence.
- **Sample**: on a device, the flat card (the Manipulation tab's panel card) and the Far pinch screen take the system's
  pointer too, so the wearer sees one cursor, the system's, everywhere.
  - The card and its handle panels feed a `SystemRayInput` through an `InteractableComponent` on each panel. The card
    draws no dot of its own, and its handles reach 2.5 degrees with a larger hit area, as the vice's do.
  - The Far pinch panel takes system clicks by default. **Input: toolkit ray** switches back to the toolkit's
    `FarPointer`, with its own cursor.
  - Simulated mode and replay still use the toolkit's ray.
  - The vice page's text no longer mentions a dot for your ray.
  - Checked on the Android XR emulator with its mouse, which is a system pointer: the vice and the card drag, and the
    Far pinch buttons click.
  - The screenshots are unchanged.

### Fixed

- **Render**: a pinch held when the view changes no longer clicks a control of the new view through the toolkit's
  engines. New `XrUiTargetEngines` (made for each view) treated a near pinch already held at their first update as a
  new pinch, so its release clicked the button under it in the new view.
  - They now wait for the hands, as the Godot plugin's renderer does: nothing triggers for `armDelayMs` (250 ms, the
    Godot plugin's `ArmDelayMs`) after their first update, and then until no finger or pinch holds a control down
    (`arming`). A press that began while they wait triggers nothing. `reset()` makes them wait again, and
    `XrUiTargetEngines(targets, config, armDelayMs)` sets another delay.
  - The geometry probe waits out the delay before its first press, and `SimTargetSweep` starts with the hands away
    for 500 ms, so both still press every control once.
  - The Compose renderer was already safe, and new tests (`XrUiViewSwapTest`) now cover it: a touch, a mouse button
    or the confirm key held across a new view (also the same description shown again, and a card drawn alone as a
    spatial panel draws it) never holds the new view's button, and TalkBack or voice armed on the old view confirm
    nothing on the new one. A new press still does. See
    [a press held across a new view](docs/render.md#a-press-held-across-a-new-view).
- **Tests**: the allocation budget tests no longer fail now and then on a busy machine. On CI, the "no hand" budget of
  `HandMenuEngine.update` (2 B/frame; it allocates 1.3) once read 3.7. The extra bytes, about 47 KB, match what a
  local run under load shows: the JIT has the test thread load classes (`Ray3`, `FarHit`) in the middle of the
  measurement, at a time that depends on the load. The helper now reports the median measured pass instead of the
  average of all passes, so a one-off like that is left out. Every pass replays the same frames, so the budgets and
  the baseline figures are unchanged. A new test in `AllocationsTest` checks that a 64 KB one-off is left out.
- **Spec**: a `\u` escape takes ASCII hex digits only. Other scripts' digits and fullwidth letters were read as hex
  digits (`"\u٠٠٤١"` as `A`); they are now `json.syntax`. New fixtures cover both, and valid ASCII escapes.
- **Spec**: a syntax error at an emoji or another character outside the Basic Multilingual Plane names the whole
  character and its code point (`unexpected '🚀' (U+1F680)`). The message held half of its surrogate pair, which a
  strict UTF-8 encoder refuses. Every syntax message now gives the code point. Kotlin and the Godot plugin agree.
- **Sample**: in Device mode the main window no longer grows, shrinks and turns when you switch tabs.
  - Before, each tab with side panels narrowed the main panel and turned it about the eye by an angle that depended on
    the tab (6 to 11 degrees on the emulator), and each tab without them (Gallery and the others) put it back.
  - Now the main panel is laid out once, when Device mode starts and Full Space has settled. It is sized and turned so
    that the widest tab's column of side panels fits in about 55 degrees, and it stays that way on every tab. A tab
    only shows or hides its own side panels in the place kept for them on the right.
  - Switching back to Simulated mode keeps the same window.
  - The panel stays landscape (at least 1.15 times as wide as tall), and is never laid out again in the same process,
    so an activity restart does not narrow it twice.
  - `SidePanelsTest` checks that every tab gets the same main panel, and that each tab's column fits the view on the
    Aura. On the emulator, all 16 tabs show the main panel at the same place and size.
  - The screenshots are unchanged.
- **Sample**: the Solvers demo steps its auto-play on the frame clock, as the Stick demo does, instead of on
  wall-clock delays, so the screenshot tests run it on their virtual time. `shell-09.png` is now the same on every run,
  also under load; the other screenshots are unchanged.

## [0.10.1] - 2026-12-30

Bounds handles are easy to take from afar. On an XREAL Aura the scale handles of the sample's vice were very hard to
select with the system's pointer at about a metre. A handle there was a 1.2 cm panel, under 1 degree across, too small
a target for a hand ray that jitters by about that much. Patch release: the new reach is off unless an app turns it
on, and is new API only (nothing changed or removed). Kotlin only; the Godot plugin is unchanged (still 0.5.1), since
its handle reach in metres is unchanged and the new setting is opt-in.

### Added

- **toolkit-solvers**: `BoundsControl.farRadiusDeg` (0 by default, 2.5 suggested on a device). A hand ray, the
  toolkit's or the system's (`ObjectManipulator.systemRay`), passing within this angle of a handle grabs and hovers
  it, up to `BoundsControl.MaxAngularReachFraction` (0.45) of the box's middle side, so the middle of each face still
  grabs the object. The nearest handle wins, measured as a fraction of each handle's reach; with the setting at 0 that
  is the same choice as before. `BoundsControl.farRadius(box, distanceM)` gives the reach at a distance. Tests: a
  ray 2 degrees off a corner of the vice takes that corner at 1 m and 1.5 m (it missed at 1.5 m before); the middle
  of a face is still the body's; a press in a hit margin beyond every handle's reach grabs the body.
- An allocation budget for a handle hovered by the system's pointer with the angular reach (6,398 B per frame, the
  same with the reach as without: most of it is the handle list).
- **Sample**: the vice's handles keep about 2 degrees across (1.2 to 5 cm) and reach 2.5 degrees. Each handle's panel
  is twice the handle's size, its margin clear, and feeds the model's `SystemRayInput`, so the system's pointer has a
  larger target. Each press and release on a handle is logged with its panel. The screenshots are unchanged.

## [0.10.0] - 2026-12-30

One pointer on a device. On an XREAL Aura the wearer saw two white dots on the sample's vice: a big one (the system's
cursor), which they aimed with and which did nothing, and a small one (the toolkit's own hand ray, a few degrees
off), which grabbed. The sample's log showed the system's press on the model while the toolkit's ray had not been on
it for 13 seconds. Now the system's own pointer grabs 3D models from afar, and the toolkit's ray steps aside. On the
Aura, each of eight presses with the system's pointer grabbed the vice, and drag, push, pull and release followed. New API
only; nothing changed or removed, and an `ObjectManipulator` without `systemRay` behaves as before. Kotlin only: Godot's
OpenXR has no system cursor on an app's 3D content, so the Godot plugin is unchanged (still 0.5.1).

### Added

- **toolkit-solvers**: `ObjectManipulator.systemRay` (`SystemRayInput`, null by default). It is fed by an
  `InteractableComponent` on the model's entity: `SystemRayInput.interactableComponent(session)`, or
  `SystemRayInput.onEvent(InputEvent)` for your own. Once active (the component attached, or the first event), far
  grabs follow the system's pointer. Its press on the entity grabs it, its ray drags it, the ray's origin pushes and
  pulls it, and its release ends the grab, with no hand tracking needed.
- **toolkit-solvers**: in that mode the toolkit's own ray no longer grabs, hovers or marks the model from afar, so the
  two sources cannot both start a grab. `rayHits` leaves the model out, because the system draws its own cursor there:
  an app that draws a dot at every `rayHits` entry shows one pointer.
- **toolkit-solvers**: near grabs and the second hand of a two-handed grab still come from the hand frames, and a
  system press at the object (within `nearGrabM`) is left to the near grab. Until the input is active, the toolkit's
  ray works as before (simulated hands, recordings). See
  [manipulation: the system's pointer](docs/manipulation.md#the-systems-pointer).
- **toolkit-solvers**: `SystemRayInput` (pure Kotlin: `onEvent(side, action, origin, direction, timeMs)`, `active`,
  `activate`, `clear`, `ray`, `isPressed`, `isHovering`), `SystemRayAction` and `SystemRayConfig`:
  - `hoverHoldMs` (100): the system sends an exit and a new enter within about a millisecond as its ray crosses the
    mesh's edges.
  - `pressTimeoutMs` (0, off).
  - `drawCursor` (false): a development build that drew the app's dot on the system's ray showed two dots on the Aura,
    close together but apart, next to the system's own cursor.
- An allocation budget for a far grab by the system's pointer (690 B per frame, one event and one update).
- **Sample**: the Device manipulation page's vice takes the system's pointer, and draws no dot of its own while the
  system's pointer serves it.
  - It logs each press and release, one move in 30, and each change of the dots it draws, under `XrToolkitHands`.
  - Its dot, still drawn for the toolkit's ray when there is no system pointer, is now a tiny glTF model, which the
    system's ray passes through.
  - The bounds handles feed the same input, so the system's pointer can press them too.
  - The screenshots are unchanged.

### Changed

- Docs: [manipulation: the system's pointer](docs/manipulation.md#the-systems-pointer) and
  [far interaction: 3D objects and the system's cursor](docs/far-interaction.md#3d-objects-and-the-systems-cursor)
  describe one pointer on a device. The gotchas
  [the system's cursor is not your ray](docs/android-xr-gotchas.md#the-systems-cursor-is-not-your-ray) and
  [the system's cursor passes through 3D models](docs/android-xr-gotchas.md#the-systems-cursor-passes-through-3d-models)
  give the recommended setup. The skill's "On a real device" now says to use `systemRay` and to show one cursor.

## [0.9.1] - 2026-12-29

A far pinch now grabs the object the wearer was pointing at. On an XREAL Aura a small model 1 to 1.5 m away was hard to
grab from afar even with the ray's dot on it. Closing the fingers can move the hand ray by a few degrees, and the grab
tested only the ray on the frame the pinch was recognised, by which time it may have slipped off the object (shown with
scripted drift in unit tests, conformance and the emulator; the amount of drift on the device is not measured yet). Patch
release: the fix is on by default and its tuning is new API only (nothing changed or removed). Godot plugin 0.5.1 is
released alongside with the same fix.

### Fixed

- **toolkit-solvers**: `ObjectManipulator` grabs from afar when a pinch starts within `farGrabGraceMs` (200 ms) of the
  ray last being on the object (with `rayPaddingDeg`, the hover the app draws), while the ray is still within
  `farGrabGraceDeg` (5 degrees) beyond the padding. The grab starts from the ray as it is, so the object does not
  jump. A pinch that starts with the ray away from the object, or after the grace, still never grabs it. Set
  `farGrabGraceMs = 0` for the behaviour before. See [how a far grab starts](docs/manipulation.md#how-a-far-grab-starts).
- **Godot plugin 0.5.1**: the same in the C# core's `ObjectManipulator` (`FarGrabGraceMs`, `FarGrabGraceDeg`), and
  `XrObjectManipulator`'s arbitration keeps the hand during the grace.

### Added

- **toolkit-solvers**: `ObjectManipulator.farGrabGraceMs`, `farGrabGraceDeg` and `farGrabGrace(side, ray, timeMs)`:
  the grace test alone, giving the object's distance along the ray (or null), for an `InputArbiter` recipe
  (`rayHit(ray) ?: farGrabGrace(...)`): an object in its grace keeps the hand, so a panel behind it does not take the
  pinch, while a panel in front still does.
- **Godot plugin 0.5.1**: `ObjectManipulator.FarGrabGraceMs`, `FarGrabGraceDeg` and `FarGrabGrace` in the C# core;
  `XrObjectManipulator.FarGrabGraceMs` and `FarGrabGraceDeg` (exported).
- Conformance cases `manip-far-drift`, `manip-far-drift-no-grace`, `manip-far-drift-short-grace` and
  `manip-far-drift-narrow-grace` (a new recording: the ray leaves a small box as the fingers close; the last two pin
  the time and angle bounds), in Kotlin and C#. The existing expected files are unchanged: in them every far pinch starts with
  the ray on the box. `object-manipulation` takes the scene keys `farGrabGraceMs` and `farGrabGraceDeg`.
- Allocation budgets for `farGrabGrace` (Kotlin 610 B per frame; C# 0).
- **Sample**: the manipulation pages log one line per pinch start under `XrToolkitHands` (phase, whether the ray was
  on the object, how long since it last was, the pinch gap), to see on a device why a far pinch did or did not grab.
  The Manipulation tab takes `--ef manipFarDriftM <m>`: a far-grab check with the cube 1.4 m away and the hand
  drifting while it pinches (`--el manipFarGraceMs 0` shows the miss without the grace). The screenshots are unchanged.

### Changed

- Docs: the `InputArbiter` recipe in [far interaction](docs/far-interaction.md#several-engines-on-one-hand-inputarbiter)
  claims the hand for an object in its far-grab grace; new gotcha
  [closing a pinch moves the ray](docs/android-xr-gotchas.md#closing-a-pinch-moves-the-ray); the skill says the same.

## [0.9.0] - 2026-12-29

Steadier grabs and 3D objects that are easy to point at, after testing on an XREAL Aura: a held glTF model trembled with
the hand tracking's jitter, a small model was hard to point at from a distance, and the dot the wearer aimed with
landed on the panel behind it. That dot is the system's cursor, which passes through a glTF model that has no
`InteractableComponent` (shown on the Android XR emulator with its mouse pointer; to be confirmed with hands on a
device). New API only (`ManipulationSmoothing`, three members of `ObjectManipulator` and
`ArCoreHandSource.enableDeviceTracking`); nothing changed or removed, and every new setting is off unless an app turns
it on, so existing apps behave as before. Godot plugin 0.5.0 is released alongside with the same additions.

### Added

- **toolkit-solvers**: `ObjectManipulator.smoothing` (`ManipulationSmoothing`, null by default): a One-Euro filter on
  the held object's position, rotation and two-handed scale, on the frames' timestamps (the same at any frame rate),
  and a tracking grace (150 ms) that keeps a holding hand holding through a short loss of tracking. On release the
  object stays where it was drawn. Defaults (`positionMinCutoffHz` 1, `positionBeta` 10, `rotationMinCutoffHz` 1,
  `rotationBeta` 1.5, `scaleMinCutoffHz` 1, `scaleBeta` 3, `derivativeCutoffHz` 1) are starting points; on hands with
  3 mm of jitter they cut the held object's spread to about a quarter and lag about 1 cm at 1 m/s. See
  [manipulation: smoothing](docs/manipulation.md#smoothing).
- **toolkit-solvers**: `ObjectManipulator.rayPaddingDeg` (0 by default) and `ObjectManipulator.rayHit(ray)`: a hand ray
  that passes within that angle of the bounds hits them, for far grabs, hover and `rayHits` (drawn on the bounds, at
  the point nearest the ray); `rayHit` is the same test for comparing the object with other targets on the ray. See
  [pointing at 3D objects](docs/manipulation.md#pointing-at-3d-objects).
- **toolkit-core**: `ArCoreHandSource.enableDeviceTracking(session)` turns device tracking on (other settings kept),
  so `HandsFrame.head` has the head pose. Without it the palm-up hand menu never appears on a device.
- **Godot plugin 0.5.0**: `ManipulationSmoothing`, `ObjectManipulator.Smoothing`, `RayPaddingDeg` and `RayHit` in the C#
  core; `XrObjectManipulator.Smooth`, `Smoothing` and `RayPaddingDeg`, and its arbitration and occlusion tests use the
  padded hit. Conformance cases `manip-near-smoothed`, `manip-two-hands-smoothed` and `manip-far-padded` (on the
  existing recordings; the existing expected files are unchanged) keep Kotlin and C# in step.
- Allocation budgets for the smoothed and padded manipulator (Kotlin: near 511 B, far 1,314 B per frame; C#: 623 B).
- **Sample**: the Manipulation tab takes `--ef manipJitterMm <mm>` (simulated tracking jitter on its hands) and
  `--ez manipSmooth true` (smoothing on), and logs how much the held cube moves per frame, for comparing the two.
- Docs: [Android XR gotchas](docs/android-xr-gotchas.md) "No head pose without device tracking" and "The system's
  cursor passes through 3D models", and arm's-reach placement in "Objects out of reach";
  [far interaction: 3D objects and the system's cursor](docs/far-interaction.md#3d-objects-and-the-systems-cursor).
  The skill has a new "On a real device" section (device tracking, reach, a cursor, smoothing).
- **Examples**: [examples/maintenance-app](examples/maintenance-app/README.md), a maintenance app an AI coding agent
  generated from the starter with the toolkit's skill (procedure card, Next, Back and Confirm in a dock, a palm-up
  hand menu and voice, a glTF model to grab and scale, simulated-hand tests). Its README has the prompt, every
  follow-up prompt and every manual change. CI builds and tests it against the toolkit modules of the same commit.

- An allocation budget test for `RenderedPanel` (`SolverAllocationTest.renderedPanel`): `RenderedPanel.of` 35 B per
  frame, `toSize` and `toDrawn` none. [Performance](docs/performance.md#baseline) and [solvers](docs/solvers.md#beside-a-panel)
  say what a per-frame `RenderedPanelProbe.read()` allocates.

### Changed

- **Sample**: Device mode turns on smoothing and 1.5 degrees of ray padding for the vice and the card, gives the vice
  an `InteractableComponent` so the system's pointer stops at it instead of passing through to a panel behind (seen
  with the emulator's mouse pointer), and
  turns device tracking on with `ArCoreHandSource.enableDeviceTracking`. The screenshots are unchanged.
- Docs: the `InputArbiter` recipe in [far interaction](docs/far-interaction.md#several-engines-on-one-hand-inputarbiter)
  gave panels a higher priority than objects, so a panel behind an object took the hand through it. It now gives them
  the same priority (the nearer wins) and uses `ObjectManipulator.rayHit`; `ArbitrationTest` covers both.
- The getting-started snippet and the starter's release hand source note turn device tracking on.

## [0.8.0] - 2026-12-28

A panel's frame as the wearer sees it. In Full Space Android XR can draw a panel larger than its pose, scale and size
report, so content placed beside the reported rectangle lands on the panel; the sample worked round it with a probe
entity, and the probe is now in toolkit-solvers. New API only (`RenderedPanel` and `RenderedPanelProbe`); nothing
changed or removed. The Godot plugin is unchanged (0.4.0).

### Added

- **toolkit-solvers**: `RenderedPanelProbe(session, panel)` with `read()`, and `RenderedPanel` (`pose`, `widthM`,
  `heightM`, `scale`, `toSize(drawnM)`, `toDrawn(sizeM)`, `of(childPose, childScale, sizeWidthM, sizeHeightM)`). The
  probe keeps one empty child entity at the panel's centre, made on the first `read()` and reused after that, whose
  ActivitySpace pose and scale include the system's Full Space scale (about 1.75 times on the Android XR emulator and
  on an XREAL Aura); `read()` returns the panel's centre, its width and height as drawn, and that scale.
  `RenderedPanel` is pure and unit-tested. See [solvers: beside a panel](docs/solvers.md#beside-a-panel).

### Changed

- **Sample**: Device mode reads the main panel through `RenderedPanelProbe` and builds its side slots
  (`SidePanels`) from `RenderedPanel` instead of its own probe and `MainPanel` type. Layout unchanged.
- Docs: the [Android XR gotcha](docs/android-xr-gotchas.md#full-space-draws-a-panel-larger-than-it-reports) about
  Full Space's render scale points at the new API.

## [0.7.0] - 2026-12-28

3D models: the manipulation, placement and solver pieces were built for SceneCore entities, and now there is the
adapter for a glTF model whose origin is not the centre of its bounds, and the sample's Device mode uses a real 3D
model. New API only (`ModelBounds` and four functions in toolkit-solvers, `PinchDragStick.followHand` in
toolkit-core); nothing changed or removed. The Godot plugin 0.4.0 is released alongside, with `FollowHand`.

### Added

- **toolkit-solvers**: `ModelBounds` (a model's bounding box in model space: `centre`, `halfExtents`, `of(min, max)`,
  `entityPose(transform)`, `transformOf(entityPose, scale)`, `box(transform)`), `GltfModelEntity.modelBounds()`,
  `BoundingBox.toModelBounds()`, and `Entity.applyManipulation(transform, bounds)` /
  `Entity.manipulationTransform(bounds)`. `ObjectManipulator` and `BoundsControl` treat a transform's pose as the
  centre of the bounds; these put a model whose origin is elsewhere (usually the middle of its base) where its bounds
  are, so what is hit tested is the model's own bounding box. See [manipulation](docs/manipulation.md#3d-models).
- **Sample**: a 3D model, "Bench Vice 01" from Poly Haven (CC0, 0.77 MB GLB; see NOTICE). In Device mode the
  Manipulation tab holds it at arm's reach (near grab, far grab with a ray marker, two-hand scale and turn), with an
  app bar (Adjust, Done, Reset), handles round its bounding box turned to the eye, the box drawn as an outline (a glTF
  model the sample writes in code), and buttons for the constraints (vertical axis only, scale limits, face me); a
  switch shows the earlier panel card. Placement places the model on a floor, a table or a wall and anchors it on the
  Jetpack `AnchorSpace` (a switch places the card). Solvers snaps the model where you look, with a constant-view-size
  label above it and the arrow pointing back to it. Gallery clips of the first two, recorded on the Android XR
  emulator: `manipulation-3d` and `placement-3d`.
- **toolkit-core** and the **Godot plugin**: `PinchDragStick.followHand` (`FollowHand` in C# and on `XrPinchStick`, off by
  default) lets the stick's centre trail a hand that moves past full deflection, so moving back eases the stick at once
  instead of after the overshoot is undone. `PinchDragStick.center` says where to draw it. The Godot
  plugin's is in 0.4.0.
- Docs: [Android XR gotchas](docs/android-xr-gotchas.md), what to watch for on real hardware (panel corner rounding,
  Full Space render scale, per-frame resizes, field of view, input, additive glows in Godot and tooling), and 3D models
  (a glTF entity needs a parent, loads are cancelled when Full Space starts, models are drawn in metres).

### Fixed

- **Sample**, Device mode: resizing the main panel could restart the activity, which sized it up and fitted it again,
  about once a second (seen on the emulator), and a main panel fitted narrower than tall crashed on an XREAL Aura in
  the system's layout. The main panel is now sized up once per process, in Full Space, and never fitted narrower than
  1.15 times its height.
- **Sample**, Device mode: in Home Space SceneCore draws nothing but the main panel, so the secondary panels and the
  3D model disappeared when the system put the app there. Device mode now asks for Full Space again whenever it is
  lost, and the status line says so.

## [0.6.1] - 2026-12-28

A patch release: bounds handles grab the handle under the ray, and the sample's Device-mode panels are no longer cut
off on a headset. The only API change is an addition (`BoundsControl.nearRadius`, `farRadius` and
`MaxRadiusFraction`); the handle hit test's choice changes as listed under Fixed. The Godot plugin 0.3.1 is released
alongside with the same fix.

### Added

- A documentation site, <https://datameshai.github.io/datamesh-xr-toolkit/> (MkDocs Material from `docs/`, deployed
  to GitHub Pages by the `Docs` workflow), with a UX building-blocks gallery: every component as a short looping clip
  recorded from the sample on simulated hands, and Godot clips. README.md shows six of them as animated previews;
  `scripts/record-blocks.sh` regenerates them (see docs/releasing.md).
- **toolkit-solvers**: `BoundsControl.nearRadius(box)` and `farRadius(box)`, the reach a handle of that box has (for
  drawing it), and `BoundsControl.MaxRadiusFraction` (0.4).

### Changed

- README states 0.6 and the Godot plugin 0.3 in its status line and Godot section; a new CI check,
  `scripts/check-readme.py`, fails when README.md falls behind `VERSION_NAME` or the plugin version.
- **Sample** on a headset: Device mode makes the main panel larger (at least 0.85 m by 0.53 m) and lays it out about
  1100 dp wide, with text and targets drawn larger to fill it (1.3 times on an XREAL Aura); the tabs are a scrolling rail on wide windows (the tab row stays on a phone held upright) and every tab
  scrolls instead of being clipped. Device mode's secondary panels (far target, near menu, grab card, dwell buttons,
  surface panel, readout) start beside the main panel instead of ahead of the head, follow it when the system moves
  or resizes it, and are removed when their tab is left. The main panel's pose and size are read through a child
  entity, since in Full Space the system can draw it scaled while the panel reports itself unscaled. `am start` with a
  `tab` extra switches tabs in a running sample.

### Fixed

- **toolkit-solvers**: `BoundsControl.hitTest(box, ray)` took the handle nearest along the ray among all handles
  within `farRadiusM` (5 cm), so aiming a little inside a card's corner could grab the side's rotate handle and turn
  the card instead of scaling it, and at a small scale every point of the card was within some handle's reach. It now
  takes the handle the ray passes nearest (handles within a fifth of the radius of that one count as a tie, resolved
  along the ray, as for a flat box's front and back corners), and both hit tests cap a handle's reach at
  `MaxRadiusFraction` of the box's middle side, so the object stays grabbable between its handles at any scale.
- **Sample**, Device mode on a headset: secondary panels were cut off. SceneCore rounds every panel's corners by 4 cm
  by default (at most half its shorter side), which cut away the corners of the grab card (where its corner handles
  were drawn), the hand menu, the near menu, the app bar (drawn as a circle) and the other small panels. Panels now
  have square corners and draw their own rounded glass. Every panel was also resized on every frame (its size reads
  back rounded to whole pixels), which now happens only when its size changes; content taller than its panel (text at
  a large font scale) is shrunk to fit instead of cut off. The grab card scales as an entity about its centre (half
  to twice its size) instead of being resized, and in Adjust each handle is a small panel of its own at the place the
  hit test uses, so no handle is cut off and each stays the same size at any scale.
- **Sample**, Device mode on glasses: a tab's side panels could sit outside the view while the wearer looked at the
  main panel. They now stand in one column right of the main panel (the readout, the dwell buttons and the surface
  panel moved from the left), and on a tab with such a column the main panel is made narrower and turned about the
  eye so that it and the column span at most 55 degrees, centred on the starting view (about 1.15 m wide as drawn
  instead of 1.5 m on an XREAL Aura). Tabs without side panels get the full-size main panel back.
- **Godot plugin** (0.3.1): `BoundsControl.HitTest(box, ray)` and `HitTest(box, point)` changed as in
  toolkit-solvers, with `NearRadius`, `FarRadius` and `MaxRadiusFraction`.

## [0.6.0] - 2026-12-28

Godot parity for object manipulation, input modality and arbitration, a horizontal focus row, a focusable slider,
fewer recompositions for equal lists, and an agent skill that is complete on its own and checked against the public API.
All API changes are additions. Two behaviour changes are listed under Changed. The Godot plugin 0.3.0 is released
alongside (see **Godot plugin**).

### Added

- **toolkit-ui**
  - `XrFocusRow(commands, modifier, initialFocus, requestFocus)` and a slot overload: the horizontal `XrFocusList`, a
    row of equal-width commands for a touchpad or D-pad. Same rules as the list (one focus target, a remembered
    index, disabled commands skipped, the confirm key runs once per press, the ends left to the screen) with left and
    right (mirrored right-to-left); up and down are left to the screen. `requestFocus = false` leaves the first focus
    to another control; the slot runs in a `RowScope`, so items can take `Modifier.weight`. See
    [focus row](docs/commands.md#focus-row).
  - `XrDialog(title, body, actions, state: (index) -> InteractionState, modifier)`: the dialog driven by an
    `InteractionState` per action, as `HandMenu(commands, state)`: a disabled state disables the action, a heard state
    shows the heard ring. See [interaction state](docs/interaction-state.md#components-that-take-a-state-toolkit-ui).
- **Sample**: the Focus list tab adds a focus row of step commands above the list (with `requestFocus = false`); the
  scripted D-pad moves up from the list onto the row, along it, runs a command and comes back. Screenshots
  `focus-row-<preset>.png`, `focus-row-demo.png` and `slider-focused.png`.
- **Documentation**: the agent skill has a project setup reference (repositories, plugins, the compileSdk 37.1
  syntax, test options and known-good versions from the starter template), states the current toolkit version and
  where to find newer ones, and gives complete wiring and test examples (imports, the hand menu's scale, starting and
  stopping the hands on the main thread, and a unit test that pokes a hand menu button).
- **Build**: `scripts/check-skill.py` checks that the agent skill (SKILL.md and its references) names only public
  API: every type, member and `com.datamesh.xr` import must be in the `api/` dumps (or the Godot plugin's C#
  sources), every module named must exist, and the stated toolkit version must equal `VERSION_NAME`. CI runs it, with
  its self-test, next to the link and snippet checks.
- **Build and tests**
  - Conformance: script cases (`"recording": null` and a `script` of steps, one expected line per step) for the new
    subjects `input-modality` and `input-arbiter`, eight cases, run by the Kotlin and C# runners. Both runners read
    the subject before the recording, so an unknown script case is skipped. Existing cases are unchanged.
- **Godot plugin** (0.3.0)
  - Object manipulation in the pure C# core (namespace `DataMesh.Xr.Solvers.Manipulation`), the same names, defaults
    and semantics as toolkit-solvers: `ObjectManipulator` (`Config`, `Transform`, `HalfExtents`, `Bounds`,
    `TransformConstraints`, `Box`, `Update(HandsFrame)`, `Release()`) with `ObjectManipulatorConfig`,
    `ManipulationPhase`, `ManipulationState`, `ManipulationTransform`, `OrientedBox`, `ManipulationConstraints` and
    `ManipulationMath`; `BoundsControl` with `BoundsControlConfig`, `BoundsHandle` and `BoundsHandleKind`;
    `AppBarPlacement`; the constraints `TransformConstraint` (an abstract class: `Apply`, virtual `Start`),
    `TransformConstraints` (`MoveAxes`, `RotationAxes`, `FaceUser`, `FixedDistance`, `FixedRotationToUser`,
    `FixedRotationToWorld`, `OnlyIn`), `ConstraintContext` and `ConstraintSpace`. `XrAppBarLayout` (the app bar's
    layout numbers) sits beside the themes in `DataMesh.Xr.Themes`. Allocation budgets: 623 and 625 B/frame (the state
    record and the maps of rays and ray hits).
  - Conformance subject `object-manipulation` (both hands and the head; scene: object pose, half extents, optional
    transform constraints by factory name and visible bounds; output: phase, position, rotation, scale), with five
    cases: near grab carried and turned, the same with `moveAxes` and `faceUser`, far grab pulled closer, two-handed
    scale and turn, and a dragged scale handle; both implementations pass them. Existing cases are unchanged.
  - Core: `InputModality`, `ModalityConfig`, `InputModalityTracker(config, clock)` (`Active` and an `ActiveChanged`
    event in place of the Kotlin `StateFlow`), `Interactor.ToInputModality()` and `InputArbiter` (`Claim`, `Release`,
    `Owner`, `FrameFor`, `Reset`), with the Kotlin rules and defaults.
  - `XrInputModality`: the active modality from mouse, touch, `ui_*` keys and the D-pad, gamepads and XR controller
    buttons (a headset's own gamepad and hands seen as controllers excluded), and from the add-on's buttons, hand
    menu, far pointer and voice commands; `ActiveChanged` signal. `XrDevice.IsHeadsetGamepad(name)`.
  - `Arbiter` and `ArbiterPriority` on `XrHandMenu`, `XrFarPointer` and `XrPinchStick`: an optional shared
    `InputArbiter`; unset, the nodes behave as before. `XrHandClaims` is unchanged.
  - See [Godot plugin](docs/godot.md#input-modality-and-arbitration).
  - Object manipulation nodes on the core's `ObjectManipulator`: `XrObjectManipulator` grabs, moves, turns and
    scales any `Node3D` (near, with the hand ray, two hands), with exported settings, `TransformConstraints` from
    code, optional `Arbiter` / `ArbiterPriority` (as on the other hand nodes) and the signals `GrabStarted` / `GrabEnded`; `XrBoundsControl`
    draws the bounds with scale and rotate handles (meshes made at run time) and makes them grabbable;
    `XrAppBar` places Adjust / Done and Remove buttons under the object (labels from the app) with the signals
    `AdjustPressed`, `DonePressed` and `RemovePressed`. Grabs give way to buttons and far-ray blockers. Physics
    pickup and throwing stay with Godot XR Tools. See [docs/godot.md](docs/godot.md#object-manipulation).
  - An object with an `XrObjectManipulator` stops `XrFarPointer` rays, like a blocking panel.
  - The demo has a cube to grab, adjust and pull with the ray; new headless test `test_manipulation`; screenshot
    `godot-manipulation.png` (the demo's other two screenshots now show the cube).
  - docs/godot.md explains why there is no screen-reader support for 3D nodes yet
    ([Accessibility](docs/godot.md#accessibility)).

### Changed

- **toolkit-ui**: behaviour change: `XrSlider` is now in the keyboard, D-pad and touchpad focus order (not when
  disabled, never in touch mode), drawn with the focus look. Left and right move the value one stop, or 5 % of the
  range when continuous, and call `onValueChangeFinished` on key up; up and down are left to the screen. A screen that
  moved focus past a slider with the D-pad now stops on it.
- **toolkit-ui**: a Compose compiler stability configuration (`toolkit-ui/compose-stability.conf`) declares
  `kotlin.collections.List`, `PressVisual` and `XrCommand` stable, so components compare such parameters with `equals`:
  `HandMenu(commands, visuals)` handed a new but equal visuals list on every frame (as `HandMenuEngine` returns) no
  longer recomposes (120 of 120 frames before, 0 now). The same holds for every `List` parameter with stable elements.
  No signature changes; the drawing is the same. Commands rebuilt with new `onClick` lambdas still recompose, and a
  list changed in place still does not (pass a new list).

## [0.5.0] - 2026-12-27

Performance guards and fewer allocations per frame, manipulation constraints and solver chaining, input modality
tracking and arbitration between engines, a focus-list presenter, TalkBack announcements for 3D content and
step-by-step tutorials. All API changes are additions; the one source-level note is the new `Presenter.FOCUS_LIST`
constant (see Added). The Godot plugin 0.2.0 is released alongside (see **Godot plugin**).

### Added

- **toolkit-core**
  - Input modality (package `input`): `InputModality` (`HAND_POKE`, `HAND_RAYCAST`, `GAZE_PINCH`, `CONTROLLER`,
    `MOUSE`, `SURFACE_TOUCH`, `FOCUS`, `VOICE`, `GAZE_DWELL`; names after the Android XR Interaction Framework),
    `ModalityConfig` and `InputModalityTracker`: the latest input that keeps being reported becomes `active` after
    `holdMs` (800 ms), with `override` for a manual choice. `Interactor.toInputModality()` maps the toolkit's
    interactors. See [input modality](docs/input-modality.md).
  - `InputArbiter` (package `interaction`): one owner per hand across independent engines (hand menu, `FarPointer`,
    `ObjectManipulator`). `claim(side, owner, priority, distanceM, engaged)` decides by priority, then distance; an
    engaged (pressing or holding) owner keeps the hand until it releases. `frameFor(owner, frame)` hides the hands
    another owner has, so the other engines see them as lost. Optional; the engines are unchanged.
    See [far interaction](docs/far-interaction.md#several-engines-on-one-hand-inputarbiter), which also documents a
    system panel as an occluder (`FarTarget(pose, emptyList(), bounds)`).
- **toolkit-solvers**
  - Manipulation constraints: `ObjectManipulator.transformConstraints` takes a list of `TransformConstraint`s that run
    in order after `ManipulationConstraints`, on near, far, two-handed and handle drags (empty by default: no
    change). Built in (`TransformConstraints`): `moveAxes(x, y, z, space)`, `rotationAxes(x, y, z)`,
    `faceUser(yawOnly, back)`, `fixedDistance()`, `fixedRotationToUser()`, `fixedRotationToWorld()` and
    `onlyIn(phases, constraint)`; with `ConstraintContext`, `ConstraintSpace` and
    `ManipulationMath.applyConstraints` for running a list yourself. See
    [manipulation](docs/manipulation.md#constraints).
  - Solver chaining: `SolverChain(steps, halfLifeMs = 80)` runs `PoseStep`s in order on a `SolverFrame(head, nowMs)`
    and smooths once at the end. Built-in steps (`PoseSteps`): `followTarget(config)`, `fixedDistance(distanceM)`,
    `faceUser(yawOnly)` and `surface(anchors, config)`; `a then b` composes two steps. The existing solvers are
    unchanged. See [solvers](docs/solvers.md#solver-chain).
  - `InputEvent.Source.toInputModality()`: the modality of a SceneCore input event or a Compose for XR
    `SpatialInputEvent` (controller, mouse, hands, gaze).
- **toolkit-commands**
  - `Presenter.FOCUS_LIST`, a vertical list for touchpad and D-pad input on screens with no hands and no spatial UI.
    Source-level note: a `when` over `Presenter` that lists every constant (with no `else`) needs one more branch.
  - `PresenterPolicy.decide(mode, availability, handSeen, sinceModeMs, dockRequested, focusOnly, noHandMs)`: an
    overload that returns `FOCUS_LIST` when `focusOnly`, and otherwise exactly what the original returns. The original
    signature is unchanged.
  - `PresenterPolicy.decide(..., focusOnly, modality, noHandMs)`: a further overload that also takes the active
    `InputModality`; with a controller or mouse in use the hand menu gives way to the dock.
- **toolkit-ui**
  - `XrFocusList(commands, modifier, initialFocus)`: the focus-list presenter. It takes focus when it appears (in touch
    mode too) on `initialFocus`, D-pad up and down move between the enabled commands, Enter or the D-pad centre runs the
    focused one once per press; the focused command uses the 0.4 focus look. A slot overload
    `XrFocusList(commands, modifier, initialFocus) { command, focused, modifier -> }` draws the items with your own
    component, such as a Glimmer `Button`.
  - `PointerType.toInputModality()`: `Mouse` and `Touch` pointer events as `MOUSE` and `SURFACE_TOUCH`.
  - `XrAnnouncer`, `rememberXrAnnouncer()` and `XrAnnouncerHost(announcer, modifier)`: TalkBack announcements for
    moments with no visible text (an object grabbed or released, content placed), through two invisible polite live
    regions instead of the deprecated `View.announceForAccessibility`. The same text twice in a row is read twice. The
    texts are the app's; the library has none.
  - `HandMenu(commands, visuals: State<List<PressVisual>>)`: the hand menu skips recomposition until the visuals
    change. The list form recomposes on every new list, and `HandMenuEngine` returns a new one on every frame.
- **Sample**
  - A **Focus list** tab that plays a scripted D-pad on `XrFocusList`; new screenshots `focus-list-<preset>.png` and
    `focus-list-demo.png`.
  - A **Modality** tab that plays hand, mouse, voice, controller and D-pad input through `InputModalityTracker` and
    shows what a hand-menu screen presents; new screenshot `modality-mouse.png`.
  - The **Far pinch** tab hangs a system panel stand-in (a target with bounds and no buttons) where the script drags
    the ray off the third panel button, and the ray stops at it; new screenshot `far-pinch-system-panel.png`.
  - The Manipulation tab has constraint checkboxes and the Solvers tab a Chained view; new screenshots
    `manipulation-constraints.png` and `solvers-chain.png`.
  - In Device mode the Manipulation and Placement pages describe their cards to TalkBack and announce grab, release
    and placement.
  - `WallPlacementTest` (3D content placed on a simulated wall by a hand ray and a pinch) and `ConstrainedGrabTest` (a
    far grab under `TransformConstraints` with `XrAnnouncer` announcements).
  - All existing screenshots are unchanged.
- **Starter template**: a voice test (a final speech result runs the command it names) and a replay test (the adb
  commands recorded to the text format and replayed through a fresh hand menu engine).
- **Documentation**
  - Step-by-step [tutorials](docs/tutorials/), each ending with a check a script can run. Kotlin: a hand menu, voice
    commands, content on a wall, simulated hands and replay, a constrained grab with announcements. Godot: a row of
    poke-or-pinch buttons with hold to confirm, simulated hands and replay, a hand menu. Linked from the README,
    AGENTS.md, the skill and docs/godot.md.
  - [Performance](docs/performance.md): allocation budgets of the per-frame paths, a before-and-after baseline table
    and recomposition counts of `HandMenu` and `CommandDock`. Unit tests (run with escape analysis off) hold each path
    to its budget.
  - [Accessibility](docs/accessibility.md): a "3D content" section (`Entity.contentDescription`,
    `SubspaceModifier.semanticsSubspace { contentDescription }`, `XrDirectionalArrow`), with what was observed with
    TalkBack on the Android XR emulator.
- **Build**: `scripts/check-snippets.py` checks that every code block in the tutorials equals the region of the
  starter, sample or Godot source it is copied from (marked `tutorial:<id> begin` / `end`); CI runs it next to the
  link check. A `benchmark/` Microbenchmark module for the pure hot paths, configured only with `-Pbenchmark=true`.
- **Godot plugin** (0.2.0)
  - Core (pure C#, same names and semantics as the Kotlin libraries): `PalmUpRecognizer` (`PalmUpConfig`,
    `PalmUpState`), `HandMenuEngine` and `HandMenuLayout` with the system-gesture options `MenuSides`,
    `PinchSuppressM` and the palm-up dwell, `HandRay` (`HandRayConfig`), `FarPointer` (`FarTarget`,
    `FarPointerConfig`, `FarHit`, `FarPointerResult`), `PanelMapping` and `RectDp`.
  - Solvers: `HandConstraintSolver` (`HandConstraintConfig`), `FollowSolver` (`FollowConfig`), `NearMenuPlacement`,
    and solver chaining: `SolverFrame`, `PoseStep`, `PoseSteps` (follow target, fixed distance, face user) and
    `SolverChain`. No surface step (the core has no world-anchor hit test).
  - Voice: `CommandMatcher` and `SpeechResult` match transcripts supplied by the app to commands, with the Kotlin
    rules (exact, then the longest contained phrase on word boundaries; unspaced scripts; NFKC; culture-aware lower
    case). A command's phrases are its `XrCommand.EffectivePhrases` plus optional aliases.
  - The conformance runner implements `palm-up`, `hand-menu` and `far-pointer`: the C# suite replays all 24 cases
    with none skipped.
  - An allocation guard (`AllocationTest`): pinch, tracking grace and the other value-returning paths allocate
    nothing per frame; poke, poke-or-pinch, far pointer and hand menu have measured ceilings plus 10 %.
  - Nodes: `XrHandMenu`, the palm-up hand menu: `XrCommand`s as buttons on a panel beside the palm, poked by the other
    hand (pinches do nothing), optional far select, with system-gesture profiles (`XrHandMenuProfile`: one hand only,
    pinch suppression, a longer dwell) chosen per headset family by `XrDevice` (Android XR, Meta Quest, Pico;
    starting points to tune on each device).
  - Nodes: `XrFarPointer`, a hand ray that selects `XrButtonGroup` buttons with a pinch (click on release); a group's
    new `Bounds`, an `XrPanel` with the new `BlocksFarRay` and a shown hand menu stop the ray; near input wins within
    7 cm of a panel.
  - Nodes: `XrFollow`, `XrNearMenu`, `XrHandConstraint` and `XrSolverChain` place their content with the core's
    solvers.
  - Nodes: `XrVoiceCommands` runs commands from transcripts (`Submit`, for the app's own recognizer) and shows what was
    heard on an `XrMessageBar`; `TextInput` adds a desktop text box. Speech recognition itself is not included.
  - `XrHandSim`: a head tracker when none exists (`HeadTransform`), `HandPose.PalmUp` (key `P`), `AimAt` for the hand
    ray; the index knuckle stays still while pinching; the keyboard is ignored while a text field has the focus.
  - Demo: the hand menu, a far panel for the ray and a voice text box; headless tests `test_hand_menu`,
    `test_far_pointer`, `test_voice`, `test_solvers`, and the `hand-menu` and `far-pointer` conformance cases replayed
    through the nodes. `godot/tests/screenshots.sh` renders the documentation screenshots.

### Changed

- **toolkit-core**: conformance fixtures `palm-up`, `hand-menu` and `far-pointer` are now regular shared subjects,
  specified with pseudocode in `conformance/README.md`, and the generator's 1e-4 margin guard covers them too. All 24
  expected files are unchanged.
- **toolkit-core**, **toolkit-solvers**, **toolkit-commands**: fewer allocations per frame, with the same results (the
  conformance fixtures and screenshots are unchanged). `PinchRecognizer` and `TrackingGrace` allocate nothing per
  frame; `PalmUpRecognizer`, `PinchDragStick` and `HandMenuEngine` nothing while no hand is tracked; most other paths
  about half or less. `InteractionRegistry.report` with unchanged contributions no longer rebuilds the merged states.
  Before-and-after numbers are in [performance](docs/performance.md#baseline).
- **Godot plugin**: `XrHandSource` stores joints in an array-backed read-only map instead of a new `Dictionary` per
  hand per frame (`HandFrame` unchanged), and shares one empty map for untracked hands.

## [0.4.0] - 2026-12-27

Alignment with Google's XR libraries: theme interop with Material 3 and a preset in the style of Jetpack Compose
Glimmer, visible keyboard, D-pad and touchpad focus, a pinch-drag stick, hold to confirm, poke-or-pinch buttons and
tracking-loss grace, a versioned spec with conformance fixtures shared with the new Godot plugin, a starter template and
guides for AI coding assistants. All API changes are additions; the one source-level note is the new
`InteractorKind.FOCUS` constant (see Added).

### Added

- **toolkit-core**
  - Pinch-drag stick, tracking grace, poke-or-pinch buttons and hold to confirm, extracted from an internal DataMesh
    Godot app. All are opt-in; the existing recognizers and engines are unchanged.
  - `PinchDragStick` (`PinchDragStickConfig`, `StickState`): a virtual joystick per hand. The pinch sets the anchor;
    the drag gives axes -1..1 in a caller-given frame, with a dead zone, full travel, speed-adaptive smoothing, a
    freeze while the fingers open, optional cross cones and a grace period for short tracking losses.
  - `TrackingGrace`: a lost hand still counts as tracked for `graceMs` (300 ms).
  - `PokeOrPinchButtons` (`NearPinchConfig`, `PokeOrPinchResult`): a panel's buttons pressed by a fingertip poke
    (exactly `PokeStateMachine`) or by a pinch made at a button, with an aim grace for pinches that slide off.
  - `HoldToConfirm` (`HoldConfig`, `HoldState`) in the `interaction` package: an action runs only after a 600 ms hold,
    once per press. Its progress goes through `InteractionState.selectedness`, so components and `XrCommand` are
    unchanged (see [interaction state](docs/interaction-state.md#hold-to-confirm)).
  - `AdaptivePinchRelease` and a second `PinchRecognizer(config, adaptive)` constructor: an optional release distance
    that follows the closest the fingers came. Off by default.
  - `InteractorKind.FOCUS`, for keyboard, D-pad and touchpad focus. Source-level note: a `when` over
    `InteractorKind` that lists every constant (with no `else`) needs one more branch.
- **toolkit-ui**
  - Material 3 interop: `XrTheme.toColorScheme()` (any theme as a dark `ColorScheme`: accent to `primary`, `textHi` to
    `onSurface`, `meta` to `onSurfaceVariant`, `fail` to `error`, `edge` to `outlineVariant`, the panel made opaque),
    `XrThemes.fromColorScheme(scheme, base, name)` (the other way; panel, shapes, pass and warn from `base`; a light
    scheme gives only its accent and a readable error) and `XrMaterialTheme(theme) { }`, which provides both
    `LocalXrTheme` and `MaterialTheme`. `AdditiveColors.scheme` is now `XrThemes.Additive.toColorScheme()`, with the
    same colours as before.
  - `XrThemes.DisplayGlasses`: a preset for display glasses (sources and dates in its KDoc and docs/themes.md, no new
    dependency): opaque `#262626` surfaces on transparent black, no outline, a light blue accent, green and
    red status colours, AA on its surfaces. `XrThemes.all` now lists five presets.
  - Keyboard, D-pad and touchpad focus has a look. `PressableButton` (and the hand menu, near menu, dialog and app bar
    buttons), `DockButton`, `XrToggleButton`, `XrCheckbox`, `XrSwitch`, `XrListItem` and `XrToggleCollection` (and the
    near menu's pin switch) read focus from their interaction source and draw the hovered look with a full accent
    outline; `DockButton` draws its heard look with the ring in the accent. `CommandDock` moves focus with left and
    right, skipping disabled buttons; Enter or the D-pad centre clicks once. Focus shows only with real key focus, never
    from touch, and nothing requests focus on its own, so with nothing focused every component looks as before (all
    existing shots are pixel-identical). `Modifier.xrFocusState { state -> }` reports focus as an `InteractionState`
    hovered by `FOCUS`; the `InteractionState` forms of `PressableButton`, `DockButton` and `CommandDock` draw it as
    focus. `XrCommand.heard` is no longer meant for focus.
- **Sample**: the Themes tab offers the Display-glasses preset and a "Beside Material" view (Material `Button`,
  `OutlinedButton` and `Card` next to a `PressableButton`, themed by `XrMaterialTheme`). New shots
  `theme-display-glasses.png`, `theme-material.png` and `dock-display-glasses.png`, and `focus-<preset>.png` (a
  focused button in each preset); the existing shots are unchanged.
- **Conformance**: fixtures in `conformance/` (24 cases: pinch, poke, stick, tracking grace, hold, poke-or-pinch, plus
  Kotlin-only palm up, hand menu and far pointer) generated and verified by `ConformanceTest`; the Godot plugin
  replays the same files. Regenerate with `-Pconformance.write=true` (see `conformance/README.md`).
- **Docs**
  - `AGENTS.md`: build, test, API and commit rules for AI coding assistants working on the repository.
  - `skills/datamesh-xr-toolkit/`: a skill in the open agent skills format for app developers' assistants: when to
    use the toolkit and when Material Design for XR, Jetpack Compose Glimmer or the system's input, the hard rules
    (one activation per button, commands defined once, no light fills on additive displays, no full-screen
    backgrounds, no precision claims) and the verification loop without a headset. Its references link to the docs
    instead of copying them.
  - [docs/spec](docs/spec/README.md): a formal page for the hand recording format (fields, units, frame, joint order)
    and a table of every default threshold with a column for per-device starting values.
- **Starter template**: `templates/starter/`, a standalone Gradle project for a new Android XR app on the toolkit's
  Maven Central modules: a theme, commands defined once in a dock, a hand menu and voice, simulated hands with an adb
  receiver in debug builds only, a Robolectric screenshot test and its own `AGENTS.md`. `scripts/new-app.sh <package>
  <AppName>` renames it. The toolkit version is pinned once (`xrToolkitVersion`); CI builds the template against
  the modules it has just published to the local Maven repository (`-PuseMavenLocal=true`).
- **Build**: `scripts/check-links.py` checks the relative links and anchors in the Markdown files (and links to this
  repository's files on GitHub) without network access; CI runs it first.
- **Sample**: a **Stick** tab that plays a pinch-drag stick and a hold-to-confirm button by itself, with a screenshot
  test.
### Changed

- **Sample**
  - Device mode: the Far pinch buttons' press and release sounds come from the target panel, and the Placement
    confirm sound from the placed card, as SceneCore point sources (`SpatialSoundPlayer`). Where the session has no
    spatial audio (or before the panel exists) they play through the plain `AudioTrackSoundPlayer`. Each sound is
    logged under the tag `XrToolkitSound`.
  - Own controls: saying or typing a control's name ("Desk", "Hall", "All off") runs it through `VoiceCommands`, and
    `VoiceCommands.reportHeardTo` lights that control's heard state in the tab's `InteractionRegistry`.
  - Replay: the bundled recording, read from the assets, and files loaded with the adb `replay:<file>` command are
    replayed by a `RecordedHandSource` (was `SimulatedHandSource.play`). The shots are unchanged; a test replays the
    file twice and checks that the frames and clicks are the same.
  - The Manipulation and Placement demos step their scenes on `Dispatchers.Main`, like the simulator's ticker: real
    time on a device, the looper's virtual time in the screenshot tests.
- **Build**: the sample's unit tests run in one JVM instead of one per test class (`forkEvery = 1` is gone). Each
  screenshot test tears down its activities (`ShotActivities`), and `ControlsShotTest` pauses the choreographer so the
  indeterminate progress bar no longer keeps `idle()` drawing frames for minutes. The screenshots are pixel-identical
  except for that bar (now drawn 300 ms into its sweep) in the three controls shots and `manipulation-near.png`, which
  used to vary from run to run.
- **README**: badges for the Maven Central version, CI status, licence and JitPack.
- **Build**: `ArchitectureTest` checks that in toolkit-core, toolkit-solvers and toolkit-commands only the listed adapter
  files (`ArCoreHandSource`, `EntityManipulation`, `ArCoreWorldAnchors`, `Commands`) import `android.*` or
  `androidx.*`, so the pure logic stays portable.

## [godot-0.1.0] - 2026-12-27

The first release of the Godot plugin (`godot/addons/datamesh_xr_toolkit/`, Godot 4.8 .NET, C#), released separately
from the Kotlin libraries under tags `godot-<version>`. Verified headless and with simulated hands; device runs on
Android XR, Meta Quest and Pico are still to come (see [docs/godot.md](docs/godot.md)).

### Added

- **Godot plugin**
  - `DataMesh.Xr.Core`, the plugin's pure C# core (no Godot references, `float` maths, caller-supplied millisecond
    time), with the same type names and semantics as the Kotlin libraries: `Vec3`, `Quat`, `Pose3`, `Ray3`;
    `HandSide`, `HandJoint`, `HandFrame`, `HandsFrame`; the recording format (`HandRecordingFormat`,
    `HandRecording`, `RecordedHandSource`), which reads and writes the same text as Kotlin; `PinchRecognizer` with an
    optional `AdaptivePinchRelease`; `PokeStateMachine`; `PinchDragStick`, `TrackingGrace`, `PokeOrPinchButtons`;
    `InteractionState`, `Interactor`, `HoldToConfirm`; `XrCommand`; the theme presets as colour values
    (`XrThemes.ForBlendMode` picks Additive or Passthrough).
  - The pinch-drag stick, pinch-at-button presses with aim memory, hold to confirm and the tracking-loss grace are
    generic interactions extracted from an internal DataMesh Godot app.
  - A conformance runner (`dotnet test godot/dotnet/DataMesh.Xr.Core.Tests`) replays every case in `conformance/`
    and compares each frame with the Kotlin results; cases for subjects the plugin does not implement are skipped.
  - CI: a `godot-core` job runs the core tests and the conformance cases.
  - Godot nodes (`DataMesh.Xr.Nodes`): `XrHandSource` reads the OpenXR hand trackers into `HandsFrame`;
    `XrButton3D` (poke or pinch, optional hold to confirm with a progress fill, synthesised cues, optional
    `XrCommand`) and `XrButtonGroup` (one state machine per hand for a row of buttons); `XrPinchStick` (axes per
    frame, dot, ring and pole visuals); `XrHandClaims` (a hand pressing a button never also drives a stick);
    `XrStyle` picks Additive or Passthrough from the XR interface's environment blend mode, overridable.
  - `XrPanel` (rounded panel shader with border and progress), `XrLabel` / `XrText` (sized in metres, shrinks to a
    width, right-to-left mirroring, explicit system CJK fallback font), `XrMessageBar` (the most important message,
    at most two lines), `XrSynth` (the interaction cues, seamless loop noise, and looping streams padded so Android
    never reads past the end). Extracted from an internal DataMesh Godot app.
  - `XrHandSim`: simulated hands registered as real `XRHandTracker`s (same read path as a headset), keyboard control,
    a virtual clock, and replay of recordings (timed, or frame by frame with the recorded times).
  - A self-playing demo scene (`godot/demo/`) and headless Godot tests (`godot/tests/run.sh`): poke and pinch clicks,
    aim grace, hold fires once, stick axes and tracking grace, theme by blend mode, loop pad, label shrink and RTL,
    replay, and the button and stick conformance cases through the node path (when present in `conformance/`). CI: a
    `godot-headless` job runs them on the official Godot 4.8 .NET build (SHA512-checked, cached).

## [0.3.0] - 2026-12-27

Placement and anchoring aligned with Jetpack XR (the toolkit decides where, Jetpack XR anchors and renders), eye gaze
for dwell, and the move to compose-xr 1.0.0-rc02, SceneCore 1.0.1, Compose 1.13 and the Android Gradle Plugin 9. All
API changes are additions; apps now need `compileSdk` 37.1, the Android Gradle Plugin 9.1 or later and Kotlin 2.2 or
later (see Changed).

### Added

- **toolkit-core**
  - Eye gaze for dwell: `EyeGazeSource` (an interface: `available`, `gaze()`), `EyeSample`, `EyeGaze.ray` (two eyes
    combined; closed or untracked eyes left out) and `EyeGaze.pick` (eye gaze when available, head gaze otherwise).
    Feed the ray to `HeadGazeDwell.update(ray, ...)`; it is reported as `GAZE_DWELL`. No ARCore eye adapter yet. See
    docs/dwell.md.
  - `PalmUpRecognizer.sides` (which hands may show palm up) and `PalmUpRecognizer.pinchSuppressM` (a pinching palm does
    not count, and a shown palm hides when its hand pinches; off by default).
- **toolkit-solvers**
  - `ArCoreWorldAnchors.anchorSpace(anchor)`: a SceneCore `AnchorSpace` on an anchor it made, to parent panels and 3D
    entities to, so SceneCore keeps them on the anchor (no per-frame pose updates). On release the space's children
    are moved to ActivitySpace where they are and the ARCore anchor is detached; the empty space stays until the
    session ends (SceneCore 1.0 has no public way to remove it). `ArCoreWorldAnchors.arCoreAnchor(anchor)`
    returns the ARCore anchor itself.
  - `TapToPlace.anchor`: the anchor holding the placed content.
- **toolkit-commands**
  - `HandMenuEngine.menuSides` and `HandMenuEngine.pinchSuppressM`, to keep the hand menu clear of Android XR's system
    palm-and-pinch gesture. Defaults unchanged. See docs/commands.md, "System gestures".
- **Sample**
  - Device mode, Placement: the placed card is a child of the anchor's Jetpack `AnchorSpace`, and the readout shows the
    space's state and position. A **Surface panel** button shows a panel with SceneCore's anchorable
    `MovableComponent` (walls and table tops) to drag onto a real surface.

### Changed

- **Dependencies**: compose-xr 1.0.0-rc02 (was rc01) and SceneCore 1.0.1 (was 1.0.0); ARCore for Jetpack XR and the XR
  runtime stay at 1.0.0, the versions both require. Compose BOM 2026.12.00 (Compose 1.13.1, Material 3 1.5.0; was
  2024.12.01: Compose 1.7.6, Material 3 1.3.1). Kotlin 2.2.20 (was 2.1.0). Built with the Android Gradle Plugin 9.5.3
  (built-in Kotlin) and Gradle 9.6.1 (were 8.13.2 and 8.13), `compileSdk` 37.1 (was 36); `minSdk` stays 30.
- **Apps using the toolkit** now need `compileSdk` 37.1, the Android Gradle Plugin 9.1 or later and Kotlin 2.2 or later:
  Compose 1.12 and later require the first two. The public API is unchanged (interfaces keep their `DefaultImpls`
  form), so no code changes are needed.
- **Look**: toolkit components render as before (the gallery, theme, dock and own-controls screenshots are
  pixel-identical). Material 3 1.5 draws `OutlinedButton` with an `onSurfaceVariant` label and an `outlineVariant`
  edge (Material 3 1.3: `primary` and `outline`); in the sample this changes only the simulator's control buttons.
- **Build**: `apiCheck` and `apiDump` keep the binary-compatibility validator's format and `api/` files; the root build
  runs its dump on each library's release classes, as the validator plugin does not see the Android Gradle Plugin's
  built-in Kotlin. CI and the release workflow install the Android SDK platform 37.1.
- **toolkit-solvers**: SceneCore is now an `api` dependency (`ArCoreWorldAnchors.anchorSpace` returns an
  `AnchorSpace`). KDoc and docs of `SurfaceMagnetism`, `ConstantViewSize` and `FollowSolver` point to the Jetpack XR
  equivalents and say when to use which.
- **Docs**: placement.md has "Jetpack XR or the toolkit" and "Render on the Jetpack anchor"; commands.md describes the
  system palm gesture and the options against it; dwell.md describes eye gaze. The README roadmap no longer says eye
  tracking waits for a platform API: ARCore for Jetpack XR exposes it (permission and device support needed).

## [0.2.0] - 2026-12-27

A shared interaction state for every control, hand recording and replay, head-gaze dwell, new solvers, object
manipulation, a toggle collection and flick scrolling, hand coaching, voice hints, audio and spoken feedback, and a
diagnostics overlay. All API changes are additions: apps upgrade by changing the version.

### Added

- **toolkit-core**
  - Interaction state (package `interaction`): `InteractorKind`, `Interactor`, and `InteractionState` (who hovers and
    selects a control, pressed, toggled, disabled, selectedness, proximity; `merge`), with lossless conversion to and
    from `PressVisual`. `InteractionRegistry` merges per-source contributions for an app's own controls into a
    `StateFlow`. `PokeResult` and `FarPointerResult` convert to contributions. See docs/interaction-state.md.
  - Hand recording and replay (`input.recording`): `HandRecording`, a line-per-frame text format (JSON Lines,
    positions in millimetres, quaternion rotations) with `toText` / `write` and `parse` / `read`, and `frameAt` for
    exact, non-interpolated lookups; `HandRecorder` (records any `HandSource`, optional maximum duration);
    `RecordedHandSource` (a `HandSource` replaying a recording on an injectable clock, with loop and speed, and
    `tick()` for tests). See docs/recording.md.
  - Head-gaze dwell: `DwellTimer` (pure dwell timing over any keys, with grace and cool-down), `HeadGazeDwell` (the
    head's forward ray over `FarTarget`s, giving the same `PokeResult`s as `FarPointer` with the dwell progress as the
    depth) and `DwellConfig`. No eye tracking. Dwell is a `GAZE_DWELL` source of `InteractionState`:
    `DwellResult.toInteractionStates()` and `DwellTimer.State.toInteractionState()` (selectedness = dwell progress).
    See docs/dwell.md.
  - `HandShape` and `HandShapeModel`: per-finger curls and a pinch turned into the 26 joints of a plausible hand (the
    simulator's hand model, now in core so release code can use it).
- **toolkit-sim**
  - `SimulatedHandSource.play`, `stopPlayback` and `playing`: the simulated hands play a `HandRecording`.
  - `SimRecordingCommand` (`record_start`, `record_stop`, `replay`, `replay_stop`) and `SimRecordings`, which runs them
    with files in a directory you choose, for recording and replaying over adb. See docs/sim.md.
- **toolkit-solvers**
  - `ConstantViewSize`: scales content with its distance from the eye so it keeps its apparent size, with clamps and
    smoothing.
  - `DirectionalIndicator`: whether a target is out of view (with hysteresis), and where an arrow at the view edge goes
    and which way it points; head-roll aware, stable for targets behind the wearer.
  - `SurfaceMagnetism`: snaps content onto the surface a ray meets (through `WorldAnchors.hitTest`), with a surface
    offset, four orientation modes and smoothing.
  - Object manipulation (`solvers.manipulation`): `ObjectManipulator` and `ObjectManipulatorConfig` (near grab by a
    pinch at the object, far grab along the hand ray with push and pull, two-handed move, turn and scale, handle
    drags), the pure `ManipulationMath`, `ManipulationConstraints` (move, rotate, scale, keep upright, scale limits),
    `BoundsControl` (corner scale and edge rotate handles, point and ray hit tests), `OrientedBox`,
    `AppBarPlacement`, and a SceneCore adapter `Entity.applyManipulation` / `Entity.manipulationTransform`. See
    docs/manipulation.md.
- **toolkit-ui**
  - `InteractionState` overloads for `PressableButton`, `HandMenu`, `NearMenu`, `DockButton`, `CommandDock`,
    `XrToggleButton`, `XrCheckbox`, `XrSwitch`, `XrSlider` and `XrListItem`. The `PressVisual` forms are unchanged and
    both draw the same (the sample's screenshots are pixel-identical). `toggled`, `disabled` and `heard` map to the
    checked / selected, enabled and heard looks.
  - `XrToggleCollection` (segmented or radio, single selection, optional none) with `XrToggleLayout` and the pure
    `XrToggleSelection`; it takes one `InteractionState` per item. TalkBack: a selectable group of radio buttons.
  - Flick scrolling: the pure `FlickScroller` / `FlickConfig` (release velocity, exponential decay, overscroll) and
    `rememberXrFlick` / `XrFlickState` / `Modifier.xrFlickOverscroll`, driving a list's `LazyListState` from poke or
    far-pinch drags. `XrList(modifier, flick = ...)` takes the flick state directly and draws its overscroll. See
    docs/controls.md.
  - `XrAppBar` and `XrAppBarLayout`: an object's app bar (Adjust / Done, optional Remove; caller labels).
  - `XrDirectionalArrow`: the edge-of-view arrow for a `DirectionalIndicator` result.
  - `XrDwellRing`: a dwell progress ring.
  - Hand coach (`ui.coach`): `XrHandCoach`, an animated translucent hand looping palm up, pinch or poke with your hint
    and an optional dismiss button; `HandCoachPolicy` and `HandCoachConfig` decide when it shows (first use, after
    idle, never again after N dismissals). See docs/hand-coach.md.
  - See-it-Say-it and the heard chip (`ui.feedback`): `XrSayIt` / `XrSayItHint` show your voice phrase above a
    control hovered by poke or a far ray (a Boolean, or an `InteractionState` via `showsSayItHint`); `XrHeardChip`
    confirms a heard command and fades on `HeardChipTiming`. See docs/voice-feedback.md.
  - Audio feedback (`ui.audio`): `XrSound` (hover, press, release, toggle on and off) synthesised at runtime by
    `XrSoundSynth` (no audio files); `XrSoundPlayer` with `AudioTrackSoundPlayer` (`rememberXrSoundPlayer()`) and
    `SpatialSoundPlayer` (a SceneCore point source); `XrAudioFeedback` settings; `soundsFor`, `toggleSound` and
    `PressSoundEffect` / `InteractionSoundEffect` mapping a control's `PressVisual` or `InteractionState` changes to
    sounds. toolkit-ui now depends on SceneCore (implementation). See docs/audio.md.
  - Diagnostics overlay (`ui.diagnostics`): `FrameStats` (rolling FPS, mean, p95 and max frame time from frame
    timestamps), `DiagnosticsProbe` with `AndroidDiagnosticsProbe` (Java and native heap, thermal status with a
    `PowerManager` listener), `rememberXrDiagnostics()` (collects with `withFrameNanos`) and the toggleable,
    theme-aware `XrDiagnosticsPanel` with caller-supplied `XrDiagnosticsLabels`. See docs/diagnostics.md.
- **toolkit-voice**
  - Spoken confirmations: `SpokenFeedback`, `SystemTextToSpeech` (the platform `TextToSpeech`) and `NoSpokenFeedback`.
    A new `VoiceCommands` constructor takes a `SpokenFeedback` and a confirmation per command. See docs/voice.md.
  - `VoiceCommands.reportHeardTo(registry, keyOf)`, `heardContribution` and `VoiceInteractor`: the command heard last
    becomes a `VOICE` contribution in an `InteractionRegistry`, so app-registered controls show the heard look.
- **sample** (new tabs are appended, so the indexes of tabs 0 to 6 are unchanged)
  - Tab 7, Manipulation: a loop with simulated hands (grab, move, turn, bounds handles, two-handed scale), and a
    Device-mode page holding a card on the device's hands.
  - Tab 8, Replay: a bundled text recording (palm up, then a poke) replayed on loop through the hand menu, taking adb
    hand and recording commands while shown.
  - Tab 9, Solvers: constant view size, the directional arrow, surface magnetism and a dwell ring filling on real
    buttons until they select, on simulated heads, playing by itself. In Device mode a label snaps to the plane you
    look at, an arrow points back to it, and three buttons select by dwell.
  - Tab 10, Own controls: app-drawn controls and a toolkit button fed by one `InteractionRegistry`, with a scripted
    fingertip, hand ray and spoken command. The Controls and Gallery screens now use the state overloads.
  - Tab 11, Lists: a loop with a simulated ray selecting segments of a toggle collection, and a simulated drag
    flicking a list.
  - Tab 12, Feedback: the hand coach, See-it-Say-it hints and the heard chip, played on a loop by a simulated hand and
    a scripted voice command.
  - Voice tab: "Speak confirmations" and "Sounds" switches.
  - A Diagnostics switch next to Simulated / Device draws the diagnostics panel over every tab.

### Changed

- The copyright holder and POM developer/organisation read "DataMesh" (file headers, NOTICE, POM).
- **toolkit-sim**
  - `SimHandModel` and `FingerCurls` delegate to `HandShapeModel` in toolkit-core. Their API and output are unchanged.

## [0.1.1] - 2026-12-27

The libraries are unchanged from 0.1.0. This is the first version published to Maven Central.

### Added

- Maven Central: every module is published as `com.datamesh.xr:<module>` (for example
  `com.datamesh.xr:toolkit-ui:0.1.1`) by the `Release to Maven Central` workflow when a version tag is pushed.
- **sample**
  - Device mode on Android XR: a Simulated / Device switch above the tabs. In Device mode the Hand menu, Placement and
    Far pinch screens run on the device's hands (`ArCoreHandSource`), head pose, planes and anchors
    (`ArCoreWorldAnchors`), with the content in SceneCore panels. It is the default on devices with the Android XR
    spatial API, asks for the hand-tracking, head-tracking and scene-understanding permissions only when entered, and
    falls back to Simulated when hand tracking is denied or unavailable.
  - A live readout on each Device screen (palm angle, open-hand distance, poke depth, pinch distance, ray, hit, plane
    hit, anchor tracking), also logged once a second under `XrToolkitHands`. See "Testing on a device" in the README.

## [0.1.0] - 2026-12-26

First public version.

### Added

- **toolkit-core**
  - `Ray3`: a ray with plane intersection and conversion into a local frame.
  - Far pointing: `HandRay` (a smoothed ray from the index knuckle through an estimated shoulder pivot, with
    `HandRayConfig`) and `FarPointer` (ray plus pinch over any list of `FarTarget`s: hover, press, click on release,
    drag-off cancel, debounce, nearest hit wins), giving the same `PokeResult` as poke. See docs/far-interaction.md.
  - `PinchRecognizer` is now used by `FarPointer`.
- **toolkit-solvers**
  - `FollowSolver` and `FollowConfig`: a lazy head follow (view cone, distance band, glide to a rest spot).
  - `NearMenuPlacement`: a near menu that follows or is pinned in place.
  - `TapToPlace` and `TapToPlaceConfig`: preview along a ray, confirm, anchored.
  - `WorldLock` and `WorldLockConfig`: content held at an anchor's pose, the last pose kept while tracking is lost.
  - Anchors (`com.datamesh.xr.toolkit.anchors`): `WorldAnchors`, `WorldAnchor`, `AnchorState`, `SurfaceHit`,
    `InMemoryWorldAnchors` with `SimPlane`, and `ArCoreWorldAnchors` (ARCore for Jetpack XR anchors and hit tests).
- **toolkit-commands**
  - `HandMenuEngine`: optional far select with the other hand's ray and pinch (`farSelect`, off by default; poke wins
    near the menu). `HandMenuState.farRay` and `farHit` for drawing the ray.
- **toolkit-ui**
  - `XrTargetSize.Minimum` (48 dp) and `Modifier.xrMinTargetSize()`, the minimum size for interactive targets.
  - Controls: `XrToggleButton`, `XrCheckbox`, `XrSwitch`, `XrSlider`, `XrList` / `XrListItem` and `XrProgress`
    (determinate and indeterminate). Each draws poke and far-pointer states, works with touch and the system pointer,
    and sets TalkBack semantics with a 48 dp minimum target.
  - `XrSliderMath`: a point on a slider's track to a value, with step snapping and clamping.
  - Voice commands for the controls from caller phrases: `toggleCommands`, `sliderCommands`, `listItemCommands`,
    `listScrollCommands`.
  - `XrPokeTargets` and `Modifier.xrPokeTarget()`: record controls' bounds to poke any panel.
  - `NearMenu`: the pin glyph is a switch when `onPinnedChange` is set (new parameters with defaults; existing calls
    compile unchanged).
  - TalkBack semantics on `PressableButton`, `DockButton`, `CommandDock`, `HandMenu`, `XrDialog` (pane title,
    heading), `XrSlate` (heading), `XrTooltip` and `XrPageDots` (new `stateDescription` parameter).
  - `PressableButton` and `DockButton` never draw below `XrTargetSize.Minimum`.
  - Theme presets `XrThemes.HighContrast` (WCAG AAA text) and `XrThemes.Passthrough` (video see-through), and
    `XrThemes.all`.
  - `XrTheme.withAccent(color)` and `contrastRatio(foreground, background, behind)` for custom themes.
  - Token fields with defaults: `XrColors.tonalFill`, `XrColors.buttonBase`, `XrShapes.edgeWidth`,
    `XrButtonTokens.edgeScale`; `Modifier.xrGlass` takes an `edgeWidth`.
- **toolkit-voice** (new module)
  - `SpeechEngine`, a pluggable recognizer interface (`SpeechState`, `SpeechResult`, `SpeechAlternative`).
  - `SystemSpeechEngine`, the platform `SpeechRecognizer` behind that interface.
  - `CommandMatcher`: exact, then contains (longest phrase), with aliases and locale-aware normalisation that works
    for scripts written without spaces.
  - `VoiceCommands`: runs matched commands and marks them heard.
- **toolkit-voice-vosk** (new module)
  - `VoskSpeechEngine`: Vosk offline recognition, with an optional grammar of command phrases (`voskGrammar`).
- **toolkit-sim**
  - Aim and pinch: `SimulatedHandSource.aimAt`, `aim`, `pinch` and `pinching`, the `AIMING` gesture,
    `FingerCurls.pinch` with the `AIMING` and `PINCHING` shapes, and `SimHandConfig.aimAt`, `aimReachM`, `pinchMs`
    and `ray`.
  - Text commands `aim`, `pinch` and `release`, keys F (aim) and P (pinch), and a far ray in `SimHandOverlay`
    (`projectToPanel` for a point).
- **sample**
  - A placement screen: near-menu follow and pin, tap to place and world lock in a top-down view, auto-playing.
  - A far-pinch screen: a panel 1.5 m away and the hand menu, selected by the simulated hand's ray and pinch, in a
    loop that plays on its own.
  - A Themes tab with every preset on black, grey or a stand-in room; the Voice tab uses toolkit-voice.
  - `PinchToPlaceTest`: the simulated hand's ray and pinch driving tap to place end to end.
  - Captions and state names sit on the theme's caption scrim; `DockThemeShotTest` renders the dock in every preset.

### Changed

- The copyright holder is DataMesh Inc. (file headers and NOTICE).
- **toolkit-ui**
  - **Breaking:** `XrProgress` takes a required `label` (its accessible name) as the second parameter, before
    `modifier`: `XrProgress(progress, label, modifier, valueText, showLabel)`. `showLabel = false` hides the text for a
    compact bar; TalkBack still reads the label. Calls that passed `modifier` positionally need updating.
  - `CommandDock`, `Dock` and `DockButton` follow the current `XrTheme` (backplate, button looks, shapes, glow, disabled
    opacity) instead of always drawing the Additive look. Under the default Additive preset they are pixel-identical
    to before. `DockLook` stays as the Additive look.
  - `XrToggleButton` is announced as a switch (`Role.Switch`), like `XrSwitch` and the near menu's pin; only
    `XrCheckbox` uses `Role.Checkbox`. See docs/accessibility.md.
  - `NearMenu`: with `onPinnedChange` set, the pin's 48 dp touch target sits in the panel's top-right corner, inside
    the panel and above the buttons; the grab bar grows to the new `PinGrabBarDp` (36 dp) to make room. A decorative
    pin keeps `GrabBarDp` (20 dp).
  - Passthrough preset: new token `XrColors.scrim` (transparent by default) and `Modifier.xrScrim(colors)`, a subtle
    translucent plate behind captions with no plate under them; Passthrough captions reach WCAG AA over a mid-grey
    feed.

### Added (foundation)

- **toolkit-core**
  - Hand input: the `HandSource` interface, `ArCoreHandSource` (ARCore for Jetpack XR) and `NoHandSource`.
  - Recognizers: `PalmUpRecognizer`, `PinchRecognizer` and `PokeStateMachine`, each with a public config class.
  - Small vector maths (`Vec3`, `Quat`, `Pose3`, `RectDp`).
- **toolkit-solvers**
  - `HandConstraintSolver`: a menu beside the palm.
  - `CardPlacement` and `OffViewWatch`: yaw-only head follow and out-of-view hints.
  - `OrbiterSolver`, `PanelFrame` and `ArPlacement`.
- **toolkit-commands**
  - Commands defined once (`XrCommand`) and shown by any presenter.
  - `HandMenuEngine` (palm up, placement and poke in one place), `HandMenuLayout`, `PresenterPolicy` and `CommandBar`
    layout rules.
- **toolkit-ui**
  - Components: `PressableButton`, `HandMenu`, `NearMenu`, `XrDialog`, `XrSlate`, `XrTooltip`, `XrPageDots`,
    `CommandDock`, `Dock` and `DockButton`.
  - Theming: `XrTheme`, with the Additive (optical see-through) and MRTK3-style presets.
- **toolkit-sim**
  - `SimulatedHandSource`, a procedural 26-joint hand model.
  - Text commands (`SimCommand`), keyboard control (`SimKeyboard`) and a debug overlay.
- **sample**
  - A component gallery, a hand-menu demo driven by the simulated hand and a voice-command demo.
- Explicit API mode and binary-compatibility validation for every library module.

[Unreleased]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.14.0...HEAD
[0.14.0]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.13.0...0.14.0
[0.13.0]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.12.1...0.13.0
[0.12.1]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.12.0...0.12.1
[0.12.0]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.10.1...0.12.0
[0.10.1]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.10.0...0.10.1
[0.10.0]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.9.1...0.10.0
[0.9.1]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.9.0...0.9.1
[0.9.0]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.8.0...0.9.0
[0.8.0]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.7.0...0.8.0
[0.7.0]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.6.1...0.7.0
[0.6.1]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.6.0...0.6.1
[0.6.0]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.5.0...0.6.0
[0.5.0]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.4.0...0.5.0
[0.4.0]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.3.0...0.4.0
[godot-0.1.0]: https://github.com/DataMeshAI/datamesh-xr-toolkit/releases/tag/godot-0.1.0
[0.3.0]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.2.0...0.3.0
[0.2.0]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.1.1...0.2.0
[0.1.1]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.1.0...0.1.1
[0.1.0]: https://github.com/DataMeshAI/datamesh-xr-toolkit/releases/tag/0.1.0
