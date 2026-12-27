// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

using System.Collections.Generic;
using DataMesh.Xr.Commands;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using DataMesh.Xr.Themes;
using Xunit;

namespace DataMesh.Xr.Tests;

public class InteractionTest
{
    private static readonly Interactor RightPoke = new(InteractorKind.Poke, HandSide.Right);

    [Theory]
    [InlineData(PressPhase.Idle, 0f, 0f)]
    [InlineData(PressPhase.Near, 0.4f, 0.1f)]
    [InlineData(PressPhase.Pressed, 1f, 0.8f)]
    public void PressVisualRoundTrips(PressPhase phase, float proximity, float depth)
    {
        var v = new PressVisual(phase, proximity, depth);
        InteractionState s = v.ToInteractionState(RightPoke);
        Assert.Equal(v, s.ToPressVisual());
        Assert.Equal(phase != PressPhase.Idle, s.IsHoveredBy(InteractorKind.Poke));
        Assert.Equal(phase == PressPhase.Pressed, s.Selected);
    }

    [Fact]
    public void MergeUnitesAndTakesTheMaximum()
    {
        var voice = new Interactor(InteractorKind.Voice);
        InteractionState a = new PressVisual(PressPhase.Near, 0.3f, 0f).ToInteractionState(RightPoke);
        var b = new InteractionState { SelectedBy = new HashSet<Interactor> { voice }, Selectedness = 0.5f, Toggled = true };
        InteractionState m = InteractionState.Merge(new[] { a, b });
        Assert.True(m.Hovered);
        Assert.True(m.Heard);
        Assert.True(m.Toggled);
        Assert.Equal(0.5f, m.Selectedness);
        Assert.Equal(0.3f, m.Proximity);
        Assert.Equal(InteractionState.Idle, InteractionState.Merge(new InteractionState[0]));
        Assert.Equal(PressVisual.Idle, (m with { Disabled = true }).ToPressVisual());
    }

    [Fact]
    public void EqualityComparesSetsByContent()
    {
        var x = new InteractionState { HoveredBy = new HashSet<Interactor> { RightPoke } };
        var y = new InteractionState { HoveredBy = new HashSet<Interactor> { new(InteractorKind.Poke, HandSide.Right) } };
        Assert.Equal(x, y);
        Assert.Equal(x.GetHashCode(), y.GetHashCode());
        Assert.NotEqual(x, InteractionState.Idle);
    }

    [Fact]
    public void CommandRunsOnlyWhenEnabled()
    {
        int runs = 0;
        var cmd = new XrCommand("start", "Start", () => runs++);
        Assert.True(cmd.Run());
        Assert.False((cmd with { Enabled = false }).Run());
        Assert.Equal(1, runs);
        Assert.Equal(new[] { "Start" }, cmd.EffectivePhrases);
        Assert.Equal(new[] { "go" }, (cmd with { Phrases = new[] { "go" } }).EffectivePhrases);
        Assert.False(new XrCommand("x", "X").Run());
    }

    [Fact]
    public void ThemesMatchTheKotlinPresets()
    {
        Assert.Same(XrThemes.Additive, XrThemes.ForBlendMode(XrBlendMode.Additive));
        Assert.Same(XrThemes.Passthrough, XrThemes.ForBlendMode(XrBlendMode.AlphaBlend));
        Assert.Same(XrThemes.Passthrough, XrThemes.ForBlendMode(XrBlendMode.Opaque));
        Assert.Equal(new[] { "additive", "mrtk3-style", "high-contrast", "passthrough", "display-glasses" }, System.Linq.Enumerable.Select(XrThemes.All, t => t.Name));
        // 0xFF8CCBFF at 35 %.
        Assert.Equal(new XrColor(0x8C / 255f, 0xCB / 255f, 1f, 0.35f), XrThemes.Additive.Colors.NearGlow);
        Assert.Equal(0.94f, XrThemes.Passthrough.Colors.Panel.A);
        Assert.Equal(XrThemes.Passthrough.Colors.Panel, XrThemes.Passthrough.Colors.ButtonBase);
        Assert.Equal(XrColor.Transparent, XrThemes.Additive.Colors.ButtonBase);
    }
}
