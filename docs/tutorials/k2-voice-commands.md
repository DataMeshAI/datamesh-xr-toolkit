# K2: voice commands

**Goal:** the wearer says a command's label and that command runs, the same command the dock and the hand menu run.
The dock and the menu highlight the command that was heard for a moment. There is no separate phrase table: the label
is the phrase.

**You need:** a project made from the starter template, as in step 1 of [K1](k1-hand-menu.md) (it already contains
the code below). The test needs no microphone and no speech service.

## Steps

1. **Keep labels short and unique**, since they are the phrases. The starter keeps them in
   `app/src/main/res/values/strings.xml`, so a translation changes the phrases too:

   <!-- snippet: templates/starter/app/src/main/res/values/strings.xml#k2-labels -->
   ```xml
   <!-- Command labels are also the voice phrases: keep them short and unique. -->
   <string name="cmd_confirm">Confirm</string>
   <string name="cmd_next">Next</string>
   <string name="cmd_back">Back</string>
   ```

2. **Declare the microphone permission** in `app/src/main/AndroidManifest.xml`. The app asks for it at run time when
   the wearer turns listening on (step 4).

   <!-- snippet: templates/starter/app/src/main/AndroidManifest.xml#k2-permission -->
   ```xml
   <!-- Voice commands. The app asks for it when the wearer turns listening on. -->
   <uses-permission android:name="android.permission.RECORD_AUDIO" />
   ```

3. **Connect the recognizer to the commands** (`app/src/main/.../StarterApp.kt`). `SystemSpeechEngine` uses the
   platform's speech recognizer; `VoiceCommands` matches each final result against the commands (read again at every
   result, so the list can change) and runs the match. The `toolkit-voice` dependency brings both. The platform
   recognizer hears one utterance per start, so `rememberAppListen` (`app/src/main/.../AppListen.kt`) keeps it
   listening with `ContinuousListening` while the switch is on and the app is in front
   ([voice](../voice.md#keeping-a-listen-switch-on)). `ContinuousListening` is newer than toolkit 0.14.0.

   <!-- snippet: templates/starter/app/src/main/kotlin/com/example/xrstarter/StarterApp.kt#k2-voice -->
   ```kotlin
   // Voice: a final result that names a command runs it and marks it heard for a moment.
   val speech = remember { SystemSpeechEngine(context) }
   val voice = remember { VoiceCommands(speech, CommandMatcher()) }
   DisposableEffect(speech) { onDispose { speech.close() } }
   LaunchedEffect(voice) { voice.run(commands = { latest }) }
   val speechState by speech.state.collectAsState()
   voice.heard.collectAsState() // recompose when the heard highlight changes
   // Listen is the wearer's choice: the recognizer hears one utterance per start, and AppListen starts it again
   // while the switch is on and the app is in front. Off at first launch, then kept across launches.
   val listen = rememberAppListen(speech)
   val listening by listen.listening.on.collectAsState()
   ```

4. **Show what was heard and a listen switch.** `voice.mark(commands)` sets `heard` on the command matched last, and
   the dock and the hand menu draw it highlighted. The switch shows the wearer's choice, not the recognizer's state, so
   it stays on between utterances. Turning it on asks for the permission first when needed; a refused permission turns
   it back off. It is off at first launch and then remembered:

   <!-- snippet: templates/starter/app/src/main/kotlin/com/example/xrstarter/StarterApp.kt#k2-screen -->
   ```kotlin
   StarterTheme {
       MainScreen(
           commands = voice.mark(commands),
           menu = menu,
           status = status,
           listening = listening,
           voiceAvailable = speechState != SpeechState.UNAVAILABLE,
           onListen = listen.onListen,
       )
   }
   ```

   In `app/src/main/.../MainScreen.kt` the switch is hidden when the device has no speech service
   (`SpeechState.UNAVAILABLE`), so the app never offers what it cannot do:

   <!-- snippet: templates/starter/app/src/main/kotlin/com/example/xrstarter/MainScreen.kt#k2-switch -->
   ```kotlin
   if (voiceAvailable) XrSwitch(stringResource(R.string.listen), listening, onListen)
   ```

5. **Test it without a microphone** (`app/src/testDebug/.../VoiceCommandTest.kt`). The test composes the app's real
   commands (with their string resources), gives `VoiceCommands` a silent engine and passes it a final result, as the
   recognizer would. `VoiceCommands.run` calls `handle` for every final result, so this is the same path:

   <!-- snippet: templates/starter/app/src/testDebug/kotlin/com/example/xrstarter/VoiceCommandTest.kt#k2-test -->
   ```kotlin
   @Test fun sayingALabelRunsThatCommand() {
       var ran: String? = null
       val commands = composedCommands { ran = it }
       val voice = VoiceCommands(SilentSpeech(), CommandMatcher())

       val heard = voice.handle(SpeechResult(listOf(SpeechAlternative("next")), isFinal = true), commands)
       assertEquals("Next", heard?.label)
       assertEquals("Next", ran)
       assertTrue("the dock and the hand menu show it as heard", voice.mark(commands).single { it.label == "Next" }.heard)

       assertNull(voice.handle(SpeechResult(listOf(SpeechAlternative("open the window")), isFinal = true), commands))
   }
   ```

   ```bash
   ./gradlew testDebugUnitTest --tests '*VoiceCommandTest'
   ```

## Done when

`./gradlew testDebugUnitTest --tests '*VoiceCommandTest'` ends with `BUILD SUCCESSFUL`.

## Notes

- Whether the Android XR emulator has a speech service depends on its image; without one, the switch stays hidden and
  the commands still run from the dock and the hand menu.
- Matching ignores case and punctuation, finds a label inside a longer sentence ("next please"), and takes extra
  phrases per command as `CommandMatcher(aliases = ...)`; see [voice](../voice.md#matching-text-to-commands). To confirm a
  command aloud, and for the "say it" hints and the heard chip, see [voice feedback](../voice-feedback.md).
- `ListenTest` in the starter checks the switch with a one-shot fake recognizer: off at first launch, still on after
  an utterance, stopped while the app is paused, remembered, and off again without the permission.
