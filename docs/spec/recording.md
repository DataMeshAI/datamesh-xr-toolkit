# Hand recording format (version 1)

A hand recording is a text file in [JSON Lines](https://jsonlines.org/): UTF-8, one JSON object per line, lines
separated by `\n`. The Kotlin library reads and writes it with `HandRecording` (see [recording.md](../recording.md) for
the API and tools); the Godot plugin reads the same files.

## Header

The first non-blank line:

```json
{"format":"datamesh-xr-hands","version":1,"position":"mm","rotation":"xyzw"}
```

| Key | Value |
|---|---|
| `format` | Always `datamesh-xr-hands` |
| `version` | `1`. A reader refuses a file with a higher version |
| `position` | Always `mm`: positions are millimetres |
| `rotation` | Always `xyzw`: quaternions are written x, y, z, w |

## Frames

Every other non-blank line is one frame (both hands and the head at one moment):

```json
{"t":33,"head":[0,1600,0,0,0,0,1],"left":null,"right":{"tracked":true,"joints":[[120,1100,-350,0,0,0,1],...]}}
```

| Key | Type | Meaning |
|---|---|---|
| `t` | integer | Time in milliseconds. Never decreases from one frame to the next. Recordings made by the toolkit start at 0 |
| `head` | pose or `null` | The head (the point between the eyes) in ActivitySpace; `null` when unknown |
| `left`, `right` | hand or `null` | `null` when that hand has not been seen |

A **hand** is an object:

| Key | Type | Meaning |
|---|---|---|
| `tracked` | boolean | `false`: the hand is lost; its joints, if any, are stale and must not be used |
| `joints` | array | Exactly 26 entries in the order below, each a pose or `null` (joint not reported), or an empty array when the hand reports no joints |

A **pose** is an array of seven numbers:

| Index | Meaning | Unit |
|---|---|---|
| 0, 1, 2 | Position x, y, z | millimetres, written with at most 1 decimal |
| 3, 4, 5, 6 | Rotation quaternion x, y, z, w (unit length) | written with at most 4 decimals |

Numbers use `.` as the decimal separator and never an exponent. Readers convert positions to metres by dividing by
1000, skip blank lines, and ignore keys they do not know (later versions may add some).

## Coordinate frame

All poses are in **ActivitySpace**: right-handed, metres once converted, **+Y up, -Z forward** (ahead of the user),
+X to the right. This is the OpenXR convention, and Godot's (`XROrigin3D` space), so a recording made on one engine
replays on the other without conversion.

Joint orientations follow OpenXR `XR_EXT_hand_tracking`: for every joint, **+Z points from the fingertip back toward
the wrist** (fingers along -Z) and **+Y points out of the back of the hand**. The palm normal (the side the palm faces)
is therefore -Y of the `PALM` joint.

## Joint order

The 26 joints, in the order of `joints` (OpenXR `XrHandJointEXT`, the Kotlin `HandJoint` enum and
`androidx.xr.arcore.HandJointType`):

| Index | Joint | Index | Joint |
|---|---|---|---|
| 0 | `PALM` | 13 | `MIDDLE_INTERMEDIATE` |
| 1 | `WRIST` | 14 | `MIDDLE_DISTAL` |
| 2 | `THUMB_METACARPAL` | 15 | `MIDDLE_TIP` |
| 3 | `THUMB_PROXIMAL` | 16 | `RING_METACARPAL` |
| 4 | `THUMB_DISTAL` | 17 | `RING_PROXIMAL` |
| 5 | `THUMB_TIP` | 18 | `RING_INTERMEDIATE` |
| 6 | `INDEX_METACARPAL` | 19 | `RING_DISTAL` |
| 7 | `INDEX_PROXIMAL` | 20 | `RING_TIP` |
| 8 | `INDEX_INTERMEDIATE` | 21 | `LITTLE_METACARPAL` |
| 9 | `INDEX_DISTAL` | 22 | `LITTLE_PROXIMAL` |
| 10 | `INDEX_TIP` | 23 | `LITTLE_INTERMEDIATE` |
| 11 | `MIDDLE_METACARPAL` | 24 | `LITTLE_DISTAL` |
| 12 | `MIDDLE_PROXIMAL` | 25 | `LITTLE_TIP` |

## Replay

A replay feeds the frames in order, each once, with its `t` as the clock (or, for a live player, the player's own
clock; see [recording.md](../recording.md#replay-semantics)). Players do not interpolate between frames. Because of the
rounding, a frame read back equals the original to 0.1 mm and 0.0001 per quaternion component.
