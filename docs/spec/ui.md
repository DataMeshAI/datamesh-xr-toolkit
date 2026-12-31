# UI description format (`datamesh-xr-ui/1.0`)

A UI description is one view written as JSON: the cards, text, values and buttons to show, where they go and what
they do. An AI can write one and a program can check it before anything is shown, so a generated view never runs code.
The format has a closed set of nodes, places cards by named slots (never by coordinates), reads data only through
opaque IDs and invokes only actions that the app registered.

This page is the format's specification. The Kotlin implementation is the `toolkit-spec` module (plain Kotlin/JVM,
standard library only; package `com.datamesh.xr.toolkit.spec`): it parses, checks, builds and writes descriptions. The
structure is also published as a [JSON Schema](ui.schema.json) (draft 2020-12), generated from the Kotlin
implementation; [agent tool schemas](agent-tools.md) narrow it to an app's actions and kits. The [validator](validation.md) (rule and
device profiles, layout, references) checks a parsed description, and the [renderer](../render.md) (`toolkit-render`)
shows it.

**Status: released in 0.12.0.** The format is version 1.0.

## A description

```json
{
  "schema": "datamesh-xr-ui/1.0",
  "id": "pump-alarm.overview",
  "anchors": [
    {"id": "a1", "entity": "entity:pump-b", "highlight": "outline", "offscreen": "arrow"}
  ],
  "root": {
    "type": "card", "slot": "below", "anchor": "a1",
    "children": [
      {"type": "row", "children": [
        {"type": "status", "level": "alarm", "text": "Pump B temperature high: {data:pump-b.temp} °C"},
        {"type": "button", "label": "Details", "action": "view.details"},
        {"type": "button", "label": "Fill in record", "action": "view.record"}
      ]}
    ]
  }
}
```

The first pump view, with synthetic data: one compact card below the line of sight, one row high, so that it fits the
narrow vertical field of view of glasses. The value, its trend and the sensor's location are one action away
("Details", [below](#details-and-the-trend)). More examples are
at [the end](#examples).

| Key | Required | Value |
|---|---|---|
| `schema` | yes | `"datamesh-xr-ui/<major>.<minor>"`; this version writes `"datamesh-xr-ui/1.0"`. See [versions](#versions) |
| `kits` | no | The kits the view uses, `"<kit>/<major>.<minor>"`, each kit once. Kit names are lower case: `[a-z][a-z0-9-]*` |
| `id` | yes | The view's [ID](#ids) |
| `anchors` | no | The entities the view is anchored to (see [anchors](#anchors)) |
| `root` | yes | A `card`, or a `column` whose children are cards and kit nodes (see [where nodes go](#where-nodes-go)) |
| `voice` | no | Extra voice phrases (see [voice](#voice)) |

A description is one view. Showing another view means submitting another description.

## Nodes

Every node is an object with a `type`. The core set is closed: these twelve types, and no others.

| Type | Shows | Fields (required in bold) |
|---|---|---|
| `card` | A small card. Everything visible sits on a card | `slot`, `anchor`, **`children`** |
| `row` | Children side by side | **`children`** |
| `column` | Children one above the other | **`children`** |
| `text` | Plain text | `role`: `title`, `body` (default) or `caption`; **`text`** (may hold [placeholders](#data)) |
| `value` | A label, a bound value and a unit; the value and its status come from the app's data source | **`label`**, **`bind`**, `unit` |
| `status` | A status dot and a line of text | **`level`**: `normal`, `warning` or `alarm`; **`text`** (may hold placeholders) |
| `icon` | An icon from the [icon set](#icons) | **`name`**, `label` (for screen readers; without it the icon is decoration) |
| `button` | A button for an [action](#actions). Its label is also its voice phrase; one for an action that needs a confirmation shows the action's registered name beside it | **`label`**, **`action`**, `confirm`: `none`, `confirm` or `hold`; `icon` |
| `toggle` | A switch for an on/off action. Its label is also its voice phrase | **`label`**, **`action`**, `bind` (the current state; without it the app keeps the state) |
| `list` | A scrolling, focusable list | **`children`**: `text`, `value` or `button` nodes |
| `hint` | A "say X" hint | **`text`** (may hold placeholders) |
| `divider` | A divider line | none |

A field not in this table is an error (`field.unknown`) in a 1.0 description. Text is always plain: never Markdown or
HTML. Its size comes from the theme and the profile; a description cannot set sizes, colours or fonts.

Any other `type` is a [kit node](#kit-nodes-and-fallback).

### Where nodes go

- The root is a `card` or a `column`.
- The children of a root `column` are `card`s and kit nodes. A kit node there is usually 3D content (a cutaway, a
  highlight). A child that is not a card, including a fallback put in place of a kit node, is shown as a card in the
  rule profile's default slot, and counts as a card.
- Cards do not nest: inside a card, any node but `card` may appear, at any depth.
- The items of a `list` are `text`, `value` and `button` nodes.
- A kit node is never the root and never a list item.

A node in the wrong place is a `node.placement` error.

### Slots

`card.slot` names where a card goes. The renderer works out the pose from the effective layout limits: a description
never holds world coordinates, distances or angles.

| Slot | Where |
|---|---|
| `below` | A band below the centre of view |
| `beside-anchor` | Beside the card's anchored entity. The card must name an `anchor` |
| `hand` | The hand menu |
| `dock` | The fixed command bar |
| `world` | In the scene, where the rule profile allows it |

A card without a `slot` goes to the rule profile's default slot. Which slots a profile allows, and how many cards it
shows, is the validator's business, not the parser's.

### Icons

`icon.name` and `button.icon` take one of 40 generic names, which renderers map to their own glyphs (on Android,
Material Symbols): `add`, `remove`, `close`, `check`, `back`, `forward`, `up`, `down`, `refresh`, `search`, `settings`, `info`, `help`, `warning`, `error`, `success`, `home`, `menu`, `more`, `play`, `pause`, `stop`, `mic`, `mic-off`, `volume`, `mute`, `visible`, `hidden`, `lock`, `unlock`, `location`, `flag`, `time`, `history`, `list`, `note`, `send`, `save`, `edit`, `delete`.

## IDs

View, anchor, entity, data and action IDs are opaque strings: a letter or digit, then letters, digits and `.` `_` `:`
`/` `-`, at most 128 characters (`[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}`). The toolkit gives them no meaning. Entity
IDs are written with the prefix `entity:` and data IDs with `data:`; action, anchor and view IDs have no prefix.

## Data

- A node's `bind` field is `"data:<id>"`. The app's data source supplies the value: a number, a string, a status or a
  time series.
- In `text` (of `text`, `status` and `hint` nodes) the only template is a placeholder `{data:<id>}`, replaced by the
  value as text. Any other `{` is an error (`value.placeholder`): there are no expressions. Labels, units and voice
  phrases hold no placeholders and no `{`.
- Text shown to the wearer may hold line feeds, but no other control characters.

Data are only shown. The toolkit never interprets or runs a value, and never passes one back to an AI as an
instruction; an app that does so must guard against prompt injection itself.

## Actions

A `button` or `toggle` names an action by ID: `"action": "record.submit"`. The app registers its actions, each with
its consequence (`NONE`, `CONFIRM` or `HOLD`), before it shows a description. `button.confirm` may ask for a stronger
confirmation than the registered one, never a weaker one: the validator refuses `"confirm": "none"` on an action
registered as `HOLD`. Without `confirm` the registered level applies. A description cannot create an action or change
what it does.

A button's `label` is the description's text, and it is the button's voice phrase. It does not decide what the wearer
is told they confirm: for an action that needs a confirmation (the stronger of its registered level and `confirm` is
`confirm` or `hold`), the app registers a **name**, and the renderer shows it beside the button and uses it in every
confirmation prompt ([names](../render.md#names)). A description cannot set or change it. Label such a button to match
its name; a view with one whose action has no name is refused under `IndustrialGlasses`
([`V-ACT-004`](validation.md#rules)).

## Anchors

```json
"anchors": [{"id": "a1", "entity": "entity:pump-b", "highlight": "outline", "offscreen": "arrow"}]
```

| Key | Required | Value |
|---|---|---|
| `id` | yes | The anchor's ID, unique in the description |
| `entity` | yes | `"entity:<id>"`: the app's locator finds the entity's pose |
| `highlight` | no | `none` (default), `outline` or `glow` |
| `offscreen` | no | `none` (default) or `arrow`: an arrow at the edge of view while the entity is out of view |

A card's `anchor` names a declared anchor (`ref.anchor` otherwise). An anchored card may use any slot; in
`beside-anchor` it must have one. Kit nodes may name anchors in their own properties; the core parser does not check
those.

## Voice

Button and toggle labels are their voice phrases. `voice` adds more:

```json
"voice": [{"phrase": "Silence", "action": "alarm.ack"}]
```

Both keys are required. The phrase follows the rules of a label.

## Kit nodes and fallback

A node whose `type` is not a core type is a kit node or a core node of a newer version:

- **A kit node** has the type `<kit>.<node>` (for example `industrial.trend`), and its kit must be listed in `kits`
  (`kit.undeclared` otherwise). Its other properties belong to the kit and are kept as they are, except that `bind`
  and `action`, when present, mean what they mean on core nodes and are checked the same way.
- **A type without a dot** is a core node of a newer minor version. It must have a `fallback` (`node.unknown`, an
  error, otherwise); with one it is accepted with a `node.unknown` warning.
- **`fallback`** is a core node, shown by a renderer that does not know the type (a kit that is not installed, an older
  renderer). A fallback cannot be a kit node (`node.fallback`) and must suit the place of the node it replaces (in a
  card, not a card). A fallback is at the depth of the node it replaces. Core nodes have no `fallback` field.

Whether a kit is installed, and so whether a kit node without a fallback can be shown, is the validator's business.

## Versions

`schema` is `datamesh-xr-ui/<major>.<minor>`.

- **The same major version with a higher minor version** is accepted with a `schema.minor` warning. Fields this reader
  does not know are ignored with `field.unknown` warnings, unknown icon names are kept with `value.enum` warnings (no
  glyph), and unknown node types need a fallback. In the version the reader knows (1.0) these are errors.
- **Another major version** is refused (`schema.major`). A new major version comes with a converter, and renderers read
  the current and the previous major version.
- A minor version only adds: fields, nodes (each with a fallback) and icon names. It never adds a value to an existing
  field (a slot, a level, a role) and never changes the meaning of one.
- Kits have their own versions, `<kit>/<major>.<minor>`, with the same rules.
- A field to be removed is first deprecated: the validator warns for two minor versions, then it becomes an error.

## Limits

A description over a limit is refused. Nothing is ever cut: a cut text could change its meaning.

| Limit | Value | Counted | Code |
|---|---|---|---|
| Size | 65,536 bytes | The UTF-8 bytes of the whole description | `limit.size` |
| Depth | 8 | Nodes: the root is at depth 1, each `children` level adds one, a fallback is at the depth of the node it replaces | `limit.depth` |
| Nodes | 64 | Every node, fallbacks included | `limit.nodes` |
| Text | 200 | Unicode code points of each string value anywhere in the description (kit properties too) | `limit.text` |
| IDs | 128 | Characters of each ID (part of the ID syntax) | `value.id` |
| JSON nesting | 32 | Objects and arrays inside each other, kit properties included | `limit.depth` |

`XrUiFormat` holds these numbers.

## Parsing

A reader checks a description in three stages. The first two stop at their first error; the third reports every
problem it finds, so an AI can fix them all at once.

1. **Bytes.** The size limit; then UTF-8, strictly: malformed or overlong sequences, encoded surrogates and a byte
   order mark are errors (`json.encoding`). A reader given text instead of bytes refuses unpaired surrogates and counts
   the size in UTF-8 bytes.
2. **JSON** ([RFC 8259](https://www.rfc-editor.org/rfc/rfc8259), strictly): one value and nothing after it; no
   comments, trailing commas, single quotes, `NaN` or leading zeros; whitespace is only space, tab, line feed and
   carriage return; no raw control characters in strings; a `\u` escape has four ASCII hex digits, and `\u`
   escapes of surrogates must pair (`json.encoding`); numbers must fit a double. A key repeated in one object is
   `json.duplicate-key`. Nesting deeper than 32 is `limit.depth`. Other faults are `json.syntax`.
3. **The model.** First `schema`: if it is missing, not a string, not this format or another major version, that is
   the only issue reported. Then: string lengths (every string value), unknown top-level fields, `kits`, `id`,
   `anchors`, `voice` and the node tree from `root`, depth first in document order, each node's fields before its
   children and its children before its fallback. After a type error in a field, that field is not checked further.
   Nodes past the depth limit are reported and not visited (nor counted). The node count is checked at the end.

A description with at least one error is refused as a whole: none of it is shown. Warnings do not refuse it.

### Issues

Each issue has a severity (`error` or `warning`), a code, a path and an English message written so an AI can fix the
description. Paths use dots and indices from the top: `root.children[3].label`, `anchors[0].entity`, `kits[1]`; the
empty path is the description as a whole. The path of a node's type problem is `<node>.type`. A reader also reports
the line and column where the value starts, when it can. Issues are sorted: errors first, then by path (comparing
UTF-16 code units, as `String.compareTo` and `string.CompareOrdinal` do), then by code. Messages are not part of the
specification; codes and paths are.

| Code | Meaning |
|---|---|
| `json.encoding` | Not UTF-8, a byte order mark, or an unpaired surrogate |
| `json.syntax` | Not strict JSON |
| `json.duplicate-key` | A key twice in one object |
| `limit.size` | More than 65,536 bytes |
| `limit.depth` | A node deeper than 8, or JSON nested deeper than 32 |
| `limit.nodes` | More than 64 nodes (path `root`) |
| `limit.text` | A string longer than 200 code points |
| `schema.name` | `schema` is not `datamesh-xr-ui/<major>.<minor>` |
| `schema.major` | Another major version |
| `schema.minor` | Warning: a newer minor version |
| `field.missing` | A required field is missing (path: where it should be) |
| `field.type` | A field has the wrong JSON type (the description itself must be an object) |
| `field.unknown` | A field the format does not define (warning in a newer minor version) |
| `value.enum` | Not one of the allowed values: a slot, role, level, confirmation, highlight, off-screen marker or icon name (an unknown icon is a warning in a newer minor version) |
| `value.id` | Not an ID, or a `bind` or `entity` without its `data:` or `entity:` prefix |
| `value.version` | A kit is not `<kit>/<major>.<minor>` |
| `value.placeholder` | A `{` that is not a `{data:<id>}` placeholder, or any `{` in a label, unit or voice phrase |
| `value.empty` | Empty or blank text, or empty `children` |
| `value.control` | A control character other than a line feed in text |
| `value.duplicate` | An anchor ID or a kit declared twice |
| `node.unknown` | An unknown node type without a fallback, or a type that is not a valid type name; a warning when it has a fallback |
| `node.placement` | A node where it may not be (see [where nodes go](#where-nodes-go)) |
| `node.fallback` | A fallback that is a kit node |
| `kit.undeclared` | A kit node whose kit is not in `kits` |
| `ref.anchor` | A card names an anchor that is not declared |

For example, the issues of the fixture `conformance/ui/node-placement.json`, a card inside a card and a divider in a
list, as `XrUiIssue.toString()` writes them:

```text
error node.placement at root.children[0].type (8:17): "card" cannot be inside a card: cards do not nest
error node.placement at root.children[1].children[0].type (20:21): "divider" cannot be a list item: list items are text, value or button nodes
```

## Canonical form

`toJson()` writes a description in a canonical form: compact (no whitespace), UTF-8 with only `"`, `\`, control
characters and DEL escaped, keys in a fixed order (top level: `schema`, `kits`, `id`, `anchors`, `root`, `voice`;
nodes: `type`, the fields in the order of the node table, `children`, `fallback`; kit node properties sorted by key,
objects inside them too), fields at their defaults left out (empty `kits`, `anchors` and `voice`, `role: body`,
`highlight: none`, `offscreen: none`), and numbers that are whole written without a decimal point. A newer minor
version's description is written with its declared version and only what this reader understood.

Parsing the canonical form gives the same description, and writing that again gives the same text. Two descriptions
are equal when their canonical forms are. Implementations may write a number that is not whole with different digits
(`1.0E-5` or `1E-05`), so canonical forms from different implementations are compared by value, not byte for byte.

## In Kotlin

```kotlin
val result = XrUiDoc.parse(jsonBytes)          // or a String; never throws for bad input
if (!result.ok) {
    for (issue in result.errors) log(issue.toString())   // code, path, line:column and message
    return
}
val doc: XrUiDoc = result.doc!!
doc.actionIds()   // every action it uses, to check against the registry
doc.dataIds()     // every data ID: bindings, placeholders, kit bindings
```

JSON is the format. `XrUi` builds the same JSON in Kotlin: it writes the canonical form and parses it again, so a
built description passes exactly the checks a parsed one does, and throws `XrUiException` with the issues otherwise.

```kotlin
val view = XrUi.doc(
    id = "pump-alarm.record",
    kits = listOf(XrUi.kit("industrial", 1, 0)),
    root = XrUi.card(
        XrUi.text("Pump B gauge reading", XrUiTextRole.TITLE),
        XrUi.row(
            XrUi.button("Submit", action = "record.submit", confirm = XrUiConfirm.HOLD),
            XrUi.button("Back", action = "view.overview"),
        ),
        slot = XrUiSlot.BELOW,
    ),
)
send(view.toJson())
```

The model classes (`XrUiCard`, `XrUiText`, `XrUiKitNode` and the rest) are read-only. `XrUiFormat` holds the limits
and `XrUiIcons.names` the icon set.

## What a description cannot do

| It can | It cannot |
|---|---|
| Use the core nodes and the nodes of listed kits | Hold code, scripts, expressions, regular expressions or templates (other than `{data:<id>}`) |
| Name registered actions | Create an action, or weaken its confirmation |
| Name data by ID | Hold URLs, file paths, network requests or images |
| Show plain text, within the limits | Set colours, fonts, sizes, pixels or metres; use Markdown or HTML |
| Put cards in named slots | Give world coordinates, distances or angles |
| Show status levels | Claim to measure: no node measures or aligns anything |

## Conformance fixtures

`conformance/ui/` holds parse cases that the Kotlin and C# readers both run: an input description and the expected
result, issues and canonical form. Their format is in
[UI description cases](../../conformance/README.md#ui-description-cases) of the conformance fixtures.

## Examples

All examples use synthetic data. A CI check validates every `json` example on this page that declares
`datamesh-xr-ui/1.0` against the [JSON Schema](ui.schema.json), and a unit test parses each one.

### Where the sensor is

The pump in 3D with the sensor highlighted on it, and a compact card in the `below` band: beside the pump a card would
cover the pumps next to it. Without the `industrial` kit, the cutaway's fallback is shown as a card. (For a card
beside a single entity, see the `gauge-beside` fixture in `conformance/ui`.)

```json
{
  "schema": "datamesh-xr-ui/1.0",
  "kits": ["industrial/1.0"],
  "id": "pump-alarm.sensor",
  "anchors": [
    {"id": "a1", "entity": "entity:pump-b", "highlight": "none"},
    {"id": "a2", "entity": "entity:pump-b/part:temp-sensor", "highlight": "glow", "offscreen": "arrow"}
  ],
  "root": {
    "type": "column",
    "children": [
      {"type": "industrial.cutaway", "anchor": "a1", "focus": "a2", "mode": "variant",
       "fallback": {"type": "status", "level": "normal", "text": "Cutaway not available"}},
      {"type": "card", "slot": "below", "anchor": "a2", "children": [
        {"type": "row", "children": [
          {"type": "column", "children": [
            {"type": "text", "role": "title", "text": "Temp sensor"},
            {"type": "text", "role": "caption", "text": "Shown on the pump; indicative"}
          ]},
          {"type": "button", "label": "Back", "action": "view.overview"}
        ]}
      ]}
    ]
  }
}
```

### A voice record card

The app registers `record.submit` as `HOLD`, and the description asks for `hold` too. One field per card: the reading
here, and the observation as a further step ("Add note", [below](#a-note-as-a-further-step)). Without the kit the
input field falls back to a hint, and the submit action receives no fields: the app's action must refuse an empty
record. The card is anchored to the pump it is about, so it goes in the row below the line of sight to it, not over
the pumps.

```json
{
  "schema": "datamesh-xr-ui/1.0",
  "kits": ["industrial/1.0"],
  "id": "pump-alarm.record",
  "anchors": [
    {"id": "a1", "entity": "entity:pump-b", "highlight": "outline", "offscreen": "arrow"}
  ],
  "root": {
    "type": "card", "slot": "below", "anchor": "a1",
    "children": [
      {"type": "industrial.numberConfirm", "field": "gaugeReading", "label": "Pump B gauge reading (read by you)",
       "unit": "°C", "range": [0, 150],
       "fallback": {"type": "hint", "text": "Say the gauge reading of pump B; it is read back to you"}},
      {"type": "row", "children": [
        {"type": "button", "label": "Submit", "action": "record.submit", "confirm": "hold"},
        {"type": "button", "label": "Add note", "action": "view.note"},
        {"type": "button", "label": "Back", "action": "view.overview"}
      ]}
    ]
  }
}
```

### Details and the trend

Behind the overview's "Details": the value and its trend, with the way to the sensor, in one compact card in the
`below` band like the overview, so it covers neither the pump nor its neighbours. The trend line is a node of the
`industrial` kit, so a renderer without the kit shows its `fallback`, a one-line caption.

```json
{
  "schema": "datamesh-xr-ui/1.0",
  "kits": ["industrial/1.0"],
  "id": "pump-alarm.details",
  "anchors": [
    {"id": "a1", "entity": "entity:pump-b", "highlight": "outline", "offscreen": "arrow"}
  ],
  "root": {
    "type": "card", "slot": "below", "anchor": "a1",
    "children": [
      {"type": "row", "children": [
        {"type": "column", "children": [
          {"type": "value", "label": "Outlet temperature", "bind": "data:pump-b.temp", "unit": "°C"},
          {"type": "industrial.trend", "bind": "data:pump-b.temp.series", "window": "PT30M",
           "fallback": {"type": "text", "role": "caption", "text": "Rising for 30 min"}}
        ]},
        {"type": "button", "label": "Sensor location", "action": "view.sensor"},
        {"type": "button", "label": "Back", "action": "view.overview"}
      ]}
    ]
  }
}
```

### A note as a further step

The record's "Add note": the observation, by voice, then back to the reading.

```json
{
  "schema": "datamesh-xr-ui/1.0",
  "kits": ["industrial/1.0"],
  "id": "pump-alarm.note",
  "anchors": [
    {"id": "a1", "entity": "entity:pump-b", "highlight": "outline", "offscreen": "arrow"}
  ],
  "root": {
    "type": "card", "slot": "below", "anchor": "a1",
    "children": [
      {"type": "industrial.voiceField", "field": "observation", "label": "Observation", "maxChars": 120,
       "fallback": {"type": "hint", "text": "Describe what you see, then say \"Done\""}},
      {"type": "row", "children": [
        {"type": "button", "label": "Save note", "action": "view.record"}
      ]}
    ]
  }
}
```
