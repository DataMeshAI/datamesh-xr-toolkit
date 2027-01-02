# toolkit-kit-industrial

The industrial kit, `industrial/1.0`: five [kit nodes](spec/ui.md#kit-nodes-and-fallback) for work on site, drawn by
[toolkit-render](render.md#kits) in place of their fallbacks. It is optional and outside the core: a host without it
shows every node's `fallback`, exactly as before. Package `com.datamesh.xr.toolkit.kit.industrial`; it depends on
`toolkit-render`, `toolkit-solvers` and `toolkit-voice`.

!!! warning "No precision claims"
    Nothing in the kit measures anything. A trend shows only the values the app's data source gives, with no cursor
    readout, fit or error band. A highlight or a cutaway only shows **roughly** where a part is
    ([overlays are approximate](entity-anchoring.md)). A number confirmed with `industrial.numberConfirm` is what the
    wearer read by hand, and is always tagged as a manual reading.

```kotlin
implementation("com.datamesh.xr:toolkit-kit-industrial:$xrToolkit")   // brings render, solvers and voice
```

| Node | What it is | Kind |
|---|---|---|
| `industrial.trend` | A line chart readable on glasses: at most 2 lines, the current value and threshold lines only | In a card |
| `industrial.highlight` | A part of an entity (`entity:<x>/part:<y>`) highlighted | 3D content |
| `industrial.cutaway` | The app's own cutaway model of an entity in place of the whole one (`mode: variant`) | 3D content |
| `industrial.voiceField` | A field filled by voice: read back, confirmed by "Done" or its button, and editable | In a card |
| `industrial.numberConfirm` | A number read by hand: read back, confirmed digit by digit, refused out of range | In a card |

## Installing it

```kotlin
val trends = remember { MutableIndustrialTrendData() }
val kits = remember { listOf(IndustrialKit(trends = trends, cutaways = myCutaways, voice = tts)) }
val host = rememberXrUiHost(limits, actions, data, kits = kits)
LaunchedEffect(voice) {
    voice.run(commands = { host.voiceCommands }, onUnmatched = { host.onUnmatchedSpeech(it.text) })
}
```

`IndustrialKit(trends, cutaways, words, voice)`:

- `trends` (`IndustrialTrendData`): the trends' points, by data ID.
- `cutaways` (`IndustrialCutaways`): the app's cutaway models, by entity.
- `words` (`IndustrialWords`): the kit's own text, in English unless you give your own. Button labels are also their
  voice phrases. `manualReading` cannot be blank.
- `voice` (toolkit-voice's `SpokenFeedback`, for example `SystemTextToSpeech`): speaks read-backs. There is none by
  default, and the read-back is always shown too.

A description uses the kit by declaring it: `"kits": ["industrial/1.0"]`. The [pump fixtures](spec/ui.md#examples)
do.

## For a program that generates views

`IndustrialToolKit.kit` is the kit's entry in the [agent tools](spec/agent-tools.md#kits)' node catalog: each node
with a sentence for the model and a JSON Schema of its properties. Give the catalog with it to the export:
`XrToolSchema.export(actions, XrNodeCatalog.core.plus(IndustrialToolKit.kit), limits)`. The schemas check structure
only; the kit's own checks below still run before a view is shown.

## Checks

The kit checks each of its nodes before a view is shown, off the main thread; an error refuses the view as a whole,
like any other check ([checks](render.md#checks)):

| Code | Checks |
|---|---|
| `industrial.property` | A property missing, of the wrong type or value, for example a trend's `window`, a number's `range`, a field name, or `mode: xray` |
| `industrial.anchor` | An `anchor` or `focus` that is not one of the description's anchors |
| `industrial.part` | A highlight whose anchor's entity is not a part: `entity:<x>/part:<y>` |
| `industrial.data` | A trend whose data ID the kit's trend data does not have |
| `industrial.cutaway` | A cutaway of an entity the app has no cutaway model of |
| `industrial.submit` | A number field in a view where no button is held to confirm |

The host's pre-display check sizes the kit's nodes by the kit's own estimate (`kit.sizes`, an `IndustrialSizes`), so the
validator, the probe and the slot poses agree with what is drawn. The buttons inside a kit node are **not probed**:
they are the toolkit's own buttons (a 58 dp face, 12 dp apart), which `IndustrialSizeTest` checks.

## Sizes

| Node | Width (dp) | Height (dp) |
|---|---|---|
| `industrial.trend` | 240 | 56 |
| `industrial.voiceField` | Its text, then 12 and one 104 dp button | The larger of 64, two caption lines (40 f) and a caption and a body line (45 f + 2) |
| `industrial.numberConfirm` | Its text, then two 104 dp buttons, each 12 from what is before it | The larger of 64 and 48 f (a caption line and a title line) |
| `industrial.highlight`, `industrial.cutaway` | 3D content: no card | |

`f` is the device profile's font scale. A field's text is as wide as its longest line, so what the wearer confirms is
never cut off: its label, the kit's prompts and refusals, and for a voice field half of `maxChars` read back on each of
two lines; for a number, the label tagged as a manual reading and the longest number its range allows. Widths count
0.66 em per code point (a little more than the core estimate's 0.6, so mixed-case text fits) and 1 em for wide ones.
With these, the pump details, record and note views fit the `below` band of the XREAL Aura (9.35 degrees, about
188 dp) and every built-in profile's view budget; at the nominal 320 by 160 dp of an unknown kit node they would not.

## Trend

```json
{"type": "industrial.trend", "bind": "data:pump-b.temp.series", "window": "PT30M",
 "fallback": {"type": "text", "role": "caption", "text": "Rising for 30 min"}}
```

| Property | Required | Meaning |
|---|---|---|
| `bind` | yes | `data:<id>`: the points come from the kit's `IndustrialTrendData`, the current value's text from the host's `XrUiData`, both by that ID |
| `window` | no | An ISO-8601 duration of hours, minutes and seconds (`PT30M`, `PT1H30M`): only the points within it of the last one are drawn |

```kotlin
trends.set("pump-b.temp.series", IndustrialTrend(
    lines = listOf(points),                                   // one or two lines, in time order
    thresholds = listOf(IndustrialThreshold(85.0, "Alarm 85")),
    description = "Outlet temperature over 30 min, 86.4 °C now", // what TalkBack reads
))
data.set("pump-b.temp.series", XrUiDatum("86.4 °C", XrUiLevel.ALARM)) // the current value, as the app formats it
```

- **At most 2 lines**, and at most 1 threshold line (a second label does not fit beside the current value in 56 dp):
  `IndustrialTrend` refuses more. The first line is solid in the
  theme's accent colour, the second dashed in its pass colour; threshold lines are dashed in the warning colour.
  Colour is never the only cue.
- **Only the current value and the threshold line** are labelled: a dot at the first line's last point, its text from
  the host's data, and the threshold's label, at the right. No grid, no axes, no magnifier, no cursor readout, no
  error band.
- **The stroke** is 3 dp, or wider when the device profile's `minStrokeArcmin` needs it (a dp is about 2.98
  arcminutes, the same at any distance).
- **Additive palette**: the theme's colours, which the Additive theme keeps bright on black; nothing is filled.
- The kit draws only what the source gives: no fit, average or forecast. The value range is the points' and
  thresholds' own, with a margin.

## Highlight

```json
{"type": "industrial.highlight", "anchor": "a2", "style": "glow", "tone": "alert", "label": "Temperature sensor",
 "fallback": {"type": "status", "level": "normal", "text": "The card beside the pump shows the sensor"}}
```

`anchor` names an anchor whose entity is a part, `entity:<x>/part:<y>`; the app's locator finds it, the kit never
recognises parts. `style` is `outline` (the default) or `glow`, `tone` is `normal` (the accent) or `alert` (the
failure colour), and `label` is what TalkBack reads. It is drawn as [the entity highlight](entity-anchoring.md#highlight)
is: solid while the fix is locked, dashed with an "Approximate position" caption while it is approximate, nothing
while it is lost. Its line is at least the device profile's thinnest stroke.

## Cutaway

```json
{"type": "industrial.cutaway", "anchor": "a1", "focus": "a2", "mode": "variant",
 "fallback": {"type": "status", "level": "normal", "text": "Cutaway not available: the card beside the pump shows the sensor"}}
```

- **`mode: variant`** (the only mode): the app made a cutaway version of its model beforehand, and the kit asks it to
  show that one in place of the whole model while the view is shown, and the whole one again after
  (`IndustrialCutaways.show(entity)`, `restore(entity)`; `has(entity)` for the check). The toolkit never cuts a model.
- **`focus`** (optional): a part to highlight inside the cutaway, glowing, with the caption "Cutaway model, not to
  scale".
- **`mode: xray` is not supported.** It would draw the model's shell see-through. SceneCore 1.0.1 has no clip plane,
  but it does have a translucent material (`KhronosPbrMaterial.create(session, AlphaMode.BLEND)`, a base colour with
  alpha, and `GltfModelNode.setMaterialOverride`). Whether that override actually shows the inner parts has not been
  checked on the emulator or a device, so the kit refuses `xray` (`industrial.property`). A description that wants
  the inside uses `variant`.

## In the scene

`IndustrialScene(host, cutaways, session, eye, entityPose)` draws the 3D content of the current view in Full Space,
next to [`XrUiSpatialPanels`](render.md#slot-poses):

```kotlin
val head = latch.offer(frame.head, fullSpace)
XrUiSpatialPanels(host, session, head, entityPose = { fixes[it.entityId] })
IndustrialScene(host, myCutaways, session, head?.position, entityPose = { fixes[it.entityId] })
```

It keeps the cutaways in step with the view (`IndustrialCutawayController`) and draws each highlight (and each
cutaway focus) at the near side of the part's box, facing the eye: the line as a glTF model, which takes no pointer
([an outline behind the cards](entity-anchoring.md#an-outline-behind-the-cards)), and the captions on small panels
of their own (`IndustrialHighlightDraw.captions`), laid out on the draw's `panel` (`IndustrialHighlightDraw.panel`,
[a small part far away](entity-anchoring.md#a-small-part-far-away)): outside the part's frame when it is too small to
hold them, never cut off. A part inside an entity
of the view (the cutaway's own anchor; for `entity:<x>/part:<y>`, an anchor of `entity:<x>`) is drawn just in front of
that entity's near side, moved along the line of sight and scaled to look the same (`HighlightFrame.toward`), so the
entity's own geometry never hides the line or its captions. The highlights are placed again when the
view or the eye changes. `industrialHighlights(host, eye, entityPose)` gives the same decisions for your own scene
code.

## Voice field

```json
{"type": "industrial.voiceField", "field": "observation", "label": "Observation", "maxChars": 120,
 "fallback": {"type": "hint", "text": "Describe what you see, then say \"Done\""}}
```

While it is not confirmed, the field **captures** speech: `host.voiceCommands` holds none of the view's commands, so
everything said reaches the field (`host.onUnmatchedSpeech`) and a remark such as "the pump runs back to normal" is
dictated, never taken as the view's Back. The field's own words count only when said on their own:

1. **Say it.** It is shown and spoken back: "Heard bearing noise", on two lines wide enough for `maxChars`. Saying
   something again replaces it (the read-back itself, reaching the microphone, does not). A text longer than
   `maxChars` (at most 200) is refused.
2. **Confirm it**: say "Done", or press the field's Done button. Only then is the host's field set
   (`host.fields["observation"]`), and the field stops capturing: the view's commands, its own "Done" button
   included, are voice commands again.
3. **Edit it**: the button becomes Change; "Change" clears the value and the host's field, and the field listens again.
   Said while listening, "Change" drops what was heard.
4. **Stop**: "Stop" drops what was heard and stops listening, so the view's commands match again; "Dictate" (or the
   button) starts again.

A view that shows a field already confirmed starts with its value. A value heard and not confirmed is lost when the
view changes.

## Number confirm

```json
{"type": "industrial.numberConfirm", "field": "gaugeReading", "label": "Pump B gauge reading (read by you)",
 "unit": "°C", "range": [0, 150],
 "fallback": {"type": "hint", "text": "Say the gauge reading of pump B; it is read back to you"}}
```

For a number the wearer read off a gauge or a counter. It is **not** a measurement of the system, and every state is
tagged "Manual reading".

1. **Say it**: digits ("86.4") or digit words ("eight six point four"), with the unit or without. Anything else is
   refused ("Not a number"), and so is a number outside `range` (required, `[min, max]`). A comma is refused too:
   "1,450" may be a thousands separator or a decimal mark, a thousand times apart.
2. **Read back**: "Heard 86.4 °C" is shown and spoken.
3. **Digit by digit**: "Digit 1 of 3: 8?" Say "Correct" or press Correct for each digit; "Change" or "Stop" starts
   again. The digit being confirmed is underlined in the accent colour, those confirmed are in the pass colour. While
   digits are confirmed the field captures speech, and its words count only on their own: "that is not correct"
   confirms nothing. Only another number replaces the reading; other speech (a remark, the spoken prompt reaching the
   microphone) is ignored. An empty number field does not capture: the view's commands work until a number is heard.
4. After the last digit the host's field is set (`host.fields["gaugeReading"]`, as said: `86.4`).

The number never runs an action. It goes out with the record through the view's own submit button, which the app
registers as `HOLD`: it then runs only after a hold, or a two-step confirmation by TalkBack or voice. A view with a
number and no button held to confirm is refused (`industrial.submit`).

### Dictation and commands

`VoiceCommands` also runs a command whose label a phrase **contains** ("go to the next page" runs "Next page"). That
is why the fields capture speech while they are dictated or checked (`XrUiKitBinding.capturesSpeech` in
toolkit-render): then no view command is matched, and the fields match their own words exactly. A view's commands
still match while a number field is empty, and once a field is confirmed or stopped.

## Fields and the record

Both fields set the host's [fields](render.md#fields), which every action receives in `XrActionCall.fields` and which
stay across views: an observation confirmed in the note view goes with the reading submitted from the record view.
Clear them (`host.clearFields()`) once the record is submitted. Without the kit, the fields fall back to hints and set
nothing, so the submit action must refuse an empty record.

## Godot

The Godot plugin's renderer covers the core nodes only: every industrial node shows its fallback there.

## Tests

`IndustrialKitTest` (plain JVM): every pump view passes with the kit on every built-in device profile; each check;
the trend's limits, stroke and window; the voice field and the number, step by step (nothing set before it is
confirmed, nothing run), stray and echoed speech, and both through the real `VoiceCommands`; fields going with the
record from the next view; highlights and cutaways following the view. `IndustrialSizeTest` (Robolectric) measures
the pump views drawn with the kit against the estimate at font scale 1 and 1.3, and that the longest texts (a full
`maxChars` note, a refusal, the manual-reading tag) are drawn whole. `IndustrialShotTest` renders every node in its states, the 3D nodes' panels (a highlight, a cutaway's focus) and
the details, record and note views with the kit, in the Additive and Passthrough themes, to
`toolkit-kit-industrial/build/screenshots` (or `-PkitScreenshots=<dir>`). The swap of a cutaway's models is the app's
and is not drawn there.

`IndustrialScene` (the SceneCore panels and the cutaway swap in Full Space) has no automated test: it needs a device
or the emulator.

**On a device**: not checked yet. Reading the trend and the fields' text (device lab check D3) and the voice record
card with its held submit (D7) are to be run on the XREAL Aura; other devices are expected to work, untested.
