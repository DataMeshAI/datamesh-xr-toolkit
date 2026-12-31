// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using Xunit;
using static DataMesh.Xr.Input.InputModality;

namespace DataMesh.Xr.Tests;

/// <summary>
/// InputModalityTracker on a virtual clock: first report, hold before switching, cancelling, disabled, override,
/// events. In the allocation collection, for its zero-allocation check.
/// </summary>
[Collection(AllocationCollection.Name)]
public class InputModalityTrackerTest
{
    private long now;
    private int clockReads;

    private InputModalityTracker Tracker(ModalityConfig? config = null) => new(config, () => { clockReads++; return now; });

    /// <summary>Reports <paramref name="m"/> every 16 ms from now until <paramref name="untilMs"/>.</summary>
    private void Stream(InputModalityTracker t, InputModality m, long untilMs)
    {
        while (now < untilMs) { t.Report(m); now += 16; }
    }

    [Fact]
    public void NullUntilTheFirstReportWhichSwitchesAtOnce()
    {
        InputModalityTracker t = Tracker();
        Assert.Null(t.Active);
        t.Report(HandPoke);
        Assert.Equal(HandPoke, t.Active);
    }

    [Fact]
    public void ANewModalitySwitchesOnlyAfterTheHoldTime()
    {
        InputModalityTracker t = Tracker();
        Stream(t, HandPoke, 1_000);
        long start = now;
        t.Report(Mouse);
        now = start + 799; t.Report(Mouse);
        Assert.Equal(HandPoke, t.Active);
        now = start + 800; t.Report(Mouse);
        Assert.Equal(Mouse, t.Active);
    }

    [Fact]
    public void ASingleStrayReportNeverSwitches()
    {
        InputModalityTracker t = Tracker();
        t.Report(HandRaycast);
        now = 100; t.Report(InputModality.Voice);
        now = 5_000;
        Assert.Equal(HandRaycast, t.Active);
    }

    [Fact]
    public void AReportOfTheActiveModalityCancelsTheChange()
    {
        InputModalityTracker t = Tracker();
        t.Report(HandPoke);
        now = 100; t.Report(Mouse);
        now = 500; t.Report(HandPoke);
        // The mouse must start its hold again.
        now = 1_000; t.Report(Mouse);
        Assert.Equal(HandPoke, t.Active);
        now = 1_799; t.Report(Mouse);
        Assert.Equal(HandPoke, t.Active);
        now = 1_800; t.Report(Mouse);
        Assert.Equal(Mouse, t.Active);
    }

    [Fact]
    public void TwoInputsAtOnceKeepTheActiveOne()
    {
        InputModalityTracker t = Tracker();
        t.Report(HandRaycast);
        for (int i = 0; i < 200; i++) { now += 16; t.Report(Controller); t.Report(HandRaycast); }
        Assert.Equal(HandRaycast, t.Active);
    }

    [Fact]
    public void ANewerCandidateRestartsTheHold()
    {
        InputModalityTracker t = Tracker();
        t.Report(HandPoke);
        now = 100; t.Report(Mouse);
        now = 600; t.Report(Focus);
        now = 1_000; t.Report(Mouse);
        Assert.Equal(HandPoke, t.Active);
        now = 1_400; t.Report(Focus);
        Assert.Equal(HandPoke, t.Active); // Focus was replaced as candidate by Mouse at 1000.
        now = 2_200; t.Report(Focus);
        Assert.Equal(Focus, t.Active);
    }

    [Fact]
    public void DisabledModalitiesAreIgnored()
    {
        InputModalityTracker t = Tracker(new ModalityConfig(new HashSet<InputModality> { HandPoke, HandRaycast }));
        t.Report(Mouse);
        Assert.Null(t.Active);
        t.Report(HandPoke);
        Stream(t, Mouse, 5_000);
        Assert.Equal(HandPoke, t.Active);
        Stream(t, HandRaycast, 6_000);
        Assert.Equal(HandRaycast, t.Active);
    }

    [Fact]
    public void ZeroHoldSwitchesOnEveryNewModality()
    {
        InputModalityTracker t = Tracker(new ModalityConfig(HoldMs: 0));
        t.Report(HandPoke); t.Report(Mouse);
        Assert.Equal(Mouse, t.Active);
        t.Report(InputModality.Voice);
        Assert.Equal(InputModality.Voice, t.Active);
    }

    [Fact]
    public void OverrideWinsAndNullReturnsToTheAutomaticChoice()
    {
        InputModalityTracker t = Tracker();
        t.Report(HandPoke);
        t.Override(Controller);
        Assert.Equal(Controller, t.Active);
        // Reports keep updating the automatic choice under the override.
        Stream(t, Mouse, 2_000);
        Assert.Equal(Controller, t.Active);
        t.Override(null);
        Assert.Equal(Mouse, t.Active);
        // An override before any report, then back to none.
        InputModalityTracker fresh = Tracker();
        fresh.Override(InputModality.Voice);
        Assert.Equal(InputModality.Voice, fresh.Active);
        fresh.Override(null);
        Assert.Null(fresh.Active);
    }

    [Fact]
    public void ActiveChangedFiresOnlyOnARealChange()
    {
        InputModalityTracker t = Tracker();
        var seen = new List<InputModality?>();
        t.ActiveChanged += m => seen.Add(m);
        t.Report(HandPoke);
        t.Report(HandPoke);
        Stream(t, Mouse, 1_000);
        // Under an override nothing shows, and ending it on the same value fires nothing.
        t.Override(Mouse);
        Stream(t, HandPoke, 2_000);
        t.Override(Mouse);
        t.Override(null);
        Assert.Equal(new InputModality?[] { HandPoke, Mouse, HandPoke }, seen);
        Assert.Equal(HandPoke, t.Active);
        t.Override(null);
        Assert.Equal(3, seen.Count);
    }

    [Fact]
    public void ReportsOfTheActiveModalityDoNotReadTheClock()
    {
        InputModalityTracker t = Tracker();
        t.Report(HandPoke);
        for (int i = 0; i < 100; i++) t.Report(HandPoke);
        Assert.Equal(0, clockReads);
        t.Report(Mouse);
        Assert.Equal(1, clockReads);
    }

    [Fact]
    public void NegativeHoldIsRejected()
    {
        Assert.Throws<ArgumentOutOfRangeException>(() => new ModalityConfig(HoldMs: -1));
        Assert.Throws<ArgumentOutOfRangeException>(() => new ModalityConfig() with { HoldMs = -5 });
    }

    [Fact]
    public void DefaultsMatchTheKotlinToolkit()
    {
        var c = new ModalityConfig();
        Assert.Equal(9, c.Enabled.Count);
        Assert.True(c.UseHeadForGaze);
        Assert.Equal(800L, c.HoldMs);
        Assert.Same(ModalityConfig.All, c.Enabled);
    }

    [Fact]
    public void InteractorMapping()
    {
        Assert.Equal(HandPoke, new Interactor(InteractorKind.Poke, HandSide.Left).ToInputModality());
        Assert.Equal(HandRaycast, new Interactor(InteractorKind.FarRay, HandSide.Right).ToInputModality());
        Assert.Equal(GazeDwell, new Interactor(InteractorKind.GazeDwell).ToInputModality());
        Assert.Equal(InputModality.Voice, new Interactor(InteractorKind.Voice).ToInputModality());
        Assert.Equal(Focus, new Interactor(InteractorKind.Focus).ToInputModality());
        Assert.Null(new Interactor(InteractorKind.Touch).ToInputModality());
    }

    [Fact]
    public void ReportAllocatesNothing()
    {
        InputModalityTracker t = Tracker();
        t.ActiveChanged += _ => { };
        t.Report(HandPoke);
        Assert.Equal(0, AllocationPasses.MedianPass(1000, i =>
        {
            now += 16;
            t.Report(HandPoke);
            t.Report(i % 200 < 100 ? HandPoke : Mouse);
        }));
    }
}
