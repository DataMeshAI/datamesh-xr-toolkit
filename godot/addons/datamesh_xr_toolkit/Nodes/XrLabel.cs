// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// A <see cref="Label3D"/> sized in metres that shrinks to fit <see cref="MaxWidthM"/>, mirrors for right-to-left
/// locales and picks CJK glyph variants by locale. Unshaded and drawn on top by default, for labels on panels.
/// </summary>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrLabel : Label3D
{
    private const int BaseFontSize = 64;
    private float textHeightM = 0.014f, maxWidthM;
    private string content = "", locale = "", shown = "";

    /// <summary>A new label <paramref name="textHeightM"/> metres high in <paramref name="color"/>.</summary>
    public static XrLabel Create(float textHeightM, Color color, float maxWidthM = 0) =>
        new() { TextHeightM = textHeightM, Modulate = color, MaxWidthM = maxWidthM };

    /// <summary>Creates a label with the panel defaults: unshaded, on top, no outline.</summary>
    public XrLabel()
    {
        FontSize = BaseFontSize;
        OutlineSize = 0;
        NoDepthTest = true;
        Shaded = false;
        PixelSize = textHeightM / BaseFontSize;
    }

    /// <summary>The font size in metres (the height of one line at full size).</summary>
    [Export] public float TextHeightM { get => textHeightM; set { textHeightM = value; Refresh(true); } }

    /// <summary>The widest the text may be, metres; longer text is scaled down as a whole. 0 = no limit.</summary>
    [Export] public float MaxWidthM { get => maxWidthM; set { maxWidthM = value; Refresh(true); } }

    /// <summary>The locale for direction and glyph variants; empty follows <see cref="TranslationServer"/>.</summary>
    [Export] public string Locale { get => locale; set { locale = value; Refresh(true); } }

    /// <summary>The text: a translation key or finished text. Setting the same text again does no work.</summary>
    [Export(PropertyHint.MultilineText)] public string Content { get => content; set { content = value; Refresh(false); } }

    /// <summary>The scale applied to fit <see cref="MaxWidthM"/>: 1 when the text fits.</summary>
    public float FitScale { get; private set; } = 1;

    /// <summary>The locale in effect: <see cref="Locale"/>, or the current one.</summary>
    public string EffectiveLocale => locale != "" ? locale : XrText.CurrentLocale;

    /// <summary>The width of <paramref name="text"/> at <paramref name="textHeightM"/>, metres, in the default font.</summary>
    public static float MeasureM(string text, float textHeightM, Font? font = null) =>
        (font ?? ThemeDB.FallbackFont).GetStringSize(text, HorizontalAlignment.Left, -1, BaseFontSize).X * textHeightM / BaseFontSize;

    /// <inheritdoc />
    public override void _Notification(int what)
    {
        if (what == NotificationTranslationChanged) Refresh(true);
    }

    private void Refresh(bool force)
    {
        string loc = EffectiveLocale;
        string translated = Tr(content);
        if (!force && translated == shown && Text == content) return;
        shown = translated;
        TextDirection = XrText.IsRightToLeft(loc) ? TextServer.Direction.Rtl : TextServer.Direction.Auto;
        // CJK glyph shapes and punctuation positions differ by locale: tell the shaper which one.
        Language = XrText.CjkVariant(loc) ?? loc;
        Text = content;
        float width = (Font ?? ThemeDB.FallbackFont).GetStringSize(translated, HorizontalAlignment.Left, -1, FontSize).X * textHeightM / FontSize;
        FitScale = maxWidthM > 0 ? Math.Min(1, maxWidthM / Math.Max(width, 1e-4f)) : 1;
        PixelSize = textHeightM / FontSize * FitScale;
    }
}
