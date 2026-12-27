// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System.Linq;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Solvers.Manipulation;
using DataMesh.Xr.Themes;
using Xunit;

namespace DataMesh.Xr.Tests.Manipulation;

/// <summary>Mirrors the Kotlin BoundsControlTest, AppBarPlacementTest and the XrAppBarLayout part of XrAppBarTest.</summary>
public class BoundsControlTest
{
    private static readonly ManipulationTransform Transform = new(new Pose3(new Vec3(0f, 1.2f, -0.6f)), 1f);
    private static readonly OrientedBox Box = OrientedBox.Of(Transform, new Vec3(0.1f, 0.1f, 0.1f));

    [Fact]
    public void EightCornersAndTwelveEdges()
    {
        var all = new BoundsControl().Handles(Box);
        Assert.Equal(8, all.Count(h => h.Kind == BoundsHandleKind.Scale));
        Assert.Equal(12, all.Count(h => h.Kind == BoundsHandleKind.Rotate));
        Assert.Equal(Enumerable.Range(0, 20), all.Select(h => h.Index));
        foreach (BoundsHandle h in all.Where(h => h.Kind == BoundsHandleKind.Rotate))
            Assert.Equal(0.1f * 1.4142f, h.Position.DistanceTo(Box.Centre), 1e-3f);
    }

    [Fact]
    public void ConstraintsRemoveHandles()
    {
        var b = new BoundsControl();
        var upright = b.Handles(Box, new ManipulationConstraints(KeepUpright: true)).Where(h => h.Kind == BoundsHandleKind.Rotate).ToList();
        Assert.Equal(4, upright.Count);
        foreach (BoundsHandle h in upright) M.Vec(Vec3.Up, h.Axis);
        Assert.DoesNotContain(b.Handles(Box, new ManipulationConstraints(AllowScale: false)), h => h.Kind == BoundsHandleKind.Scale);
        Assert.DoesNotContain(b.Handles(Box, new ManipulationConstraints(AllowRotate: false)), h => h.Kind == BoundsHandleKind.Rotate);
        Assert.Equal(12, new BoundsControl(new BoundsControlConfig(ScaleHandles: false)).Handles(Box).Count);
    }

    [Fact]
    public void HitTestsFindTheNearestHandle()
    {
        var b = new BoundsControl();
        Vec3 corner = Box.Corners[7];
        Assert.Equal(7, b.HitTest(Box, corner + new Vec3(0.01f, 0f, 0f))!.Value.Index);
        Assert.Null(b.HitTest(Box, Box.Centre));
        Ray3 ray = Ray3.Of(new Vec3(corner.X, corner.Y, 0f), Vec3.Forward);
        var (h, t) = b.HitTest(Box, ray)!.Value;
        Assert.Equal(7, h.Index); // corner 7 is the nearest along the ray (+z face)
        Assert.Equal(-corner.Z, t, 1e-4f);
    }

    [Fact]
    public void CornerDragScalesAboutTheCentre()
    {
        Vec3 c = Box.Centre, corner = Box.Corners[7];
        Assert.Equal(2f, BoundsControl.ScaleDrag(c, corner, c + (corner - c) * 2f, 1f), 1e-4f);
        Assert.Equal(4f, BoundsControl.ScaleDrag(c, corner, c + (corner - c) * 10f, 1f), 1e-4f);
        Assert.Equal(0.25f, BoundsControl.ScaleDrag(c, corner, c + (corner - c) * 0.01f, 1f), 1e-4f);
    }

    [Fact]
    public void EdgeDragTurnsAboutTheAxis()
    {
        Quat turn = BoundsControl.RotateDrag(Vec3.Zero, Vec3.Up, new Vec3(1f, 0.3f, 0f), new Vec3(0f, -0.2f, -1f));
        // From +X to -Z about +Y is a quarter turn to the left.
        M.SameRotation(Quat.AxisAngle(Vec3.Up, M.Deg(90f)), turn);
    }

    [Fact]
    public void DragRunsFromBeginToEnd()
    {
        var b = new BoundsControl { Visible = true };
        BoundsHandle handle = b.Handles(Box).First(h => h.Index == 7);
        b.Begin(handle, handle.Position, Transform);
        Vec3 c = Box.Centre;
        ManipulationTransform t = b.Drag(c + (handle.Position - c) * 1.5f);
        Assert.Equal(1.5f, t.Scale, 1e-4f);
        M.Vec(Transform.Pose.Position, t.Pose.Position);
        b.End();
        Assert.Null(b.Active);

        BoundsHandle edge = b.Handles(Box).First(h => h.Kind == BoundsHandleKind.Rotate && h.Axis.Y > 0.9f);
        b.Begin(edge, edge.Position, Transform);
        Vec3 from = edge.Position - c;
        ManipulationTransform turned = b.Drag(c + Quat.AxisAngle(Vec3.Up, M.Deg(30f)).Rotate(from));
        M.SameRotation(Quat.AxisAngle(Vec3.Up, M.Deg(30f)), turned.Pose.Rotation);
        Assert.Equal(1f, turned.Scale);
    }

    [Fact]
    public void DragWithoutBeginReturnsTheStart()
    {
        var b = new BoundsControl();
        Assert.Equal(new ManipulationTransform(), b.Drag(new Vec3(1f, 2f, 3f)));
    }

    // ---- AppBarPlacement and XrAppBarLayout ----

    [Fact]
    public void AppBarUnderTheFrontFacingTheEye()
    {
        var box = new OrientedBox(new Pose3(new Vec3(0f, 1.2f, -1f)), new Vec3(0.2f, 0.1f, 0.1f));
        Pose3 pose = AppBarPlacement.Pose(box, new Vec3(0f, 1.6f, 0f), 0.02f);
        M.Vec(new Vec3(0f, 1.08f, -0.9f), pose.Position);
        M.Vec(new Vec3(0f, 0f, 1f), pose.Rotation.Rotate(new Vec3(0f, 0f, 1f)));
    }

    [Fact]
    public void AppBarFollowsTheEyeAroundATurnedBox()
    {
        var box = new OrientedBox(new Pose3(new Vec3(0f, 1f, 0f), Quat.AxisAngle(Vec3.Up, M.Deg(45f))), new Vec3(0.1f, 0.1f, 0.1f));
        Pose3 pose = AppBarPlacement.Pose(box, new Vec3(2f, 1.6f, 0f));
        // Seen from +X the turned cube's nearest corner is 0.1 * sqrt(2) out; the bar's face (+Z) points at the eye.
        M.Vec(new Vec3(0.1414f, 0.87f, 0f), pose.Position);
        M.Vec(Vec3.Right, pose.Rotation.Rotate(new Vec3(0f, 0f, 1f)));
    }

    [Fact]
    public void AppBarLayoutRectsMatchTheWidth()
    {
        var r = XrAppBarLayout.Rects(2);
        Assert.Equal(XrAppBarLayout.WidthDp(2), r[r.Count - 1].Right + XrAppBarLayout.PadDp, 1e-4f);
        Assert.Equal(XrAppBarLayout.HeightDp, r[0].Bottom + XrAppBarLayout.PadDp, 1e-4f);
        Assert.Equal(1, XrAppBarLayout.Count(removable: false));
        Assert.Equal(2, XrAppBarLayout.Count(removable: true));
        Assert.Equal(88f, XrAppBarLayout.WidthDp(1));
        Assert.Equal(88f, XrAppBarLayout.HeightDp);
    }
}
