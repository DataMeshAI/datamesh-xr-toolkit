# Hand coach

New users of a hands-only device often do not know which gesture to try. The hand coach shows an animated,
translucent hand looping a gesture (palm up, pinch, poke) with a hint you write, and goes away once the user does
something. Package `com.datamesh.xr.toolkit.ui.coach` in toolkit-ui.

## When it shows: `HandCoachPolicy`

A small state machine on a clock you pass in (milliseconds), so it is unit-tested with a virtual clock.

| Situation | Coach |
|---|---|
| First use, `firstUseDelayMs` (1.5 s) after start | Shows, and stays until the user interacts or dismisses it. A tracked hand alone does not hide it |
| After first use, `idleMs` (20 s) with no tracked hand and no interaction | Shows again; hides as soon as a hand is tracked, the user interacts, or dismisses it |
| Dismissed `maxDismissals` (2) times | Never shows again |

```kotlin
val policy = remember { HandCoachPolicy(HandCoachConfig(), startMs = SystemClock.uptimeMillis()) }
LaunchedEffect(hands) {
    hands.frames.collect { f ->
        visible = policy.update(f.timeMs, handTracked = f.left?.tracked == true || f.right?.tracked == true)
    }
}
// When anything is pressed, pinched, poked or spoken:
policy.onInteraction(SystemClock.uptimeMillis())
```

To carry the state across sessions, store `policy.dismissals` and `policy.firstUse` (for example in DataStore) and pass
them back to the constructor. The defaults in `HandCoachConfig` are starting points: tune them with your users.

## Drawing it: `XrHandCoach`

```kotlin
XrHandCoach(
    text = stringResource(R.string.coach_palm_up),     // your hint, in your app's language
    visible = visible,
    gestures = listOf(HandCoachGesture.PALM_UP),        // or PINCH, POKE; several loop in turn
    dismissLabel = stringResource(R.string.got_it),
    onDismiss = { policy.dismiss(SystemClock.uptimeMillis()) },
)
```

- The hand is the toolkit's hand model (`HandShapeModel` in toolkit-core, the same model the simulator uses) posed by a
  pure function per gesture and drawn in perspective in the theme's accent colour. `side` picks the hand and `loopMs`
  the loop length (2.4 s); `handSize` the drawing's size.
- It fades in and out with `visible`. Place it where it does not cover what the user should reach for, for example
  above the panel.
- TalkBack: the hand is decorative; the hint is a polite live region (announced when the coach appears) and the
  dismiss button is a `Role.Button` of at least 48 dp.

## Hand shapes in toolkit-core

`HandShape` (per-finger curls and a pinch amount, with `OPEN`, `POINTING`, `AIMING` and `PINCHING`) and
`HandShapeModel.joints(side, palm, shape)` give the 26 joints of a plausible adult hand. They are pure Kotlin and ship in
release builds; toolkit-sim's `SimHandModel` and `FingerCurls` delegate to them.

## Device notes

The timings and the drawing were checked in unit tests and Robolectric screenshots only. On a device, check that the
hint is readable at the panel's distance and that the coach does not cover the hand menu or the system's own hints.
