# Audio feedback

Short sounds confirm hover, press, release and toggles when there is no touch to feel. Package
`com.datamesh.xr.toolkit.ui.audio` in toolkit-ui. The toolkit ships no audio files: every sound is synthesised at
runtime.

## Sounds

| `XrSound` | Sound |
|---|---|
| `HOVER` | A soft, high blip (30 ms) |
| `PRESS` | A short, low click with a falling pitch (40 ms) |
| `RELEASE` | A short click, higher than press (35 ms) |
| `TOGGLE_ON` / `TOGGLE_OFF` | Two tones, rising / falling (125 ms) |

`XrSoundSynth.pcm(sound, sampleRate)` returns the 16-bit mono samples. It is deterministic: every sound starts and ends
at silence and peaks well below full scale. Use it to feed your own player.

## Players

| Player | Notes |
|---|---|
| `AudioTrackSoundPlayer()` | The default: one static `AudioTrack` per sound, created on first use, tagged as UI sonification. `rememberXrSoundPlayer()` creates one for a composition and releases it |
| `SpatialSoundPlayer(session, entity)` | The same sounds coming from a SceneCore `Entity` (for example the panel), as a point source through Jetpack XR spatial audio. Where the device cannot spatialise, the system plays them unspatialised |
| Your own `XrSoundPlayer` | `play(sound, volume)` and `release()` |

In the sample's Device mode, the Far pinch buttons' sounds come from the target panel and the Placement confirm sound
from the placed card through `SpatialSoundPlayer`; it falls back to `AudioTrackSoundPlayer` until the panel exists or
when the session has no `SpatialCapability.SPATIAL_AUDIO` (see `PanelSound.kt`).

Call players on the main thread.

## Settings and hooks

`XrAudioFeedback(enabled, volume, hover)` holds the settings (on, 0.5, hover on). `XrAudioFeedback.Off` is silent.

```kotlin
val player = rememberXrSoundPlayer()
val feedback = XrAudioFeedback(volume = 0.4f)

// A button drawn from poke or far pointing: hover, press and release as its PressVisual changes.
PressSoundEffect(visual, player, feedback)
PressableButton(command, visual)

// Any control with an InteractionState (poke, ray, dwell, voice, touch): hover, press, release and toggle.
InteractionSoundEffect(state, player, feedback)

// A toggle by hand:
XrSwitch(label, checked, { checked = it; feedback.play(player, toggleSound(it)) })
```

`soundsFor(previous, current)` is the pure mapping behind both effects, for `PressVisual` and for `InteractionState`:
hover when the control becomes hovered (not when it goes straight to pressed), press when it latches, release when it
comes back up, and for `InteractionState` toggle on or off when `toggled` changes. A disabled control is silent. It is
unit-tested.

## Device notes

The sounds were checked in unit tests only (lengths, levels, pitch direction). On a device, tune the volume for an
open-ear speaker, check that hover sounds are not tiring with many controls (turn `hover` off if so), and check the
spatial player's point source against the panel's position.
