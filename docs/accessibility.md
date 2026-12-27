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
and the near menu's pin switch. In `CommandDock` left and right move between the enabled buttons; disabled ones are skipped.

The outline appears only with real focus. Compose lets a clickable take focus only outside touch mode, so touch never
shows it, and no component asks for focus on its own: with nothing focused everything draws exactly as before. On a
device the first key press leaves touch mode and focuses the first control; a touch or mouse click does not move
focus. `XrSlider` does not take focus yet; the hand coach's dismiss target and the diagnostics panel's header take
focus with the default Material indication, without the outline.

To drive your own controls, or to feed an `InteractionRegistry`, use `Modifier.xrFocusState` (a state hovered by
`InteractorKind.FOCUS`); the `InteractionState` forms of `PressableButton` and `DockButton` draw that state as focus.
`FocusTest` in toolkit-ui moves focus with key input and checks clicks and looks; the sample's `FocusShotTest`
renders `focus-<preset>.png`.

The one exception to "nothing asks for focus" is `XrFocusList`, the presenter for screens driven only by a touchpad
or D-pad: it takes focus as soon as it appears (in touch mode too) and shows it on its initial command. See
[commands](commands.md#focus-list).

## Labels are voice phrases

A command's label is also what the user says (see [voice](voice.md)), so labels never shrink below 14 sp: they wrap
to a second line instead. Keep them short and distinct.

## High contrast

`XrThemes.HighContrast` meets WCAG AAA (7:1) for all text on its own fills, with opaque plates and thicker edges.
Offer it as a setting; see [themes](themes.md) for the measured ratios. The fixed command dock (`CommandDock`,
`DockButton`) follows the theme like every other component.

## Testing

`SemanticsTest` in toolkit-ui runs the components on the JVM (Robolectric and Compose UI test) and checks roles,
labels, disabled state, headings, pane titles, state descriptions and target sizes. Add the same kind of test for
your own screens.
