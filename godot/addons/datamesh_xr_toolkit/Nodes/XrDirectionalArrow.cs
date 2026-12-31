// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using DataMesh.Xr.Entity;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Solvers;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// The edge-of-view arrow toward an entity, the Godot counterpart of the Kotlin <c>XrDirectionalArrow</c> fed by
/// <c>EntityIndicator</c>: a small head-locked arrowhead at the edge of the view, pointing toward the entity, shown only
/// while the entity is out of view (<see cref="EntityIndicator"/>, with hysteresis). A lost fix hides it and resets its
/// memory, so it never points at a stale spot; an approximate fix still shows the direction.
/// </summary>
/// <remarks>
/// Set <see cref="Config"/> to the device's indicator half angles (for example from the device profile), not the 30 by
/// 20 degree defaults. The arrow is drawn <see cref="DistanceM"/> ahead of the eye at the angle the indicator gives, and
/// is <see cref="SizeDeg"/> long as seen from the eye. Give it a fix every frame (<see cref="Fix"/>), or a
/// <see cref="Locator"/> and an <see cref="Entity"/>; fixes are in the <c>XROrigin3D</c>'s local space. The node
/// places itself in world space from <see cref="XrHandSource.Shared"/>'s head (its parent's transform is not used).
/// The arrow only shows the direction: it is no measurement.
/// </remarks>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrDirectionalArrow : Node3D
{
    private readonly EntityIndicator indicator = new();
    private MeshInstance3D? arrow;
    private StandardMaterial3D? material;
    private ArrayMesh? mesh;

    /// <summary>The indicator's thresholds (the device's half angles; the defaults otherwise).</summary>
    public DirectionalIndicatorConfig Config { get => indicator.Indicator.Config; set => indicator.Indicator.Config = value; }

    /// <summary>The arrow is drawn this far ahead of the eye, metres.</summary>
    [Export] public float DistanceM { get; set; } = 1f;

    /// <summary>The arrow's length as seen from the eye, degrees.</summary>
    [Export] public float SizeDeg { get; set; } = 2.5f;

    /// <summary><see cref="HighlightTone.Alert"/> draws it in the theme's failure colour, else the accent.</summary>
    [Export] public HighlightTone Tone { get; set; } = HighlightTone.Normal;

    /// <summary>The entity to ask <see cref="Locator"/> for.</summary>
    [Export] public string Entity { get; set; } = "";

    /// <summary>When set, the fix of <see cref="Entity"/> is read from it every frame (and <see cref="Fix"/> is ignored).</summary>
    public IEntityLocator? Locator { get; set; }

    /// <summary>The entity's fix, in the <c>XROrigin3D</c>'s local space; null for none.</summary>
    public EntityFix? Fix { get; set; }

    /// <summary>The indicator's state on the last update (<see cref="EntityIndicator.Hidden"/> before the first).</summary>
    public IndicatorState State { get; private set; } = EntityIndicator.Hidden;

    /// <summary>The arrow's pose in the head's frame on the last update (metres, -Z ahead).</summary>
    public Transform3D LocalPose { get; private set; } = Transform3D.Identity;

    /// <inheritdoc />
    public override void _Ready()
    {
        TopLevel = true;
        Build();
        Visible = false;
    }

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        Pose3? head = XrHandSource.Shared.Head;
        if (head is not Pose3 h)
        {
            Visible = false;
            return;
        }
        EntityFix? fix = XrEntityHighlight.ToWorld(Locator != null ? Locator.Locate(Entity) : Fix);
        Apply(h, indicator.Update(h, fix));
    }

    /// <summary>Forgets the indicator's hysteresis and side memory.</summary>
    public void Reset() => indicator.Reset();

    /// <summary>Places and shows the arrow for <paramref name="state"/> seen from <paramref name="head"/> (world space) now.</summary>
    public void Apply(Pose3 head, IndicatorState state)
    {
        Build();
        State = state;
        DirectionalIndicatorConfig c = Config;
        // Normalised view coordinates are fractions of the half angles.
        float yaw = Mathf.DegToRad(state.X * c.HalfFovHorizontalDeg), pitch = Mathf.DegToRad(state.Y * c.HalfFovVerticalDeg);
        var at = new Vector3(Mathf.Tan(yaw) * DistanceM, Mathf.Tan(pitch) * DistanceM, -DistanceM);
        float length = DistanceM * Mathf.Tan(Mathf.DegToRad(SizeDeg));
        var basis = new Basis(Vector3.Back, Mathf.DegToRad(state.RotationDeg)).Scaled(new Vector3(length, length, length));
        LocalPose = new Transform3D(basis, at);
        GlobalTransform = head.ToGodot() * LocalPose;
        material!.AlbedoColor = (Tone == HighlightTone.Alert ? XrStyle.Theme.Colors.Fail : XrStyle.Theme.Colors.Accent).ToGodot();
        Visible = state.OutOfView;
    }

    private void Build()
    {
        if (arrow != null) return;
        // An arrowhead pointing +X, one unit long, centred on the origin (the Kotlin arrow's shape).
        var verts = new[]
        {
            new Vector3(0.5f, 0f, 0f), new Vector3(-0.5f, -0.42f, 0f), new Vector3(-0.25f, 0f, 0f),
            new Vector3(0.5f, 0f, 0f), new Vector3(-0.25f, 0f, 0f), new Vector3(-0.5f, 0.42f, 0f),
        };
        var arrays = new Godot.Collections.Array();
        arrays.Resize((int)Mesh.ArrayType.Max);
        arrays[(int)Mesh.ArrayType.Vertex] = verts;
        mesh = new ArrayMesh();
        mesh.AddSurfaceFromArrays(Mesh.PrimitiveType.Triangles, arrays);
        material = new StandardMaterial3D
        {
            ShadingMode = BaseMaterial3D.ShadingModeEnum.Unshaded, CullMode = BaseMaterial3D.CullModeEnum.Disabled,
            NoDepthTest = true, Transparency = BaseMaterial3D.TransparencyEnum.Alpha,
        };
        arrow = new MeshInstance3D { Name = "Arrow", Mesh = mesh, MaterialOverride = material, CastShadow = GeometryInstance3D.ShadowCastingSetting.Off };
        AddChild(arrow);
    }

    /// <inheritdoc />
    public override void _Notification(int what)
    {
        // Release the wrappers of what this node made in code while the engine is up (see XrPanel's _Notification).
        if (what != NotificationPredelete) return;
        mesh?.Dispose();
        material?.Dispose();
    }
}
