# toolkit-render

The renderer of the [UI description format](spec/ui.md): it shows a parsed description with toolkit-ui's components,
runs only the actions the app registered and reads only the data the app supplies. Package
`com.datamesh.xr.toolkit.render`; it depends on `toolkit-spec` and `toolkit-ui`.

**Status: released in 0.12.0.** The [cover check](#the-cover-check) is new in 0.13.0. What is not in it yet is listed [at the end](#not-yet).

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

The [pump-alarm example](examples.md#pump-alarm) is a whole app built this way.

Remember the registry, the data source and the limits: a new instance makes a new host, which starts with no view.
`check` and `onRejected` may change between compositions.

A description is one view. `submit` parses and checks it on `Dispatchers.Default`. If it passes, it replaces the
current view on the main thread; if not, **none of it is shown**, the current view stays and `onRejected` receives an
`XrUiRejection` with every issue (code, path, message). When descriptions arrive faster than they are checked, only
the last one submitted is shown. `submit` also takes UTF-8 bytes, or an `XrUiDoc` (a template built with `XrUi`).
None of this runs in the frame loop; [performance](performance.md#from-submit-to-swap) gives the time from submit to
the swap.
The swap and `onRejected` run on the dispatcher of the scope you give the host, so pass a main-dispatched scope
(`rememberCoroutineScope()` in a composition, as `rememberXrUiHost` does).

| Type | What it is |
|---|---|
| `XrUiHost(actions, data, scope, limits, check, onRejected, defaultSlot, worker)` | Holds the current view. `submit(json)`, `submit(bytes)`, `submit(doc)`, `clear()`; `doc`, `slots`, `commands`, `voiceCommands`, `heard`, `limits`; [confirming without a pointer](#confirming-without-a-pointer): `voiceConfirm`, `accessibilityConfirm`, `onUnmatchedSpeech(text)`, `awaitingConfirmation`, `cancelConfirmation()`; [`pressSlopDeg`](#a-press-that-slips) |
| `rememberXrUiHost(actions, data, check, onRejected)` | A host for the composition's lifetime, swapping views in on the main thread |
| `rememberXrUiHost(limits, actions, data, check, onRejected)` | The same with the effective [layout limits](spec/validation.md) (`LayoutLimits.of(rule, device)`): the rule profile's default slot and least confirmation apply, and every description must pass the [pre-display checks](#pre-display-checks) |
| `XrUiHostContent(host, modifier)` | Draws every card of the current view, one above the other, as wide as `modifier` allows |
| `XrUiHostContent(host, slot, modifier)` | Draws only the cards of one [slot](#slots), for an app that puts each slot in its own place |
| `XrAction(id, consequence, onInvoke)`, `XrAction(id, consequence, name, onInvoke)`, `XrActionRegistry` (`nameOf(id)`) | The app's actions, by ID; `name` is what the wearer confirms ([names](#names)) |
| `XrActionCall` | One invocation: `actionId`, `viewId`, `on` (a switch's new state), `confirmedBy` (the strength), `confirmedWith` (how it was confirmed), `fields` |
| `XrUiVoiceConfirm(phrases, prompt, timeoutMs)`, `XrUiAccessibilityConfirm(arm, confirm, cancel, prompt, timeoutMs)` | The app's words for [confirming by voice and with TalkBack](#confirming-without-a-pointer) |
| `XrConfirmInput` | How a confirmation was given: `POINTER_HOLD`, `KEY_HOLD`, `ACCESSIBILITY`, `VOICE` |
| `XrUiData`, `MutableXrUiData`, `XrUiDatum(text, level, on)` | Where values come from, by data ID |
| `XrUiCheck`, `XrUiCheck.None` | The [pre-display check](#checks); `None` turns it off |
| `XrUiPreDisplayCheck(audit, lightFills, probe, onReport)` | The default check of a host with limits: the validator, then the [geometry probe](#pre-display-checks) |
| `XrUiProbe(limits, config)`, `XrUiProbeConfig`, `XrUiInput` | The geometry probe, and which input handles each slot's controls |
| `XrUiPreDisplayReport`, `XrUiProbeReport`, `XrUiProbedTarget` | What the checks found for a view, with the time each took |
| `XrUiRejection` | Why a description was refused: `viewId`, `issues`, `errors` |
| `XrUiPlacement.place(doc, limits, head, entityPose, config)`, `place(doc, limits, head, entityPose, config, kits, actions)`, `host.placement(head, entityPose, config)` | Each card's pose from its slot and the layout limits ([slot poses](#slot-poses)) |
| `XrUiSpatialPanels(host, session, head, entityPose, config)` | Shows the current view in Full Space, one panel per card at its slot's pose |
| `XrUiHeadLatch(config)`, `XrUiHeadLatchConfig(trackedFrames, timeoutMs)` | Takes the head pose once, for placing: from several tracked frames in a row ([slot poses](#slot-poses)) |
| `XrUiHeadDrift(config)`, `rememberXrUiDriftingHead(host, latched, frames, ...)` | Opt-in: places the cards again from the live head when the wearer changes posture ([when the wearer moves on](#when-the-wearer-moves-on)) |
| `XrUiKitRenderer`, `XrUiKitBinding` | A [kit's renderer](#kits): draws its nodes in place of their fallbacks |
| `host.fields`, `setField`, `clearField`, `clearFields` | The confirmed values of input fields, which every action receives |
| `XrUiViewTransition(config, arbiter)`, `XrUiViewTransitionConfig(deferMaxMs, fadeMs, maxJumpDeg)`, `XrUiViewTransition.None` | How a new view replaces the shown one ([switching views](#switching-views)): `host.transition` |

## Actions

A description names an action only by ID. The app registers each one, with the code it runs and its
**consequence**, which only the app decides:

| Consequence | How the renderer runs it |
|---|---|
| `XrUiConfirm.NONE` | On a tap (which may [slip](#a-press-that-slips) a little off the button), the focus list's confirm key or the button's voice phrase |
| `XrUiConfirm.CONFIRM` | After hold to confirm, or another [second step](#confirming-without-a-pointer) (a confirmation dialog may come later; a hold is never weaker) |
| `XrUiConfirm.HOLD` | After hold to confirm: the button must stay pressed for `HoldConfig.holdMs` (600 ms by default), and fires once per press. A bar along its bottom fills while it is held; moving beyond the button's bounds plus `host.pressSlopDeg` ([a press that slips](#a-press-that-slips)), or a drag that a scrolling list takes, cancels the hold until the pointer is lifted. The confirm key held on the focused button holds it the same way, and TalkBack and voice confirm it in [two steps](#confirming-without-a-pointer) |

- **A description can only make it stronger.** The confirmation a button needs is the stronger of the registered
  consequence and its `confirm`. `"confirm": "none"` on an action registered as `HOLD` still needs a hold. With
  layout limits, a consequential action needs at least the rule profile's confirmation
  (`LayoutLimits.confirmationFor`; `HOLD` for industrial glasses).
- **An action that needs a confirmation never runs from one tap, key press, voice phrase or accessibility action.**
  It always needs a second step: a hold, or the [two steps](#confirming-without-a-pointer) of TalkBack and voice. It
  is left out of the host's `commands` (the focus list and the hand menu run a command on one press), its phrase in
  `voiceCommands` only arms it, and `XrActionRegistry.toCommand` refuses it. Every path runs actions through the
  registry, which checks the confirmation it was given against the registered consequence.
- **An unregistered action** is drawn as a disabled control and never runs; the view is still shown. (The validator,
  as a [pre-display check](#checks), refuses such a view instead.)
- A switch (`toggle`) runs its action with the new state (`XrActionCall.on`). A switch whose action needs a
  confirmation is drawn disabled. Its state comes from its bound value (`XrUiDatum.on`); without a binding the host
  keeps it.
- `XrActionCall.fields` holds the host's [fields](#fields): the confirmed values of input fields, which are kit nodes.
  Without the kit they fall back to hints and set nothing, so an action must handle missing fields, for example refuse
  an empty record.
- `XrActionRegistry.toCommand(id, label, icon, style)` makes an `XrCommand` of a `NONE` action for code that shows
  commands itself. `XrCommand` is unchanged.
- **Only the toolkit runs an action.** There are two ways: from a view the host shows (after the confirmation it
  needs), or `toCommand` for a `NONE` action. What an action does (`XrAction`'s last argument) is internal, and so is
  the constructor of `XrActionCall`, so app code cannot call an action itself or make up an `XrActionCall`. The one
  input your code feeds in is speech: `host.onUnmatchedSpeech(text)` is how your recognizer delivers what was heard,
  and a confirm word there runs a button only after its phrase armed it. Pass it only what the recognizer heard. A dock, a hand
  menu or a radial menu of your own gets a `NONE` action through `toCommand`. An action that needs a confirmation
  never goes on a control of your own: put it in a view. (Kotlin's `internal` is a compiler rule; Java and
  reflection can still reach such members, so do not use them.) In this repository `scripts/check-action-calls.py`
  (run by CI) refuses a direct call in the examples, the docs and the skill.
- **How it was confirmed.** `XrActionCall.confirmedBy` is the strength of the confirmation (`NONE` for a tap or a
  phrase, `HOLD` for every confirmation), not the input that gave it. `confirmedWith` is the input: `POINTER_HOLD`,
  `KEY_HOLD`, `ACCESSIBILITY` or `VOICE`, or null without a confirmation. An audit log records `confirmedWith`.

### Names

A button's `label` is text the description writes, which may be a model's, and it is also the button's voice phrase.
A model given misleading input (an injected instruction in a work order, say) could label a held `record.submit`
button "View". So the app registers a **name** for each action that needs a confirmation, and the renderer uses it
wherever the wearer confirms:

```kotlin
XrAction("record.submit", XrUiConfirm.HOLD, "Submit record") { call -> submitRecord(call.fields) }
```

- **Beside the button.** A button whose confirmation (the stronger of the registered consequence and its `confirm`)
  is `CONFIRM` or `HOLD` shows the name beside its face, on one line, at the secondary text size (`XrType.Meta`) in the primary text colour, so it reads as clearly as the button labels,
  outside the face. It is at most 200 dp wide; a longer name is cut with an ellipsis, so keep it short (about 18
  characters show on the XREAL Aura). In a row the faces still share the width evenly and the name takes its own width, so the
  card is wider rather than a face smaller. The layout estimate counts it ([validation](spec/validation.md#layout-estimate)).
- **In every confirmation prompt.** The TalkBack actions (`arm`, `confirm`) and `prompt`, the voice `prompt` and
  `host.awaitingConfirmation` are given the name, not the label: with the words above, "Say "Confirm" to Submit
  record". The label stays the voice phrase that arms the button. With `accessibilityConfirm` set, TalkBack reads the
  name with the button, as its state ("View, Submit record"); without it, right after the button. There is no other text: the always-visible name is
  what the wearer sees while holding, by pointer or by key.
- **Required on glasses.** A button for an action that needs a confirmation and has no name is `V-ACT-004`: an error
  under `IndustrialGlasses` (the view is refused), a warning under `ImmersiveVR`. Without a name the prompts fall back
  to the label, and nothing is drawn beside the button.
- A `NONE` button is unchanged. Kit nodes draw their own controls: a kit's `action` property is not given a name.

## Confirming without a pointer

A button that needs a confirmation can be confirmed without a pointer or a touch, for glasses driven by a D-pad or a
touchpad, for TalkBack and for voice. Every way has an explicit second step, and `XrActionCall.confirmedWith` says
which one was used (`confirmedBy` is `HOLD` for each).

| Input | First step | Second step | Cancelled by |
|---|---|---|---|
| Pointer or touch | Press the button | Keep it pressed for `HoldConfig.holdMs`, the bar filling | Lifting early; moving beyond the button's bounds plus `pressSlopDeg` ([a press that slips](#a-press-that-slips)); a drag that a scrolling list takes |
| Confirm key (Enter, the numeric keypad's Enter, the D-pad centre, Space) | Press it while the button has focus | Keep it down for the same time, with the same bar | Releasing early; any other key; focus or the window's focus moving away; a key already down before the button had focus (its auto-repeat never starts a hold) |
| TalkBack | The button's custom action `arm` | Its custom action `confirm`, which exists only while it is armed | Its `cancel` action; the timeout (10 s by default); any other control or command; a new view |
| Voice | The button's label, or a `voice` phrase of its action | A confirm word said on its own | Any other phrase or command, including the confirm word in a longer phrase ("submit confirm", "do not confirm"); the timeout (5 s by default); a new view |

The key hold needs nothing from the app. TalkBack and voice need your words (the library ships no UI strings), so they
are off until you set them:

```kotlin
host.accessibilityConfirm = XrUiAccessibilityConfirm(
    arm = { "$it, needs confirmation" }, confirm = { "Confirm $it" }, cancel = "Cancel",
    prompt = { "Choose Confirm $it in the actions to finish" },
)
host.voiceConfirm = XrUiVoiceConfirm(listOf("Confirm"), prompt = { "Say \"Confirm\" to $it" })
LaunchedEffect(voice) {
    voice.run(commands = { host.voiceCommands }, onUnmatched = { host.onUnmatchedSpeech(it.text) })
}
```

- **The prompt.** While a button is armed by TalkBack or voice it is drawn heard and its `prompt` is shown under it,
  in the accent colour, as a polite live region that TalkBack announces. `host.awaitingConfirmation` is its action's registered name ([names](#names); its label without one), for
  an app that also shows or speaks the prompt elsewhere; `host.cancelConfirmation()` disarms it.
- **One at a time.** Arming another button replaces the first, and the prompt names the one that is armed. The second
  step runs only the armed button, only in the view it was armed in, and only before its timeout (checked again when
  the step arrives, not only by a timer).
- **TalkBack.** With `accessibilityConfirm` set, the button's custom actions are `arm` and then `confirm` and
  `cancel`. A double tap is a click, as on the button itself: it never arms or runs it. Compose does not report
  TalkBack's focus, so moving TalkBack's focus away does not cancel; the `confirm` action is only on the armed button,
  and the timeout and every other control cancel.
- **Voice.** The confirm word must be the whole utterance, compared ignoring case, punctuation and spacing, so it
  reaches the host as speech that matched no command: wire `onUnmatched` as above. Without that, a voice-armed button
  never runs. Do not use the confirm word as a label (a button labelled with it runs itself, and cancels). With a
  grammar-limited engine, add the confirm words to the grammar. Unmatched speech that is not a confirm word cancels.
- **The focus list and the hand menu** run a command on one press, so they never get these buttons. On a screen
  driven only by a D-pad, draw the view's buttons (they take D-pad focus) and hold the confirm key on them.

### A press that slips

Closing and opening a pinch moves the system's ray a little ([gotchas](android-xr-gotchas.md#closing-a-pinch-moves-the-ray)).
So a press that went down on a button keeps counting as on that button while the pointer stays within the button's
bounds plus a margin, `host.pressSlopDeg`: an angle seen from the eye, 1 degree by default (a dp is an angle on
Android XR, so about 20 dp). It applies to the tap of a `NONE` button and to the hold of a button that needs a
confirmation, by pointer or touch. 1 degree is a starting value to tune on a device, not a precision figure; 0 gives
the button's bounds alone.

- **Beyond the margin** the press is cancelled until the pointer is lifted: no tap, no hold, even if it comes back.
- **Only the button it started on.** Compose sends a pointer's events only to the control it went down on, so a press
  that slides onto a neighbour never taps or holds the neighbour. The gap between a row's buttons (8 to 12 dp) is
  narrower than the margin, so a press that slips onto a neighbour's edge still taps or holds the button it started on;
  the bar that fills is that button's.
- **A drag is not a press.** A drag that a scrolling list takes (past the touch slop, along the list) cancels, within
  the margin or not. So a button inside a `list` still cancels on a slip along the list of more than the touch slop
  (about 8 dp, 0.4 degrees): the safe side, since the list scrolls under the pointer.
- **Nothing else changes.** A hold still needs the whole `HoldConfig.holdMs` and fires once; a short press never runs
  a button that needs a confirmation; a card fading in still takes no press; a new view's controls are new, so a press
  never carries over ([a press held across a new view](#a-press-held-across-a-new-view)). The toolkit's own engines
  (`XrUiTargetEngines`) keep their arm delay. The button's own click (a key, TalkBack's double tap) runs it as before.

`XrUiHostContentTest` checks a drift within and beyond the margin for both, a slide onto a neighbour and a slip onto
its edge. The toolkit's `FarPointer` has the same rule, off by default (`pressSlopDeg` 0;
[far interaction](far-interaction.md#farpointer)); the Godot plugin's `XrFarPointer` turns it on at 1 degree. Tested
with Robolectric; expected to work, not yet tested on a device.

**The card's hit margin.** In Full Space each card's panel ([`XrUiSpatialPanels`](#slot-poses)) is larger than the
card by `host.cardHitMarginDeg` on every side, 0.75 degrees by default, drawn empty. A panel takes the system's pointer
wherever it is, drawn or not, so a ray that slips just past a card's edge would otherwise go on to whatever is behind
it: on an XREAL Aura, pinches meant for the pump example's overview landed on pump B's outline panel 5 m behind the
card. The margin keeps such a ray on the card's panel. It is kept under half the gap to a neighbouring card, so two
cards' panels never overlap: two cards 24 dp apart in a row get under 12 dp (about 0.55 degrees) each. Leave the same
room round your own panels beside the cards (the pump example's status strip is 32 dp away).

A press that goes down on the card's panel but on no control (in the margin, or in the card's padding round its
controls) counts as a press on a button only when exactly one button is within `pressSlopDeg` of where it went down,
and the next nearest is at least half the slop farther. Otherwise it does nothing. Such a press is then that button's
like any other: it may slip within the slop, a `NONE` button is tapped on release, and a button that needs a hold still
needs its whole hold (a `CONFIRM` button's click still only arms it). It never reaches a button of another card or of
another panel. Keys, TalkBack and voice are unchanged. A card's controls sit about 24 dp (over a degree) in from its
edge, so in practice the presses that reach a button are those in the card's padding; the margin's job is to keep the
pointer on the card. 0.75 degrees is a starting value to tune on a device, not a precision figure; 0 turns both off.
`CardHitMarginTest` checks a press near one button, between two, far from any, a hold and a press that moves beyond the
slop; the pump example's `PanelHitTest` counts the slips that still get past: on its overview 22 of 2240, all between
0.75 and 1 degree past the card's edge. Not ported to the Godot plugin. Tested with Robolectric; expected to work, not
yet tested on a device.

### A press held across a new view

A press or an armed step that began on one view never runs a control of the next one, even a button drawn in the
same place (a tap that changes the view, or a new description submitted while the wearer still pinches):

- **Pointer, touch and the system's pinch.** Each view's controls are new (`XrUiHostContent` and `XrUiSpatialPanels`
  draw every view afresh), and Compose sends a pointer's events only to the controls it went down on. A pointer still
  down from the old view reaches none of the new view's buttons: lift it and press again.
- **The confirm key.** Only a new press starts a hold: a key still down from the old view (its auto-repeat) is
  ignored, also when focus moves to a new button while it is down.
- **TalkBack and voice.** A new view disarms the armed button (`awaitingConfirmation` is null), and a second step
  runs only in the view the button was armed in.
- **The toolkit's engines** (`XrUiTargetEngines`, made anew for each view) wait for the hands: they trigger nothing
  for `armDelayMs` (250 ms, as the Godot plugin's `ArmDelayMs`) after their first update, and then until no finger or
  pinch holds a control down (`arming`). A press that began while they wait triggers nothing, even when it is
  released later; `reset()` makes them wait again. `XrUiTargetEngines(targets, config, armDelayMs)` sets another
  delay (0 for none: they still wait for the hands to let go).

The Compose renderer has no arm delay of its own: it does not need one, since a held pointer never reaches the new
controls and a new press still has to be held for `HoldConfig.holdMs`. `XrUiViewSwapTest` and
`XrUiTargetEnginesSwapTest` check each case.

## Switching views

A generated view can arrive while the wearer still pinches on the old one, right where the new view puts a button.
The host's `transition` (an `XrUiViewTransition`, on by default) swaps views so that the release fires nothing.

**Without an arbiter** (the default) the transition only fades the new view in, and its drawn cards take no pointer
input until they have faded in. Waiting for the hands (step 1) and releasing the old view's claims (step 2) need the
app's `InputArbiter`; pass it with one line:

```kotlin
host.transition = XrUiViewTransition(arbiter = arbiter)
```

The system pointer on drawn panels claims nothing in the arbiter, so for it the host never waits. It does not need
to: a Compose press that started on the old view cannot click the new one ([a press held across a new
view](#a-press-held-across-a-new-view)). Waiting matters for the toolkit's own engines, which claim the hands:

```kotlin
val arbiter = remember { InputArbiter() }
host.transition = remember { XrUiViewTransition(arbiter = arbiter) }   // before the first submit

// Each view: new engines, registered so the swap releases their claims.
val engines = remember(host.doc) { XrUiTargetEngines(targets, config).also { host.transition.own(it) } }
```

1. **Wait for the hands.** While a hand has an owner in the arbiter (an engine pressing, holding or aiming at a
   control claimed it), a new view waits, and only the latest one is kept. It is swapped in as soon as both hands are
   free, or after `deferMaxMs` (2000 ms) anyway; `forced` says which. The wait counts from the first view queued, so a
   stream of views cannot hold one off forever. A claim made only by aiming at a control (no press) also waits, up to
   `deferMaxMs`. Without an arbiter there is nothing to wait for: the view is swapped in at once.
2. **Release.** The swap releases every owner the old view registered with `own` from both hands. Other engines (a
   hand menu, an object being moved) keep theirs. The transition never calls `reset()` on the arbiter.
3. **Arm delay.** The new view's engines wait for the hands as before ([a press held across a new
   view](#a-press-held-across-a-new-view)): `armDelayMs` (250 ms), then until no press holds a control. So after a
   forced swap the hand still pinching fires nothing when it lets go, even on a button with the same action under it.
   There is one arm delay, the engines'; the transition has none of its own.
4. **Same IDs.** A card in both views keeps its pose when it has the same ID, the same slot and the same size, both
   views were placed from the same centre of view, it has moved no more than `maxJumpDeg` (2 degrees, seen from the
   eye), and at its old place it overlaps no card placed anew (a neighbour that grew): it does not move at all and
   does not fade. Every
   other card of the new view fades in where it is placed. So no card slides across the view under the wearer's
   hand: it stays or it fades in. `XrUiSpatialPanels` keeps the poses; `XrUiHostContent` (one column, no poses) only
   skips the fade for those cards. A kept card's hover on the toolkit's engines follows from its place, since they
   measure it from the hand each frame. The system pointer's hover on a drawn panel comes back on the pointer's next
   move: each view's controls are new, so a press can never carry over.
5. **Fade.** The new view's cards fade in over `fadeMs` (200 ms; 150 to 250 ms reads as a change without slowing the
   wearer down). The first view, and a `fadeMs` of 0, shows at once. The old view goes at the swap. While a drawn
   card fades in, it takes no pointer input (touch or the system's pointer): nothing is pressed before it can be seen.
   Keys, voice and TalkBack are not held back; a hold takes longer than the fade anyway.

`deferMaxMs`, `fadeMs` and `maxJumpDeg` are in `XrUiViewTransitionConfig`: starting points to tune on a device, with
`XrUiTargetEngines.armDelayMs`. `XrUiViewTransition.None` turns all of it off (every view swaps in at once, no fade,
nothing kept), like `XrUiCheck.None`: for tests and tools. Use the host and the arbiter from the main thread.

### Node IDs

The format gives nodes no `id` of their own ([IDs](spec/ui.md#ids)), so `XrUiViewTransition.nodeIds(doc)` knows a node
by the ID it already carries:

| Node | ID |
|---|---|
| `button`, `toggle` | `action:<action ID>` |
| `value` | `data:<data ID>` |
| `card` with an `anchor` | `card:<slot>:anchor:<anchor ID>` |
| `card` without one | `card:<slot>:` and the first node ID in it (in document order) |

A root column's child that is not a card counts as a card in the default slot. A key that two nodes of one view
share (the same action on two buttons, two cards on one anchor) identifies neither of them: neither is carried over,
and a card does not take it as its ID. `retained` lists the IDs in both the old and the new view.

The pure logic (`XrUiViewTransition.submit`, `update(timeMs, busy)`, `fade(timeMs)`) takes the caller's millisecond
clock, so an app with its own renderer can use it directly; `update` allocates nothing while a view waits.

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
2. **The renderer's own check**: every node it cannot draw has a fallback. A kit node that no
   [installed kit](#kits) draws needs one (`render.unsupported` otherwise, at the node's `type`); one that a kit draws
   must be a node that kit has, in the place its kind goes (3D content in a root `column`, other nodes in a card), and
   pass the kit's own check. The renderer does not take the validator as a sandbox: it draws only from its fixed table
   and the installed kits, runs only registered actions and reads only `XrUiData` (and what a kit's own data source
   gives), whatever the checks said.
3. **The pre-display check** (`check`): an `XrUiCheck` returns issues for a description; any error refuses it, and so
   does a check that throws (`render.check`). It runs off the main thread, so it may read only thread-safe state;
   `host.actions`, `host.data` and `host.limits` are. A host with layout limits uses
   [`XrUiPreDisplayCheck`](#pre-display-checks) unless it is given another check; `XrUiCheck.None` turns the check
   off (for tests and tools, not for generated views). A host without limits has no check unless it is given one.

An app's own check replaces the default one; to keep the default as well, call it from yours:

```kotlin
val preDisplay = remember { XrUiPreDisplayCheck(audit = true) }   // audit = true: the app records consequential actions
val host = rememberXrUiHost(limits, actions, data, check = { doc, h ->
    preDisplay.check(doc, h) + doc.dataIds().filterNot { h.data.has(it) }.map { id ->
        XrUiIssue(XrUiSeverity.WARNING, "app.data", "", "no data \"$id\" yet", 0, 0)
    }
})
```

## Pre-display checks

A generated view is checked before it is shown, in release builds as well as debug ones, in two stages, and in CI and
debug builds a third:

| Stage | Where it runs | What it does | What it shows |
|---|---|---|---|
| 1. Static checks | Everywhere | The [validator](spec/validation.md#the-validator) (`XrUiValidator`) under the layout limits (rule profile and device profile), over the layout estimate | Structure, references, sizes, slots and rules |
| 2. Geometry probe | Everywhere, off the main thread, in virtual time | `XrUiProbe` places the view in front of the head, checks each card and control against the field of view, the central keep-out and the smallest target, roughly checks each card against the scene's entities when the app gives a scene, and runs the toolkit's own input engines over each control it handles | Every control the toolkit handles is reachable and triggers its action exactly once, and nothing else |
| 3. The full check | CI and debug builds only | Simulated hands (`SimTargetSweep` in toolkit-sim) press every such control, through the same engines | The same, with the simulated hand model and its far ray |

`XrUiPreDisplayCheck` runs stages 1 and 2: the probe runs only when the validator passes. Each `Finding` becomes an
`XrUiIssue` whose code is the rule ID (`V-ACT-001`, ...); the probe's issues have `probe.*` codes. Either refuses the
view as a whole, and the current view stays.

```kotlin
val limits = remember { LayoutLimits.of(RuleProfiles.IndustrialGlasses, device).orThrow() }
val check = remember {
    XrUiPreDisplayCheck(
        audit = true,   // the app keeps an audit store; without one IndustrialGlasses refuses consequential actions
        probe = XrUiProbeConfig(inputs = mapOf(XrUiSlot.HAND to XrUiInput.HAND_MENU, XrUiSlot.DOCK to XrUiInput.POKE)),
        onReport = { r -> Log.d("ui", "checked ${r.viewId} in ${(r.validateNanos + r.probeNanos) / 1000} us") },
    )
}
val host = rememberXrUiHost(limits, actions, data, check = check)
```

**The probe.** It places the cards where the renderer does, with `XrUiPlacement` ([slot poses](#slot-poses)), at the
sizes of the [layout estimate](spec/validation.md#layout-estimate): `below` and `dock` cards in one row under the
keep-out (or with their top at `XrUiProbeConfig.belowTopDeg`, where your app puts them), at 1 m, at arm's reach when
the `below` slot is poked, or at `XrUiProbeConfig.distanceM`. Given the entities' fixes (`XrUiProbeConfig.entityPose`),
it centres the row on the line of sight to the anchored entity as the renderer does, and checks the field of view and
the keep-out about that line. It then also places `beside-anchor` cards beside their entities, or in the row when
they fit on neither side ([slot poses](#slot-poses)); without them a `beside-anchor` card is in the row, as a `below`
card. `hand` controls are on the hand menu; `world` cards are
not probed. It cannot measure the drawn view, because Compose measures on the main thread; `RenderedSizeTest` checks that the renderer stays within the estimate instead. Then:

| Code | Checks | Level |
|---|---|---|
| `probe.fov` | A card reaches past the device's field of view, as placed. When the device profile lacks a horizontal or vertical field of view, the view budget stands in (each card within half the horizontal budget, plus 1 % for the bulge of a card tilted to face the eye, and all the cards within the vertical budget: a span, since the `below` band starts under the keep-out) and the report's `notes` say `fov unknown, used view budget` | As `V-LAYOUT-001` |
| `probe.keep-out` | A `below` or `dock` card comes into the central keep-out, as placed | As `V-LAYOUT-002` |
| `probe.cover` | A card may cover an entity of the scene, as placed: a rough check, only with a scene ([the cover check](#the-cover-check)) | Warning, under every rule profile |
| `probe.size` | A control is smaller than the smallest target, as seen from the eye | As `V-TGT-001` |
| `probe.reach` | A poked control is farther than `nearReachM`, or a hand-menu control is past its last button (8) | Error |
| `probe.missed` | The engine's press at the control's centre triggered nothing | Error |
| `probe.wrong-target` | It triggered another control: they overlap or are too close | Error |
| `probe.repeated` | One press triggered the control more than once | Error |

For each control it feeds synthetic hand frames, made with core types only (`HandsFrame`, `HandFrame`, `Pose3`), to the
engine that handles it (`XrUiTargetEngines`): a poke along the face's normal for `XrUiInput.POKE`
(`PokeOrPinchButtons`), a far ray from the eye and a pinch for `XrUiInput.FAR` (`FarPointer`), a palm up and a poke
for `XrUiInput.HAND_MENU` (`HandMenuEngine`). Actions are only recorded, never run. The engines first wait out
their [arm delay](#a-press-held-across-a-new-view) with no hand on a control, as they do for a new view.

**System input is not probed.** The system's pointer on an interactive panel cannot be simulated, so controls whose
slot is `XrUiInput.SYSTEM` (the default for every slot but `hand`) get the static checks and the geometry, and are
reported as `system-input target: not probed` (`XrUiProbedTarget.detail`). They are not tested by a press. On the
XREAL Aura, where the [one-pointer advice](far-interaction.md) leaves the system's pointer on the panels, that means
every button of a card is checked only statically before it is shown; only the hand menu and controls an app gives to
`POKE` or `FAR` are probed. In the [Godot plugin](godot.md) the plugin handles its own buttons, so all of them could be
probed; its port of the probe has the card checks (`probe.fov`, `probe.keep-out`, `probe.cover`) and not yet the
checks of each control. The XREAL Aura's profile has a field of view of 61.4 by 40.7 degrees, derived from the press diagonal and
aspect (assumed, not measured), so there `probe.fov` checks the cards against it.

### The cover check

A generated card can sit over the machine it is about. The probe checks this only when the app gives it a scene:
`XrUiProbeConfig(scene = { ... })` returns an `XrUiProbeScene`, the head pose the view is placed from (the one
`XrUiHeadLatch` took) and the entities' latest fixes at the same moment, by entity ID. It is read once per view, on
the probe's thread, so keep the fixes in a thread-safe map your locators write to; return null until the head pose is
taken. The app owns the snapshot: the host does not build one, since only the app knows which entities count and
when its head pose and fixes belong together (the Godot plugin's host does the same). The
[pump-alarm example](../examples/pump-alarm/README.md) wires it from its latched eye and its `FixedPoseLocator`, and
logs the warnings. With a scene the probe places the view from the scene's head, looks an anchor's fix up in the scene when
`entityPose` does not find it, and `XrUiPreDisplayCheck` tells the validator the scene has entities when one fix is
found (`V-ANCHOR-001`, a reminder to anchor the view: [rules](spec/validation.md#rules)).

```kotlin
val fixes = ConcurrentHashMap<String, EntityFix>()          // written by the locators' flows
val head = AtomicReference<Pose3?>(null)                    // set from XrUiHeadLatch on the main thread
val check = XrUiPreDisplayCheck(
    audit = true,
    probe = XrUiProbeConfig(scene = { head.get()?.let { XrUiProbeScene(it, fixes) } }),
    onReport = { r -> r.probe?.issues?.filter { it.code == "probe.cover" }?.forEach { Log.w("ui", it.toString()) } },
)
```

`XrUiPlacement.covers(entities)`, which the probe calls and a test can call too, compares angles seen from the eye,
from the centre of view:

- **A card's box**: the yaw and pitch of its four corners, as placed. Only cards in view: `below`, `dock` and
  `beside-anchor` (beside its entity or in the row). `hand` cards follow the hand and are not checked; `world` cards
  are not checked either, with the note `world cards: cover not checked`, since the wearer walks round them.
- **An entity's box**: the yaw and pitch of the corners of its `EntityFix` box (`extentM` along its own axes) that are
  in front of the eye, widened on every side by a margin: 1 degree for a `LOCKED` fix, 1.5 for an `APPROXIMATE` one
  (`XrUiCoverConfig`). Every fix the app passes counts. A lost fix is not checked (`entity X lost: not checked`); a fix
  without an extent is taken as a 0.3 m cube (`entity X: no extent, 0.3 m assumed`); an entity whose box holds the eye
  (a room) or is wider than the view budget is not checked, with a note.
- **May cover**: the two boxes overlap by more than 0.05 degrees across and up and down. Depth does not count: on
  optical see-through glasses a card is drawn over whatever is behind it or in front of it.

The margins and the tolerance are starting values, not measured on a device, and not an error budget: a fix is
approximate and the toolkit does not know by how much, so the margins only make the check report a little more
readily. The check is conservative and approximate. A pass does not show that the entity stays visible (the fix may be
off, the box may not hold the whole machine), and a report does not show that it is covered (the box is larger than
the machine, and widened). It runs once, before the view is shown; a wearer who walks up to the machine afterwards is
not checked again by the probe; `covers(entities, config, eyePosition)` checks the placed cards from another eye
position, such as the wearer's live, tracked head's, still facing the way they were placed (turning the head changes
nothing), for an app that watches while it runs (the pump example logs a change once a second at most, while the
wearer faces the cards). From the eye the cards were placed from, the cards are clear by construction in most layouts, so only a check
from the live eye sees a wearer who moved, or a head pose that was off when it was taken. `probe.cover` is a warning under every rule profile, never an error: a view that may cover the
machine is still shown, and the warning reaches only `onReport` and `XrUiPreDisplayCheck.last`. Refusing an alarm view
because the wearer stood near the pump when the head pose was taken would be worse. Without a scene nothing changes but
the note `no scene: cover not checked`.

**What it proves.** That the toolkit's engines reach every control with ideal hand data. It does not prove that real
hands find a control comfortable: try that on the device (the device lab's hand-feel checks).

**Time.** The probe runs once per view, off the frame loop. `XrUiPreDisplayReport.validateNanos` and `probeNanos`
report what each stage took on the device; the numbers on the JVM are in [performance](performance.md#pre-display-checks).
The target for a view of up to 16 probed controls is 20 ms on a headset. It is a target, not a commitment: it is set
when the device baseline is measured.

### The full check (CI and debug only)

`SimTargetSweep` in toolkit-sim drives [simulated hands](sim.md) over a list of `SimTarget`s and reports each as
`ONCE`, `MISSED`, `WRONG_TARGET`, `REPEATED` or `NOT_SHOWN`. Feed its frames to the same engines the probe uses. In a
unit test (toolkit-sim stays `testImplementation` or `debugImplementation`, never in a release build):

```kotlin
val config = XrUiProbeConfig(inputs = mapOf(XrUiSlot.BELOW to XrUiInput.POKE))
val targets = XrUiProbe(limits, config).place(doc, actions)
val engines = XrUiTargetEngines(targets, config)
val sims = targets.filter { it.enabled && it.input != XrUiInput.SYSTEM }.map { t ->
    val kind = when (t.input) { XrUiInput.FAR -> SimTargetKind.FAR; XrUiInput.HAND_MENU -> SimTargetKind.HAND_MENU; else -> SimTargetKind.POKE }
    SimTarget(t.path, kind) {
        if (t.input == XrUiInput.HAND_MENU) engines.menuButtonPose(t.menuIndex) else t.centre?.let { Pose3(it, t.panel!!.rotation) }
    }
}
val results = SimTargetSweep(config.head).run(sims) { frame -> engines.update(frame)?.path }
assertTrue(results.joinToString(), results.all { it.outcome == SimSweepOutcome.ONCE })
```

The core node set has nothing to grab; a kit's grabbable content would add grab targets to the sweep.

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
| A kit node | Its [kit's](#kits) drawing when the kit is installed, otherwise its `fallback` |

The components follow the current theme (`XrThemeProvider`). The renderer's screenshots use the two see-through
presets, Additive and Passthrough.

## Kits

The toolkit has one kit, [toolkit-kit-industrial](kit-industrial.md). A kit node (`<kit>.<node>`) is drawn by its kit when the host has the kit's renderer and the description declares the
kit at the renderer's major version and at most its minor version, the validator's rule for an installed kit.
Otherwise its `fallback` shows, so **a host without kits draws every view as before**.

```kotlin
val kits = remember { listOf(IndustrialKit(trendData)) }   // toolkit-kit-industrial; one renderer per kit
val host = rememberXrUiHost(limits, actions, data, kits = kits)
```

An `XrUiKitRenderer` has the kit's `name` and `version`, its nodes' sizes for the layout estimate (`sizes`, an
`XrUiKitSizes`), which node types it has (`handles`), which of them are 3D content (`inScene`), a `check` that runs
off the main thread before the view is shown (an error refuses the view, like any other check) and `bind`, which
makes an `XrUiKitBinding` for each node of each shown view:

- **In a card**, the binding's `Content` is drawn where the node is. It counts as no control for the gaps of its row,
  as in the layout estimate.
- **In a root column**, a node the kit draws is 3D content, not a card: `host.sceneContent` lists those bindings and
  the kit's own scene code draws them. Without the kit, its fallback is a card as before.
- **Sizes.** The pre-display check gives the validator the installed kits and their sizes, and the probe and the
  [slot poses](#slot-poses) size cards by them (`XrUiPlacement.place(..., kits)`, `XrUiProbe.probe(..., kits)`). A
  kit draws each node no larger than its size. Controls inside a kit node are **not probed**: the kit keeps them to
  the toolkit's sizes (58 dp faces, 12 dp apart).
- **Voice.** A binding's `voiceCommands` come first in `host.voiceCommands`, ahead of the view's own, so a field's
  confirm word wins over a button of the same label while the field waits for its confirmation. Speech that matched
  no command goes to `host.onUnmatchedSpeech`: a button waiting for its [voice confirmation](#confirming-without-a-pointer)
  takes it first (any other text only cancels it and is not dictated); otherwise the view's bindings are offered it in
  document order (`onSpeech`), and the first that takes it keeps it.
- **Capture.** While a binding captures speech (`capturesSpeech`, a field being dictated), `host.voiceCommands` holds
  only the capturing bindings' own commands, so `VoiceCommands` matches no view command inside the dictation (its
  rule that a phrase containing a label runs it would otherwise turn "runs back to normal" into Back), and unmatched
  speech goes to the capturing binding first. The binding offers its own way out (a stop phrase). Buttons, the focus
  list and TalkBack are not affected.

### Fields

`host.fields` holds the confirmed values of input fields by field name. A kit node sets one (`setField`) only once
the wearer has confirmed a value; a value heard and not confirmed is never there, and is gone when the view changes.
Every action the host runs gets a copy in `XrActionCall.fields`. Fields stay across views, so a note taken in one view
goes with the record submitted from the next, until the app clears them (`clearField`, `clearFields`): clear them once
the record they belong to is submitted.

## Slots

A card's `slot` says where it goes; a card without one goes to the host's `defaultSlot`: the rule profile's default
slot when the host has layout limits, otherwise `below`. In a root `column`, a child that is not a card (a kit node's fallback) is shown as a
card in the default slot.

`XrUiHostContent(host, modifier)` draws every card in one column: enough on a flat screen, a single panel or a test.
On a headset, [`XrUiSpatialPanels`](#slot-poses) puts each card where its slot says. An app that draws the panels
itself uses `XrUiHostContent(host, slot, modifier)` and the poses of `XrUiPlacement`, and shows a slot's panel only
while `host.slots` contains it:

| Slot | Where it goes |
|---|---|
| `below` | A band below the line of sight, from the head pose ([gotcha](android-xr-gotchas.md#place-from-the-head-pose-not-the-main-panel)) |
| `beside-anchor` | Beside the card's anchored entity (the card's `anchorId` in `host.doc`, and the entity in `host.doc.anchors`) |
| `hand` | The hand menu's panel ([commands](commands.md)): not placed by the renderer |
| `dock` | In the band, in one row with the `below` cards |
| `world` | A panel in the scene, where the rule profile allows it |

## Slot poses

`XrUiPlacement.place` computes where each card of a view goes from the layout limits (the rule profile intersected
with the device profile), the head pose and the anchored entities' poses. It is pure math, with no Android types, so
a pre-display probe and tests can call it on the same inputs.

```kotlin
val latch = remember { XrUiHeadLatch() }
val head = latch.offer(frame, hands.isHeadTracked(), fullSpace)   // a tracked head pose in Full Space, then the same one
val placement = XrUiSpatialPanels(host, session, head, entityPose = { anchor -> fixes[anchor.entityId] })
```

- **The head pose is taken once.** `XrUiHeadLatch.offer(frame, headTracked, fullSpace)` takes `HandsFrame.head` once
  the app is in Full Space (turn on [device tracking](android-xr-gotchas.md#no-head-pose-without-device-tracking)) and
  the head has been tracked (`HandSource.isHeadTracked()`) and plausible for `XrUiHeadLatchConfig.trackedFrames` (5) frames in a row,
  and keeps it until `reset()`. A head that is not tracked is the last pose known, possibly from before Full Space; a
  pose at the origin of ActivitySpace (within a millimetre) or with values that are not finite is what a runtime
  reports before it knows the head; neither is taken. After `timeoutMs` (3 s) it takes the latest plausible head
  anyway and sets `timedOut`, for the log. `offer(head, fullSpace)` takes the first plausible pose, for a pose the
  app estimated. Later views are placed from the same pose, so cards do not follow the head. Never derive it from the
  main panel; an estimate is for the emulator only, behind a switch the app owns.
- **The centre of view** (`XrUiPlacementConfig.reference`) is where the wearer looks. With
  `XrUiPlacementReference.ANCHORED_ENTITY`, the default, it is the line of sight from the eye to the view's anchored
  entity, with its pitch: the first of the document's `anchors` whose `entityPose` is a found `EntityFix`. A pump on
  the floor 5 m away is about 8 to 16 degrees below a level line, where a level row would cover it; the row goes below it
  instead. The heading, level, stands in when no anchor has a found fix, when the entity is at the eye or more than
  80 degrees above or below it, and always with `XrUiPlacementReference.HEADING`. `XrUiPlacement.head` is that
  centre of view (its +X level) and `XrUiPlacement.reference` the one used. A card stays clear of the entity only
  while the entity's angular half height is under the keep-out (10 degrees). The placement does not move the row
  for a larger or nearer entity: [the cover check](#the-cover-check) reports it instead (`probe.cover`, a warning).
  On the XREAL Aura, the pump example's overview, anchored to a pump about 1.3 m long, 5 m ahead of a level eye,
  clears the pump with about 1.3 degrees to spare by that check; with the pump 3 m ahead (a made-up layout), the row
  is over the pump's lower part and the check reports it.
- **Sizes** are the layout estimate's (`XrUiLayout.sizeDp` with the device's `fontScale`): a panel is as large as its
  card's estimate, and a dp covers the same angle at any distance (0.868 mm at 1 m).
- **`below` and `dock`**: one row in document order, 24 dp apart and centred on the centre of view, at
  `XrUiPlacementConfig.distanceM` (1 m), or with `withinReach` near enough that every corner is within `nearReachM`.
  The tallest card's top is at the larger of the band's top (`belowBandDeg`, which the layout limits keep inside the
  device's field of view) and the keep-out (`centralKeepOutDeg`), both below the centre of view, then lowered until no point of any card is inside
  the keep-out: the inner top corners of cards beside the centre come nearer it than their top edges' middles. This is the side-by-side model of the [layout estimate](spec/validation.md#layout-estimate),
  so a view that passed `V-LAYOUT-001` and `V-LAYOUT-002` fits.
- **`beside-anchor`**: beside its entity, by `BesideAnchor` with `limits.besideAnchorConfig()` from the centre of view
  ([anchoring UI to an entity](entity-anchoring.md)): `entityPose` returns the entity's latest `EntityFix`. The card
  is level with the entity, just past its edge, at its distance kept inside `panelDistanceM`. A side *fits* when the
  card's outer edge is within `maxYawFromGazeDeg` of the centre of view across and its top and bottom within
  `maxPitchFromGazeDeg` up and down: half the device's field of view less 1 degree (`FOV_EDGE_MARGIN_DEG`) on each
  axis the device profile gives, half the view budget on an axis it does not. The rule, in order:
  1. the sides that fit, the right first, then the left;
  2. of those, the first that overlaps none of the row and keeps the view within its horizontal budget; otherwise the
     first, and the row moves aside (the entity stands in the band);
  3. when neither side fits, the card goes in the `below` row instead, in its document order, as a `below` card (the
     keep-out applies to it), `XrUiCardPose.inRowInstead` is true and `XrUiPlacement.notes` says so.

  A card whose entity is not found goes in the row the same way, so a `beside-anchor` card must also fit the band:
  the pre-display probe, which has no entities unless given them, checks it there. A view whose cards fit nowhere in the field of view
  (a tall card that fits beside its entity on neither side and not in the band either) is not shown past it: the
  geometry probe refuses it. The validator's layout estimate checks a `beside-anchor` card against the band as a
  `below` card ([`V-LAYOUT-002`](spec/validation.md#layout-estimate)), so a card too tall for the band is refused
  before the probe runs, whether or not its entity is found.

  In a scene with several similar assets side by side, a card beside one covers its neighbours (beside Pump B it
  reaches Pump C, 17.6 degrees away at 5 m): use a compact `below` card there and let the entity's highlight show
  which one. The pump views do.
- **`hand`** has no pose: it follows the hand, on the hand menu's panel.
- **`world`**: when the limits allow it, a row ahead at `worldDistanceM` (1.5 m), its bottom at the keep-out above the
  centre of view.
- Every distance is kept inside `panelDistanceM`, and every card faces the eye with no roll (a `beside-anchor` card
  turns about the vertical only, as `BesideAnchor` places it).

Each `XrUiCardPose` has the pose, the distance, the metres per dp, the size as drawn and the card's angles from the
centre of view (`leftDeg`, `rightDeg`, `topDeg`, `bottomDeg`), its true angle to the centre (`nearestToCentreDeg`)
and whether it is clear of the keep-out. `XrUiPlacement` adds the in-view span (`spanHDeg`, `spanVDeg`: every card
with a pose except `hand` and `world`), `inBudget` (the span within the view budget: a span, not a window centred on
the gaze) and `clearOfKeepOut`. A flat card tilted back to face the eye bulges a little at its lower corners, so the
measured span can be up to about 1 % wider than the estimate's.

`XrUiSpatialPanels` shows the current view with one SceneCore panel per card at these poses, and returns the
placement. Following the [gotchas](android-xr-gotchas.md#panels), panels have square corners (`cornerRadius` 0), their
drawn scale is read with a `RenderedPanelProbe` and divided out of the size set, and a panel is resized only when the
size it should have changes. The cards are placed again when the view or the head pose changes, not when the head
moves. Input on the panels is the system's pointer, which takes the nearest enabled panel along its ray, drawn or not:
keep the app's decorative panels out of the way ([an empty panel still takes the
pointer](android-xr-gotchas.md#an-empty-panel-still-takes-the-pointer)). To see on a device where pinches go, turn on
the card panels' pointer log before starting the app (`adb shell setprop log.tag.XrToolkitPointer DEBUG`): each card
panel then logs the pointer entering and leaving it, and every press, release and cancel, with whether its view took
it (`adb logcat -s XrToolkitPointer`). The sample shows the pump views this way in Device mode
(`--es uiView pump-sensor`).

### When the wearer moves on

Cards placed once stay where they were placed: a wearer who sits down, stands up or steps aside sees them from
somewhere else, and a row that was below the machine can end up over it. `rememberXrUiDriftingHead` is an opt-in that
places the cards again from the live head. It returns the head to give `XrUiSpatialPanels`: the latched one at first,
then the live one each time `XrUiHeadDrift` says the wearer has changed posture. Turning or tilting the head never
counts: cards placed in the world are meant to stay put while the wearer looks around. Since the eye is in front of
the neck and moves when the head turns, it compares the neck (`XrUiHeadDrift.neck`, a point 0.10 m below and 0.08 m
behind the eye in the head's axes, an approximate model): more than `XrUiHeadDriftConfig.maxMoveM` (0.25 m) from
where it was when the cards were placed, for `dwellMs` (2 s) in a row, tracked all the time. Starting values; tune
them on your device.

```kotlin
val latched = latch.offer(frame, hands.isHeadTracked(), fullSpace)
val head = rememberXrUiDriftingHead(host, latched, hands, busy = { pressing }) { from, to -> Log.i("ui", "placed again") }
val placement = XrUiSpatialPanels(host, session, head, entityPose = { anchor -> fixes[anchor.entityId] })
```

- **Only the cards move.** The entities they are about stay where they are in the world, and the cards are placed
  about them as before, so content the app placed from the latched head (a model, an outline) stays put too.
- **Through the view transition.** The current view is submitted again, so it waits while a hand holds a control in
  the transition's arbiter, and the cards that move fade in at their new place instead of jumping. The new head takes
  effect in the same frame as the view. The fields keep their values.
- **Never in the middle of something.** It waits while a view is waiting or fading in, while a button is armed for its
  second step, and while `busy` says so: the system's pointer claims nothing in the arbiter, so pass what the app knows
  of a press in progress there.
- **Not for an estimated eye.** On the emulator, whose head pose is fixed and not where its camera is, pass no frames.

## Voice, focus and accessibility

- **Voice.** Labels are voice phrases. `host.voiceCommands` lists the current view's buttons and switches that run
  without a confirmation, plus the description's `voice` phrases, as `XrCommand`s for the [voice](voice.md) layer.
  With `host.voiceConfirm` set, it also lists the buttons that need one, whose phrase only
  [arms them](#confirming-without-a-pointer):

  ```kotlin
  LaunchedEffect(voice) { voice.run(commands = { host.voiceCommands }) }
  val heard by voice.heard.collectAsState()
  host.heard = heard   // the heard button is drawn highlighted
  ```

- **No hands, a touchpad or a D-pad.** `host.commands` (the same, without the extra phrases) feeds `XrFocusList` for
  `Presenter.FOCUS_LIST`, or the hand menu. The drawn controls take keyboard and D-pad focus too, and a button that
  needs a confirmation is held with the confirm key.
- **TalkBack.** Buttons and switches have their roles and labels, disabled ones read as disabled; titles are headings;
  a value or a status is read as one item; an icon with a `label` is read by it. Each card is a traversal group. With
  `host.accessibilityConfirm` set, a button that needs a confirmation has custom actions for its two steps.

## Not yet

- **Audit events** (view shown, view rejected, action invoked, fallback used) for an app's audit store.
- **Input arbitration** (`InputArbiter`) between the view's controls and other engines inside the renderer: the app
  claims the hands for the view's engines (the [view transition](#switching-views) reads and releases those claims).
- A confirmation dialog for `CONFIRM`, and an entry in the focus list for an action that needs a confirmation (it is
  held on the drawn button instead).

## Tests

`XrUiPlacementTest` (plain JVM) checks the slot poses: the pump views under every built-in device profile and three
head poses are in budget, clear of the keep-out, inside the distance range, facing the eye and without overlaps, with
one test per slot, and that a floor-level anchored entity gets the row below it, off its angular box and inside the
field of view about the line of sight to it, while the row without such a fix is where it was.
`UiPlaceConformanceTest` writes the `ui-place` cases of [conformance/ui](../conformance/README.md#ui-placement-cases),
which the [Godot plugin](godot.md#slot-poses)'s C# port replays. `XrActionRegistryTest`, `XrUiDataTest`, `XrUiGlyphsTest` and `XrUiHostTest` (plain JVM) cover the registry, data,
placeholders, glyphs, the checks, refusals and commands. `XrUiHostContentTest` (Robolectric) draws views and drives
their controls: missing data, plain text, disabled actions, hold to confirm and switches. `XrUiConfirmStepsTest` (plain
JVM, with the real `VoiceCommands`) and `XrUiConfirmStepsContentTest` (Robolectric) cover the confirmation without a
pointer: the key hold (reached with D-pad keys only), TalkBack's actions and voice, and that a short press, another
key, focus or the window's focus moving away, a key already down, a double tap, another phrase, the timeout and a new
view run nothing. `XrUiViewTransitionTest` (plain JVM) covers the [view transition](#switching-views): the
queue, the timeout, the arbiter's claims released, a pinch held across the swap (with the real engines) firing
nothing, node IDs and shared keys, cards kept within `maxJumpDeg`, the fade and an allocation budget;
`XrUiHostTransitionTest` the host with it, and `ViewTransitionConformanceTest` writes the `view-transition` cases of
[conformance/ui](../conformance/README.md#view-transition-cases). `PumpShotTest` renders the
pump views of [conformance/ui](../conformance/README.md#ui-description-cases), and the fixture with every core node, in
the Additive and Passthrough themes to `toolkit-render/build/screenshots` (or `-PrenderScreenshots=<dir>`).
`RenderedSizeTest` (Robolectric, native graphics) measures the drawn pump views and the every-node fixture against the
layout estimate: no card taller than its estimate at its estimated width, every button's face at least 58 dp and
every switch 48 dp tall, 12 dp
between controls in a row. `XrUiProbeTest` and `XrUiPreDisplayCheckTest` cover the probe and the default check on the
five built-in device profiles (exactly once, a neighbour triggered, out of reach, too small, out of the field of view,
in the keep-out); `SimSweepTest` runs the full check with simulated hands; `ProbeBudgetTest` measures a probe's
allocations, and `SubmitLatencyTest` the time from submit to the swap and that none of it runs on the main thread.
`XrUiKitHostTest` (plain JVM, with a test kit) checks that a host without kits shows every pump view,
its commands, checks and poses as before; that an installed kit draws its nodes, its 3D content is no card, its sizes
are what the checks and poses use, a newer declared minor shows the fallbacks, its check refuses a view, and that
fields and speech go where this page says. `XrUiKitContentTest` (Robolectric) draws a kit's node in its card.
