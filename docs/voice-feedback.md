# Voice feedback: See-it-Say-it and the heard chip

Two small pieces that make voice commands discoverable and confirm them. Package `com.datamesh.xr.toolkit.ui.feedback`
in toolkit-ui. toolkit-ui does not depend on toolkit-voice: you pass plain text, so they work with any recognizer.

## See-it-Say-it: `XrSayIt` and `XrSayItHint`

While a pointer hovers a control, a small label above it names the phrase that runs it, so users learn the voice
commands by looking around.

```kotlin
val hovered = visual.phase != PressPhase.IDLE   // poke NEAR or a far ray on the button
XrSayIt(stringResource(R.string.say_x, command.label), showHint = hovered) {
    PressableButton(command, visual)
}
```

- `XrSayIt` wraps any control without changing it. The hint floats centred above the control (`gap`, 6 dp) and takes
  no layout space, so it never moves the layout; it fades in and out.
- The whole text is yours: the toolkit ships no "Say" string. `XrSayItHint(text)` is the label alone, for your own
  layouts.
- Show it for pointer hover (poke or far ray), not for touch or gaze-and-pinch from the system pointer, where nothing
  hovers.

## The heard chip: `XrHeardChip`

A chip that appears when a voice command fires, for example "Heard: Confirm", and fades out.

```kotlin
val heard by voice.heard.collectAsState()            // VoiceCommands from toolkit-voice
XrHeardChip(heard?.let { stringResource(R.string.heard_x, it) })
```

- It appears when `text` becomes non-null, holds and fades on `HeardChipTiming` (fade in 120 ms, hold 1.5 s, fade out
  400 ms), and keeps showing the last text while it fades even if `text` goes back to null first.
- To show it again for the same command, change `key` (for example a counter per run).
- `HeardChipTiming.alphaAt(elapsedMs)` and `isVisible(elapsedMs)` are pure and unit-tested.
- TalkBack announces the chip (a polite live region).

The sample's **Feedback** tab plays both on a loop: a simulated fingertip hovers the buttons (each shows its hint) and a
scripted phrase runs through `VoiceCommands`, which raises the chip.
