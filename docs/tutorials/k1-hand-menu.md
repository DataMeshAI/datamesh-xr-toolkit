# K1: a hand menu

**Goal:** a palm-up hand menu that runs your app's commands. The wearer raises a palm, the menu appears beside it, and
a fingertip poke on a button runs that command. The same commands also show in a dock, so the app works without hand
tracking.

**You need:** JDK 17 or newer, the Android SDK platform 37.1 (Android Studio, or `ANDROID_HOME` pointing at the
SDK), and git. No headset: simulated hands raise the menu in the test.

## Steps

1. **Start from the starter template.** It already has every piece below; the steps walk through them, so you can
   change them or wire the same into an existing app. Use the tag of the latest toolkit release:

   ```bash
   git clone --depth 1 --branch <release tag> https://github.com/DataMeshAI/datamesh-xr-toolkit.git
   cp -R datamesh-xr-toolkit/templates/starter my-app
   cd my-app
   ./scripts/new-app.sh com.acme.inspect "Site Inspect"
   ```

   The paths below are the template's; after `new-app.sh` the package directory is yours (`com/acme/inspect`).

2. **Define the commands once**, as `XrCommand`s, in `app/src/main/kotlin/.../AppCommands.kt`. The dock, the hand
   menu and voice ([K2](k2-voice-commands.md)) all take this list, and each label is also the voice phrase. Add your
   own commands here, not as separate buttons.

   <!-- snippet: templates/starter/app/src/main/kotlin/com/example/xrstarter/AppCommands.kt#k1-commands -->
   ```kotlin
   /**
    * The commands of this app, defined once: the dock, the hand menu and voice all show this list, and each label is
    * also the voice phrase. [onRun] receives the label of the command that ran. At most one command is
    * [CommandStyle.FILLED].
    */
   @Composable
   fun appCommands(onRun: (String) -> Unit): List<XrCommand> {
       fun command(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, style: CommandStyle) =
           XrCommand(label, icon, style) { onRun(label) }
       return listOf(
           command(stringResource(R.string.cmd_confirm), Icons.Rounded.Check, CommandStyle.FILLED),
           command(stringResource(R.string.cmd_next), Icons.Rounded.PlayArrow, CommandStyle.TONAL),
           command(stringResource(R.string.cmd_back), Icons.Rounded.Close, CommandStyle.TEXT),
       )
   }
   ```

3. **Give the app hands.** Debug builds use simulated hands (`app/src/debug/.../AppHands.kt`), so the menu works on
   the emulator and in tests; `toolkit-sim` is a `debugImplementation` dependency and never ships:

   <!-- snippet: templates/starter/app/src/debug/kotlin/com/example/xrstarter/AppHands.kt#k1-sim-hands -->
   ```kotlin
   val hands = remember { SimulatedHandSource(headPose = { HeadPose.DEFAULT }, clock = SystemClock::uptimeMillis) }
   ```

   Release builds return `NoHandSource()` from `app/src/release/.../AppHands.kt` until you replace it with an
   `ArCoreHandSource` (after a Jetpack XR session and the hand-tracking permission; see
   [core: hand sources](../core.md#hand-sources)).

4. **Run the hand menu engine on every frame** (`app/src/main/.../StarterApp.kt`). `HandMenuEngine` recognizes the
   raised palm, places the menu beside it and reports a poked button in `clicked`. `MenuMetresPerDp` (in the same
   file) is the menu's real size: a card's metres per dp at 1 m, times the suggested hand-menu scale.

   <!-- snippet: templates/starter/app/src/main/kotlin/com/example/xrstarter/StarterApp.kt#k1-engine -->
   ```kotlin
   // Hand menu: the engine recognizes a raised palm, places the menu beside it and runs the poke.
   val engine = remember { HandMenuEngine() }
   var menu by remember { mutableStateOf(HandMenuEngine.HandMenuState()) }
   val hands = rememberAppHands(menu = { menu }, buttonCount = commands.size)
   LaunchedEffect(hands) {
       // The sources tick on the main thread's handler: real time on a device, the looper's virtual time in
       // Robolectric tests (which keeps them deterministic).
       hands.start(this + Dispatchers.Main)
       try {
           hands.frames.collect { frame ->
               val cmds = latest
               val state = engine.update(frame, cmds.size, { cmds[it].enabled }, MenuMetresPerDp)
               menu = state
               state.clicked?.let { cmds.getOrNull(it)?.onClick?.invoke() }
           }
       } finally {
           hands.stop()
       }
   }
   ```

5. **Draw the menu while it is shown** (`app/src/main/.../MainScreen.kt`), next to the dock:

   <!-- snippet: templates/starter/app/src/main/kotlin/com/example/xrstarter/MainScreen.kt#k1-draw -->
   ```kotlin
   if (menu.shown) HandMenu(commands, menu.visuals)
   ```

   This draws it on the app's 2D screen, which is what the test renders. On a headset, draw `HandMenu` in its own
   spatial panel at `menu.pose` instead; the sample's Device mode shows how. Keep the menu's far select off (the
   default) while that panel also gets the system's pinch, so one pinch never clicks twice
   ([one activation per button](../far-interaction.md#one-activation-per-button)).

6. **Check it with a screenshot test** (`app/src/testDebug/.../MainScreenShotTest.kt`). `SimHands` (same folder) runs
   the simulated hands and the engine on a virtual clock; the adb command `palm_up:left` raises the palm, and the test
   checks that the menu changes thousands of pixels and saves the image:

   <!-- snippet: templates/starter/app/src/testDebug/kotlin/com/example/xrstarter/MainScreenShotTest.kt#k1-shot -->
   ```kotlin
   @Test fun dockAndHandMenu() {
       val sim = SimHands(buttonCount = 3)
       sim.command("palm_up:left")
       sim.step(1_000)
       assertTrue(sim.menu.shown)

       val withMenu = render("main-screen.png") { Screen(sim.menu) }
       val dockOnly = render(null) { Screen(HandMenuEngine.HandMenuState()) }
       val changed = withMenu.pixels().zip(dockOnly.pixels()).count { (a, b) -> a != b }
       assertTrue("the hand menu is not drawn ($changed pixels differ)", changed > 5_000)
   }
   ```

   Run it from the project directory:

   ```bash
   ./gradlew testDebugUnitTest --tests '*MainScreenShotTest'
   ```

   Open `app/build/screenshots/main-screen.png`: the card and the dock on the left, the hand menu with the three
   commands on the right.

## Done when

`./gradlew testDebugUnitTest --tests '*MainScreenShotTest'` ends with `BUILD SUCCESSFUL` and
`test -s app/build/screenshots/main-screen.png` succeeds.

## Next

- [K2](k2-voice-commands.md): run the same commands by voice.
- [K4](k4-simulated-hands-and-replay.md): poke the menu's buttons from a test and from adb, and replay recorded hands.
- The rules every screen follows (one activation per button, no light fills on additive displays):
  [the skill](../../skills/datamesh-xr-toolkit/SKILL.md#hard-rules).
