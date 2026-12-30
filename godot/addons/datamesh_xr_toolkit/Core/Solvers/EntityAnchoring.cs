// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using DataMesh.Xr.Entity;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Solvers;

/// <summary>How an entity is highlighted.</summary>
public enum HighlightStyle
{
    /// <summary>A thin outline round the entity: the default on an additive (optical see-through) display.</summary>
    Outline,

    /// <summary>A soft, wider glow round the entity.</summary>
    Glow,

    /// <summary>No highlight (the card and the arrow still follow the entity).</summary>
    None,
}

/// <summary>
/// How a highlight is coloured: <see cref="Normal"/> in the theme's accent, <see cref="Alert"/> in its failure colour,
/// for an entity in alarm. Colour is never the only cue: say why in the view (a status, a value's level) as well.
/// </summary>
public enum HighlightTone
{
    /// <summary>The theme's accent colour.</summary>
    Normal,

    /// <summary>The theme's failure colour, for an entity in alarm.</summary>
    Alert,
}

/// <summary>
/// What to draw for an entity's highlight, from the style and the fix's confidence: <c>Locked</c> draws the style
/// solid, <c>Approximate</c> dashed with an "approximate position" caption (never drawn like a locked fix), <c>Lost</c>
/// nothing. An overlay only shows roughly where the entity is; a solid line is never a claim that it sits exactly there.
/// </summary>
public sealed class EntityHighlight : IEquatable<EntityHighlight>
{
    private EntityHighlight(HighlightStyle style, bool visible, bool dashed, bool captioned)
    {
        Style = style;
        Visible = visible;
        Dashed = dashed;
        Captioned = captioned;
    }

    /// <summary>The style asked for.</summary>
    public HighlightStyle Style { get; }

    /// <summary>Whether to draw anything.</summary>
    public bool Visible { get; }

    /// <summary>Whether the line is dashed (the fix is approximate).</summary>
    public bool Dashed { get; }

    /// <summary>Whether to show the approximate-position caption.</summary>
    public bool Captioned { get; }

    /// <summary>The highlight for <paramref name="style"/> at <paramref name="confidence"/>.</summary>
    public static EntityHighlight Of(HighlightStyle style, FixConfidence confidence)
    {
        bool approximate = confidence == FixConfidence.Approximate;
        bool drawn = style != HighlightStyle.None && confidence != FixConfidence.Lost;
        return Table[(int)style * 3 + (int)confidence] ??= new EntityHighlight(style, drawn, drawn && approximate, drawn && approximate);
    }

    /// <summary>The highlight for <paramref name="style"/> and <paramref name="fix"/> (nothing for a fix that is null or not found).</summary>
    public static EntityHighlight Of(HighlightStyle style, EntityFix? fix) =>
        Of(style, fix == null || !fix.Found ? FixConfidence.Lost : fix.Confidence);

    // One instance per style and confidence, so the per-frame call allocates nothing after the first.
    private static readonly EntityHighlight?[] Table = new EntityHighlight?[9];

    /// <inheritdoc />
    public bool Equals(EntityHighlight? other) =>
        other is not null && Style == other.Style && Visible == other.Visible && Dashed == other.Dashed && Captioned == other.Captioned;

    /// <inheritdoc />
    public override bool Equals(object? obj) => obj is EntityHighlight h && Equals(h);

    /// <inheritdoc />
    public override int GetHashCode() => HashCode.Combine(Style, Visible, Dashed, Captioned);

    /// <inheritdoc />
    public override string ToString() => $"EntityHighlight(style={Style}, visible={Visible}, dashed={Dashed}, captioned={Captioned})";
}

/// <summary>
/// A flat frame in front of an entity, facing the eye (about +Y only), sized to the entity as seen from the eye: where a
/// highlight goes. Its face (+Z) points at the eye. The frame is drawn at its size in metres, so a line of a fixed
/// width in metres gets thinner, as seen, the farther away the entity is; <see cref="SizeForAngleM"/> gives the size
/// that keeps an angle (a stroke, a caption) the same at any distance.
/// </summary>
/// <param name="Pose">The frame's centre and rotation, in the same space as the eye and the fix.</param>
/// <param name="WidthM">The frame's width, metres.</param>
/// <param name="HeightM">The frame's height, metres.</param>
/// <param name="DistanceM">The distance from the eye to the frame's centre, metres.</param>
public readonly record struct HighlightFrame(Pose3 Pose, float WidthM, float HeightM, float DistanceM)
{
    /// <summary>The size in metres, on the frame, that the eye sees under <paramref name="deg"/> degrees.</summary>
    public float SizeForAngleM(float deg) => DistanceM * (float)Math.Tan(deg * (Math.PI / 180.0));

    /// <summary>
    /// The frame for <paramref name="fix"/> seen from <paramref name="eye"/>, or null when the fix is not found. The
    /// entity's box (its extent along its own axes, or a cube of <paramref name="defaultExtentM"/> when unknown) is
    /// projected onto the frame's axes; the frame sits at the box's near side and is <paramref name="marginM"/> larger
    /// on every side.
    /// </summary>
    public static HighlightFrame? Of(Vec3 eye, EntityFix fix, float marginM = 0.05f, float defaultExtentM = 0.3f)
    {
        if (fix.Pose is not Pose3 pose || !fix.Found) return null;
        Vec3 e = fix.ExtentM ?? new Vec3(defaultExtentM, defaultExtentM, defaultExtentM);
        Vec3 c = pose.Position;
        var flat = new Vec3(c.X - eye.X, 0f, c.Z - eye.Z);
        Vec3 away = flat.Length < PoseSteps.MinM ? Vec3.Forward : flat.Normalized();
        var right = new Vec3(-away.Z, 0f, away.X);
        Vec3 at = c - away * (EntityBox.Span(pose, e, away) / 2f);
        Pose3 facing = FollowSolver.Facing(at, eye);
        return new HighlightFrame(facing, 2f * (EntityBox.Span(pose, e, right) / 2f + marginM), 2f * (EntityBox.Span(pose, e, Vec3.Up) / 2f + marginM),
            (at - eye).Length);
    }
}

/// <summary>
/// The edge-of-view arrow toward an entity: a <see cref="DirectionalIndicator"/> fed from the entity's fixes. While the
/// fix is not found the arrow hides (no arrow toward a stale spot) and the indicator's memory is reset. An approximate
/// fix still gets an arrow: it shows the direction, not a spot. Pass the device's indicator half angles in the config
/// (for example from the device profile); the defaults are <see cref="DirectionalIndicatorConfig"/>'s.
/// </summary>
public sealed class EntityIndicator
{
    /// <summary>The state of a hidden arrow.</summary>
    public static readonly IndicatorState Hidden = new(false, 0f, -1f, -90f, new CardPlacement.Offset(0f, 0f));

    /// <summary>An indicator with <paramref name="config"/> (the defaults when null).</summary>
    public EntityIndicator(DirectionalIndicatorConfig? config = null) => Indicator = new DirectionalIndicator(config);

    /// <summary>The indicator, for its thresholds and state.</summary>
    public DirectionalIndicator Indicator { get; }

    /// <summary>The arrow toward <paramref name="fix"/> seen from <paramref name="head"/>; hidden when the fix is null or not found.</summary>
    public IndicatorState Update(Pose3 head, EntityFix? fix)
    {
        if (fix?.Pose is not Pose3 pose || !fix.Found)
        {
            Indicator.Reset();
            return Hidden;
        }
        return Indicator.Update(head, pose.Position);
    }

    /// <summary>Forgets the indicator's hysteresis and side memory.</summary>
    public void Reset() => Indicator.Reset();
}
