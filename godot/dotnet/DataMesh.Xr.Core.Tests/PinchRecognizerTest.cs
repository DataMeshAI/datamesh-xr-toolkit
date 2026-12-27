// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

using System.Linq;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using Xunit;

namespace DataMesh.Xr.Tests;

public class PinchRecognizerTest
{
    private static readonly Vec3 At = new(0.1f, 1.2f, -0.4f);

    private static bool[] Feed(PinchRecognizer p, params float[] gaps) =>
        gaps.Select(g => p.Update(g < 0 ? TestHands.Lost() : TestHands.Pinch(At, g))).ToArray();

    [Fact]
    public void StartsBelowPinchAndReleasesAboveRelease() =>
        Assert.Equal(new[] { false, true, true, true, false, false },
            Feed(new PinchRecognizer(), 0.05f, 0.015f, 0.03f, 0.035f, 0.036f, 0.025f));

    [Fact]
    public void LosingTheHandEndsThePinch()
    {
        var p = new PinchRecognizer();
        Assert.Equal(new[] { true, false, false }, Feed(p, 0.01f, -1f, 0.03f));
        Assert.False(p.Update(null));
        Assert.Null(PinchRecognizer.Distance(TestHands.Pinch(At, 0.01f, tracked: false)));
    }

    [Fact]
    public void AdaptiveReleaseFollowsTheClosestGap()
    {
        // Closest 0.005: limit = clamp(0.005 + 0.015, 0.02 + 0.003, 0.035) = 0.023.
        var p = new PinchRecognizer(new PinchConfig(), new AdaptivePinchRelease());
        Assert.Equal(new[] { true, true, true, false }, Feed(p, 0.015f, 0.005f, 0.0225f, 0.024f));
        Assert.Equal(0.005f, p.Closest, 6);
        // Closest 0.018: limit = 0.033.
        var q = new PinchRecognizer(new PinchConfig(), new AdaptivePinchRelease());
        Assert.Equal(new[] { true, true, false }, Feed(q, 0.018f, 0.032f, 0.034f));
    }

    [Fact]
    public void MissingTipJointMeansNotTracked()
    {
        var hand = new HandFrame(HandSide.Left, true, new System.Collections.Generic.Dictionary<HandJoint, Pose3> { [HandJoint.IndexTip] = new Pose3(At) });
        Assert.False(HandFrame.IsTracked(hand));
        Assert.Null(HandFrame.PinchPoint(hand));
        Assert.False(new PinchRecognizer().Update(hand));
    }
}
