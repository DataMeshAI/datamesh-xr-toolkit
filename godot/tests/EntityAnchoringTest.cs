// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using System.Threading.Tasks;
using DataMesh.Xr.Entity;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Nodes;
using DataMesh.Xr.Solvers;
using Godot;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// The entity highlight and the edge arrow on the simulated head (virtual 16 ms clock): the highlight sits at the
/// entity's near side facing the eye, its line is the same angle at any distance, an approximate fix is dashed and
/// captioned, the glow doubles the line, the alert tone uses the theme's failure colour, a lost fix or no style draws
/// nothing; the arrow shows on the side of an entity out of view and hides in view or when lost; fixes in the
/// XROrigin3D's local space follow a moved world origin.
/// </summary>
public partial class EntityAnchoringTest : XrTest
{
    private static readonly Vec3 PumpSize = new(0.6f, 0.9f, 0.6f);

    private static EntityFix Fix(float x, float y, float z, FixConfidence c = FixConfidence.Locked) => new(new Pose3(new Vec3(x, y, z)), PumpSize, c, 0);

    /// <inheritdoc />
    protected override async Task Run()
    {
        var sim = new XrHandSim { KeyboardEnabled = false };
        AddChild(sim);
        sim.FixedStepMs = 16;

        // The highlight: 2.5 m ahead, eye at the origin; the frame is the box's near face, 2.2 m away, facing the eye.
        var highlight = new XrEntityHighlight { Fix = Fix(0f, 0f, -2.5f) };
        AddChild(highlight);
        await Frames(3);
        Check("a locked fix is drawn", highlight.Visible && highlight.Highlight.Visible && !highlight.Highlight.Dashed);
        Check("at the near face", Mathf.IsEqualApprox(highlight.GlobalPosition.Z, -2.2f, 1e-3f), highlight.GlobalPosition);
        Check("facing the eye", highlight.GlobalBasis.Z.Dot(Vector3.Back) > 0.999f, highlight.GlobalBasis.Z);
        Check("sized to the box plus the margin", highlight.Frame is HighlightFrame f && Mathf.IsEqualApprox(f.WidthM, 0.7f, 1e-3f) && Mathf.IsEqualApprox(f.HeightM, 1.0f, 1e-3f));
        float near = highlight.LineWidthM;
        Check("the line is 0.2 degrees wide as seen", Mathf.IsEqualApprox(Mathf.RadToDeg(Mathf.Atan2(near, 2.2f)), 0.2f, 1e-3f), near);
        Check("no caption when locked", !highlight.CaptionShown);
        Check("the accent colour", highlight.LineColor.IsEqualApprox(XrStyle.Theme.Colors.Accent.ToGodot()));

        // Farther away the line is wider in metres, the same angle.
        highlight.Fix = Fix(0f, 0f, -6.3f);
        await Frames(2);
        Check("the same angle at 6 m", Mathf.IsEqualApprox(highlight.LineWidthM / near, 6f / 2.2f, 1e-2f), highlight.LineWidthM);

        // Approximate: dashed, with the caption, sized in angle too.
        highlight.Fix = Fix(0f, 0f, -2.5f, FixConfidence.Approximate);
        await Frames(2);
        Check("an approximate fix is dashed and captioned", highlight.Highlight.Dashed && highlight.CaptionShown);
        Check("the caption is 0.5 degrees tall", Mathf.IsEqualApprox(Mathf.RadToDeg(Mathf.Atan2(highlight.CaptionM, 2.2f)), 0.5f, 1e-3f), highlight.CaptionM);

        // Glow doubles the line; the alert tone is the theme's failure colour.
        highlight.Fix = Fix(0f, 0f, -2.5f);
        highlight.Style = HighlightStyle.Glow;
        highlight.Tone = HighlightTone.Alert;
        await Frames(2);
        Check("a glow's line is twice the stroke", Mathf.IsEqualApprox(highlight.LineWidthM, near * 2f, 1e-5f), highlight.LineWidthM);
        Check("the alert tone", highlight.LineColor.IsEqualApprox(XrStyle.Theme.Colors.Fail.ToGodot()), highlight.LineColor);
        // An approximate glow: dashes of five strokes, not five doubled lines.
        highlight.Fix = Fix(0f, 0f, -2.5f, FixConfidence.Approximate);
        await Frames(2);
        var outline = highlight.GetNode<MeshInstance3D>("Outline").MaterialOverride as ShaderMaterial;
        float dashOn = (float)outline!.GetShaderParameter("dash_on");
        Check("a glow's dashes follow the stroke", highlight.Highlight.Dashed && Mathf.IsEqualApprox(dashOn, near * 5f, 1e-5f) && Mathf.IsEqualApprox(highlight.DashOnM, dashOn, 1e-6f), dashOn);

        // A small part far away (about 1 degree): the quad grows by the glow's halo, the corners are no rounder than half
        // the frame, and the caption goes below the frame instead of over the part.
        highlight.MarginM = 0.02f;
        highlight.Fix = new EntityFix(new Pose3(new Vec3(0f, 0f, -6f)), new Vec3(0.08f, 0.08f, 0.08f), FixConfidence.Approximate, 0);
        await Frames(2);
        var small = highlight.Frame!.Value;
        float smallDeg = Mathf.RadToDeg(2f * Mathf.Atan2(small.WidthM / 2f, small.DistanceM));
        Check("the small part is about 1 degree", smallDeg > 0.9f && smallDeg < 1.4f, smallDeg);
        Check("the quad is larger than the frame", highlight.QuadSizeM.X > small.WidthM && highlight.QuadSizeM.Y > small.HeightM, highlight.QuadSizeM);
        Check("the corners are no rounder than half the frame", highlight.CornerM <= Mathf.Min(small.WidthM, small.HeightM) / 2f + 1e-6f, highlight.CornerM);
        Check("the caption is outside, below the frame", highlight.CaptionShown && highlight.CaptionOutside && highlight.CaptionPosition.Y < -small.HeightM / 2f, highlight.CaptionPosition);
        Check("the caption keeps its 0.5 degrees", highlight.CaptionM >= small.SizeForAngleM(XrEntityHighlight.DefaultCaptionDeg) * 0.999f, highlight.CaptionM);
        Check("at least eight dashes round the frame", 2f * (small.WidthM + small.HeightM) / (highlight.DashOnM * 1.7f) >= 7.99f, highlight.DashOnM);
        highlight.MarginM = 0.05f;
        highlight.Style = HighlightStyle.Outline;
        highlight.Tone = HighlightTone.Normal;
        highlight.Fix = Fix(0f, 0f, -2.5f, FixConfidence.Approximate);
        await Frames(2);
        Check("a large frame keeps its caption inside", highlight.CaptionShown && !highlight.CaptionOutside, highlight.CaptionPosition);

        // Lost, null and no style: nothing.
        highlight.Fix = EntityFix.Lost(5);
        await Frames(2);
        Check("a lost fix draws nothing", !highlight.Visible && highlight.Frame == null);
        highlight.Fix = null;
        await Frames(2);
        Check("no fix draws nothing", !highlight.Visible);
        highlight.Fix = Fix(0f, 0f, -2.5f);
        highlight.Style = HighlightStyle.None;
        await Frames(2);
        Check("the None style draws nothing", !highlight.Visible);
        highlight.Style = HighlightStyle.Outline;

        // A locator instead of a fix.
        var locator = new FixedPoseLocator(new Dictionary<string, EntityFix> { ["pump"] = Fix(1f, 0f, -2.5f) });
        highlight.Locator = locator;
        highlight.Entity = "pump";
        await Frames(2);
        Check("reads the locator", highlight.Visible && highlight.GlobalPosition.X > 0.8f, highlight.GlobalPosition);

        // The arrow: in view, hidden; the head turned 60 degrees left, the pump is out of view on the right.
        var arrow = new XrDirectionalArrow { Locator = locator, Entity = "pump" };
        locator.Set("pump", Fix(0f, 0f, -2.5f));
        AddChild(arrow);
        await Frames(2);
        Check("no arrow in view", !arrow.Visible && !arrow.State.OutOfView);
        sim.HeadTransform = new Transform3D(new Basis(Vector3.Up, Mathf.DegToRad(60)), Vector3.Zero);
        await Frames(2);
        Check("an arrow out of view", arrow.Visible && arrow.State.OutOfView);
        Check("on the right edge, pointing right", Mathf.IsEqualApprox(arrow.State.X, 0.9f, 1e-3f) && Mathf.IsEqualApprox(arrow.State.RotationDeg, 0f, 1e-2f), arrow.State);
        Vector3 inHead = sim.HeadTransform.AffineInverse() * arrow.GlobalPosition;
        Check("head-locked, ahead and to the right", inHead.X > 0.3f && Mathf.IsEqualApprox(inHead.Z, -1f, 1e-3f) && Mathf.Abs(inHead.Y) < 1e-3f, inHead);
        Check("its tip points right in the head's frame", (sim.HeadTransform.Basis.Inverse() * arrow.GlobalBasis.X).Normalized().Dot(Vector3.Right) > 0.999f);
        // Lost: hidden, and the memory is reset.
        locator.Set("pump", EntityFix.Lost(10));
        await Frames(2);
        Check("a lost fix hides the arrow", !arrow.Visible && arrow.State == EntityIndicator.Hidden);
        // Approximate still shows the direction; behind on the left it points left.
        locator.Set("pump", Fix(0f, 0f, -2.5f, FixConfidence.Approximate));
        await Frames(2);
        Check("an approximate fix still gets an arrow", arrow.Visible);
        sim.HeadTransform = Transform3D.Identity;
        locator.Set("pump", Fix(-2f, 0f, 0.5f));
        await Frames(2);
        Check("behind on the left points left", arrow.Visible && arrow.State.X < 0f, arrow.State);
        arrow.QueueFree();

        // Fixes are in the XROrigin3D's local space: a moved world origin moves the highlight with the head.
        locator.Set("pump", Fix(0f, 0f, -2.5f));
        XRServer.WorldOrigin = new Transform3D(new Basis(Vector3.Up, Mathf.DegToRad(90)), new Vector3(5f, 0f, 0f));
        await Frames(2);
        Vector3 expected = XRServer.WorldOrigin * new Vector3(0f, 0f, -2.2f);
        Check("follows the world origin", highlight.Visible && highlight.GlobalPosition.IsEqualApprox(expected), highlight.GlobalPosition);
        Check("still faces the eye", highlight.GlobalBasis.Z.Dot((XRServer.WorldOrigin.Origin - highlight.GlobalPosition).Normalized()) > 0.999f);
        XRServer.WorldOrigin = Transform3D.Identity;
        await Frames(2);
    }
}
