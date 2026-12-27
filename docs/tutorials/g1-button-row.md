# G1: a row of buttons (Godot)

**Goal:** a row of 3D buttons in a Godot scene that the wearer presses by poking with a fingertip or by pinching at
them, plus one button that has to be held until its fill completes, for actions that should not happen by accident.

**You need:** Godot 4.8 with .NET and the .NET SDK 10, and a checkout of this repository. The Godot project in
`godot/` contains the add-on and the demo this tutorial walks through. No headset: simulated hands press the buttons
in a headless test.

## Steps

1. **Add the add-on to your project.** Copy `godot/addons/datamesh_xr_toolkit/` into your project's `addons/` folder,
   build the C# project once and enable the plugin under Project Settings > Plugins (the nodes also work without
   enabling it). See the [add-on's README](../../godot/addons/datamesh_xr_toolkit/README.md#install).

2. **Add the hands.** `XrHandSource` reads the OpenXR hand trackers into the frame every node reads. `XrHandSim`
   registers simulated trackers, so the same code runs in the editor, on the desktop and headless; with a headset
   running, real hands drive it. From `godot/demo/Demo.cs`:

   <!-- snippet: godot/demo/Demo.cs#g1-hands -->
   ```csharp
   sim = new XrHandSim { Name = "Sim" };
   AddChild(sim);
   AddChild(new XrHandSource());
   ```

3. **Put the buttons under one group.** An `XrButtonGroup` is the panel: it arbitrates between its buttons, so a pinch
   between two neighbours presses one of them, never both. Keep the group unscaled. The face of each button lies in
   the group's XY plane, facing +Z; here the row sits 0.45 m ahead, slightly below the eyes, tilted 20 degrees towards
   the wearer. The fourth button, under the row, has `Hold = true`:

   <!-- snippet: godot/demo/Demo.cs#g1-row -->
   ```csharp
   var row = new XrButtonGroup { Name = "Buttons", Position = new Vector3(0, -0.12f, -0.45f), RotationDegrees = new Vector3(-20, 0, 0) };
   AddChild(row);
   string[] names = { "Start", "Next", "Language" };
   for (int i = 0; i < names.Length; i++) AddButton(row, names[i], new Vector3((i - 1) * 0.125f, 0, 0), false);
   AddButton(row, "Hold to reset", new Vector3(0, -0.065f, 0), true).Size = new Vector2(0.2f, 0.045f);
   ```

4. **Create each button and handle its signal.** `XrButton3D.Pressed` fires once per activation: a poke fires as the
   finger pulls back out of the face, a pinch when the fingers open again. A hold button fires once, when its fill
   completes (`HoldMs`, 600 ms by default); letting go earlier does nothing.

   <!-- snippet: godot/demo/Demo.cs#g1-add-button -->
   ```csharp
   private XrButton3D AddButton(Node3D parent, string text, Vector3 at, bool hold)
   {
       var b = new XrButton3D { Text = text, Position = at, Hold = hold };
       parent.AddChild(b);
       Buttons.Add(b);
       b.Pressed += () =>
       {
           Presses[text] = Presses.GetValueOrDefault(text) + 1;
           bar.Post("pressed", $"{text} pressed", 0);
       };
       return b;
   }
   ```

   The demo shows the result on an `XrMessageBar`. To give a button the label and enabled state of a shared command,
   set its `Command` to an `XrCommand` instead of `Text`.

5. **Test the row headless.** The repository's tests are Godot scenes that print one `XRTEST` line and exit non-zero
   on failure. `godot/tests/DemoTest.cs` loads the demo, whose scripted simulated hands pinch the first button and
   hold the fourth, on a 16 ms virtual clock:

   <!-- snippet: godot/tests/DemoTest.cs#g1-test -->
   ```csharp
   var demo = GD.Load<PackedScene>("res://demo/demo.tscn").Instantiate<Demo>();
   AddChild(demo);
   await Frames(1);
   demo.GetNode<DataMesh.Xr.Nodes.XrHandSim>("Sim").FixedStepMs = 16;
   await Frames(420);
   Check("a button was pressed", demo.Presses.GetValueOrDefault("Start") >= 1, string.Join(",", demo.Presses));
   Check("the stick was used", demo.StickUsed);
   Check("the hold completed", demo.Presses.GetValueOrDefault("Hold to reset") >= 1, string.Join(",", demo.Presses));
   ```

   Run it from the repository root, with the path to your Godot .NET binary:

   ```bash
   godot/tests/run.sh /path/to/Godot_mono test_demo test_button
   ```

   `test_button` checks the button rules one by one (poke, pinch, a pinch between neighbours, aim grace, disabled
   buttons, short and long holds). For your own scenes, copy `godot/tests/XrTest.cs` and write a test the same way.

## Done when

`godot/tests/run.sh <godot binary> test_demo test_button` prints `XRTEST DemoTest PASS` and
`All 2 Godot tests passed`, and exits with 0.

## Next

- [G2](g2-simulated-hands-and-replay.md): drive the hands from code and the keyboard, record them and replay them.
- Thresholds (`XrButtonGroup.Poke`, `NearPinch`, `HoldMs`) are starting points: tune them on your device.
