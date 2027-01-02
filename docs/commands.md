# toolkit-commands

Commands defined once and shown by any presenter, plus the hand-menu logic. Package
`com.datamesh.xr.toolkit.commands`.

## XrCommand

```kotlin
XrCommand(label = "Next", icon = Icons.Rounded.Refresh, style = CommandStyle.TONAL, enabled = true, heard = false) { next() }
```

- `label` is also the voice phrase, so it must be unique among the commands shown together.
- `style` is one of `FILLED` (the main action; at most one per bar), `TONAL`, `TEXT` (close, back, more) or `DANGER`.
- `heard` highlights the command after your speech recognizer matched it.

toolkit-voice matches recognised speech to these labels (`CommandMatcher`, with optional aliases) and runs the
command; see [voice.md](voice.md).

## Presenters

`PresenterPolicy.decide(mode, availability, handSeen, sinceModeMs, dockRequested, noHandMs = 5000)` returns
`Decision(presenter, fallback)`:

- `MenuMode.FIXED`: always the dock.
- `MenuMode.HAND`: the hand menu, unless there is no hand tracking (`NO_TRACKING`), the permission is refused
  (`NO_PERMISSION`), or no hand was seen for `noHandMs` (`NO_HAND`, for example with gloves). Lowered hands do not
  bring the dock back. An explicit request (`dockRequested`) does.

The overload `decide(mode, availability, handSeen, sinceModeMs, dockRequested, focusOnly, noHandMs = 5000)` returns
`Decision(Presenter.FOCUS_LIST)` when `focusOnly` is true: the screen has no hands and no spatial UI (for example a
monocular display driven by a touchpad or D-pad), so the menu mode does not apply. With `focusOnly` false it returns
exactly what the original does.

The overload with a further `modality: InputModality?` (after `focusOnly`) follows the active
[input modality](input-modality.md#presenters): with a controller or mouse in use, the hand menu gives way to the dock
(no fallback; the reason is the modality). Null or any other modality changes nothing.

`Presenter.FOCUS_LIST` is new in 0.5: a `when` over `Presenter` that lists every constant (with no `else`) needs one
more branch.

## Focus list

`XrFocusList` (toolkit-ui) shows the commands for `Presenter.FOCUS_LIST`: a vertical list for one-dimensional input.

```kotlin
when (decision.presenter) {
    Presenter.FOCUS_LIST -> XrFocusList(commands, Modifier.width(320.dp), initialFocus = 0)
    Presenter.DOCK -> CommandDock(commands, CommandBar.CardWidth.dp)
    Presenter.HAND_MENU -> HandMenu(commands, menu.visuals)
    Presenter.VOICE_ONLY -> Unit
}
```

- The list asks for input focus when it first appears (in touch mode too, unlike the other components), on the
  command at `initialFocus`, or the nearest enabled one after it, else before it.
- D-pad up and down move focus between the enabled commands; disabled ones are skipped. At either end the key is left
  to the screen, so focus can move on to whatever lies beyond the list. A touchpad swipe moves focus when the system
  delivers it as D-pad keys.
- Enter, the numeric keypad's Enter or the D-pad centre runs the focused command once per press (on key up). Touch and
  the system pointer run any enabled command directly and do not move focus.
- The focused command draws the hovered look with a full accent outline, as the toolkit's buttons show keyboard focus;
  `XrCommand.heard` is still only for voice. A long list scrolls to keep the focused command in view.

To draw the items yourself, for example with Jetpack Compose Glimmer's `Button`, use the slot overload. Apply the
`modifier` it passes to the item's root: it keeps the item's own focus target out of focus (so the confirm key reaches
only the list and runs the command once) and lets the list scroll the item into view. The list runs the command on the
confirm key; the item runs it on a click.

```kotlin
XrFocusList(commands, initialFocus = 0) { command, focused, modifier ->
    MyButton(command.label, highlighted = focused, enabled = command.enabled, onClick = command.onClick, modifier = modifier)
}
```

The sample's Focus list tab plays a scripted D-pad on it and on a focus row above it; `FocusListShotTest` renders
`focus-list-<preset>.png` and the demo, `FocusRowShotTest` renders `focus-row-<preset>.png`.

### Focus row

`XrFocusRow` is the horizontal layout of the same presenter, for a row of commands under a card or a step (no new
`Presenter` constant). The rules are the list's, turned on their side:

- D-pad left and right move focus between the enabled commands, skipping disabled ones; in a right-to-left layout they
  are mirrored, so the key moves the way it points. At either end the key is left to the screen.
- Up and down are always left to the screen, so focus can move off the row to the controls above and below it.
- The confirm key runs the focused command once per press; touch and the system pointer run any enabled command.
- The row remembers the focused command while focus is elsewhere, and does not scroll: the default items share its
  width equally.

Two parameters differ from `XrFocusList`:

- `requestFocus` (default true): whether the row asks for focus when it first appears. Pass false when another control
  on the screen should have the first focus, such as a text field or a list above the row; the row then takes focus
  when the user moves to it. To ask for focus again when the row's content changes (a new step), wrap it in `key`.
- The slot runs in a `RowScope`, so an item can take `Modifier.weight(1f)` for equal widths.

```kotlin
key(step.id) {
    XrFocusRow(step.commands, Modifier.fillMaxWidth(), requestFocus = false) { command, focused, modifier ->
        MyButton(command.label, highlighted = focused, enabled = command.enabled, onClick = command.onClick,
            modifier = modifier.weight(1f))
    }
}
```

## HandMenuEngine

```kotlin
val engine = HandMenuEngine(
    palmUp = PalmUpConfig(),
    poke = PokeConfig(),
    constraint = HandConstraintConfig.DEFAULT,
    smoothingHalfLifeMs = 60,
    farSelect = null,          // FarPointerConfig() turns far select on; off by default
    pokeWinsWithinM = 0.07f,
)
val state = engine.update(frame, buttonCount, enabled = { true }, metresPerDp = 0.000347f)
// state.shown, state.side, state.pose (panel centre, +Z to the eye), state.widthDp/heightDp, state.visuals, state.clicked
// with far select on: state.farRay, state.farHit
```

**Far select** (optional): with `farSelect` set, the other hand's ray and pinch select menu buttons from a distance
(hover glows, pinch presses, the release clicks). Poke wins: while that hand's index tip is over the menu and within
`pokeWinsWithinM` of its face, far select is suspended. Far select is off by default, because a hand menu in an
interactive `SpatialPanel` is already pinch-clickable through the system. Turning it on there would fire buttons
twice. Turn it on only when the menu's panel does not get system input. See [far-interaction.md](far-interaction.md).

### System gestures

Android XR has a system gesture of its own: the palm turned toward the user, then a pinch, opens the launcher or goes
home (the exact gesture and its hint differ between devices and system versions). The hand menu's trigger, an open
palm toward the eye, is the first half of it, so on some devices raising the palm for the menu may show the system's
hint, and pinching with that palm up may leave the app. Check this on every device you ship on. Options that lower the
risk (all off or unchanged by default):

- `PalmUpConfig.dwellMs` (default 300 ms): a longer hold before the menu shows, so a passing palm does not raise it.
- `HandMenuEngine.menuSides` (default both hands): limit the menu to one hand, for example `setOf(HandSide.LEFT)`, if
  the system gesture is on the other hand or the wearer uses one hand for it.
- `HandMenuEngine.pinchSuppressM` (default 0, off): a palm whose thumb and index tips are closer than this does not
  raise the menu, and a shown menu hides at once when its own hand pinches. About 0.035 m (the pinch release distance)
  is a starting point. The menu is operated by the other hand, so this does not get in the way of poking it.
- Fall back to the fixed dock (`MenuMode.FIXED`, `PresenterPolicy`) or voice where the conflict cannot be avoided.

```kotlin
val engine = HandMenuEngine(palmUp = PalmUpConfig(dwellMs = 500)).apply {
    menuSides = setOf(HandSide.LEFT)
    pinchSuppressM = 0.035f
}
```

### Four fingers forward, palm up

`FourFingerPalmUpRecognizer` (opt-in, toolkit-core) recognises index to little roughly extended and together, the palm
facing up, the fingers pointing forward away from the body with the hand out in front, on either hand; the thumb is not
checked. Its use in the toolkit is as a hands-free "Hold to talk" ([voice](voice.md#push-to-talk-or-keep-listening)):
wire its rising edge to `PushToTalk.press()` and its falling edge to `release()`.

- **Lenient.** A finger counts as extended from 0.85 straightness to start and 0.75 to stay on
  (`FourFingerPalmUpConfig`), fingertips within 5 cm of their neighbours (6.5 cm to stay on), the palm's normal within
  45 degrees of straight up (60 to stay on), the fingers from 40 degrees below level to 35 above and within 60 degrees of
  the way the head faces, the palm at least 0.2 m ahead of the eye. On an XREAL Aura a finger held out reads 0.97 to
  1.00 and a curled one 0.45 to 0.72, so 0.85 leaves room for a relaxed hand. It starts after 200 ms and ends 300 ms
  after the pose is lost. Starting values: tune them on your device.
- **Never during a pinch**, and never while `update` is told it is `blocked` (a press or hold on the UI).
- **Against the palm-up menu.** The hand menu's trigger (`PalmUpRecognizer`, [system gestures](#system-gestures)) is a
  palm turned toward the face, near the body, and the system's home gesture is that, then a pinch. This gesture has
  the palm facing up and the fingers forward with the hand out in front, and it never starts in the menu's pose. The
  other way round does not hold: over 36 positions of this pose (the palm 0.25 to 0.45 m ahead, 0.2 to 0.4 m below the
  eye, the fingers 30 degrees down to 30 up) the palm-up recogniser also shows in 15. An app with both decides which
  wins: the pump example has no hand menu, so the gesture wins there; an app with one can pass the menu's state as
  `blocked`, or keep the menu on the dock or on the other hand (`menuSides`).

`update` allocates nothing. Not ported to the Godot plugin.

`metresPerDp` is the menu's real scale. `HandMenuEngine.HandMenuScale` (0.4) times 0.868 mm per dp gives buttons of
about 33 mm, close to MRTK3's hand menu.

## Layout

- `HandMenuLayout` sets the grid: 96 dp buttons, an 8 dp gap and 12 dp padding, with 2 columns up to 4 buttons and 3
  columns after that (8 at most). Both the drawing and the poke hit test use these numbers.
- `CommandBar` sets the dock rules: five equal slots under a 560 dp card and 64 dp height. When any label wraps,
  every button gets one line taller.
