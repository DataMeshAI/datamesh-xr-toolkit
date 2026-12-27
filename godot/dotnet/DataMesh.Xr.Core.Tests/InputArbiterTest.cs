// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using Xunit;

namespace DataMesh.Xr.Tests;

/// <summary>InputArbiter: priority then distance, engaged owners keep the hand, and the frames each owner gets.</summary>
public class InputArbiterTest
{
    private const string Menu = "hand menu", Obj = "object", Near = "near panel", Far = "far panel";
    private static readonly IReadOnlyDictionary<HandJoint, Pose3> NoJoints = new Dictionary<HandJoint, Pose3>();
    private readonly HandsFrame frame = new(new HandFrame(HandSide.Left, true, NoJoints), new HandFrame(HandSide.Right, true, NoJoints), TimeMs: 1L);

    [Fact]
    public void HandMenuInFrontOfAnObjectTakesTheHand()
    {
        var a = new InputArbiter();
        // The object was hovered first.
        Assert.True(a.Claim(HandSide.Right, Obj, priority: 0, distanceM: 1.5f));
        // The menu, with a higher priority, takes the hand, whatever the distances.
        Assert.True(a.Claim(HandSide.Right, Menu, priority: 10, distanceM: 2.0f));
        Assert.Equal(Menu, a.Owner(HandSide.Right));
        Assert.False(a.Claim(HandSide.Right, Obj, priority: 0, distanceM: 0.1f));
        // The object's engine no longer sees the right hand; the left is free and stays.
        HandsFrame forObject = a.FrameFor(Obj, frame);
        Assert.Null(forObject.Right);
        Assert.Same(frame.Left, forObject.Left);
        Assert.Same(frame, a.FrameFor(Menu, frame));
    }

    [Fact]
    public void OfTwoOverlappingTargetsTheNearerWins()
    {
        var a = new InputArbiter();
        Assert.True(a.Claim(HandSide.Left, Far, 0, 2.0f));
        Assert.True(a.Claim(HandSide.Left, Near, 0, 1.2f));
        Assert.False(a.Claim(HandSide.Left, Far, 0, 2.0f));
        // A tie keeps the current owner.
        Assert.False(a.Claim(HandSide.Left, Far, 0, 1.2f));
        Assert.Equal(Near, a.Owner(HandSide.Left));
        Assert.Null(a.FrameFor(Far, frame).Left);
    }

    [Fact]
    public void AnEngagedOwnerKeepsTheHandUntilItReleases()
    {
        var a = new InputArbiter();
        Assert.True(a.Claim(HandSide.Right, Obj, 0, 1.5f, engaged: true));
        // The menu opens while the object is held: the object keeps the hand.
        Assert.False(a.Claim(HandSide.Right, Menu, 10, 0.3f));
        Assert.Null(a.FrameFor(Menu, frame).Right);
        // Still held next frame.
        Assert.True(a.Claim(HandSide.Right, Obj, 0, 1.5f, engaged: true));
        Assert.False(a.Claim(HandSide.Right, Menu, 10, 0.3f));
        // Let go: no longer engaged, so the menu takes it.
        Assert.True(a.Claim(HandSide.Right, Obj, 0, 1.5f, engaged: false));
        Assert.True(a.Claim(HandSide.Right, Menu, 10, 0.3f));
        Assert.Equal(Menu, a.Owner(HandSide.Right));
    }

    [Fact]
    public void ReleaseFreesOnlyTheOwnersHand()
    {
        var a = new InputArbiter();
        a.Claim(HandSide.Right, Obj, 0, 1f, engaged: true);
        a.Release(HandSide.Right, Menu);
        Assert.Equal(Obj, a.Owner(HandSide.Right));
        a.Release(HandSide.Right, Obj);
        Assert.Null(a.Owner(HandSide.Right));
        Assert.True(a.Claim(HandSide.Right, Menu, -5, 9f));
        // Each hand has its own owner.
        Assert.True(a.Claim(HandSide.Left, Obj, 0, 1f));
        HandsFrame forObject = a.FrameFor(Obj, frame);
        Assert.Null(forObject.Right);
        Assert.Same(frame.Left, forObject.Left);
        a.Reset();
        Assert.Null(a.Owner(HandSide.Left));
        Assert.Null(a.Owner(HandSide.Right));
        Assert.Same(frame, a.FrameFor(Obj, frame));
    }

    [Fact]
    public void AMissingHandIsNotCopied()
    {
        var a = new InputArbiter();
        a.Claim(HandSide.Left, Menu, 0, 1f);
        var rightOnly = new HandsFrame(Right: frame.Right, TimeMs: 2L);
        Assert.Same(rightOnly, a.FrameFor(Obj, rightOnly));
    }

    [Fact]
    public void OwnersAreComparedWithEquals()
    {
        var a = new InputArbiter();
        // Two equal strings that are different instances (as parsed from a script) are the same owner.
        string first = new string("menu".ToCharArray()), second = new string("menu".ToCharArray());
        Assert.NotSame(first, second);
        Assert.True(a.Claim(HandSide.Right, first, 0, 1f, engaged: true));
        Assert.True(a.Claim(HandSide.Right, second, 0, 1f));
        Assert.Same(frame, a.FrameFor(second, frame));
        a.Release(HandSide.Right, second);
        Assert.Null(a.Owner(HandSide.Right));
    }

    private HandsFrame? dropped;

    [Fact]
    public void ClaimAndFrameForWithoutADropAllocateNothing()
    {
        var a = new InputArbiter();
        object pointer = new(), menu = new();
        a.Claim(HandSide.Right, pointer, 0, 1f);
        a.FrameFor(pointer, frame);
        long before = GC.GetAllocatedBytesForCurrentThread();
        for (int i = 0; i < 10_000; i++)
        {
            a.Claim(HandSide.Right, pointer, 0, 1f, engaged: i % 2 == 0);
            a.Claim(HandSide.Right, menu, i % 2 == 0 ? 10 : -10, 0.5f);
            a.Claim(HandSide.Right, pointer, 0, 1f);
            // The owner of the right hand, with the left free: nothing to drop.
            _ = a.FrameFor(a.Owner(HandSide.Right)!, frame);
            a.Release(HandSide.Right, menu);
        }
        Assert.Equal(0, GC.GetAllocatedBytesForCurrentThread() - before);
        // Taking a hand away copies the frame.
        before = GC.GetAllocatedBytesForCurrentThread();
        dropped = a.FrameFor(menu, frame);
        Assert.True(GC.GetAllocatedBytesForCurrentThread() - before > 0);
        Assert.Null(dropped.Right);
    }
}
