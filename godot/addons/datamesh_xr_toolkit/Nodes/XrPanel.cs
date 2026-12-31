// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// A flat rounded panel facing +Z: fill, border and an optional progress fill, drawn by a small unshaded shader on a
/// quad. Used as the backing of buttons and the message bar; use it directly for any spatial card. Set
/// <see cref="BlocksFarRay"/> on a card that should stop an <see cref="XrFarPointer"/>'s ray.
/// </summary>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrPanel : MeshInstance3D
{
    /// <summary>The shader every panel uses.</summary>
    public const string ShaderPath = "res://addons/datamesh_xr_toolkit/Nodes/xr_panel.gdshader";

    /// <summary>The panels in the tree with <see cref="BlocksFarRay"/> set.</summary>
    internal static readonly System.Collections.Generic.List<XrPanel> Blockers = new();

    private static Shader? shader;
    private bool blocksFarRay;
    private Vector2 size = new(0.12f, 0.05f);
    private float radius = 0.01f, borderWidth = 0.0015f, progress;
    private Color fill = new(0.04f, 0.05f, 0.07f, 0.8f), border = new(0.55f, 0.8f, 1f), progressColor = new(0.55f, 0.8f, 1f, 0.45f);
    private bool mirror;
    private QuadMesh? ownMesh;
    private ShaderMaterial? ownMaterial;

    /// <summary>Width and height, metres.</summary>
    [Export] public Vector2 Size { get => size; set { size = value; Apply(); } }

    /// <summary>Corner radius, metres.</summary>
    [Export] public float Radius { get => radius; set { radius = value; Apply(); } }

    /// <summary>Border width, metres.</summary>
    [Export] public float BorderWidth { get => borderWidth; set { borderWidth = value; Apply(); } }

    /// <summary>The fill colour.</summary>
    [Export] public Color Fill { get => fill; set { fill = value; Apply(); } }

    /// <summary>The border colour.</summary>
    [Export] public Color Border { get => border; set { border = value; Apply(); } }

    /// <summary>The colour of the progress part.</summary>
    [Export] public Color ProgressColor { get => progressColor; set { progressColor = value; Apply(); } }

    /// <summary>0..1: how much of the panel, from the left (or the right when <see cref="Mirror"/>), shows <see cref="ProgressColor"/>.</summary>
    [Export(PropertyHint.Range, "0,1")] public float Progress { get => progress; set { progress = Mathf.Clamp(value, 0, 1); Apply(); } }

    /// <summary>Fill the progress from the right, for right-to-left layouts.</summary>
    [Export] public bool Mirror { get => mirror; set { mirror = value; Apply(); } }

    /// <summary>
    /// Whether this panel stops far rays (<see cref="XrFarPointer"/>): a ray that hits it does not reach targets behind
    /// it. Off by default; a button group's own backing is better given as <see cref="XrButtonGroup.Bounds"/>.
    /// </summary>
    [Export]
    public bool BlocksFarRay
    {
        get => blocksFarRay;
        set
        {
            if (value == blocksFarRay) return;
            blocksFarRay = value;
            if (!IsInsideTree()) return;
            if (value) Blockers.Add(this);
            else Blockers.Remove(this);
        }
    }

    /// <summary>The panel's material (created on first use; a material the panel made is disposed when the panel is freed).</summary>
    public ShaderMaterial Material
    {
        get
        {
            if (MaterialOverride is ShaderMaterial m) return m;
            shader ??= GD.Load<Shader>(ShaderPath);
            // Drawn before text and hand visuals that share its depth.
            var material = new ShaderMaterial { Shader = shader, RenderPriority = -1 };
            MaterialOverride = material;
            ownMaterial = material;
            return material;
        }
    }

    /// <summary>A new panel of <paramref name="size"/> metres.</summary>
    public static XrPanel Create(Vector2 size, float radius, Color fill, Color border) =>
        new() { Size = size, Radius = radius, Fill = fill, Border = border };

    /// <inheritdoc />
    public override void _Ready() => Apply();

    /// <inheritdoc />
    public override void _EnterTree()
    {
        if (blocksFarRay) Blockers.Add(this);
    }

    /// <inheritdoc />
    public override void _ExitTree() => Blockers.Remove(this);

    /// <inheritdoc />
    /// <remarks>
    /// When the panel is freed, it disposes the C# wrappers of the mesh and material it made. A wrapper that outlives
    /// the node holds the last reference to the resource; left to the garbage collector, the finalizer thread frees
    /// it at some later time, and at exit that can be after the rendering server is gone, which crashes the process.
    /// Disposing drops the wrapper's reference now, so the resource goes with the node, on the main thread. The other
    /// nodes that make resources in code do the same, and drop a wrapper at once when they do not need it again.
    /// </remarks>
    public override void _Notification(int what)
    {
        if (what != NotificationPredelete) return;
        ownMesh?.Dispose();
        ownMaterial?.Dispose();
    }

    private void Apply()
    {
        if (Mesh is not QuadMesh quad) Mesh = quad = ownMesh = new QuadMesh();
        quad.Size = size;
        ShaderMaterial m = Material;
        m.SetShaderParameter("size", size);
        m.SetShaderParameter("radius", radius);
        m.SetShaderParameter("border_width", borderWidth);
        m.SetShaderParameter("fill", fill);
        m.SetShaderParameter("border", border);
        m.SetShaderParameter("progress_color", progressColor);
        m.SetShaderParameter("progress", progress);
        m.SetShaderParameter("mirror", mirror);
    }
}
