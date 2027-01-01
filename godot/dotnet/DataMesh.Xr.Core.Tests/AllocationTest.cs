// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using DataMesh.Xr.Commands;
using DataMesh.Xr.Context;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using DataMesh.Xr.Kit.Game;
using DataMesh.Xr.Recording;
using DataMesh.Xr.Solvers;
using DataMesh.Xr.Solvers.Manipulation;
using DataMesh.Xr.Tests.Conformance;
using Xunit;
using Xunit.Abstractions;

namespace DataMesh.Xr.Tests;

/// <summary>
/// The per-frame allocation guard: each path replays a conformance recording (looped, with times shifted so the clock
/// keeps running) and counts the bytes the test thread allocates per frame with
/// <c>GC.GetAllocatedBytesForCurrentThread()</c>. Recognizers that return a primitive must allocate nothing; paths that
/// return a new object by API (a result record, a list of visuals) have a ceiling of the measured value plus 10 %. Raise
/// a ceiling only with a reason; lower it when a change makes the path cheaper.
/// Each pass of the recording is counted on its own and the median pass is reported (see <see cref="Measure"/>), the
/// same method as the Kotlin harness. It also runs alone, after the other tests: a garbage collection that another
/// test's allocations start in the middle of a pass can add a few bytes to the thread's count.
/// </summary>
[Collection(AllocationCollection.Name)]
public class AllocationTest
{
    private const int Passes = 20;
    private readonly ITestOutputHelper output;

    public AllocationTest(ITestOutputHelper output) => this.output = output;

    /// <summary>The frames of <paramref name="recording"/> repeated <see cref="Passes"/> times with a running clock, built before measuring.</summary>
    private static HandsFrame[] Looped(string recording)
    {
        string dir = ConformanceRunner.FindDirectory() ?? throw new InvalidOperationException("conformance directory not found");
        HandRecording r = HandRecording.Parse(File.ReadAllText(Path.Combine(dir, recording)));
        long period = r.LoopPeriodMs;
        var frames = new List<HandsFrame>();
        for (int pass = 0; pass < Passes; pass++)
            foreach (HandsFrame f in r.Frames) frames.Add(f with { TimeMs = f.TimeMs + pass * period });
        return frames.ToArray();
    }

    /// <summary>
    /// Bytes allocated per frame by <paramref name="step"/> over <paramref name="frames"/>: the first pass warms up, each
    /// later pass is counted on its own, and the median pass is divided by the frames in a pass. The passes replay the
    /// same frames, so most paths allocate the same bytes in each (one subject runs through all of them, so a path
    /// whose state carries over from one pass to the next can vary a little from pass to pass). A one-off (a garbage
    /// collection or the runtime loading a type on the test thread in the middle of a pass) lands in one pass and is
    /// left out, where an average over all passes would spread it over every frame.
    /// </summary>
    private double Measure(string name, HandsFrame[] frames, Action<HandsFrame> step)
    {
        int perPass = frames.Length / Passes;
        for (int i = 0; i < perPass; i++) step(frames[i]);
        var bytes = new long[Passes - 1];
        // Settle the heap first, so a collection is less likely to start in a measured pass.
        GC.Collect();
        GC.WaitForPendingFinalizers();
        GC.Collect();
        for (int pass = 1; pass < Passes; pass++)
        {
            long before = GC.GetAllocatedBytesForCurrentThread();
            for (int i = pass * perPass; i < (pass + 1) * perPass; i++) step(frames[i]);
            bytes[pass - 1] = GC.GetAllocatedBytesForCurrentThread() - before;
        }
        Array.Sort(bytes);
        double perFrame = (bytes[(bytes.Length - 1) / 2] + bytes[bytes.Length / 2]) / 2.0 / perPass;
        output.WriteLine($"{name}: {perFrame:0.#} B/frame (median of {bytes.Length} passes; lowest {bytes[0] / (double)perPass:0.#}, highest {bytes[^1] / (double)perPass:0.#})");
        return perFrame;
    }

    [Fact]
    public void PinchRecognizerAllocatesNothing()
    {
        var left = new PinchRecognizer();
        var right = new PinchRecognizer(null, new AdaptivePinchRelease());
        Assert.Equal(0, Measure("PinchRecognizer", Looped("pinch-basic.jsonl"), f => { left.Update(f.Left); right.Update(f.Right); }));
    }

    [Fact]
    public void TrackingGraceAllocatesNothing()
    {
        var grace = new TrackingGrace();
        Assert.Equal(0, Measure("TrackingGrace", Looped("stick-lost-500.jsonl"), f => grace.Update(HandFrame.IsTracked(f.Right), f.TimeMs)));
    }

    [Fact]
    public void ValueResultsAllocateNothing()
    {
        // These return structs (or nullable structs), so the C# core can promise zero where the Kotlin one cannot.
        var hold = new HoldToConfirm();
        var pinch = new PinchRecognizer();
        Assert.Equal(0, Measure("HoldToConfirm", Looped("pinch-hold.jsonl"), f => hold.Update(pinch.Update(f.Right), f.TimeMs)));
        var palm = new PalmUpRecognizer();
        Assert.Equal(0, Measure("PalmUpRecognizer", Looped("palm-up.jsonl"), f => palm.Update(f)));
        var ray = new HandRay();
        Assert.Equal(0, Measure("HandRay", Looped("far-pointer.jsonl"), f => ray.Update(f.Right, f.Head, f.TimeMs)));
        var stick = new PinchDragStick();
        Assert.Equal(0, Measure("PinchDragStick", Looped("stick-drag-right.jsonl"), f => stick.Update(f.Right, f.TimeMs)));
        var following = new PinchDragStick { FollowHand = true };
        Assert.Equal(0, Measure("PinchDragStick, FollowHand", Looped("stick-overshoot.jsonl"), f => following.Update(f.Right, f.TimeMs)));
        var follow = new FollowSolver();
        Assert.Equal(0, Measure("FollowSolver", Looped("palm-up.jsonl"), f => follow.Update(f.Head ?? Pose3.Identity, f.TimeMs)));
        var chain = new SolverChain(new[] { PoseSteps.FollowTarget(), PoseSteps.FixedDistance(0.8f), PoseSteps.FaceUser() });
        Assert.Equal(0, Measure("SolverChain", Looped("palm-up.jsonl"), f => chain.Update(new SolverFrame(f.Head ?? Pose3.Identity, f.TimeMs))));
        Pose3 palmPose = new(new Vec3(-0.1f, 1.45f, -0.35f));
        Assert.Equal(0, Measure("HandConstraintSolver", Looped("palm-up.jsonl"), f =>
            HandConstraintSolver.Smooth(palmPose, HandConstraintSolver.Solve(palmPose, HandSide.Left, Vec3.Up, 0.1f, 0.1f), 16)));
        // The far-grab grace test an arbitration recipe runs every frame: the drift recording's rays against its box.
        var drifted = new ObjectManipulator(new ManipulationTransform(new Pose3(new Vec3(0.2658f, 1.2614f, -1.5291f)), 1f), new Vec3(0.05f, 0.05f, 0.05f))
        {
            RayPaddingDeg = 1.5f,
        };
        HandsFrame[] drift = Looped("manip-far-drift.jsonl");
        for (int i = 0; i < 10; i++) drifted.Update(drift[i]);
        float? graceSink = null;
        Assert.Equal(0, Measure("ObjectManipulator.FarGrabGrace", drift, f =>
            graceSink = HandRay.Compute(f.Right, f.Head) is Ray3 r ? drifted.FarGrabGrace(HandSide.Right, r, f.TimeMs) : null));
        output.WriteLine($"in grace on the last frame: {graceSink}");
    }

    /// <summary>Bytes allocated per step by <paramref name="step"/> over <paramref name="count"/> steps, after a warm-up of the same length.</summary>
    [Fact]
    public void FlightSticksAllocateNothing()
    {
        // The shaping on its own, per axis and radial, then both sticks with it (the game kit's per-frame path).
        FlightSticksConfig c = FlightSticks.Mode2Hands;
        Quat frame = Quat.AxisAngle(Vec3.Up, 0.3f);
        var shapingStick = new PinchDragStick();
        float sink = 0f;
        Assert.Equal(0, Measure("StickShaping.Shape", Looped("flight-two-hands.jsonl"), f =>
        {
            StickState s = shapingStick.Update(f.Left, f.TimeMs);
            sink += StickShaping.Shape(s.Offset, frame, c.Yaw, c.Throttle, c.Pitch).X + StickShaping.Radial(s.Offset, frame, c.RightRadial!).Z;
        }));
        var sticks = new FlightSticks();
        Assert.Equal(0, Measure("FlightSticks.Update", Looped("flight-two-hands.jsonl"), f => sink += sticks.Update(f).Throttle));
        var perAxis = new FlightSticks(c with { RightRadial = null });
        Assert.Equal(0, Measure("FlightSticks.Update, per axis", Looped("flight-right.jsonl"), f => sink += perAxis.Update(f).Pitch));
        Assert.True(float.IsFinite(sink));
    }

    private double MeasureSteps(string name, int count, Action<int> step)
    {
        for (int i = 0; i < count; i++) step(i);
        GC.Collect();
        GC.WaitForPendingFinalizers();
        GC.Collect();
        long before = GC.GetAllocatedBytesForCurrentThread();
        for (int pass = 1; pass <= Passes; pass++)
            for (int i = 0; i < count; i++) step(pass * count + i);
        double perStep = (GC.GetAllocatedBytesForCurrentThread() - before) / (double)(count * Passes);
        output.WriteLine($"{name}: {perStep:0.#} B/frame");
        return perStep;
    }

    [Fact]
    public void HeadGazeTargetSourceAllocatesNothing()
    {
        // The head turning to and fro across two entities and off them, 3 s at 30 Hz; the hits are the caller's,
        // computed before measuring (as the Kotlin budget test does).
        var eye = new Vec3(0f, 1.6f, 0f);
        var bounds = new RectM(-0.3f, -0.3f, 0.3f, 0.3f);
        FarTarget[] entityTargets =
        {
            new(new Pose3(new Vec3(-0.3f, 1.6f, -2f)), Array.Empty<PokeButton>(), bounds),
            new(new Pose3(new Vec3(0.3f, 1.6f, -2f)), Array.Empty<PokeButton>(), bounds),
        };
        string?[] entities = { "entity:a", "entity:b" };
        var hits = new FarHit?[90];
        for (int k = 0; k < hits.Length; k++)
        {
            float x = -0.9f + 1.8f * (k < 45 ? k : 90 - k) / 45f;
            hits[k] = FarPointer.HitTest(HeadGazeDwell.Ray(new Pose3(eye, Quat.LookRotation(new Vec3(x, 0f, -2f)))), entityTargets);
        }
        // The workload changes the target (on A, on B, on nothing), so the change path and the event are measured too.
        Assert.Equal(new int?[] { null, 0, 1 }, hits.Select(h => h?.Target).Distinct().OrderBy(t => t ?? -1).ToArray());
        var source = new HeadGazeTargetSource();
        int changes = 0;
        source.TargetChanged += _ => changes++;
        Assert.Equal(0, MeasureSteps("HeadGazeTargetSource.Update", hits.Length, i => source.Update(hits[i % hits.Length], entities, i * 33L)));
        Assert.True(changes > 2, $"{changes} changes");
    }

    [Fact]
    public void DwellTimerAllocatesNothingAndHeadGazeDwellStaysWithinItsCeiling()
    {
        // Two seconds on one key, one second on nothing, as the Kotlin budget test.
        var timer = new DwellTimer<int>();
        Assert.Equal(0, MeasureSteps("DwellTimer.Update", 90, i => timer.Update(i % 90 < 60 ? 7 : null, i * 33L)));
        // A head turning onto a panel's button and dwelling on it (the panel of the far-pointer case).
        var head = new Vec3(0f, 1.6f, 0f);
        FarTarget[] targets = { new(new Pose3(new Vec3(0.1958f, 1.2614f, -1.5291f), new Quat(-0.013774f, -0.028688f, -0.000395f, 0.999493f)), Buttons) };
        var heads = new Pose3[90];
        for (int k = 0; k < heads.Length; k++)
        {
            Vec3 aim = targets[0].Pose.TransformPoint(new Vec3(-0.055f + 0.11f * k / 89f, 0f, 0f));
            heads[k] = new Pose3(head, Quat.LookRotation(aim - head));
        }
        var dwell = new HeadGazeDwell();
        int dwelling = 0;
        double dwellB = MeasureSteps("HeadGazeDwell.Update", heads.Length, i =>
        {
            if (dwell.Update(heads[i % heads.Length], targets, i * 33L).Dwelling != null) dwelling++;
        });
        Assert.True(dwelling > 0, "the workload never dwells");
        Assert.InRange(dwellB, 0, Ceiling.HeadGazeDwell);
    }

    /// <summary>The panel and buttons of the poke cases (conformance/README.md scene of poke-button).</summary>
    private static readonly Pose3 Panel = new(new Vec3(0.1f, 1.2f, -0.45f), new Quat(0f, 0.173648f, 0f, 0.984808f));
    private static readonly PokeButton[] Buttons =
    {
        new(new RectM(-0.075f, -0.02f, -0.035f, 0.02f)), new(new RectM(-0.02f, -0.02f, 0.02f, 0.02f)), new(new RectM(0.035f, -0.02f, 0.075f, 0.02f)),
    };

    [Fact]
    public void ObjectResultsStayWithinTheirCeilings()
    {
        var poke = new PokeStateMachine();
        double pokeB = Measure("PokeStateMachine", Looped("poke-button.jsonl"), f =>
            poke.Update(HandFrame.Tip(f.Right) is Vec3 t ? Panel.InverseTransformPoint(t) : null, Buttons, f.TimeMs));
        var pokeOrPinch = new PokeOrPinchButtons();
        double popB = Measure("PokeOrPinchButtons", Looped("poke-button.jsonl"), f => pokeOrPinch.Update(f.Right, Panel, Buttons, f.TimeMs));
        var far = new FarPointer();
        FarTarget[] targets = { new(new Pose3(new Vec3(0.1958f, 1.2614f, -1.5291f), new Quat(-0.013774f, -0.028688f, -0.000395f, 0.999493f)), Buttons) };
        double farB = Measure("FarPointer", Looped("far-pointer.jsonl"), f => far.Update(f.Right, f.Head, targets, f.TimeMs));
        // A press whose ray slips off its button within the slop: the margin test is struct maths only.
        var slipping = new FarPointer { PressSlopDeg = 1f };
        double slipB = Measure("FarPointer, slipping", Looped("far-pointer-slip.jsonl"), f => slipping.Update(f.Right, f.Head, targets, f.TimeMs));
        var menu = new HandMenuEngine();
        Func<int, bool> all = _ => true;
        double menuB = Measure("HandMenuEngine", Looped("../sample/src/main/assets/recordings/hand-menu-poke.jsonl"), f => menu.Update(f, 8, all, 0.0003472f));
        var manip = new ObjectManipulator(new ManipulationTransform(new Pose3(new Vec3(0.05f, 1.25f, -0.4f)), 1f), new Vec3(0.05f, 0.05f, 0.05f));
        manip.TransformConstraints = new[] { TransformConstraints.MoveAxes(true, false, true), TransformConstraints.FaceUser() };
        double manipB = Measure("ObjectManipulator", Looped("manip-two-hands.jsonl"), f => manip.Update(f));
        var handles = new ObjectManipulator(new ManipulationTransform(new Pose3(new Vec3(0f, 1.2f, -0.45f)), 1f), new Vec3(0.06f, 0.06f, 0.06f))
        {
            Bounds = new BoundsControl { Visible = true },
        };
        double handlesB = Measure("ObjectManipulator with bounds", Looped("manip-handle.jsonl"), f => handles.Update(f));
        var smoothed = new ObjectManipulator(new ManipulationTransform(new Pose3(new Vec3(0.05f, 1.25f, -0.4f)), 1f), new Vec3(0.05f, 0.05f, 0.05f))
        {
            Smoothing = new ManipulationSmoothing(), RayPaddingDeg = 1.5f,
        };
        double smoothedB = Measure("ObjectManipulator smoothed and padded", Looped("manip-two-hands.jsonl"), f => smoothed.Update(f));
        // Ceilings: measured + 10 % (see the class summary).
        Assert.InRange(manipB, 0, Ceiling.ObjectManipulator);
        Assert.InRange(handlesB, 0, Ceiling.ObjectManipulatorBounds);
        Assert.InRange(smoothedB, 0, Ceiling.ObjectManipulatorSmoothed);
        Assert.InRange(pokeB, 0, Ceiling.Poke);
        Assert.InRange(popB, 0, Ceiling.PokeOrPinch);
        Assert.InRange(farB, 0, Ceiling.FarPointer);
        Assert.InRange(slipB, 0, Ceiling.FarPointer);
        Assert.InRange(menuB, 0, Ceiling.HandMenu);
    }

    /// <summary>
    /// Measured on .NET 10 (Release), median pass, plus 10 %: 96, 352, 216 and 296 B/frame; the object manipulator 566
    /// (two hands, two constraints), 569 (visible bounds, the handle recording looped; its passes range from 532 to 672)
    /// and 566 (smoothing and ray padding, two hands) B/frame: its state record plus the per-frame maps of rays and ray
    /// hits; head-gaze dwell 232 B/frame (its result record and the dwelt target's visuals).
    /// </summary>
    private static class Ceiling
    {
        public const double Poke = 106;
        public const double PokeOrPinch = 388;
        public const double FarPointer = 238;
        public const double HandMenu = 326;
        public const double ObjectManipulator = 623;
        public const double ObjectManipulatorBounds = 625;
        public const double ObjectManipulatorSmoothed = 623;
        public const double HeadGazeDwell = 255;
    }
}

/// <summary>The collection of <see cref="AllocationTest"/>: never run in parallel with other tests.</summary>
[CollectionDefinition(Name, DisableParallelization = true)]
public class AllocationCollection
{
    /// <summary>The collection's name.</summary>
    public const string Name = "Allocation";
}

/// <summary>
/// The median of the bytes the test thread allocates in each pass of <c>stepsPerPass</c> steps, for a zero-allocation
/// check outside <see cref="AllocationTest"/>. Two passes warm up first, so every path in the step has run and been
/// compiled before anything is counted. A one-off on the test thread (the runtime compiling or loading something in the
/// middle of a pass) lands in one pass and is left out; an allocation in every step is in every pass. Use it from a
/// class in the <see cref="AllocationCollection"/>, so no other test allocates alongside.
/// </summary>
internal static class AllocationPasses
{
    public static long MedianPass(int stepsPerPass, Action<int> step, int passes = 21)
    {
        for (int warm = 0; warm < 2; warm++)
            for (int i = 0; i < stepsPerPass; i++) step(i);
        GC.Collect();
        GC.WaitForPendingFinalizers();
        GC.Collect();
        var bytes = new long[passes];
        for (int pass = 0; pass < passes; pass++)
        {
            long before = GC.GetAllocatedBytesForCurrentThread();
            for (int i = 0; i < stepsPerPass; i++) step(i);
            bytes[pass] = GC.GetAllocatedBytesForCurrentThread() - before;
        }
        Array.Sort(bytes);
        return bytes[passes / 2];
    }
}
