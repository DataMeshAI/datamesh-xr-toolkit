# G2: simulated hands and replay (Godot)

**Goal:** develop and test hand interaction in Godot without a headset. Pose simulated hands from code and the
keyboard, record what the nodes saw, write it as text, and replay it with the same clicks; then replay a recording
made by the Android toolkit.

**You need:** Godot 4.8 with .NET, the .NET SDK 10, a checkout of this repository, and the button row from
[G1](g1-button-row.md) (or any `XrButton3D`).

## Steps

1. **Drive the hands by hand first.** Run the demo scene (`godot/demo/demo.tscn`) on the desktop and press any key: the
   keyboard takes over the simulated hands. `Tab` switches hands, `W`/`S` move forward and back, `A`/`D` left and
   right, `Q`/`E` down and up (`Shift` for fine steps), hold `Space` to pinch, `F` points the index finger, `T` toggles
   tracking. Set `XrHandSim.KeyboardEnabled` to use it in your own scene.

2. **Pose the hands from code on a virtual clock.** `SetHand(isLeft, position, pose)` places a hand with an open,
   pinch or point pose; `FixedStepMs` replaces the wall clock with fixed steps, so a run is repeatable. The test keeps
   a log of every frame the nodes saw, with a node that runs after them:

   <!-- snippet: godot/tests/ReplayTest.cs#g2-frame-log -->
   ```csharp
   /// <summary>Collects the frames the nodes saw, after every node has processed.</summary>
   public partial class FrameLog : Node
   {
       /// <summary>The frames, one per process frame.</summary>
       public readonly List<HandsFrame> Frames = new();

       /// <summary>Runs after the add-on's nodes.</summary>
       public FrameLog() => ProcessPriority = 100;

       /// <inheritdoc />
       public override void _Process(double delta) => Frames.Add(XrHandSource.Shared);
   }
   ```

   From `godot/tests/ReplayTest.cs`, a button 0.4 m ahead and a right hand beside it:

   <!-- snippet: godot/tests/ReplayTest.cs#g2-sim -->
   ```csharp
   sim = new XrHandSim { KeyboardEnabled = false };
   AddChild(sim);
   sim.FixedStepMs = 16;
   var button = new XrButton3D { Text = "Replay", Position = new Vector3(0, 0, -0.4f), Sounds = false };
   AddChild(button);
   var clicks = new List<int>();
   var log = new FrameLog();
   AddChild(log);
   button.Pressed += () => clicks.Add(log.Frames.Count);
   sim.SetHand(true, new Vector3(-0.3f, -0.3f, -0.3f), Pose.Open);
   Vector3 at = button.GlobalPosition + new Vector3(0, 0, 0.02f);
   sim.SetHand(false, at + new Vector3(0.1f, -0.1f, 0.1f), Pose.Open);
   await Frames(3);
   ```

3. **Script a click and record it.** The hand moves to the button, pinches and opens; the frames go into a
   `HandRecording`, which `ToText()` writes in the toolkit's [recording format](../recording.md#the-text-format) (the
   same files as the Android toolkit and `conformance/`):

   <!-- snippet: godot/tests/ReplayTest.cs#g2-record -->
   ```csharp
   log.Frames.Clear();
   foreach ((Vector3 p, Pose pose, int n) in new[] { (at + new Vector3(0.1f, -0.1f, 0.1f), Pose.Open, 3), (at, Pose.Open, 3), (at, Pose.Pinch, 5), (at, Pose.Open, 4) })
   {
       sim.SetHand(false, p, pose);
       await Frames(n);
   }
   Check("scripted click", clicks.Count == 1, clicks.Count);
   int clickFrame = clicks.FirstOrDefault();
   var recording = new HandRecording(log.Frames.ToList());
   string text = recording.ToText();
   HandRecording back = HandRecording.Parse(text);
   Check("text round trip keeps every frame", back.Frames.Count == recording.Frames.Count && back.ToText() == text, back.Frames.Count);
   ```

4. **Replay it.** `PlayFrameByFrame` plays each recorded frame exactly once, at its recorded spacing, so the click
   lands on the same frame; `Play(recording, loop)` plays on the clock instead.

   <!-- snippet: godot/tests/ReplayTest.cs#g2-replay -->
   ```csharp
   // Frame by frame: each recorded frame once, with its own time.
   clicks.Clear();
   log.Frames.Clear();
   sim.PlayFrameByFrame(back);
   while (!sim.ReplayFinished) await Frames(1);
   Check("frame-by-frame replay clicks on the same frame", clicks.Count == 1 && clicks[0] == clickFrame, string.Join(",", clicks));
   ```

5. **Replay a recording from the Android toolkit.** `XrHandSim.Load` reads a recording file; this one is the sample
   app's palm-up-and-poke recording:

   <!-- snippet: godot/tests/ReplayTest.cs#g2-kotlin -->
   ```csharp
   // A recording made by the Android toolkit, loaded from a file and played on the clock.
   string kotlinFile = Path.GetFullPath(Path.Combine(ProjectSettings.GlobalizePath("res://"), "..", "sample", "src", "main", "assets", "recordings", "hand-menu-poke.jsonl"));
   HandRecording kotlin = XrHandSim.Load(kotlinFile);
   Check("loads an Android toolkit recording", kotlin.Frames.Count > 10 && kotlin.Frames.Any(f => HandFrame.IsTracked(f.Left) || HandFrame.IsTracked(f.Right)), kotlin.Frames.Count);
   log.Frames.Clear();
   sim.Play(kotlin);
   while (!sim.ReplayFinished) await Frames(1);
   HandsFrame last = kotlin.Frames[^1], shown = log.Frames[^1];
   Vec3? wantTip = HandFrame.Tip(last.Right) ?? HandFrame.Tip(last.Left), gotTip = HandFrame.Tip(shown.Right) ?? HandFrame.Tip(shown.Left);
   Check("timed replay ends on the recording's last frame", wantTip is Vec3 wt && gotTip is Vec3 gt && wt.DistanceTo(gt) < 1e-4f, $"{wantTip} vs {gotTip}");
   sim.StopReplay();
   ```

   Recordings made of real hands on a headset replay the same way, so a problem seen once on a device becomes a test.

6. **Run the tests.** The headless replay test, and the pure C# core tests, which replay every recording in
   `conformance/` against the results of the Kotlin libraries:

   ```bash
   godot/tests/run.sh /path/to/Godot_mono test_replay test_sim
   dotnet test godot/dotnet/DataMesh.Xr.Core.Tests -c Release
   ```

## Done when

`godot/tests/run.sh <godot binary> test_replay test_sim` prints `XRTEST ReplayTest PASS` and
`All 2 Godot tests passed`, and `dotnet test godot/dotnet/DataMesh.Xr.Core.Tests -c Release` reports no failed tests.
