# Input modality

Which way the user is interacting right now: a fingertip, a hand ray, gaze and pinch, a controller, a mouse, a touch
screen, focus keys, voice or dwell. Hints and presenters can follow it, for example the dock instead of the hand menu
while a controller or mouse is in use, or no hand coach while the user is on a mouse. Package
`com.datamesh.xr.toolkit.input` (toolkit-core), plus two adapters in toolkit-solvers and toolkit-ui.

The names follow the Android XR Interaction Framework (AXRIF) where it has one (its interaction and pointer types);
`FOCUS`, `VOICE` and `GAZE_DWELL` are the toolkit's own. The switching rule is the toolkit's, not AXRIF's: AXRIF does
not publish its rules, so this one is kept simple, testable and overridable.

## The tracker

```kotlin
val tracker = InputModalityTracker(ModalityConfig(), clock = SystemClock::uptimeMillis)

// For every effective input: a hover, press, key, pointer event or recognised command.
tracker.report(InputModality.HAND_POKE)

val active by tracker.active.collectAsState()   // InputModality? (null until the first report)
```

| `ModalityConfig` field | Default | Meaning |
|---|---|---|
| `enabled` | all | Modalities the tracker may switch to; reports of the others are ignored |
| `useHeadForGaze` | `true` | Gaze aims with the head (the only option until eye tracking is open to apps). The tracker does not read it; it is there for the code that turns gaze into input |
| `holdMs` | 800 | How long a new modality must keep being reported before it becomes active; 0 switches on the first report |

The defaults are starting points; tune them on a device.

- The first report becomes active at once.
- Another modality becomes active when it is reported again at least `holdMs` after its first report, with no report of
  the active one in between. A report of the active modality cancels the change, so two inputs used together keep
  the one already active, and a stray event does not flip the UI.
- A modality reported only once (a single voice command) does not take over.
- `override(modality)` sets `active` until `override(null)`, for example from a settings switch. Reports still update
  the automatic choice underneath, which shows again when the override ends.

A report of the active modality (the usual case, every frame) neither reads the clock nor allocates. Call the tracker
from one thread. Report only effective input,
not mere tracking: a hand that is tracked but not hovering or pressing anything should not keep `HAND_POKE` active.

## Where modalities come from

| Input | Adapter | Result |
|---|---|---|
| The toolkit's interactors (`InteractionState.hoveredBy`, `pressedBy`) | `Interactor.toInputModality()` (toolkit-core) | `POKE` → `HAND_POKE`, `FAR_RAY` → `HAND_RAYCAST`, `GAZE_DWELL`, `VOICE`, `FOCUS` → the same name, `TOUCH` → null |
| A SceneCore `InputEvent` (an entity with an `InteractableComponent`) or a Compose for XR `SpatialInputEvent` | `InputEvent.Source.toInputModality()` (toolkit-solvers) | `CONTROLLER`, `MOUSE`, `HANDS` → `HAND_RAYCAST`, `GAZE_AND_GESTURE` and `HEAD` → `GAZE_PINCH`, `UNKNOWN` → null |
| A Compose pointer event on a 2D panel | `PointerType.toInputModality()` (toolkit-ui) | `Mouse` → `MOUSE`, `Touch` → `SURFACE_TOUCH`, anything else → null |

Null means "not certain": do not report it, so the active modality stays as it is.

Controllers and mice have no pose or button stream in Jetpack XR; the system reports them only as
SceneCore input events, so the toolkit labels and observes them and does not map controller buttons. Their rays count
as `InteractorKind.FAR_RAY` in an `InteractionState`; the tracker gives the actual modality.

### Spatial panels

A Compose pointer type cannot tell a controller or hand ray on a panel from other input. A `SpatialPanel`'s
`interactionPolicy` can: it receives a `SpatialInputEvent` with the system's source for every hover and press on the
panel, and the panel's own Compose clickables keep working. (In compose-xr 1.0.0-rc02 `SubspaceModifier.interactable`
is not public; the `interactionPolicy` parameter is.)

```kotlin
SpatialPanel(
    SubspaceModifier.width(600.dp).height(400.dp),
    interactionPolicy = object : InteractionPolicy {
        override val isEnabled = true
        override fun onInputEvent(inputEvent: SpatialInputEvent) {
            inputEvent.source.toInputModality()?.let(tracker::report)
        }
    },
) { /* the panel's Compose content */ }
```

On the Android XR emulator, the emulator's mouse on such a panel arrives with source `MOUSE` (hover enter, move and
exit, down, move, up) while the panel's Compose button still clicks, and Compose sees `PointerType.Mouse`. Hands and
controllers have not been checked on a device yet. Input injected with `adb shell input` goes straight to the window
and produces no SceneCore event.

## Presenters

`PresenterPolicy.decide(mode, availability, handSeen, sinceModeMs, dockRequested, focusOnly, modality, noHandMs)`
(toolkit-commands) is the `focusOnly` overload plus the active modality: when the result would be the hand menu but
the modality is `CONTROLLER` or `MOUSE`, it returns the dock with no fallback (the caller knows the reason from the
modality). Any other modality, or null, changes nothing. See [commands](commands.md#presenters).

## Godot

The Godot plugin's core has the same `InputModality`, `ModalityConfig` and `InputModalityTracker` (an `Active`
property and an `ActiveChanged` event instead of the `StateFlow`), and its `XrInputModality` node reports Godot's
mouse, touch, focus-key, gamepad and XR controller input plus the add-on's own nodes. See
[Godot plugin](godot.md#input-modality-and-arbitration).

## Not included

- No copy of AXRIF's transition rules, no controller button mapping, no eye-tracking adaptation.
- The simulator has no modality command: simulated hands already produce `POKE` and `FAR_RAY` interactors, and tests
  call `report` directly.

The sample's **Modality** tab plays a script through the tracker (hand, mouse, a single voice command, controller,
D-pad) and shows what a hand-menu screen would present; `ModalityShotTest` renders `modality-mouse.png`.
