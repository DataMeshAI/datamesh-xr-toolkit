# Hand recording and replay

Record hand input once (from the simulator, or from real hands on a device), keep it as a small text file, and play
it back through the same code: in unit tests, in the sample, or on the emulator. Package
`com.datamesh.xr.toolkit.input.recording` in toolkit-core; the adb commands are in toolkit-sim.

| Type | Use |
|---|---|
| `HandRecording(frames)` | The frames in time order. `toText()` / `write(out)` and `HandRecording.parse(text)` / `read(reader)`, `frameAt(elapsedMs, loop)`, `durationMs`, `loopPeriodMs` |
| `HandRecorder(maxDurationMs = null)` | `start(source, scope)` collects any `HandSource`'s frames; `stop()` returns the `HandRecording`. `begin()` + `add(frame)` record by hand |
| `RecordedHandSource(recording, clock, loop = false, speed = 1f, tickMs = 16)` | A `HandSource` that plays a recording on a clock. `tick()` emits one frame without coroutines |
| `SimulatedHandSource.play(recording, loop, speed)` | In toolkit-sim: the simulated hands play a recording instead of their posed hands |
| `SimRecordingCommand`, `SimRecordings` | In toolkit-sim: record and replay from adb |

## The text format

JSON Lines, one object per line, so a recording diffs line by line. The first line is a header:

```json
{"format":"datamesh-xr-hands","version":1,"position":"mm","rotation":"xyzw"}
```

Every other line is one `HandsFrame`:

```json
{"t":33,"head":[0,1600,0,0,0,0,1],"left":{"tracked":true,"joints":[[-100,1450,-350,0.1153,-0.5509,0.8229,0.0772],...]},"right":null}
```

| Key | Meaning |
|---|---|
| `t` | `HandsFrame.timeMs`, milliseconds. A recording made by `HandRecorder` starts at 0; times never go back |
| `head` | The head pose, or `null` when unknown |
| `left`, `right` | `null` when the hand was never seen, else `tracked` (boolean) and `joints` |
| `joints` | The 26 joints in `HandJoint` order (OpenXR order: palm, wrist, thumb, index, middle, ring, little), `null` for a joint not reported, or `[]` when the hand reports none |

A pose is seven numbers: the position x, y, z in **millimetres** (ActivitySpace, 1 decimal) and the rotation
quaternion x, y, z, w (4 decimals). Numbers never use exponents or locale-specific separators. Readers skip blank lines
and ignore unknown keys, so later versions can add fields; a header with a newer `version` is refused. Because of
the rounding, a frame read back equals the original to 0.1 mm and 0.0001 per quaternion component, and writing it
again gives the same text.

About 2.6 KB per frame with both hands tracked: 60 frames (two seconds at 30 Hz) are about 160 KB.

## Replay semantics

`RecordedHandSource` and `SimulatedHandSource.play` show, at each moment, the last recorded frame at or before the
elapsed time (`HandRecording.frameAt`); they do not interpolate, so the same clock readings always give the same
frames. The emitted `timeMs` is the player's clock, not the recorded time, so time-based recognizers (palm-up dwell,
poke debounce) see a steady clock. `speed` scales the elapsed time. With `loop`, playback wraps after
`loopPeriodMs` (the duration plus one frame interval); without it, `RecordedHandSource` holds the last frame
(`finished` turns true) and `SimulatedHandSource` goes back to its posed hands.

The recorded head pose is replayed too. Hands are recorded in ActivitySpace, so on a device a recording plays where it
was made, not relative to the current head.

## In unit tests

Walk the frames directly: no coroutines, no timing flakiness.

```kotlin
val recording = HandRecording.parse(File("src/test/resources/palm-up-poke.jsonl").readText())
val engine = HandMenuEngine()
val clicks = recording.frames.mapNotNull { engine.update(it, 8, { true }, metresPerDp).clicked }
assertEquals(listOf(1), clicks)
```

To test code that takes a `HandSource`, drive a `RecordedHandSource` with a virtual clock and `tick()`:

```kotlin
var now = 0L
val source = RecordedHandSource(recording, clock = { now }, loop = true)
repeat(200) { source.tick(); engine.update(source.frames.value, 8, { true }, metresPerDp); now += 16 }
```

Make a recording in a test from `SimulatedHandSource` on a virtual clock: feed `HandRecorder.add` with its frames
after each `tick()`. The sample's `BundledRecordingTest` does exactly that to produce
`sample/src/main/assets/recordings/hand-menu-poke.jsonl` (a palm up, then a poke on the second hand-menu button), and
proves that replaying it clicks that button once per loop.

## On the emulator (adb)

`SimRecordingCommand` adds four commands to the [simulator's text commands](sim.md#text-commands-adb). Your app's
debug receiver passes them to `SimRecordings(source, dir, scope).run(command)`; files are paths relative to `dir`:

```
record_start:<file>[:<max_ms>]   start recording the simulated hands (at most max_ms)
record_stop                      stop and write <file>
replay:<file>[:loop]             play <file> through the simulated hands, once or on repeat
replay_stop                      end the playback
```

The sample's **Replay** tab (index 8) reads its bundled recording from the assets with `HandRecording.read` and replays
it with a `RecordedHandSource`. It listens to these commands while it is shown, with files under `files/recordings` in
the sample's data directory. There, `replay:<file>` loads the file and replays it with a `RecordedHandSource` too, and
recording takes the simulated hands:

```bash
A=com.datamesh.xr.toolkit.sample
adb shell am start -S -n $A/.MainActivity --ei tab 8
adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "replay_stop"
adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "record_start:take1.jsonl:10000"
adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "palm_up:left"
adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "pointer:right"
adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "poke_button:right:2"
adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "record_stop"
adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "replay:take1.jsonl:loop"
adb shell run-as $A cat files/recordings/take1.jsonl > take1.jsonl   # copy it out (debug builds)
adb logcat -s XrToolkitReplay                                         # each command: done or failed
```

Any hand command (for example `palm_up:left`) ends a playback, as does `replay_stop`.

## Recording real hands

`HandRecorder` takes any `HandSource`, including `ArCoreHandSource`, so a debug build can record real hands on a
device and save `recording.toText()` to a file for tests. Real recordings are larger than simulated ones (every joint
moves a little every frame); keep them short.
