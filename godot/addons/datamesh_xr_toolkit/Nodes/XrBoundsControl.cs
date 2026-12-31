// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Solvers.Manipulation;
using DataMesh.Xr.Themes;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// The bounds of an <see cref="XrObjectManipulator"/>'s object with handles, using the core's
/// <see cref="BoundsControl"/>: corner cubes scale the object about its centre, edge spheres turn it about the edge's
/// axis. Pinch a handle, or point the hand ray at it and pinch, to drag it. The handles follow the manipulator's move,
/// rotate and scale settings (no corners without scaling, no edges without rotation, only the vertical edges with
/// keep-upright).
/// </summary>
/// <remarks>
/// Put it under the manipulator (or set <see cref="Manipulator"/>). The node's own <c>Visible</c> is the switch: a
/// hidden bounds control draws nothing and its handles cannot be grabbed. An <see cref="XrAppBar"/> hides it until
/// Adjust is pressed. It draws in world space (top level); its own transform is not used. The meshes are made at run
/// time.
/// </remarks>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrBoundsControl : Node3D
{
    private const int Corners = 8, Edges = 12;

    private readonly BoundsControl control = new();
    private readonly MeshInstance3D[] edges = new MeshInstance3D[Edges];
    private readonly MeshInstance3D[] handles = new MeshInstance3D[Corners + Edges];
    private StandardMaterial3D? edgeMaterial, handleMaterial, hoverMaterial, activeMaterial;
    private XrObjectManipulator? attached;

    /// <summary>The manipulator whose object this surrounds, or null (the default) for the nearest ancestor manipulator.</summary>
    [Export] public XrObjectManipulator? Manipulator { get; set; }

    /// <summary>A pinch within this distance of a handle grabs it, metres.</summary>
    [Export] public float NearRadiusM { get => control.Config.NearRadiusM; set => control.Config = control.Config with { NearRadiusM = value }; }

    /// <summary>A hand ray passing within this distance of a handle grabs it, metres.</summary>
    [Export] public float FarRadiusM { get => control.Config.FarRadiusM; set => control.Config = control.Config with { FarRadiusM = value }; }

    /// <summary>Whether the corner (scale) handles are offered.</summary>
    [Export] public bool ScaleHandles { get => control.Config.ScaleHandles; set => control.Config = control.Config with { ScaleHandles = value }; }

    /// <summary>Whether the edge (rotate) handles are offered.</summary>
    [Export] public bool RotateHandles { get => control.Config.RotateHandles; set => control.Config = control.Config with { RotateHandles = value }; }

    /// <summary>The size of a drawn handle, metres (the grab radii above are separate).</summary>
    [Export] public float HandleSizeM { get; set; } = 0.014f;

    /// <summary>The width of the drawn box edges, metres.</summary>
    [Export] public float EdgeWidthM { get; set; } = 0.0015f;

    /// <summary>All the tuning (the core's defaults; tune per device). The exported values above edit it.</summary>
    public BoundsControlConfig Config { get => control.Config; set => control.Config = value; }

    /// <summary>The core's bounds control the manipulator drives (its <c>Visible</c> follows this node's).</summary>
    public BoundsControl Control => control;

    /// <inheritdoc />
    public override void _Ready()
    {
        TopLevel = true;
        XrColors c = XrStyle.Theme.Colors;
        edgeMaterial = Material(c.Edge.ToGodot() with { A = 0.9f });
        handleMaterial = Material(c.Accent.ToGodot() with { A = 0.85f });
        hoverMaterial = Material(c.TextHi.ToGodot());
        activeMaterial = Material(c.Accent.ToGodot());
        var unit = new BoxMesh { Size = Vector3.One };
        var ball = new SphereMesh { Radius = 0.5f, Height = 1f, RadialSegments = 12, Rings = 6 };
        for (int i = 0; i < Edges; i++) edges[i] = Add($"Edge{i}", unit, edgeMaterial);
        for (int i = 0; i < handles.Length; i++) handles[i] = Add($"Handle{i}", i < Corners ? unit : ball, handleMaterial);
        // The nodes keep the meshes: drop the wrappers now.
        unit.Dispose();
        ball.Dispose();
    }

    /// <inheritdoc />
    public override void _EnterTree()
    {
        attached = Manipulator ?? FindManipulator();
        attached?.Attach(this);
    }

    /// <inheritdoc />
    public override void _ExitTree()
    {
        attached?.Detach(this);
        attached = null;
    }

    /// <summary>Called by the manipulator after each update: places the edges and the handles offered now.</summary>
    internal void Draw(ManipulationState state, ManipulationConstraints constraints)
    {
        if (!IsVisibleInTree() || handleMaterial == null) return;
        Transform = Transform3D.Identity;
        OrientedBox box = state.Bounds;
        Transform3D pose = box.Pose.ToGodot();
        Vector3 e = box.HalfExtents.ToGodot();
        float w = EdgeWidthM;
        for (int axis = 0; axis < 3; axis++)
        {
            for (int k = 0; k < 4; k++)
            {
                float s1 = (k & 1) != 0 ? 1 : -1, s2 = (k & 2) != 0 ? 1 : -1;
                (Vector3 at, Vector3 size) = axis switch
                {
                    0 => (new Vector3(0, s1 * e.Y, s2 * e.Z), new Vector3(2 * e.X + w, w, w)),
                    1 => (new Vector3(s1 * e.X, 0, s2 * e.Z), new Vector3(w, 2 * e.Y + w, w)),
                    _ => (new Vector3(s1 * e.X, s2 * e.Y, 0), new Vector3(w, w, 2 * e.Z + w)),
                };
                edges[axis * 4 + k].Transform = pose * new Transform3D(Basis.FromScale(size), at);
            }
        }
        for (int i = 0; i < handles.Length; i++) handles[i].Visible = false;
        IReadOnlyList<BoundsHandle> offered = control.Handles(box, constraints);
        int? active = state.Handle?.Index, hovered = state.HoveredHandle?.Index;
        var scale = Basis.FromScale(new Vector3(HandleSizeM, HandleSizeM, HandleSizeM));
        for (int i = 0; i < offered.Count; i++)
        {
            BoundsHandle h = offered[i];
            if (h.Index < 0 || h.Index >= handles.Length) continue;
            MeshInstance3D mesh = handles[h.Index];
            mesh.Transform = new Transform3D(pose.Basis * scale, h.Position.ToGodot());
            mesh.MaterialOverride = h.Index == active ? activeMaterial : h.Index == hovered ? hoverMaterial : handleMaterial;
            mesh.Visible = true;
        }
    }

    private XrObjectManipulator? FindManipulator()
    {
        for (Node? n = GetParent(); n != null; n = n.GetParent())
            if (n is XrObjectManipulator m) return m;
        return null;
    }

    private MeshInstance3D Add(string name, Mesh mesh, Material material)
    {
        var m = new MeshInstance3D { Name = name, Mesh = mesh, MaterialOverride = material, CastShadow = GeometryInstance3D.ShadowCastingSetting.Off };
        AddChild(m);
        return m;
    }

    private static StandardMaterial3D Material(Color color) => new()
    {
        ShadingMode = BaseMaterial3D.ShadingModeEnum.Unshaded,
        Transparency = BaseMaterial3D.TransparencyEnum.Alpha,
        AlbedoColor = color,
    };

    /// <inheritdoc />
    public override void _Notification(int what)
    {
        // Release the wrappers of what this node made in code while the engine is up (see XrPanel's _Notification).
        if (what != NotificationPredelete) return;
        edgeMaterial?.Dispose();
        handleMaterial?.Dispose();
        hoverMaterial?.Dispose();
        activeMaterial?.Dispose();
    }
}
