// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using Xunit;

namespace DataMesh.Xr.Tests;

public class HoldAndGraceTest
{
    [Fact]
    public void HoldFiresOnceAfterHoldMs()
    {
        var hold = new HoldToConfirm();
        Assert.Equal(new HoldState(0f, false), hold.Update(false, 0));
        Assert.Equal(new HoldState(0f, false), hold.Update(true, 100));
        Assert.Equal(0.5f, hold.Update(true, 400).Progress, 5);
        Assert.Equal(new HoldState(1f, true), hold.Update(true, 700));
        Assert.Equal(new HoldState(1f, false), hold.Update(true, 900));
        Assert.Equal(new HoldState(0f, false), hold.Update(false, 950));
        Assert.Equal(new HoldState(0f, false), hold.Update(true, 1000));
    }

    [Fact]
    public void ReleasingEarlyDoesNotFire()
    {
        var hold = new HoldToConfirm(new HoldConfig(600));
        hold.Update(true, 0);
        Assert.False(hold.Update(true, 590).Fired);
        hold.Update(false, 600);
        Assert.False(hold.Update(true, 610).Fired);
        Assert.True(hold.Update(true, 1210).Fired);
    }

    [Fact]
    public void ZeroHoldFiresOnTheFirstFrameAndResetStartsOver()
    {
        var hold = new HoldToConfirm(new HoldConfig(0));
        Assert.Equal(new HoldState(1f, true), hold.Update(true, 5));
        Assert.Equal(new HoldState(1f, false), hold.Update(true, 6));
        hold.Reset();
        Assert.True(hold.Update(true, 7).Fired);
    }

    [Fact]
    public void GraceKeepsTrackingForGraceMs()
    {
        var grace = new TrackingGrace();
        Assert.False(grace.Update(false, 0));
        Assert.True(grace.Update(true, 100));
        Assert.True(grace.Update(false, 300));
        Assert.True(grace.Update(false, 400));
        Assert.False(grace.Update(false, 401));
        Assert.True(grace.Update(true, 500));
        grace.Reset();
        Assert.False(grace.Update(false, 501));
    }
}
