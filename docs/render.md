# toolkit-render

The renderer of the [UI description format](spec/ui.md): it shows a parsed description with toolkit-ui's components,
runs only the actions the app registered and reads only the data the app supplies. Package
`com.datamesh.xr.toolkit.render`; it depends on `toolkit-spec` and `toolkit-ui`.

**Status: Unreleased** (with 0.11). What is not in it yet is listed [at the end](#not-yet).

```kotlin
implementation("com.datamesh.xr:toolkit-render:$xrToolkit")   // brings spec and ui
```

## Showing a view

```kotlin
val actions = remember {
    XrActionRegistry()
        .register(XrAction("view.sensor", XrUiConfirm.NONE) { showSensorView() })
        .register(XrAction("record.submit", XrUiConfirm.HOLD) { call -> submitRecord(call.fields) })
}
val data = remember { MutableXrUiData() }
val host = rememberXrUiHost(actions, data, onRejected = { Log.w("ui", it.toString()) })

LaunchedEffect(viewJson) { host.submit(viewJson) }   // parsed and checked off the main thread
XrUiHostContent(host, Modifier.width(420.dp))         // the current view

data.set("pump-b.temp", XrUiDatum("86.4", XrUiLevel.ALARM))   // values change; the view redraws
```

Remember the registry, the data source and the limits: a new instance makes a new host, which starts with no view.
`check` and `onRejected` may change between compositions.

A description is one view. `submit` parses and checks it on `Dispatchers.Default`. If it passes, it replaces the
current view on the main thread; if not, **none of it is shown**, the current view stays and `onRejected` receives an
`XrUiRejection` with every issue (code, path, message). When descriptions arrive faster than they are checked, only
the last one submitted is shown. `submit` also takes UTF-8 bytes, or an `XrUiDoc` (a template built with `XrUi`).

| Type | What it is |
|---|---|
| `XrUiHost(actions, data, scope, limits, check, onRejected, defaultSlot, worker)` | Holds the current view. `submit(json)`, `submit(bytes)`, `submit(doc)`, `clear()`; `doc`, `slots`, `commands`, `voiceCommands`, `heard`, `limits` |
| `rememberXrUiHost(actions, data, check, onRejected)` | A host for the composition's lifetime, swapping views in on the main thread |
| `rememberXrUiHost(limits, actions, data, check, onRejected)` | The same with the effective [layout limits](spec/validation.md) (`LayoutLimits.of(rule, device)`): the rule profile's default slot and least confirmation apply |
| `XrUiHostContent(host, modifier)` | Draws every card of the current view, one above the other, as wide as `modifier` allows |
| `XrUiHostContent(host, slot, modifier)` | Draws only the cards of one [slot](#slots), for an app that puts each slot in its own place |
| `XrAction(id, consequence, onInvoke)`, `XrActionRegistry` | The app's actions, by ID |
| `XrActionCall` | One invocation: `actionId`, `viewId`, `on` (a switch's new state), `confirmedBy`, `fields` |
| `XrUiData`, `MutableXrUiData`, `XrUiDatum(text, level, on)` | Where values come from, by data ID |
| `XrUiCheck` | An extra [pre-display check](#checks) |
| `XrUiRejection` | Why a description was refused: `viewId`, `issues`, `errors` |

## Actions

A description names an action only by ID. The app registers each one, with the code it runs and its
**consequence**, which only the app decides:

| Consequence | How the renderer runs it |
|---|---|
| `XrUiConfirm.NONE` | On a tap, the focus list's confirm key or the button's voice phrase |
| `XrUiConfirm.CONFIRM` | After hold to confirm (a confirmation dialog may come later; a hold is never weaker) |
| `XrUiConfirm.HOLD` | After hold to confirm: the button must stay pressed for `HoldConfig.holdMs` (600 ms by default), and fires once per press. A bar along its bottom fills while it is held; moving off the button or past the touch slop (a drag, a scroll) cancels the hold until the pointer is lifted |

- **A description can only make it stronger.** The confirmation a button needs is the stronger of the registered
  consequence and its `confirm`. `"confirm": "none"` on an action registered as `HOLD` still needs a hold. With
  layout limits, a consequential action needs at least the rule profile's confirmation
  (`LayoutLimits.confirmationFor`; `HOLD` for industrial glasses).
- **An action that needs a confirmation never runs from a tap, a key or a voice phrase.** It is left out of the host's
  `commands` and `voiceCommands`, and `XrActionRegistry.toCommand` refuses it. Every path runs actions through the
  registry, which checks the confirmation it was given against the registered consequence.
- **An unregistered action** is drawn as a disabled control and never runs; the view is still shown. (The validator,
  as a [pre-display check](#checks), refuses such a view instead.)
- A switch (`toggle`) runs its action with the new state (`XrActionCall.on`). A switch whose action needs a
  confirmation is drawn disabled. Its state comes from its bound value (`XrUiDatum.on`); without a binding the host
  keeps it.
- `XrActionCall.fields` is empty for now: input fields are kit nodes, and without the kit they fall back to hints. An
  action must handle missing fields, for example refuse an empty record.
- `XrActionRegistry.toCommand(id, label, icon, style)` makes an `XrCommand` of a `NONE` action for code that shows
  commands itself. `XrCommand` is unchanged.

## Data

The app's `XrUiData` supplies every value by data ID, already formatted (`XrUiDatum.text`), with a status level that a
`value` node draws in the theme's warning or failure colour and with a marker shape (a circle, a triangle, a diamond),
so colour is not the only cue. `observe(id)` is a `StateFlow`: the view redraws when it changes. `MutableXrUiData` is
the simple implementation; implement `XrUiData` over your own sources otherwise.

- A missing value is drawn as a dash (`—`), and a `value` node's unit is left out: never stale or made-up data.
- `{data:<id>}` placeholders in text are replaced by the value's text, or the dash.
- Values are only shown: the toolkit never interprets or runs one, and never passes one back to an AI. Text from
  elsewhere (a work order, an alarm) may hold anything; an app that passes it to an AI must guard against prompt
  injection itself.

## Checks

A description is shown only if it passes, in order:

1. **The parser** (`XrUiDoc.parse`): limits, the closed node set, IDs, placeholders ([issues](spec/ui.md#issues)).
2. **The renderer's own check**: every node it cannot draw has a fallback. No kit renderer is installed yet, so every
   kit node needs one (`render.unsupported` otherwise, at the node's `type`). The renderer does not take the validator
   as a sandbox: it draws only from its fixed table, runs only registered actions and reads only `XrUiData`, whatever
   the checks said.
3. **`check`**, if the host was given one: an `XrUiCheck` returns issues for a description; any error refuses it, and
   so does a check that throws (`render.check`). It runs off the main thread, so it may read only thread-safe state;
   `host.actions`, `host.data` and `host.limits` are.

```kotlin
val host = rememberXrUiHost(actions, data, check = { doc, h ->
    doc.dataIds().filterNot { h.data.has(it) }.map { id ->
        XrUiIssue(XrUiSeverity.ERROR, "app.data", "", "no data \"$id\"", 0, 0)
    }
})
```

The validator (layout, rule and device profiles) and the pre-display checks will plug in here: they report
`XrUiIssue`s, so the host's API does not change when they arrive.

## Nodes

Each node type maps to one component in a fixed table. Nothing is looked up by name or loaded, and text is always
plain: never Markdown or HTML.

| Node | Drawn as |
|---|---|
| `card` | `XrSlate`: the theme's panel; cards are 16 dp apart |
| `row` | A `Row`; buttons and switches share its width evenly |
| `column` | A `Column` |
| `text` | `XrType.Title` (a heading for TalkBack), `XrType.Body` or `XrType.Meta` for `title`, `body`, `caption` |
| `value` | The label, the value in `XrType.Title` and the unit; read by TalkBack as one item |
| `status` | A level marker and the text; read as one item |
| `icon` | A Material icon, or a line drawing for names the core icon set lacks; `label` is its content description, without one it is decoration |
| `button` | `DockButton` (a hold-to-confirm button when it needs a confirmation); its label wraps to two lines, never shrinks |
| `toggle` | `XrSwitch` |
| `list` | A scrolling column, at most 280 dp tall, of its items. Not `XrList`, which is a panel of its own and needs a fixed height: a list sits inside a card |
| `hint` | `XrSayItHint` |
| `divider` | The theme's hairline |
| A kit node | Its `fallback` |

The components follow the current theme (`XrThemeProvider`). The renderer's screenshots use the two see-through
presets, Additive and Passthrough.

## Slots

A card's `slot` says where it goes; a card without one goes to the host's `defaultSlot`: the rule profile's default
slot when the host has layout limits, otherwise `below`. In a root `column`, a child that is not a card (a kit node's fallback) is shown as a
card in the default slot.

`XrUiHostContent(host, modifier)` draws every card in one column: enough on a flat screen, a single panel or a test.
On a headset, put each slot where it belongs with `XrUiHostContent(host, slot, modifier)`, and show a slot's panel
only while `host.slots` contains it:

| Slot | Where to put it |
|---|---|
| `below` | A panel in a band below the line of sight, placed from the head pose ([placement](placement.md), [gotcha](android-xr-gotchas.md#place-from-the-head-pose-not-the-main-panel)) |
| `beside-anchor` | Beside the card's anchored entity (the card's `anchorId` in `host.doc`, and the entity in `host.doc.anchors`): a solver chain on the entity's pose ([solvers](solvers.md)) |
| `hand` | The hand menu's panel ([commands](commands.md)) |
| `dock` | The command dock under the main card |
| `world` | A panel in the scene, where the rule profile allows it |

The renderer does not compute these poses from the layout limits (the `below` band, the panel distance) yet: the app
places the panels. Size a panel to its content once and resize only
when that changes ([gotcha](android-xr-gotchas.md#resizing-every-frame)).

## Voice, focus and accessibility

- **Voice.** Labels are voice phrases. `host.voiceCommands` lists the current view's buttons and switches that run
  without a confirmation, plus the description's `voice` phrases, as `XrCommand`s for the [voice](voice.md) layer:

  ```kotlin
  LaunchedEffect(voice) { voice.run(commands = { host.voiceCommands }) }
  val heard by voice.heard.collectAsState()
  host.heard = heard   // the heard button is drawn highlighted
  ```

- **No hands, a touchpad or a D-pad.** `host.commands` (the same, without the extra phrases) feeds `XrFocusList` for
  `Presenter.FOCUS_LIST`, or the hand menu. The drawn controls take keyboard and D-pad focus too.
- **TalkBack.** Buttons and switches have their roles and labels, disabled ones read as disabled; titles are headings;
  a value or a status is read as one item; an icon with a `label` is read by it. Each card is a traversal group.

## Not yet

- **Poses for slots** from the layout limits (see [slots](#slots)).
- **The validator** as the default check, and the measured size of each card against its layout estimate: they come
  with the validator.
- **Audit events** (view shown, view rejected, action invoked, fallback used) for an app's audit store.
- **Input arbitration** (`InputArbiter`) between the view's controls and other engines, the geometry probe, and keeping
  input stable across view changes.
- **Kit renderers**: every kit node shows its fallback.
- Hold to confirm with the confirm key or TalkBack: a button that needs a confirmation is held with a pointer or a
  touch for now.

## Tests

`XrActionRegistryTest`, `XrUiDataTest`, `XrUiGlyphsTest` and `XrUiHostTest` (plain JVM) cover the registry, data,
placeholders, glyphs, the checks, refusals and commands. `XrUiHostContentTest` (Robolectric) draws views and drives
their controls: missing data, plain text, disabled actions, hold to confirm and switches. `PumpShotTest` renders the
pump views of [conformance/ui](../conformance/README.md#ui-description-cases), and the fixture with every core node, in
the Additive and Passthrough themes to `toolkit-render/build/screenshots` (or `-PrenderScreenshots=<dir>`).
