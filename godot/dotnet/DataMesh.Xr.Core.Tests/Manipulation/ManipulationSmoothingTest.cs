// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Solvers.Manipulation;
using Xunit;

namespace DataMesh.Xr.Tests.Manipulation;

/// <summary>Mirrors the Kotlin ManipulationSmoothingTest: smoothing, tracking grace and ray padding.</summary>
public class ManipulationSmoothingTest
{
    private static readonly Vec3 Centre = new(0.1f, 1.3f, -0.45f);
    private static readonly Vec3 Half = new(0.05f, 0.05f, 0.05f);
    private static readonly Vec3 GrabAt = Centre + new Vec3(0.06f, 0f, 0f);

    private static ObjectManipulator Manipulator(ManipulationSmoothing? smoothing) =>
        new(new ManipulationTransform(new Pose3(Centre)), Half) { Smoothing = smoothing };

    private static HandsFrame Frame(long t, HandFrame? right, HandFrame? left = null) => new(left, right, M.Head, t);

    /// <summary>A repeatable noise source giving -1..1 (the Kotlin test's generator).</summary>
    private sealed class Noise
    {
        private ulong seed = 12345UL;
        public float Next() { seed = seed * 6364136223846793005UL + 1442695040888963407UL; return (int)((seed >> 33) & 0xFFFF) / 32767.5f - 1f; }
        public Vec3 Vec(float a) => new(Next() * a, Next() * a, Next() * a);
    }

    private static float Spread(IReadOnlyList<Vec3> points)
    {
        Vec3 mean = points.Aggregate(new Vec3(0f, 0f, 0f), (a, p) => a + p) * (1f / points.Count);
        return MathF.Sqrt(points.Sum(p => (p - mean).Dot(p - mean)) / points.Count);
    }

    private static float HoldStill(ManipulationSmoothing? smoothing)
    {
        ObjectManipulator m = Manipulator(smoothing);
        var noise = new Noise();
        long t = 0;
        m.Update(Frame(t, M.Right(GrabAt, false)));
        var output = new List<Vec3>();
        for (int k = 0; k < 240; k++)
        {
            t += 16;
            ManipulationState s = m.Update(Frame(t, M.Right(GrabAt + noise.Vec(0.003f), true)));
            Assert.Equal(ManipulationPhase.Near, s.Phase);
            if (k >= 60) output.Add(s.Transform.Pose.Position);
        }
        return Spread(output);
    }

    [Fact]
    public void OffByDefault()
    {
        var m = new ObjectManipulator(new ManipulationTransform(), Half);
        Assert.Null(m.Smoothing);
        Assert.Equal(0f, m.RayPaddingDeg);
    }

    [Fact]
    public void JitteryHandsGiveASteadierObject()
    {
        float raw = HoldStill(null), smoothed = HoldStill(new ManipulationSmoothing());
        Assert.True(smoothed < raw / 3, $"smoothed {smoothed} vs raw {raw}");
    }

    [Fact]
    public void ReleaseLeavesTheObjectWhereItWasDrawn()
    {
        ObjectManipulator m = Manipulator(new ManipulationSmoothing());
        long t = 0;
        m.Update(Frame(t, M.Right(GrabAt, false)));
        t += 16; m.Update(Frame(t, M.Right(GrabAt, true)));
        Vec3 drawn = default;
        for (int k = 1; k <= 10; k++) { t += 16; drawn = m.Update(Frame(t, M.Right(GrabAt + new Vec3(k * 0.02f, 0f, 0f), true))).Transform.Pose.Position; }
        t += 16;
        ManipulationState released = m.Update(Frame(t, M.Right(GrabAt + new Vec3(0.2f, 0f, 0f), false)));
        Assert.True(released.Ended);
        M.Vec(drawn, released.Transform.Pose.Position, 1e-6f);
    }

    [Fact]
    public void AShortTrackingLossKeepsHolding()
    {
        ObjectManipulator m = Manipulator(new ManipulationSmoothing());
        long t = 0;
        m.Update(Frame(t, M.Right(GrabAt, false)));
        t += 16; m.Update(Frame(t, M.Right(GrabAt, true)));
        HandFrame lost = M.Hand(HandSide.Right, GrabAt, true, tracked: false);
        for (int k = 0; k < 6; k++) { t += 16; Assert.Equal(ManipulationPhase.Near, m.Update(Frame(t, lost)).Phase); }
        t += 16; Assert.Equal(ManipulationPhase.Near, m.Update(Frame(t, M.Right(GrabAt, true))).Phase);
        for (int k = 0; k < 12; k++) { t += 16; m.Update(Frame(t, lost)); }
        Assert.Equal(ManipulationPhase.Idle, m.Update(Frame(t + 16, lost)).Phase);
        ObjectManipulator plain = Manipulator(null);
        plain.Update(Frame(0, M.Right(GrabAt, false)));
        plain.Update(Frame(16, M.Right(GrabAt, true)));
        Assert.Equal(ManipulationPhase.Idle, plain.Update(Frame(32, lost)).Phase);
    }

    [Fact]
    public void PaddingMakesASmallFarObjectEasyToHit()
    {
        HandFrame hand = M.Right(new Vec3(0.2f, 1.3f, -0.3f), false);
        Ray3 ray = HandRay.Compute(hand, M.Head)!.Value;
        Vec3 target = ray.Origin + Quat.AxisAngle(new Vec3(0f, 1f, 0f), 1.5f * MathF.PI / 180f).Rotate(ray.Direction) * 2f;
        var m = new ObjectManipulator(new ManipulationTransform(new Pose3(target)), new Vec3(0.02f, 0.02f, 0.02f));
        ManipulationState s0 = m.Update(Frame(0, hand));
        Assert.Empty(s0.RayHits);
        m.RayPaddingDeg = 1.5f;
        ManipulationState s = m.Update(Frame(16, hand));
        Assert.Contains(HandSide.Right, s.Hovered);
        Assert.Equal(0f, s.Bounds.DistanceTo(s.RayHits[HandSide.Right]), 4);
        Assert.NotNull(m.RayHit(s.Rays[HandSide.Right]));
        Assert.Equal(ManipulationPhase.Far, m.Update(Frame(32, M.Right(new Vec3(0.2f, 1.3f, -0.3f), true))).Phase);
    }
}
