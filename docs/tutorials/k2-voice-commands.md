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

2. **Declare the microphone permission** in `app/src/main/AndroidManifest.xml`. The app asks for it at run time the
   first time the wearer presses "Hold to talk" (step 4).

   <!-- snippet: templates/starter/app/src/main/AndroidManifest.xml#k2-permission -->
   ```xml
   <!-- Voice commands. The app asks for it the first time the wearer presses "Hold to talk". -->
   <uses-permission android:name="android.permission.RECORD_AUDIO" />
   ```

3. **Connect the recognizer to the commands** (`app/src/main/.../StarterApp.kt`). `SystemSpeechEngine` uses the
   platform's speech recognizer; `VoiceCommands` matches each final result against the commands (read again at every
   result, so the list can change) and runs the match. The `toolkit-voice` dependency brings both. The recognizer
   listens only while the wearer holds "Hold to talk": `rememberAppTalk` (`app/src/main/.../AppTalk.kt`) drives it
   with `PushToTalk`, which starts it on the press and stops it a moment after the release
   ([push to talk](../voice.md#push-to-talk-or-keep-listening)). On Android XR the platform recognizer hears one
   utterance per start and plays a sound at every start and stop, so push to talk gives one pair of sounds per
   utterance, only when the wearer means to speak. `PushToTalk` is newer than toolkit 0.14.0.

   <!-- snippet: templates/starter/app/src/main/kotlin/com/example/xrstarter/StarterApp.kt#k2-voice -->
   ```kotlin
   // Voice: a final result that names a command runs it and marks it heard for a moment.
   val speech = remember { SystemSpeechEngine(context) }
   val voice = remember { VoiceCommands(speech, CommandMatcher()) }
   DisposableEffect(speech) { onDispose { speech.close() } }
   LaunchedEffect(voice) { voice.run(commands = { latest }) }
   val speechState by speech.state.collectAsState()
   voice.heard.collectAsState() // recompose when the heard highlight changes
   // Push to talk: the recognizer listens only while "Hold to talk" is held (AppTalk), so the wearer hears its
   // start and stop sounds once per utterance, when they mean to speak.
   val talk = rememberAppTalk(speech)
   val talking by talk.talk.status.collectAsState()
   ```

4. **Show what was heard and a "Hold to talk" button.** `voice.mark(commands)` sets `heard` on the command matched
   last, and the dock and the hand menu draw it highlighted. The button listens while it is held (a pinch held with
   the system's pointer) and says "Listening" meanwhile; TalkBack's double tap on it listens for one utterance. The
   first press asks for the permission instead of listening:

   <!-- snippet: templates/starter/app/src/main/kotlin/com/example/xrstarter/StarterApp.kt#k2-screen -->
   ```kotlin
   StarterTheme {
       MainScreen(
           commands = voice.mark(commands),
           menu = menu,
           status = status,
           talking = talking,
           voiceAvailable = speechState != SpeechState.UNAVAILABLE,
           talk = talk.button,
       )
   }
   ```

   In `app/src/main/.../MainScreen.kt` the button is hidden when the device has no speech service
   (`SpeechState.UNAVAILABLE`), so the app never offers what it cannot do:

   <!-- snippet: templates/starter/app/src/main/kotlin/com/example/xrstarter/MainScreen.kt#k2-switch -->
   ```kotlin
   if (voiceAvailable) HoldToTalkButton(stringResource(R.string.hold_to_talk), talking, talk)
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

- Whether the Android XR emulator has a speech service depends on its image; without one, the button stays hidden and
  the commands still run from the dock and the hand menu.
- Matching ignores case and punctuation, finds a label inside a longer sentence ("next please"), and takes extra
  phrases per command as `CommandMatcher(aliases = ...)`; see [voice](../voice.md#matching-text-to-commands). To confirm a
  command aloud, and for the "say it" hints and the heard chip, see [voice feedback](../voice-feedback.md).
- `TalkTest` in the starter checks the button with a one-shot fake recognizer: nothing listens until it is pressed,
  it listens while held and stops after the release with no restart, it stops when the app is paused, and without
  the permission a press does not listen.
- For an engine that streams without sounds (`VoskSpeechEngine`), a Listen switch with `ContinuousListening` can keep
  it listening instead ([voice](../voice.md#keeping-a-listen-switch-on)).
