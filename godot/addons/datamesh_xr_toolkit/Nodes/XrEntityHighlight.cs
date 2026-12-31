// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using DataMesh.Xr.Entity;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Solvers;
using DataMesh.Xr.Themes;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// The highlight round an entity, the Godot counterpart of the Kotlin <c>XrEntityHighlight</c>: a rounded outline (or
/// a glow) on a frame at the near side of the entity, facing the eye (<see cref="HighlightFrame"/>), drawn from the
/// core's <see cref="EntityHighlight"/> decision. A locked fix is solid; an approximate one is dashed with
/// <see cref="ApproximateCaption"/>; nothing is drawn for a lost fix or <see cref="HighlightStyle.None"/>.
/// </summary>
/// <remarks>
/// The line, its corners and the caption are sized <b>in angle</b> as seen from the eye (<see cref="StrokeDeg"/>,
/// <see cref="CornerDeg"/>, <see cref="CaptionDeg"/>), so they look the same at any distance. <see cref="Tone"/>
/// <see cref="HighlightTone.Alert"/> draws it in the theme's failure colour, for an entity in alarm; colour is never the
/// only cue, so say why in the view too. The overlay only shows roughly where the entity is: it is no measurement and
/// makes no precision claim.
/// <para>
/// Give it a fix every frame (<see cref="Fix"/>), or a <see cref="Locator"/> and an <see cref="Entity"/>. Fixes are in
/// the <c>XROrigin3D</c>'s local space; the node places itself in world space (its parent's transform is not used) and
/// reads the head from <see cref="XrHandSource.Shared"/>. Nothing shows until a head pose is known.
/// </para>
/// </remarks>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrEntityHighlight : Node3D
{
    /// <summary>The shader of the outline.</summary>
    public const string ShaderPath = "res://addons/datamesh_xr_toolkit/Nodes/xr_entity_highlight.gdshader";

    /// <summary>The default line width as seen from the eye, degrees (about 3.5 dp at 1 m on Android XR).</summary>
    public const float DefaultStrokeDeg = 0.2f;

    /// <summary>The default corner radius as seen from the eye, degrees.</summary>
    public const float DefaultCornerDeg = 0.7f;

    /// <summary>The default caption size as seen from the eye, degrees (30 arcminutes).</summary>
    public const float DefaultCaptionDeg = 0.5f;

    /// <summary>The longest caption line, in the caption's text size (ems): a longer one wraps to two lines (as in Kotlin).</summary>
    public const float CaptionMaxLineEm = 24f;

    private const int CaptionFontSize = 48;
    private static Shader? shader;
    private MeshInstance3D? quad;
    private ShaderMaterial? material;
    private QuadMesh? quadMesh;
    private Label3D? caption;

    /// <summary>The style: an outline (the default on see-through glasses), a glow, or none.</summary>
    [Export] public HighlightStyle Style { get; set; } = HighlightStyle.Outline;

    /// <summary><see cref="HighlightTone.Alert"/> for an entity in alarm (the theme's failure colour), else the accent.</summary>
    [Export] public HighlightTone Tone { get; set; } = HighlightTone.Normal;

    /// <summary>The line's width as seen from the eye, degrees; a glow's line is twice that.</summary>
    [Export] public float StrokeDeg { get; set; } = DefaultStrokeDeg;

    /// <summary>The corner radius as seen from the eye, degrees.</summary>
    [Export] public float CornerDeg { get; set; } = DefaultCornerDeg;

    /// <summary>The caption's text height as seen from the eye, degrees.</summary>
    [Export] public float CaptionDeg { get; set; } = DefaultCaptionDeg;

    /// <summary>The caption of an approximate fix (set it for other languages).</summary>
    [Export] public string ApproximateCaption { get; set; } = "Approximate position";

    /// <summary>The frame is this much larger than the entity on every side, metres.</summary>
    [Export] public float MarginM { get; set; } = 0.05f;

    /// <summary>The entity's size when its fix has no extent, metres.</summary>
    [Export] public float DefaultExtentM { get; set; } = 0.3f;

    /// <summary>The entity to ask <see cref="Locator"/> for.</summary>
    [Export] public string Entity { get; set; } = "";

    /// <summary>When set, the fix of <see cref="Entity"/> is read from it every frame (and <see cref="Fix"/> is ignored).</summary>
    public IEntityLocator? Locator { get; set; }

    /// <summary>The entity's fix, in the <c>XROrigin3D</c>'s local space; null for none.</summary>
    public EntityFix? Fix { get; set; }

    /// <summary>What was drawn on the last update.</summary>
    public EntityHighlight Highlight { get; private set; } = EntityHighlight.Of(HighlightStyle.Outline, FixConfidence.Lost);

    /// <summary>The frame drawn on the last update (world space), or null when hidden.</summary>
    public HighlightFrame? Frame { get; private set; }

    /// <summary>The line's width on the frame on the last update, metres (the glow's twice the stroke).</summary>
    public float LineWidthM { get; private set; }

    /// <summary>The corner radius on the frame on the last update, metres.</summary>
    public float CornerM { get; private set; }

    /// <summary>The caption's text height on the frame on the last update, metres.</summary>
    public float CaptionM { get; private set; }

    /// <summary>The length of a dash on the frame on the last update, metres: five strokes (for a glow too).</summary>
    public float DashOnM { get; private set; }

    /// <summary>The line's colour on the last update.</summary>
    public Color LineColor { get; private set; }

    /// <summary>Whether the caption shows.</summary>
    public bool CaptionShown => caption?.Visible == true;

    /// <summary>
    /// Whether the caption is outside the frame, below it, on the last update: the frame is too small, as seen from the
    /// eye, to hold it (a small part far away). It is never cut off either way.
    /// </summary>
    public bool CaptionOutside { get; private set; }

    /// <summary>
    /// The quad's size on the last update, metres: the frame grown by the line's halo on every side, so the line is on
    /// the frame and the glow is not cut off.
    /// </summary>
    public Vector2 QuadSizeM { get; private set; }

    /// <summary>The caption's position on the frame on the last update (its bottom centre), metres.</summary>
    public Vector3 CaptionPosition => caption?.Position ?? Vector3.Zero;

    /// <inheritdoc />
    public override void _Ready()
    {
        TopLevel = true;
        Build();
        Hide();
    }

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        Pose3? head = XrHandSource.Shared.Head;
        EntityFix? fix = Locator != null ? Locator.Locate(Entity) : Fix;
        if (head is not Pose3 h) { Apply(EntityHighlight.Of(Style, FixConfidence.Lost), null); return; }
        EntityFix? world = ToWorld(fix);
        Apply(EntityHighlight.Of(Style, world), world is null ? null : HighlightFrame.Of(h.Position, world, MarginM, DefaultExtentM));
    }

    /// <summary>
    /// Draws <paramref name="highlight"/> on <paramref name="frame"/> (world space) now: what <c>_Process</c> does with
    /// the current head and fix. Hidden when the highlight is not visible or there is no frame.
    /// </summary>
    public void Apply(EntityHighlight highlight, HighlightFrame? frame)
    {
        Build();
        Highlight = highlight;
        if (!highlight.Visible || frame is not HighlightFrame f)
        {
            Frame = null;
            Visible = false;
            return;
        }
        Frame = f;
        XrTheme theme = XrStyle.Theme;
        float stroke = f.SizeForAngleM(StrokeDeg);
        bool glow = highlight.Style == HighlightStyle.Glow;
        LineWidthM = glow ? stroke * 2f : stroke;
        // A glow's widest stroke is four lines, but no wider than half the frame's smaller side; the quad has room for
        // half of it outside the frame, so the line is on the frame and nothing is cut off (as in Kotlin).
        float small = Mathf.Min(f.WidthM, f.HeightM);
        float widest = glow ? Mathf.Min(LineWidthM * 4f, Mathf.Max(LineWidthM, small / 2f)) : LineWidthM;
        float halo = widest / 2f;
        // Never rounder than half the frame's smaller side.
        CornerM = Mathf.Min(f.SizeForAngleM(CornerDeg), small / 2f);
        CaptionM = f.SizeForAngleM(CaptionDeg);
        LineColor = (Tone == HighlightTone.Alert ? theme.Colors.Fail : theme.Colors.Accent).ToGodot();
        GlobalTransform = f.Pose.ToGodot();
        var size = new Vector2(f.WidthM + 2f * halo, f.HeightM + 2f * halo);
        QuadSizeM = size;
        ((QuadMesh)quad!.Mesh).Size = size;
        material!.SetShaderParameter("size", size);
        material.SetShaderParameter("radius", CornerM);
        material.SetShaderParameter("stroke", LineWidthM);
        material.SetShaderParameter("widest", widest);
        material.SetShaderParameter("glow", glow);
        material.SetShaderParameter("dashed", highlight.Dashed);
        // Dashes follow the stroke angle, not the glow's doubled line (as in Kotlin), and there are at least eight round
        // the frame, so a small part's dashed line still reads as dashed.
        DashOnM = Mathf.Min(stroke * 5f, 2f * (f.WidthM + f.HeightM) / (8f * 1.7f));
        material.SetShaderParameter("dash_on", DashOnM);
        material.SetShaderParameter("dash_off", DashOnM * 0.7f);
        material.SetShaderParameter("color", LineColor);
        caption!.Visible = highlight.Captioned;
        if (highlight.Captioned)
        {
            caption.Text = ApproximateCaption;
            caption.PixelSize = CaptionM / CaptionFontSize;
            caption.Modulate = theme.Colors.TextHi.ToGodot();
            caption.OutlineModulate = theme.Colors.Panel.ToGodot();
            // Inside the frame, above its bottom line, when the frame holds it with room to spare; otherwise below the
            // frame, outside it (a small part far away). A Label3D is never cut off by the quad.
            // Its text keeps CaptionDeg, the readability floor on see-through glasses, and never shrinks: a caption
            // longer than CaptionMaxLineEm ems wraps to two lines instead.
            float gap = CaptionM * 0.3f;
            float textEm = 0.62f * ApproximateCaption.Length;
            float textW = CaptionM * (textEm + 1f);
            float boxH = CaptionM * 1.6f;
            bool wrap = textEm > CaptionMaxLineEm;
            caption.AutowrapMode = wrap ? TextServer.AutowrapMode.WordSmart : TextServer.AutowrapMode.Off;
            caption.Width = wrap ? CaptionFontSize * textEm * 0.6f : 500f;
            CaptionOutside = wrap || !(textW + 2f * (LineWidthM + gap) <= f.WidthM && boxH + gap + 2f * LineWidthM <= f.HeightM / 2f);
            // Outside, the text hangs from just below the frame; inside, it stands on the frame's bottom line.
            caption.VerticalAlignment = CaptionOutside ? VerticalAlignment.Top : VerticalAlignment.Bottom;
            float y = CaptionOutside
                ? -f.HeightM / 2f - Mathf.Max(halo, LineWidthM) - gap
                : -f.HeightM / 2f + (glow ? LineWidthM * 2f : LineWidthM) + gap;
            caption.Position = new Vector3(0f, y, 0.001f);
        }
        Visible = true;
    }

    /// <summary>A fix in the <c>XROrigin3D</c>'s local space, moved to world space (<see cref="XRServer.WorldOrigin"/>).</summary>
    internal static EntityFix? ToWorld(EntityFix? fix)
    {
        if (fix?.Pose is not Pose3 p) return fix;
        Transform3D origin = XRServer.WorldOrigin;
        if (origin.IsEqualApprox(Transform3D.Identity)) return fix;
        return new EntityFix((origin * p.ToGodot()).ToXr(), fix.ExtentM, fix.Confidence, fix.TimeMs);
    }

    private void Build()
    {
        if (quad != null) return;
        shader ??= GD.Load<Shader>(ShaderPath);
        material = new ShaderMaterial { Shader = shader };
        quad = new MeshInstance3D { Name = "Outline", Mesh = quadMesh = new QuadMesh(), MaterialOverride = material, CastShadow = GeometryInstance3D.ShadowCastingSetting.Off };
        AddChild(quad);
        caption = new Label3D
        {
            Name = "Caption", FontSize = CaptionFontSize, OutlineSize = 12, Shaded = false, DoubleSided = true,
            VerticalAlignment = VerticalAlignment.Bottom, Visible = false,
        };
        AddChild(caption);
    }

    /// <inheritdoc />
    public override void _Notification(int what)
    {
        // Release the wrappers of what this node made in code while the engine is up (see XrPanel's _Notification).
        if (what != NotificationPredelete) return;
        quadMesh?.Dispose();
        material?.Dispose();
    }
}
