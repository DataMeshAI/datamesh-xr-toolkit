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

The toolkit does not run a speech recognizer for you yet (a pluggable voice layer is on the roadmap). Match recognized
text against the labels; the sample's `matchCommand` shows a simple approach.

## Presenters

`PresenterPolicy.decide(mode, availability, handSeen, sinceModeMs, dockRequested, noHandMs = 5000)` returns
`Decision(presenter, fallback)`:

- `MenuMode.FIXED`: always the dock.
- `MenuMode.HAND`: the hand menu, unless there is no hand tracking (`NO_TRACKING`), the permission is refused
  (`NO_PERMISSION`), or no hand was seen for `noHandMs` (`NO_HAND`, for example with gloves). Lowered hands do not
  bring the dock back. An explicit request (`dockRequested`) does.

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

`metresPerDp` is the menu's real scale. `HandMenuEngine.HandMenuScale` (0.4) times 0.868 mm per dp gives buttons of
about 33 mm, close to MRTK3's hand menu.

## Layout

- `HandMenuLayout` sets the grid: 96 dp buttons, an 8 dp gap and 12 dp padding, with 2 columns up to 4 buttons and 3
  columns after that (8 at most). Both the drawing and the poke hit test use these numbers.
- `CommandBar` sets the dock rules: five equal slots under a 560 dp card and 64 dp height. When any label wraps,
  every button gets one line taller.
