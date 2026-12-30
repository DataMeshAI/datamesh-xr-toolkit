// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using DataMesh.Xr.Commands;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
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
/// It runs alone, after the other tests: a garbage collection that another test's allocations start in the middle of
/// a measurement can add a few bytes to the thread's count.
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

    /// <summary>Bytes allocated per frame by <paramref name="step"/> over <paramref name="frames"/>, after a warm-up over the first pass.</summary>
    private double Measure(string name, HandsFrame[] frames, Action<HandsFrame> step)
    {
        int warm = frames.Length / Passes;
        for (int i = 0; i < warm; i++) step(frames[i]);
        // Settle the heap first: a collection during the measurement can add a few bytes to the thread's count.
        GC.Collect();
        GC.WaitForPendingFinalizers();
        GC.Collect();
        long before = GC.GetAllocatedBytesForCurrentThread();
        for (int i = warm; i < frames.Length; i++) step(frames[i]);
        double perFrame = (GC.GetAllocatedBytesForCurrentThread() - before) / (double)(frames.Length - warm);
        output.WriteLine($"{name}: {perFrame:0.#} B/frame");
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
        Assert.InRange(menuB, 0, Ceiling.HandMenu);
    }

    /// <summary>
    /// Measured on .NET 10 (Release), plus 10 %: 96, 352, 216 and 296 B/frame; the object manipulator 566 (two hands,
    /// two constraints), 568 (visible bounds, the handle recording looped) and 566 (smoothing and ray padding, two hands)
    /// B/frame: its state record plus the per-frame maps of rays
    /// and ray hits.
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
    }
}

/// <summary>The collection of <see cref="AllocationTest"/>: never run in parallel with other tests.</summary>
[CollectionDefinition(Name, DisableParallelization = true)]
public class AllocationCollection
{
    /// <summary>The collection's name.</summary>
    public const string Name = "Allocation";
}
