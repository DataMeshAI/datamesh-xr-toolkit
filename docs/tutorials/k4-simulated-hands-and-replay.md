# K4: simulated hands and replay

**Goal:** test hand input without a headset. Drive the hand menu from [K1](k1-hand-menu.md) with simulated hands on a
virtual clock, send the same commands over adb, record the hands to a text file and replay the file through a fresh
engine with the same result.

**You need:** a project made from the starter template (step 1 of [K1](k1-hand-menu.md)). For the optional adb steps,
an Android XR emulator (or any Android device or emulator) with the debug build installed.

## Steps

1. **Run time yourself.** `SimHands` (`app/src/testDebug/.../SimHands.kt`) holds a `SimulatedHandSource` whose
   clock is a variable, and steps it in 33 ms frames, feeding each frame to the `HandMenuEngine`. A test never sleeps
   and gives the same result on every run:

   <!-- snippet: templates/starter/app/src/testDebug/kotlin/com/example/xrstarter/SimHands.kt#k4-step -->
   ```kotlin
   /** Advances the clock by [ms], feeding each frame to the engine. */
   fun step(ms: Long) {
       val end = now + ms
       while (now < end) {
           now += 33
           hands.tick()
           menu = engine.update(hands.frames.value, buttonCount, { true }, MenuMetresPerDp)
           menu.clicked?.let { clicks += it }
       }
   }
   ```

2. **Use the adb text commands in tests too.** The debug build's receiver (`app/src/debug/.../AppHands.kt`) parses
   the toolkit's `SimCommand` grammar. Most commands pose the hands directly; `poke_button:<side>:<index>` needs the
   menu's pose, so the app turns it into a press at that button's centre:

   <!-- snippet: templates/starter/app/src/debug/kotlin/com/example/xrstarter/AppHands.kt#k4-poke-button -->
   ```kotlin
   val command = SimCommand.parse(text) ?: return false
   if (command !is SimCommand.PokeButton) return command.apply(hands)
   val pose = menu.pose ?: return false
   if (!menu.shown) return false
   val button = HandMenuLayout.buttons(buttonCount).getOrNull(command.index) ?: return false
   val centre = PanelFrame.toWorld(button.centerX, button.centerY, pose, menu.widthDp, menu.heightDp, MenuMetresPerDp)
   val normal = pose.rotation.rotate(Vec3(0f, 0f, 1f))
   val ms = command.durationMs
   if (ms != null) hands.press(command.side, centre, normal, durationMs = ms)
   else hands.press(command.side, centre, normal)
   return true
   ```

   `SimHands.command` calls the same function, so a test runs exactly what adb runs
   (`app/src/testDebug/.../SimCommandTest.kt`):

   <!-- snippet: templates/starter/app/src/testDebug/kotlin/com/example/xrstarter/SimCommandTest.kt#k4-sim-test -->
   ```kotlin
   @Test fun palmUpShowsTheMenuAndPokeButtonClicksThatButton() {
       val sim = SimHands(buttonCount = 3)
       assertFalse("no menu to poke yet", sim.command("poke_button:right:1"))
       assertTrue(sim.command("palm_up:left"))
       sim.step(1_000)
       assertTrue(sim.menu.shown)
       assertTrue(sim.command("pointer:right"))
       sim.step(500)
       assertTrue(sim.command("poke_button:right:1"))
       sim.step(1_500)
       assertEquals(listOf(1), sim.clicks)
   }
   ```

3. **Record the hands and replay the recording** (`app/src/testDebug/.../ReplayTest.kt`). `HandRecorder` collects
   frames; `toText()` writes the toolkit's [recording format](../recording.md#the-text-format) (JSON Lines,
   millimetres), which diffs line by line and can be checked in. The test writes the file, reads it back and replays it:

   <!-- snippet: templates/starter/app/src/testDebug/kotlin/com/example/xrstarter/ReplayTest.kt#k4-record -->
   ```kotlin
   @Test fun aRecordedPokeReplaysToTheSameClick() {
       val sim = SimHands(buttonCount = 3)
       val recorder = HandRecorder().apply { begin() }
       fun record(ms: Long) = repeat((ms / 33).toInt()) { sim.step(33); recorder.add(sim.hands.frames.value) }
       sim.command("palm_up:left"); record(1_000)
       sim.command("pointer:right"); record(500)
       sim.command("poke_button:right:1"); record(1_500)
       assertEquals(listOf(1), sim.clicks)

       val file = File("build/recordings/palm-up-next.jsonl").apply { parentFile?.mkdirs() }
       file.writeText(recorder.stop().toText())
       assertEquals(listOf(1), replay(HandRecording.parse(file.readText())))
   }
   ```

   `RecordedHandSource` plays a recording on any clock; `tick()` emits one frame without coroutines. The replay
   goes through a new engine, so it proves the recording alone reproduces the click:

   <!-- snippet: templates/starter/app/src/testDebug/kotlin/com/example/xrstarter/ReplayTest.kt#k4-replay -->
   ```kotlin
   /** Plays [recording] once through a new engine, 16 ms per frame; returns the clicked button indexes. */
   private fun replay(recording: HandRecording): List<Int> {
       var now = 0L
       val source = RecordedHandSource(recording, clock = { now })
       val engine = HandMenuEngine()
       val clicks = mutableListOf<Int>()
       while (!source.finished) {
           source.tick()
           engine.update(source.frames.value, 3, { true }, MenuMetresPerDp).clicked?.let { clicks += it }
           now += 16
       }
       return clicks
   }
   ```

   Run both tests:

   ```bash
   ./gradlew testDebugUnitTest --tests '*SimCommandTest' --tests '*ReplayTest'
   head -1 app/build/recordings/palm-up-next.jsonl
   ```

4. **Optional: the same commands on an emulator.** Install the debug build and send the commands while the app is in
   front; each one is logged as done or failed:

   ```bash
   ./gradlew installDebug
   A=com.example.xrstarter   # your application ID after new-app.sh
   adb shell am start -S -n $A/.MainActivity
   adb logcat -c
   adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "palm_up:left"
   adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "pointer:right"
   adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "poke_button:right:1"
   adb logcat -d -s XrStarterSim
   ```

   The log ends with `poke_button:right:1: done`, and the card reads "Ran: Next". The whole grammar is in
   [sim: text commands](../sim.md#text-commands-adb).

5. **Optional: record and replay on the emulator.** The toolkit's sample adds the `record_start`, `record_stop` and
   `replay` commands on its Replay tab; to give your app the same, pass them to `SimRecordings` in your debug
   receiver. Steps and file locations: [recording: on the emulator](../recording.md#on-the-emulator-adb). A recording
   made of real hands on a device (`HandRecorder` on an `ArCoreHandSource`) replays in tests the same way.

## Done when

`./gradlew testDebugUnitTest --tests '*SimCommandTest' --tests '*ReplayTest'` ends with `BUILD SUCCESSFUL`, and
`head -1 app/build/recordings/palm-up-next.jsonl` prints the header line starting with
`{"format":"datamesh-xr-hands"`.
