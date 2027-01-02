# toolkit-voice

A pluggable voice layer: a speech-engine interface, the platform recognizer behind it, and matching recognised text
to the screen's commands. Package `com.datamesh.xr.toolkit.voice`. Depends on toolkit-commands; toolkit-ui does not
depend on it, so apps without voice do not carry it.

```kotlin
implementation("com.datamesh.xr:toolkit-voice:$xrToolkit")
implementation("com.datamesh.xr:toolkit-voice-vosk:$xrToolkit") // optional, offline
```

## Speech engines

```kotlin
interface SpeechEngine {
    val state: StateFlow<SpeechState>    // IDLE, LISTENING, ERROR, UNAVAILABLE
    val error: SpeechError?              // why, while ERROR
    val results: Flow<SpeechResult>      // partial results, then a final one
    fun start(); fun stop(); fun close()
}
```

A `SpeechResult` has `alternatives` (most likely first, each with a `confidence` from 0 to 1 when the engine reports
one) and `isFinal`. Hearing nothing is not an error: the engine goes back to `IDLE`.

| Engine | Module | Notes |
|---|---|---|
| `SystemSpeechEngine(context, language, partialResults, maxResults)` | toolkit-voice | The platform `SpeechRecognizer`, one utterance per `start()` (keep it listening with [`ContinuousListening`](#keeping-a-listen-switch-on)). Main thread only. Online or on-device depending on the device's recognition service |
| `PushToTalk(engine, config, speaking)` | toolkit-voice | Not an engine: listens while a button is held, or for one utterance ([push to talk](#push-to-talk-or-keep-listening)) |
| `ReadBackGate(engine, speaking)` | toolkit-voice | Another engine, less the results that arrive while the app speaks ([while the app speaks](#keeping-a-listen-switch-on)) |
| `VoskSpeechEngine(model, grammar, sampleRate)` | toolkit-voice-vosk | [Vosk](https://alphacephei.com/vosk/) offline recognition. Keeps listening until `stop()`. Optional grammar of command phrases |
| your own | | Implement `SpeechEngine` (a cloud service, a wake-word engine, a test fake) |

### Permissions

The engine never asks for permissions. Your app:

1. declares `<uses-permission android:name="android.permission.RECORD_AUDIO" />`,
2. requests it at runtime before calling `start()`,
3. for `SystemSpeechEngine` on API 30 and later, declares the recognition service in `<queries>` so it is visible:

```xml
<queries>
    <intent>
        <action android:name="android.speech.RecognitionService" />
    </intent>
</queries>
```

Without the `<queries>` entry the engine reports `UNAVAILABLE` even on devices that have a recognizer.

## Matching text to commands

`CommandMatcher` finds the enabled `XrCommand` that recognised text names. A command's phrases are its label plus
optional aliases; `XrCommand` itself is unchanged.

```kotlin
val matcher = CommandMatcher(
    aliases = mapOf("Confirm" to listOf("ok", "yes"), "Back" to listOf("go back")),
    locale = Locale.getDefault(),
)
matcher.match("go back please", commands)   // the "Back" command
matcher.match(result, commands)             // tries each alternative, most likely first
```

1. **Exact**: the normalised text equals a phrase.
2. **Contains**: the text contains a phrase. The longest phrase wins ("next page" beats "next"), then the earlier
   command. In scripts written with spaces a phrase must sit on word boundaries ("next" is not found in "nextdoor");
   in Chinese, Japanese, Thai and other scripts written without spaces, any substring counts.
3. **Leading words**, with `prefixMatching` on (`CommandMatcher.forGlasses()` turns it on): the text starts with a
   phrase's leading words. Whole words are compared one by one, a plural is taken for its singular ("records" for
   "record"), and words after them are ignored, so "fill", "fill in ..." and "fill in records" all name "Fill in
   record". At least the first word and at least three letters (`MIN_PREFIX_CHARS`) must match. The command whose
   phrase matches the most leading words wins; when two commands match as many ("fill in" with "Fill in record" and
   "Fill in note"), none does. Only in scripts written with spaces. Recognisers on glasses often return a little more
   or less than the label, and the wearer has no list of phrases in view: use it there. A command that needs a
   confirmation still needs it; the matcher only says which command was named.
4. **Keywords** the app declares (`keywords`, or `keywordsByLabel(mapOf("Fill in record" to listOf("record")))`): the
   text contains a command's keyword as a whole word (a plural taken for its singular), and no other enabled command
   of the view has a keyword in it. On an XREAL Aura "fill in record" came back as "billion record", "feeling record"
   and "Philly in record": with the keyword "record" each of them names "Fill in record", while "billion" alone names
   nothing. Two commands' keywords in the same text name neither. Choose words the recogniser hears reliably and that
   no other command of the same view uses. There is no fuzzy or phonetic matching; commands that need a confirmation
   keep it.

Normalisation applies Unicode NFKC (full-width letters become ASCII), lower-cases with the matcher's locale (pass a
Turkish locale for dotted and dotless i), turns punctuation into spaces and collapses whitespace. Aliases can also be
a function, `CommandMatcher(aliases = { cmd -> ... })`, for example to look up translated phrases.

`matcher.phrases(commands)` lists every normalised phrase, for engines that take a fixed vocabulary.

## Running commands: VoiceCommands

Optional glue: final results run the command they name, and its label is "heard" for a moment so every presenter can
highlight it.

```kotlin
val engine = remember { SystemSpeechEngine(context) }
val voice = remember { VoiceCommands(engine, matcher, heardMs = 1_500) }
DisposableEffect(engine) { onDispose { engine.close() } }
val latest by rememberUpdatedState(commands)
LaunchedEffect(voice) { voice.run(commands = { latest }, onUnmatched = { showHint(it.text) }) }
val heard by voice.heard.collectAsState()   // recompose when the highlight changes

CommandDock(voice.mark(commands), cardWidth)  // mark() sets XrCommand.heard on the matched command
```

`voice.handle(result, commands)` runs typed text through the same path. Starting and stopping the engine (a push to
talk button, a wake word, a Listen switch) stays with your app. The sample's Voice tab shows the whole flow, with a
"Hold to talk" button.

## Push to talk or keep listening

Two ways to decide when the recogniser listens:

- **Push to talk** (`PushToTalk`): it listens only while the user holds a button, or for one utterance after a key or
  an accessibility action. Use it on Android XR glasses and headsets with the platform recogniser, which is a
  one-shot recogniser (one utterance per `start()`) whose recognition service plays a sound at every start and stop.
  On an XREAL Aura an attempt also ends after about 5 s of silence, so keeping it listening means a pair of sounds
  every few seconds and a recogniser that is deaf between attempts; with push to talk the user hears one pair per
  utterance, when they mean to speak, and nothing is missed while the button is held.
- **Keep listening** (`ContinuousListening`, [below](#keeping-a-listen-switch-on)): it listens whenever a Listen switch
  is on. Use it with an engine that streams without sounds (`VoskSpeechEngine`, a cloud stream), or where the sounds
  and the gaps are acceptable, or when the hands are busy and no button can be held (then say so to the user).

```kotlin
val talk = remember(engine) { PushToTalk(engine, speaking = tts.speaking) }
LaunchedEffect(talk) { talk.run() }                      // on the main thread for SystemSpeechEngine
Box(Modifier
    .pointerInput(talk) { detectTapGestures(onPress = { talk.press(); tryAwaitRelease(); talk.release() }) }
    .semantics { role = Role.Button; onClick(label = "Talk once") { talk.tapToTalk(); true } }
) { Text("Hold to talk") }                              // request RECORD_AUDIO before the first press
// talk.cancel() on the activity's ON_PAUSE
```

- **Hold**: `press()` starts the engine; `release()` stops it `PushToTalkConfig.graceMs` (400 ms) later, so the last
  words are heard, and the final result comes after that from `SpeechEngine.results` (the platform recogniser gives
  it when stopped). A one-shot engine that ends by itself while still held (the user paused) starts again after
  `restartDelayMs`. With the system's pointer on Android XR a held pinch is a held press.
- **Tap**: `tapToTalk()` listens for one utterance, for a key, voice access or TalkBack's double tap (the button's
  click action). An engine that keeps listening is stopped after its first final result.
- **While the app speaks**: with `speaking` (`SystemTextToSpeech.speaking`) a press waits for the read-back to end
  (`PushToTalkStatus.WAITING`) and a read-back that starts while listening stops the engine until it ends. Wrap the
  engine in `ReadBackGate` so what the microphone hears meanwhile is dropped.
- **Errors**: without the permission the press ends and `stoppedBy` is `SpeechError.NO_PERMISSION`; any other error
  ends it too, without retrying. `status` (`IDLE`, `WAITING`, `LISTENING`, `FINISHING`) is for the button's look.
- A dictated field (the industrial kit's voice field) takes the same gesture: hold, speak, let go.
- **Hands-free**: four fingers forward, palm up (`FourFingerPalmUpRecognizer`,
  [commands](commands.md#four-fingers-forward-palm-up)), can hold it instead of a button: `press()` when it starts,
  `release()` when it ends. The thumb is not checked. Show that it listens (the pump example's status strip shows a
  "Listening…" chip); the recogniser's own start sound says so too.

The [pump-alarm example](../examples/pump-alarm/README.md) has a "Hold to talk" button on its status strip.

## Keeping a Listen switch on

`SystemSpeechEngine` hears one utterance per `start()` and then goes back to `IDLE`. A switch bound to
`state == LISTENING` therefore turns itself off after every phrase. `ContinuousListening` separates what the user chose
from what the engine is doing. Bind the switch to its `on`, and while `on` is set, `run()` starts the engine again
after each result, after "nothing heard" and after a timeout:

```kotlin
val listening = remember(engine) { ContinuousListening(engine) }
LaunchedEffect(listening) { listening.run() }            // on the main thread for SystemSpeechEngine
val on by listening.on.collectAsState()
XrSwitch("Listen", on) { listening.setOn(it) }           // request RECORD_AUDIO before turning it on
// listening.pause() on the activity's ON_PAUSE, listening.resume() on ON_RESUME
```

- **Between attempts** it waits `restartDelayMs` (300 ms), longer in a long silence (below). After an error (busy, network, audio, any other) it waits
  `firstRetryMs` (1 s), doubling with each error in a row up to `maxRetryMs` (15 s), instead of retrying in a tight
  loop. A result resets the wait. The values are in `ContinuousListeningConfig`; they are starting points to tune on
  a device.
- **Without the permission** (`SpeechError.NO_PERMISSION`) retrying cannot help: it turns `on` off and sets
  `stoppedBy`. Ask for the permission, then set `on` again.
- **Off, paused or cancelled**: `setOn(false)`, `pause()` and cancelling `run()` stop the engine. A final result for
  what was already heard may still arrive, and nothing restarts.
- **`status`** (`OFF`, `LISTENING`, `WAITING`, `PAUSED`) is for a subtle hint next to the switch, not for the switch.
- An engine that keeps listening by itself (`VoskSpeechEngine`) is simply left listening.
- Whether to remember the choice across launches is your app's decision. Keep it off at first launch: the
  microphone is opt-in.
- **Long silence**: many recognition services play a short sound each time listening starts and stops (the Android
  XR emulator's does), and nothing in the platform API turns it off. In silence a one-shot engine ends an attempt
  every few seconds, so after `quietAttemptsBeforeLongerGaps` (2) silent attempts in a row the gap grows:
  `quietFirstGapMs` (5 s), doubling up to `quietMaxGapMs` (15 s). A final result resets it; a partial result alone
  does not, since recognisers report partials from noise too. Speech in a gap is not heard: `status` is `WAITING`
  then, for a hint. Set both to `restartDelayMs` to keep the short gap. On an XREAL Aura the recognition service plays
  a sound at each start and each stop and ends a silent attempt after about 5 s: even with gaps of 10 s doubling to
  30 s the wearer found it beeped too often and missed speech in the gaps, so the pump example moved to
  [push to talk](#push-to-talk-or-keep-listening).
- **While the app speaks**: a microphone near the speaker hears the app's own read-backs, which come back as commands
  or as dictated text and keep the gaps short. Pass `speaking` (`SystemTextToSpeech.speaking`): no attempt starts
  while it is true, an attempt running when it turns true is stopped, and the next starts `afterSpeechMs` (500 ms)
  after it turns false. A result while the app speaks does not count as speech. Wrap the engine in `ReadBackGate` to
  drop those results before `VoiceCommands` sees them:

```kotlin
val tts = remember { SystemTextToSpeech(context) }
val speech = remember { ReadBackGate(SystemSpeechEngine(context), tts.speaking) }
val listening = remember { ContinuousListening(speech, speaking = tts.speaking) }
val voice = remember { VoiceCommands(speech, CommandMatcher()) }
```

## Heard controls in an InteractionRegistry

For controls your app registers with an `InteractionRegistry` ([interaction state](interaction-state.md)),
`reportHeardTo` turns the command heard last into a `VOICE` contribution, so the matching control shows its heard look
without extra code. `keyOf` maps a command label to your key, or null for commands that are not registered controls:

```kotlin
LaunchedEffect(voice) { voice.run(commands = { latestCommands }) }
LaunchedEffect(voice) { voice.reportHeardTo(registry) { label -> label.takeIf { it in lampLabels } } }
```

The contribution lasts as long as `heard` (`heardMs`) and is cleared when the coroutine is cancelled.
`heardContribution(label, keyOf)` is the same mapping as a pure function.

## Spoken confirmations: SpokenFeedback

`SpokenFeedback` speaks short confirmations; `SystemTextToSpeech` is the platform `TextToSpeech` behind it and
`NoSpokenFeedback` says nothing. `VoiceCommands` can speak a confirmation, your text, when a command runs:

```kotlin
val tts = remember { SystemTextToSpeech(context) }           // or SystemTextToSpeech(context, Locale.JAPAN)
DisposableEffect(tts) { onDispose { tts.close() } }
val voice = remember {
    VoiceCommands(engine, matcher, spoken = tts, confirmation = { cmd -> context.getString(R.string.done_x, cmd.label) })
}
```

- `confirmation` returns null for commands that need no answer.
- `SystemTextToSpeech.speaking` is true from `speak` until the engine has finished the text, for a recogniser that
  should not hear it ([while the app speaks](#keeping-a-listen-switch-on)).
- The engine starts asynchronously; text spoken before it is ready is kept (only the latest) and spoken once it is.
  Each new text replaces what is still being spoken. If the engine or the language is unavailable it says nothing.
- On API 30 and later, declare the engine's service in your manifest (package visibility), as for the recognizer:

```xml
<queries>
    <intent><action android:name="android.intent.action.TTS_SERVICE" /></intent>
</queries>
```

Keep confirmations short and use them where the user cannot see the result (a command run while looking away); the
heard chip (`XrHeardChip`, [voice feedback](voice-feedback.md)) covers the rest silently.

## Vosk (offline)

toolkit-voice-vosk wraps Vosk's Android library (`com.alphacephei:vosk-android`, which brings JNA as an AAR). It adds
Vosk's native libraries, about 9 MB per ABI, to apps that use it; use ABI splits or app bundles to ship one ABI per
device. The toolkit bundles no model: download one from the Vosk site (the small models are 40 to 50 MB), unpack it to
app storage, and load it off the main thread.

```kotlin
val model = withContext(Dispatchers.IO) { Model(modelDir.absolutePath) }
val engine = VoskSpeechEngine(model, grammar = matcher.phrases(commands))
```

With a grammar, Vosk only recognises those phrases (plus `[unk]` for anything else), which is faster and much more
accurate for commands. Every word must be in the model's vocabulary; for Chinese and Japanese models, check how the
model segments words. Set `engine.grammar` again when the command list changes; it is read at each `start()`.

Without the module, any engine plugs in the same way: implement `SpeechEngine`, emit `SpeechResult`s and set the
state.
