---
name: datamesh-xr-toolkit
description: Guidelines for building native Android XR apps (Kotlin, Jetpack Compose, Jetpack XR) with DataMesh XR
  Toolkit. Covers commands defined once and shown as a dock, a palm-up hand menu and voice phrases; fingertip poke and
  far pinch on toolkit targets; placement and solvers; themes for additive and passthrough displays; and the hand
  simulator, recording replay and Robolectric screenshots that verify a change without a headset. Use when an Android
  XR app depends on com.datamesh.xr, or needs a hand menu, pressable buttons, voice-first commands or simulated-hand
  tests. Don't use for display glasses projected from a phone (use Jetpack Compose Glimmer), for standard spatialised
  Material components (use Material Design for XR), or for Unity apps.
license: Apache-2.0
metadata:
  author: DataMesh
  keywords:
  - DataMesh XR Toolkit
  - Android XR
  - Jetpack XR
  - hand menu
  - poke
  - far pinch
  - voice commands
  - XrCommand
  - SimulatedHandSource
  - additive display
---

# DataMesh XR Toolkit

A small Kotlin library (`com.datamesh.xr:<module>`) that adds what the Android XR platform lacks: palm-up hand menus,
fingertip poke, far pinch on targets the app hit-tests itself, voice-first commands, solvers, themes for see-through
displays, and a hand simulator. Every public symbol has KDoc and each module has one docs page; read the page (see
[references/docs.md](references/docs.md)) before guessing at behaviour.

## When to use what

| Need | Use |
|---|---|
| Ray and pinch on ordinary Compose UI in a 2D or spatial panel | The system: it already clicks `clickable`s. Add nothing |
| Navigation bars, rails, dialogs and toolbars spatialised as orbiters and panels on a headset | [Material Design for XR](https://developer.android.com/jetpack/androidx/releases/xr-compose-material3) |
| A UI for display glasses projected from a phone (touchpad and voice input) | [Jetpack Compose Glimmer](https://developer.android.com/jetpack/androidx/releases/xr-glimmer), not this toolkit's components |
| A hand menu on the palm, poke buttons, far pinch on SceneCore entities or your own targets | This toolkit (`toolkit-commands`, `toolkit-ui`, `toolkit-core`) |
| One command list shown as a dock, a hand menu and voice phrases | This toolkit (`XrCommand`, `toolkit-voice`) |
| Follow, pin, tap to place, constant view size, object manipulation | This toolkit's solvers; anchors and rendering stay with Jetpack XR ([placement](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/placement.md#jetpack-xr-or-the-toolkit)) |
| Testing hand input with no headset | `toolkit-sim` (debug builds only) and `RecordedHandSource` |

## Setup

The current version is the `val xrToolkit` in the block below. All `com.datamesh.xr` modules are released together: use one version for all of them
(newer releases: [Maven Central metadata](https://repo1.maven.org/maven2/com/datamesh/xr/toolkit-core/maven-metadata.xml)).

```kotlin
// app/build.gradle.kts (compileSdk 37.1, Android Gradle Plugin 9.1+, Kotlin 2.2+, minSdk 30)
dependencies {
    val xrToolkit = "0.14.0"
    implementation("com.datamesh.xr:toolkit-ui:$xrToolkit")      // brings commands, solvers and core
    implementation("com.datamesh.xr:toolkit-voice:$xrToolkit")   // optional: speech to commands
    debugImplementation("com.datamesh.xr:toolkit-sim:$xrToolkit") // simulated hands: never in release builds
}
```

The plugins, repositories, compileSdk syntax, test options and known-good versions of Compose, JUnit and Robolectric
are in [references/project-setup.md](references/project-setup.md).

For a new app, start from the [starter template](https://github.com/DataMeshAI/datamesh-xr-toolkit/tree/main/templates/starter):
it has a theme, commands, a dock, a hand menu, voice, debug-only simulated hands with an adb receiver, and a
screenshot test.
The [tutorials](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/tutorials/README.md) walk through it step by step (hand menu, voice, content on a wall,
simulated hands and replay), each ending with a test that shows it works.

## Hard rules

1. **One activation per button.** Never give a `FarPointer` (or `HandMenuEngine(farSelect = ...)`) a target that
   already gets system input, such as Compose buttons on an interactive `SpatialPanel`: one pinch would click twice.
   Far select on the hand menu stays off (the default) unless its panel gets no system input. To stop the ray at a
   system panel, give `FarPointer` a `FarTarget(pose, emptyList(), bounds)` with no buttons.
   ([one activation per button](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/far-interaction.md#one-activation-per-button))
2. **Define each command once, as an `XrCommand`.** The same list feeds `CommandDock`, `HandMenu` and
   `VoiceCommands`. The label is the voice phrase, so labels are unique among the commands shown together. Do not
   build a separate button row or a separate phrase table.
3. **No light fills on additive displays.** On optical see-through displays black is transparent and light is the
   ink: keep plates near-black with luminous edges and bright text. Use the theme's tokens
   (`LocalXrTheme.current.colors`) or a preset (`XrThemes.Additive`, `XrThemes.HighContrast`), never hard-coded white
   or pastel surfaces. On passthrough headsets use `XrThemes.Passthrough`.
   ([themes](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/themes.md))
4. **No full-screen backgrounds in AR.** On optical see-through glasses, in content over the room, and under the rule
   profile `RuleProfiles.IndustrialGlasses`, do not cover the whole view with an opaque or black layer (or a camera
   preview): it hides the room on passthrough and is pointless on additive displays. Put content on small cards
   (`XrSlate`) and panels sized to it. Only a fully immersive app on a headset (`RuleProfiles.ImmersiveVR`) may use
   full-view panels; a mixed-reality game (`RuleProfiles.MixedRealityGame`) may put UI in the scene but not over the
   centre of view. For generated views the validator enforces this (rules V-LAYOUT-002 and V-LAYOUT-003).
   With passthrough or see-through, draw no sky, fog, floor or other full-view background either: keep scene
   dressing for a fully virtual mode
   ([validation](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/spec/validation.md#rules),
   [Godot game example](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/godot-game.md)).
5. **No precision claims.** Hand tracking, solvers and anchors place things approximately. Do not present an overlay
   as a measuring or alignment tool, and do not write accuracy figures in UI text or docs.
6. **Simulated hands and test hooks stay out of release builds.** `toolkit-sim` is `debugImplementation`; code that
   uses it lives in `src/debug`, with a release counterpart (for example `NoHandSource`). So do adb receivers, typed
   speech and test buttons, and a unit test proves that the release and main source sets have none (as the
   [pump-alarm example](https://github.com/DataMeshAI/datamesh-xr-toolkit/tree/main/examples/pump-alarm) does).
7. **Tune, don't assume.** Default thresholds (`PalmUpConfig`, `PokeConfig`, `PinchConfig`, `HandRayConfig`, ...) are
   starting points. Change them in your app, after checking on the device you ship on.
8. **UI never covers what it refers to.** Cards, menus and HUDs stay off the equipment or targets they are about.
   When the scene has entities, anchor every generated view to the entity it is about: an entry in the description's
   `anchors`, and that entity's `EntityFix` from `entityPose`. Without a found fix the `below` row centres on the
   level heading and can land on the equipment. In a row of similar assets, use a compact `below` card and the
   entity's highlight rather than a `beside-anchor` card, which covers the neighbours. A large or near entity can
   still reach into the row, so check it from the eye: give the pre-display check a scene for its rough cover check
   ([cover check](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/render.md#the-cover-check),
   [slot poses](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/render.md#slot-poses),
   [anchors](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/spec/ui.md#anchors),
   [check](references/verification.md#a-view-seen-from-the-eye)).
9. **Name every consequential action.** Register a short name with each action that needs a confirmation:
   `XrAction("record.submit", XrUiConfirm.HOLD, "Submit record") { }`, about 18 characters at most (a longer name is
   cut on the XREAL Aura). The name, not the view's (often a model's) label, is shown beside the button and in every
   confirmation prompt, so it is what the wearer confirms; without one, industrial glasses refuse the view
   (V-ACT-004). ([names](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/render.md#names))
10. **Never run a registered action by calling its handler.** Do not call the handler you gave `XrAction` (or the
    code behind it) from a menu, shortcut, gesture or other code: that skips the confirmation. It is internal, so the
    Kotlin compiler refuses such a call, but in a Godot game the add-on compiles into the game's own assembly and the
    compiler does not stop it; in this repository `scripts/check-action-calls.py` (run by CI) does. A registered
    action runs only from a view the host shows (its buttons, voice phrases, `host.commands` and TalkBack) or as an
    `XrCommand` made by `XrActionRegistry.toCommand` (C#: `ToCommand`). A radial menu, shortcut or hand menu runs on
    one press, so it takes only `NONE` actions: `toCommand` refuses the others, which belong on a view the host holds
    to confirm ([actions](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/render.md#actions)).

## On a real device

Six things that work in the simulator and fail on glasses if you skip them
([Android XR gotchas](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/android-xr-gotchas.md)):

1. **Turn device tracking on.** Without it `HandsFrame.head` is null: the palm-up hand menu never appears and solvers
   that follow the head do nothing. Right after creating the Jetpack XR session:
   `ArCoreHandSource.enableDeviceTracking(session)`.
2. **Place from the head pose, never from the main panel.** The eye is `HandsFrame.head`. Wait for the first frame
   where it is non-null, take it once, and place from it. Do not gate placement on "the head looks at the main
   panel", and never derive an eye from the main panel's pose: on a device the panel's reported pose can sit at the
   ActivitySpace origin, and content placed from it ends up about a metre below the head, with far grabs at a steep
   angle that do not follow the hand. The emulator's head pose is fixed and is not where its camera is; an eye
   estimated in front of the main panel is for the emulator only, behind an explicit switch your app owns (an
   emulator or simulated mode), never chosen automatically on a device.
   ([place from the head pose](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/android-xr-gotchas.md#place-from-the-head-pose-not-the-main-panel))
3. **Grabbable 3D content: within reach, parented, placed once.** A near pinch works only at about 0.6 m from the
   eye; a model at a panel's depth (1.5 to 2 m) can only be grabbed from afar. Put it about 0.6 m ahead of the head
   and a little below eye level, offset from panels (not in front of one). Create the entity with
   `session.scene.activitySpace` as its parent, read its `ModelBounds` (`entity.modelBounds()`), and write the
   manipulator's state to it with `applyManipulation(transform, bounds)`. Set the start transform once; each frame
   write only `manipulator.update(frame).transform`. Never compute a new placement for a grabbable entity every frame
   (it fights the grab and jumps back).
4. **Don't leave a large empty main panel.** In Full Space the main panel stays, and the system draws it larger than
   it reports. Either put the UI in the main panel, or size it to its content (landscape, never square or portrait)
   or hide it; never leave a big empty rectangle behind the spatial panels. Keep its system move bar in view, or
   the window cannot be moved. Resizing it changes the window's configuration: declare
   `android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize"` on the activity so it is not
   restarted.
   ([empty main panel](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/android-xr-gotchas.md#dont-leave-an-empty-main-panel))
5. **One pointer: let the system's cursor grab 3D models.** The wearer aims with the system's cursor (the big dot on
   panels), and the toolkit's own `HandRay` points slightly elsewhere: showing both makes two dots, and only one of
   them works. Give every grabbable glTF model a `SystemRayInput` and attach its `InteractableComponent`
   (`entity.addComponent(input.interactableComponent(session))`), then set `manipulator.systemRay = input`. The
   system's ray then stops at the model instead of passing through to the panel behind, far grabs follow the system's
   ray and pinch, and the toolkit's own ray no longer grabs or marks the model from afar. The system draws its own
   cursor on the model: draw no dot of your own there (`ManipulationState.rayHits` then leaves the model out, so code
   that draws a dot at every `rayHits` entry stays correct). Never show two cursors on one target. Near grabs and the
   second hand of a two-handed grab still use the hand tracking. With `bounds` handles, set
   `bounds.farRadiusDeg = 2.5f` so handles a metre away are easy to take with a ray. For toolkit-only targets (panels you swallow,
   `FarPointer`), draw a dot at `FarPointerResult.hit`.
6. **Smooth manipulation.** Real hand tracking jitters. On every `ObjectManipulator` for real hands set
   `smoothing = ManipulationSmoothing()` and `rayPaddingDeg = 1.5f`. When objects and panels share an `InputArbiter`,
   give them the same priority and use `manipulator.rayHit(ray)` as the object's distance, so the nearer one wins.
   A far pinch grabs the object the ray was on just before (`farGrabGraceMs`, on by default); with an arbiter, use
   `manipulator.rayHit(ray) ?: manipulator.farGrabGrace(side, ray, frame.timeMs)` as the object's distance.

```kotlin
ArCoreHandSource.enableDeviceTracking(session)
// A grabbable model: a child of ActivitySpace, manipulated about the centre of its bounds.
val entity = GltfModelEntity.create(session, model, Pose.Identity, session.scene.activitySpace)
val bounds = entity.modelBounds()
val manipulator = ObjectManipulator(entity.manipulationTransform(bounds), bounds.halfExtents).also {
    it.smoothing = ManipulationSmoothing()
    it.rayPaddingDeg = 1.5f
}
val systemRay = SystemRayInput()
entity.addComponent(systemRay.interactableComponent(session))   // the system's cursor stops at the model and grabs it
manipulator.systemRay = systemRay

var placed = false
hands.frames.collect { frame ->
    val head = frame.head ?: return@collect   // null until device tracking gives a pose
    if (!placed) {
        // Once, from the head: 0.6 m ahead on its heading, 25 cm to the right (off the panels), 15 cm below the eye.
        placed = true
        val ahead = Vec3(head.forward.x, 0f, head.forward.z).normalized()
        val right = Vec3(head.right.x, 0f, head.right.z).normalized()
        val at = head.position + ahead * 0.6f + right * 0.25f + Vec3(0f, -0.15f, 0f)
        manipulator.transform = ManipulationTransform(Pose3(at, Quat.lookRotation(ahead)))
    }
    entity.applyManipulation(manipulator.update(frame).transform, bounds)   // the grab's result, not a new placement
}
```

## The usual wiring

```kotlin
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandBar
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.ui.CommandDock
import com.datamesh.xr.toolkit.ui.HandMenu
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.plus

/** The hand menu's scale: a card's metres per dp at 1 m, times the suggested hand-menu scale. */
const val MenuMetresPerDp: Float = ArPlacement.MmPerDpAt1m / 1000f * HandMenuEngine.HandMenuScale

@Composable
fun MainScreen(hands: HandSource, confirm: () -> Unit, back: () -> Unit) {
    // hands: ArCoreHandSource on a device, SimulatedHandSource in debug builds (from src/debug)
    val commands = listOf(
        XrCommand("Confirm", Icons.Rounded.Check, CommandStyle.FILLED) { confirm() },
        XrCommand("Back", Icons.Rounded.Close, CommandStyle.TEXT) { back() },
    )
    val latest by rememberUpdatedState(commands)
    val engine = remember { HandMenuEngine() }
    var menu by remember { mutableStateOf(HandMenuEngine.HandMenuState()) }
    LaunchedEffect(hands) {
        // Tick on the main thread: real time on a device, Robolectric's virtual time in tests.
        hands.start(this + Dispatchers.Main)
        try {
            hands.frames.collect { frame ->
                val cmds = latest
                menu = engine.update(frame, cmds.size, { cmds[it].enabled }, MenuMetresPerDp)
                menu.clicked?.let { cmds.getOrNull(it)?.onClick?.invoke() }
            }
        } finally {
            hands.stop()
        }
    }
    XrThemeProvider(XrThemes.Additive) {
        Row {
            CommandDock(commands, CommandBar.CardWidth.dp)
            if (menu.shown) HandMenu(commands, menu.visuals)   // on a headset: in a spatial panel at menu.pose
        }
    }
}
```

`PresenterPolicy.decide(...)` chooses the dock or the hand menu and falls back to the dock without hand tracking.
Voice: `VoiceCommands(SystemSpeechEngine(context), CommandMatcher())`, then `voice.run(commands = { latest })`, and
`CommandDock(voice.mark(commands), ...)` to show which command was heard; the app asks for `RECORD_AUDIO` itself.
On Android XR glasses and headsets with the platform recognizer, prefer push to talk: a "Hold to talk" button driving
`PushToTalk` (newer than 0.14.0; `press()` on touch down, `release()` on touch up, `tapToTalk()` for TalkBack or a
key). The platform recognizer is one-shot and its service plays a sound at every start and stop, so keeping it
listening beeps every few seconds and is deaf between attempts. Keep listening (`ContinuousListening`, bound to a
Listen switch that shows the wearer's choice, not `SpeechState.LISTENING`, off at first launch, paused with the
activity) only with an engine that streams without sounds, such as `VoskSpeechEngine`. Pass
`SystemTextToSpeech.speaking` to either and wrap the engine in `ReadBackGate` so the app's own read-backs are not
heard. The starter's `AppTalk.kt` and the pump example's `PumpTalk.kt` show push to talk. On glasses, match with
`CommandMatcher.forGlasses()` (newer than 0.14.0) so that an utterance starting with a command's leading words names it
("fill" for "Fill in record") when no other command of the view starts the same way.
Details and the device-side session code: [references/docs.md](references/docs.md).

## Verify every change

Do not ask a person to put on a headset to check a change you can check yourself. In order:

1. **Unit tests** of the logic with `SimulatedHandSource` on a virtual clock (`clock = { now }`), or a
   `RecordedHandSource` stepped with `tick()`.
2. **Robolectric screenshots** of the composables (`@GraphicsMode(NATIVE)`), opened and looked at. They show
   layout and colour, not readability: judge text and target sizes by angle on the target device (the validator and
   the probe do), never by a desktop or emulator screenshot. A desktop window has about 8 px per degree, a headset 20
   or more; for bigger text in a desktop window, use a desktop-only device profile with a larger `fontScale`, given
   to the validator and the placement alike, and never ship it.
3. **The emulator** with the debug build: drive the simulated hands with adb text commands (`SimCommand` grammar),
   replay a recording, take a screenshot.
4. **A device** only for what needs real hands: thresholds, system gestures, comfort.

For a scene with equipment or targets, also place each view on the JVM from a level head and from one looking down,
and assert that no card covers them ([a view seen from the eye](references/verification.md#a-view-seen-from-the-eye)).

Commands, file layouts and the emulator steps: [references/verification.md](references/verification.md).

**Generated views (UI descriptions, since 0.12).** Make the host with layout limits,
`rememberXrUiHost(LayoutLimits.of(rule, device).orThrow(), actions, data)`: every description then passes the
validator and the geometry probe (`XrUiPreDisplayCheck`) before it is shown, in release builds too, and a refused one is
never shown in part. Never pass `XrUiCheck.None` for generated views. Pass your own `XrUiPreDisplayCheck` to say that
you keep an audit store (`audit = true`) and which input handles each slot (`XrUiProbeConfig(inputs = ...)`: give a
slot to `XrUiInput.POKE` or `XrUiInput.FAR` only when the toolkit's engine, not the system's pointer, drives that
panel). Controls on system-input panels are reported as not probed: they are not tested by a press. In unit tests, run
the full check with `SimTargetSweep` (toolkit-sim, test or debug scope only) over `XrUiTargetEngines`.
([pre-display checks](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/render.md#pre-display-checks))
Register a name for every consequential action (hard rule 9) and run actions only through the host (hard rule 10).
**Voice with kit nodes:** run `VoiceCommands` on `host.voiceCommands` and send unmatched speech to
`host.onUnmatchedSpeech`, with no command list of your own beside them. While a voice field listens, speech goes
only to the field and no view command matches, so a remark such as "runs back to normal" is dictated, not taken as
Back; a second list would match it. A phrase that contains a label runs it once the field is confirmed or stopped,
and an empty number field does not capture, so give a view with a field no button labels or voice phrases the
wearer could say in a note
([dictation and commands](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/kit-industrial.md#dictation-and-commands)).
