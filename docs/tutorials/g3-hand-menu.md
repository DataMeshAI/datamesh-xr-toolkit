# G3: a hand menu (Godot)

**Goal:** a palm-up hand menu in a Godot scene: the wearer turns an open palm toward the eyes, the app's commands
appear as buttons beside that palm, and the other hand's index finger pokes one to run it. On headsets whose system
gesture starts the same way, the menu uses a profile that avoids it.

**You need:** Godot 4.8 with .NET, the .NET SDK 10, a checkout of this repository, and the Godot plugin 0.2 (`XrHandMenu`).
[G1](g1-button-row.md) covers installing the add-on and adding the hands.

## Steps

1. **Define the commands once and give them to the menu.** An `XrCommand` has an id, a label and an action; the
   same array can feed `XrVoiceCommands` and buttons. The node places itself at the hand, so where you add it does
   not matter. From `godot/demo/Demo.cs`:

   <!-- snippet: godot/demo/Demo.cs#g3-menu -->
   ```csharp
   // The hand menu (left palm up) and voice share one set of commands.
   XrCommand Command(string id, string label) => new(id, label, () =>
   {
       CommandRuns[id] = CommandRuns.GetValueOrDefault(id) + 1;
       bar.Post("pressed", $"{label} ran", 0);
   });
   XrCommand[] commands = { Command("home", "Home"), Command("next", "Next"), Command("back", "Back"), Command("help", "Help") };
   Menu = new XrHandMenu { Name = "HandMenu", Commands = commands };
   AddChild(Menu);
   ```

   Up to four commands lay out in two columns, more in three, eight at most. `CommandClicked(id)`, `Shown` and
   `Hidden` are signals if you prefer them to actions.

2. **Set up a test with simulated hands.** `godot/tests/HandMenuTest.cs` builds a menu of three commands (one
   disabled) on a 16 ms virtual clock, with both hands out of the way:

   <!-- snippet: godot/tests/HandMenuTest.cs#g3-setup -->
   ```csharp
   sim = new XrHandSim { KeyboardEnabled = false };
   AddChild(sim);
   sim.FixedStepMs = 16;
   int runs0 = 0, runs1 = 0, farRuns = 0, clickedSignals = 0, shownSignals = 0, hiddenSignals = 0;
   var menu = new XrHandMenu
   {
       Commands = new[]
       {
           new XrCommand("one", "One", () => runs0++),
           new XrCommand("two", "Two", () => runs1++),
           new XrCommand("three", "Three", Enabled: false),
       },
       Profile = XrHandMenuProfile.Default,
   };
   AddChild(menu);
   menu.CommandClicked += _ => clickedSignals++;
   menu.Shown += () => shownSignals++;
   menu.Hidden += () => hiddenSignals++;
   var leftPalm = new Vector3(-0.1f, -0.12f, -0.35f);
   var away = new Vector3(0.25f, -0.35f, -0.3f);
   sim.SetHand(true, new Vector3(-0.25f, -0.35f, -0.3f), Pose.Open);
   sim.SetHand(false, away, Pose.Open);
   await Frames(3);
   ```

3. **Raise the palm.** The menu shows after the palm-up dwell (300 ms with the default profile), beside the palm:

   <!-- snippet: godot/tests/HandMenuTest.cs#g3-palm -->
   ```csharp
   // Palm up: shown after the 300 ms dwell (about 19 frames), not before.
   sim.SetHand(true, leftPalm, Pose.PalmUp);
   await Frames(12);
   Check("not shown before the dwell", !menu.IsShown);
   await Frames(16);
   Check("palm up shows the menu", menu.IsShown && menu.Visible && menu.Side == HandSide.Left && shownSignals == 1, menu.State);
   ```

4. **Poke a button.** The click fires as the finger pulls back out of the face, once, and runs the command. A pinch
   at a menu button does nothing: the menu is poked.

   <!-- snippet: godot/tests/HandMenuTest.cs#g3-right -->
   ```csharp
   private async Task Right(Vector3 at, Pose pose, int frames = 1)
   {
       sim.SetHand(false, at, pose);
       await Frames(frames);
   }
   ```

   <!-- snippet: godot/tests/HandMenuTest.cs#g3-poke -->
   ```csharp
   // Poke button 0 with the right index finger: in through the face, then back out.
   Vector3 b0 = menu.ToGlobal(menu.Buttons[0].Position), n = menu.GlobalBasis.Z;
   for (float d = 0.04f; d >= -0.012f; d -= 0.004f) await Right(b0 + n * d, Pose.Point);
   Check("poked menu button is down", menu.Buttons[0].IsDown, menu.Buttons[0].State);
   Check("no click while down", runs0 == 0);
   for (float d = -0.012f; d <= 0.04f; d += 0.004f) await Right(b0 + n * d, Pose.Point);
   Check("poke clicks once and runs the command", runs0 == 1 && runs1 == 0 && clickedSignals == 1, $"runs {runs0}/{runs1} signals {clickedSignals}");
   ```

5. **Mind the system gesture.** Android XR and Meta Quest open their system UI with an open palm toward the eye and a
   pinch, and Pico is expected to be similar (not checked yet). `XrHandMenuProfile.SystemGesture` raises the menu with the left hand only, ignores a pinching palm
   and waits 500 ms; with `AutoProfile` (the default) the menu picks it from `XrDevice.Family`:

   <!-- snippet: godot/tests/HandMenuTest.cs#g3-profile -->
   ```csharp
   // The system-gesture profile: left hand only, a pinching palm does not count, 500 ms dwell.
   menu.Profile = XrHandMenuProfile.SystemGesture;
   Check("setting a profile turns auto off", !menu.AutoProfile);
   sim.SetHand(false, new Vector3(0.1f, -0.12f, -0.35f), Pose.PalmUp);
   await Frames(45);
   Check("system-gesture profile: the right palm does not show it", !menu.IsShown);
   sim.SetHand(false, away, Pose.Open);
   sim.SetHand(true, leftPalm, Pose.PalmUp);
   await Frames(25);
   Check("system-gesture profile: no menu at 400 ms", !menu.IsShown);
   await Frames(10);
   Check("system-gesture profile: shown after 500 ms", menu.IsShown && menu.Side == HandSide.Left);
   ```

   These values are starting points: try the menu on each headset you ship on.

6. **Run the test** from the repository root:

   ```bash
   godot/tests/run.sh /path/to/Godot_mono test_hand_menu test_demo
   ```

## Done when

`godot/tests/run.sh <godot binary> test_hand_menu test_demo` prints `XRTEST HandMenuTest PASS` and
`All 2 Godot tests passed`, and exits with 0.

## Next

- Run the same commands by typed text with `XrVoiceCommands` (Godot has no speech recognizer; see
  [the Godot page](../godot.md)).
- [G2](g2-simulated-hands-and-replay.md): record the palm-up-and-poke and replay it.
