# Accessibility

Every interactive toolkit component works with TalkBack and keeps a minimum target size. The library ships no UI
strings, so every word TalkBack reads comes from your labels and arguments.

## Semantics

| Component | TalkBack reads |
|---|---|
| `PressableButton`, dialog actions | A button named by the command's label; "disabled" when `enabled = false`. The icon is decorative |
| `DockButton`, `CommandDock` | The same; the dock's buttons are one traversal group |
| `XrToggleButton`, `XrSwitch`, the `NearMenu` pin | A switch named by its label, on or off |
| `XrCheckbox` | A checkbox named by its label, checked or not |
| `XrProgress` | A progress bar named by its required `label` (also when `showLabel = false`); `valueText`, or the percentage, as its state |
| `HandMenu` | Its buttons as one traversal group, in layout order |
| `XrDialog` | A pane titled with the dialog title (announced when it appears), the title as a heading, then body and actions |
| `XrSlate` | The title as a heading, then the content |
| `XrTooltip` | One item: its text. The connector is decorative |
| `XrPageDots` | Nothing by default. Pass `stateDescription` in your language, for example `XrPageDots(1, 5, stateDescription = "Page 2 of 5")` |
| `Modifier.xrGlass`, `Modifier.glass` | Nothing: surfaces are visual only |

The toolkit's controls follow one convention, which your own components can copy:

- Set a `Role` (Button, Checkbox, Switch, Tab...) and use the visible text as the label, or a `contentDescription`
  when there is none. Prefer `clickable(role = ...)`, `toggleable` and `selectable`, which set role, state and the
  disabled flag for you.
- Pick the role by what the control does: `Role.Switch` for anything that turns something on or off (toggle buttons,
  switches, the near menu's pin), `Role.Checkbox` only for a checkbox (a choice that is ticked, usually in a list of
  options). There is no tri-state (mixed) checkbox yet.
- Use `stateDescription` for state the role does not imply, and `progressBarRangeInfo` for sliders and progress.
- Give every non-interactive indicator a name too: `XrProgress` takes a required `label`.
- Mark disabled controls disabled (`enabled = false`), not just dimmed.
- Give decorative icons `contentDescription = null`.

## 3D content

TalkBack reads panels through their Compose semantics, as above. Content that is not a panel needs a description of
its own, and changes nobody sees on a panel (an object grabbed, content placed) need an announcement.

| Content | Give it a name with |
|---|---|
| A SceneCore entity (a 3D model, a panel entity, an anchored card) | `entity.contentDescription = "..."` (public in SceneCore 1.0). An empty string removes it |
| Compose for XR subspace content | `SubspaceModifier.semanticsSubspace { contentDescription = "..." }`, which sets the same entity property |
| `XrDirectionalArrow` | Its own `contentDescription` parameter: read only while the arrow shows, when the target is out of view |

The toolkit does not wrap `Entity.contentDescription`; set it directly, once per entity and text (not every frame).
SceneCore implements it as an invisible, focusable view added to the activity's window, and setting it with no
activity throws `IllegalStateException`. Your texts, in your app's language: the library has none.

### Announcements

`XrAnnouncer` makes TalkBack say something that has no visible text, for example when `ManipulationState.started` or
`ended` is true, or when `TapToPlace.confirm` succeeds. Put one `XrAnnouncerHost` in any panel that stays shown; it is
two invisible, polite live regions.

```kotlin
val announcer = rememberXrAnnouncer()
// in the main panel:
XrAnnouncerHost(announcer)
// in the frame loop:
if (state.started) announcer.announce(grabbedText)   // your strings
if (state.ended) announcer.announce(releasedText)
```

It does not use `View.announceForAccessibility`, which is deprecated in API 36 (Android 16). The same text announced
twice in a row is read twice: each announcement goes to the other live region and the previous one is emptied.
Announcements are polite, so they wait for what TalkBack is saying; keep them short and make them only for changes
the wearer caused or needs to know about.

The sample's Device mode uses both on its Manipulation page (the card's description; "grabbed" and "released") and its
Placement page (the card's description, which changes once placed; "placed").

### On Android XR

Observed on the Android XR emulator with TalkBack on (no hardware yet):

- Entity descriptions are exposed. The sample's Manipulation card and Placement card each appear in the accessibility
  tree as a focusable node carrying the description, inside the window of the panel the entity belongs to, with the
  panel's bounds. Before anything was placed, the Placement card read its preview description.
- Whether TalkBack reaches those nodes by exploring the space, or only by swiping through the windows in order, was
  not determined: on the emulator TalkBack's keyboard navigation moves through the system's windows as well, and the
  emulator has no hands to explore with.
- Announcements were not heard on the emulator: grabbing needs hands, and the confirm button could not be reached
  reliably with TalkBack's keyboard navigation. The announcer's live regions and the repeat rule are covered by the
  unit tests; hearing them is on the list for the first device run.

## Target size

`XrTargetSize.Minimum` is 48 dp, Android's accessibility minimum for touch targets. On a panel a metre or more away,
gaze and pinch are less precise than touch, so treat it as a floor, not a target. `PressableButton` and `DockButton` never draw smaller,
whatever size you pass; the toolkit's own sizes (96 dp hand-menu buttons, 64 dp dock rows) are well above it.
For your own elements, `Modifier.xrMinTargetSize()` grows the hit area without changing larger content.

## Keyboard, D-pad and touchpad

The toolkit's buttons and controls are Compose clickables, so a keyboard, D-pad or touchpad focuses them and Enter or
the D-pad centre clicks them, once per press. Focus draws the hovered look plus a full accent outline in the glow
ring: `PressableButton` (also in the hand menu, near menu, dialog and app bar), `DockButton` and `CommandDock` (the
heard look, its ring in the accent), `XrToggleButton`, `XrCheckbox`, `XrSwitch`, `XrListItem`, `XrToggleCollection`
and the near menu's pin switch. `XrSlider` is focusable too: left and right change its value (see
[controls](controls.md#poke-and-far-pointer)). In `CommandDock` left and right move between the enabled buttons; disabled ones are skipped.

The outline appears only with real focus. Compose lets a clickable take focus only outside touch mode, so touch never
shows it, and no component asks for focus on its own: with nothing focused everything draws exactly as before. On a
device the first key press leaves touch mode and focuses the first control; a touch or mouse click does not move
focus. The hand coach's dismiss target and the diagnostics panel's header take
focus with the default Material indication, without the outline.

To drive your own controls, or to feed an `InteractionRegistry`, use `Modifier.xrFocusState` (a state hovered by
`InteractorKind.FOCUS`); the `InteractionState` forms of `PressableButton` and `DockButton` draw that state as focus.
`FocusTest` in toolkit-ui moves focus with key input and checks clicks and looks; the sample's `FocusShotTest`
renders `focus-<preset>.png`.

The one exception to "nothing asks for focus" is `XrFocusList`, the presenter for screens driven only by a touchpad
or D-pad: it takes focus as soon as it appears (in touch mode too) and shows it on its initial command. See
[commands](commands.md#focus-list). `XrFocusRow`, its horizontal layout, does the same unless it is given
`requestFocus = false` ([focus row](commands.md#focus-row)).

## Actions that need a confirmation

A hold to confirm must never need a pointer. The [renderer](render.md#confirming-without-a-pointer)'s buttons for
actions that need a confirmation take every input, each with an explicit second step:

- **Keyboard, D-pad and touchpad**: hold the confirm key (Enter, the numeric keypad's Enter, the D-pad centre or Space)
  on the focused button for the same time as a pointer, with the same bar. A short press, another key, focus or the
  window's focus moving away, and a key that was already down cancel.
- **TalkBack**: a custom action arms the button and shows and announces a prompt; a second custom action, there only
  while it is armed, runs it. A double tap never does. Arming ends after a timeout, on its cancel action and on any
  other control.
- **Voice**: the button's phrase arms it and shows the prompt; the confirm word said on its own runs it. Any other
  phrase and the timeout cancel.

The names of the TalkBack actions, the prompts and the confirm words are yours (`XrUiAccessibilityConfirm`,
`XrUiVoiceConfirm`): until you set them, only the key hold is on. To build the same for your own hold-to-confirm
control, feed `HoldToConfirm` from both the pointer and the confirm key, and add custom actions with
`Modifier.semantics { customActions = ... }`.

## Labels are voice phrases

A command's label is also what the user says (see [voice](voice.md)), so labels never shrink below 14 sp: they wrap
to a second line instead. Keep them short and distinct.

## High contrast

`XrThemes.HighContrast` meets WCAG AAA (7:1) for all text on its own fills, with opaque plates and thicker edges.
Offer it as a setting; see [themes](themes.md) for the measured ratios. The fixed command dock (`CommandDock`,
`DockButton`) follows the theme like every other component.

## Testing

`SemanticsTest` in toolkit-ui runs the components on the JVM (Robolectric and Compose UI test) and checks roles,
labels, disabled state, headings, pane titles, state descriptions, target sizes and the announcer's live region;
`XrAnnouncerTest` checks that a repeated announcement moves to the other live region. `XrUiConfirmStepsContentTest` in
toolkit-render holds a button with the confirm key and confirms one through its TalkBack actions. Add the same kind of
test for your own screens.
