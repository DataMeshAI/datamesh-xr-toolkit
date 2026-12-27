// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

#nullable enable

using System.Collections.Generic;

// Theme colours as plain values, the same as the Kotlin toolkit's presets, so the Godot layer can pick a preset by the
// display's blend mode: Additive on optical see-through displays (black is transparent), Passthrough on video
// see-through and opaque displays.
namespace DataMesh.Xr.Themes;

/// <summary>A colour as straight (not premultiplied) RGBA floats, 0..1, in sRGB.</summary>
/// <param name="R">Red.</param>
/// <param name="G">Green.</param>
/// <param name="B">Blue.</param>
/// <param name="A">Alpha (opacity).</param>
public readonly record struct XrColor(float R, float G, float B, float A = 1f)
{
    /// <summary>Fully transparent black.</summary>
    public static readonly XrColor Transparent = new(0f, 0f, 0f, 0f);

    /// <summary>Opaque white.</summary>
    public static readonly XrColor White = new(1f, 1f, 1f);

    /// <summary>Opaque black.</summary>
    public static readonly XrColor Black = new(0f, 0f, 0f);

    /// <summary>A colour from a 0xAARRGGBB value.</summary>
    public static XrColor FromArgb(uint argb) =>
        new(((argb >> 16) & 0xFF) / 255f, ((argb >> 8) & 0xFF) / 255f, (argb & 0xFF) / 255f, ((argb >> 24) & 0xFF) / 255f);

    /// <summary>This colour with opacity <paramref name="alpha"/>.</summary>
    public XrColor WithAlpha(float alpha) => this with { A = alpha };
}

/// <summary>Colour tokens. On additive displays light is the ink and black is transparent: keep fills dark and edges luminous.</summary>
/// <param name="TextHi">Titles and values.</param>
/// <param name="Text">Body text.</param>
/// <param name="Meta">Labels and hints.</param>
/// <param name="Faint">Idle indicators.</param>
/// <param name="Accent">The one accent colour.</param>
/// <param name="Pass">Positive status.</param>
/// <param name="Warn">Warning status.</param>
/// <param name="Fail">Negative status.</param>
/// <param name="Panel">Card (slate) fill.</param>
/// <param name="Backplate">Command bar and menu backplate fill.</param>
/// <param name="EdgeHigh">The top of the luminous edge.</param>
/// <param name="Edge">The middle of the luminous edge (also the TONAL button outline).</param>
/// <param name="EdgeLow">The bottom of the luminous edge.</param>
/// <param name="Hairline">Divider lines.</param>
/// <param name="NearGlow">The glow of a button a fingertip is near.</param>
/// <param name="PressedFill">The fill of a button being pressed.</param>
/// <param name="TonalFill">The face of a TONAL button.</param>
/// <param name="ButtonBase">Drawn under every button face, so a button floating without a backplate stays readable.</param>
/// <param name="Scrim">Drawn behind secondary text with no plate under it.</param>
public sealed record XrColors(
    XrColor TextHi, XrColor Text, XrColor Meta, XrColor Faint,
    XrColor Accent, XrColor Pass, XrColor Warn, XrColor Fail,
    XrColor Panel, XrColor Backplate,
    XrColor EdgeHigh, XrColor Edge, XrColor EdgeLow, XrColor Hairline,
    XrColor NearGlow, XrColor PressedFill,
    XrColor TonalFill, XrColor ButtonBase, XrColor Scrim);

/// <summary>A theme: a name and its colours.</summary>
/// <param name="Name">A short identifier, the same as the Kotlin preset's name.</param>
/// <param name="Colors">The colour tokens.</param>
/// <param name="DisabledAlpha">The opacity of a disabled button.</param>
public sealed record XrTheme(string Name, XrColors Colors, float DisabledAlpha = 0.38f);

/// <summary>How the display composes rendered pixels with the world (OpenXR's environment blend mode).</summary>
public enum XrBlendMode
{
    /// <summary>The rendering covers the world (VR, or passthrough drawn by the app).</summary>
    Opaque,

    /// <summary>Optical see-through: light adds to the world and black is transparent.</summary>
    Additive,

    /// <summary>Video see-through: the rendering is alpha-blended over a camera feed.</summary>
    AlphaBlend,
}

/// <summary>The built-in theme presets, with the same colours as the Kotlin toolkit's <c>XrThemes</c>.</summary>
public static class XrThemes
{
    private static readonly XrColor TextHi = XrColor.FromArgb(0xFFEEF2F6);
    private static readonly XrColor Text = XrColor.FromArgb(0xFFD5DCE4);
    private static readonly XrColor Meta = XrColor.FromArgb(0xFFA9B6C4);
    private static readonly XrColor Faint = XrColor.FromArgb(0xFF6F7C8A);
    private static readonly XrColor Accent = XrColor.FromArgb(0xFF8CCBFF);
    private static readonly XrColor Pass = XrColor.FromArgb(0xFF7AD48F);
    private static readonly XrColor Warn = XrColor.FromArgb(0xFFF2C24E);
    private static readonly XrColor Fail = XrColor.FromArgb(0xFFF57082);
    private static readonly XrColor Ink = XrColor.FromArgb(0xFF0A0D11);

    /// <summary>
    /// Additive (optical see-through): for displays where black is transparent and light is the ink. Near-black fills,
    /// a luminous edge, bright text, one pale accent.
    /// </summary>
    public static readonly XrTheme Additive = new("additive", new XrColors(
        TextHi, Text, Meta, Faint, Accent, Pass, Warn, Fail,
        Panel: Ink.WithAlpha(0.78f), Backplate: Ink.WithAlpha(0.78f),
        EdgeHigh: XrColor.White.WithAlpha(0.34f), Edge: XrColor.White.WithAlpha(0.16f), EdgeLow: XrColor.White.WithAlpha(0.06f),
        Hairline: XrColor.White.WithAlpha(0.10f),
        NearGlow: Accent.WithAlpha(0.35f), PressedFill: Accent.WithAlpha(0.26f),
        TonalFill: XrColor.White.WithAlpha(0.06f), ButtonBase: XrColor.Transparent, Scrim: XrColor.Transparent));

    /// <summary>MRTK3-style: MRTK3's slate-and-button look, retuned so it does not fog on additive displays.</summary>
    public static readonly XrTheme Mrtk3Style = MakeMrtk3Style();

    /// <summary>
    /// High contrast: opaque black plates, white text, solid white edges, a bright cyan accent. Text meets WCAG AAA
    /// (7:1) on its own fills.
    /// </summary>
    public static readonly XrTheme HighContrast = MakeHighContrast();

    /// <summary>
    /// Passthrough (video see-through): black is black on these displays, so plates are an opaque-enough dark
    /// blue-grey (94 %) that keeps text at 4.5:1 or better even over a white camera feed.
    /// </summary>
    public static readonly XrTheme Passthrough = MakePassthrough();

    /// <summary>
    /// Display glasses: opaque #262626 surfaces on transparent black, no outline, a light blue accent, green and red
    /// status colours. A style close to Google's Jetpack Compose Glimmer (its skill table, December 2026), not its
    /// official tokens; the same values as the Kotlin preset.
    /// </summary>
    public static readonly XrTheme DisplayGlasses = MakeDisplayGlasses();

    /// <summary>Every preset, in the Kotlin order: Additive, MRTK3-style, High contrast, Passthrough, Display glasses.</summary>
    public static IReadOnlyList<XrTheme> All => new[] { Additive, Mrtk3Style, HighContrast, Passthrough, DisplayGlasses };

    /// <summary>The preset for a display's blend mode: <see cref="Additive"/> for additive displays, <see cref="Passthrough"/> otherwise.</summary>
    public static XrTheme ForBlendMode(XrBlendMode mode) => mode == XrBlendMode.Additive ? Additive : Passthrough;

    private static XrTheme MakeMrtk3Style()
    {
        XrColor plate = XrColor.FromArgb(0xFF141A24), face = XrColor.FromArgb(0xFFA9BCD6), accent = XrColor.FromArgb(0xFF86BEFF);
        XrColor edgeLow = face.WithAlpha(0.13f);
        return new XrTheme("mrtk3-style", new XrColors(
            TextHi, Text, Meta, Faint, accent, Pass, Warn, Fail,
            Panel: plate.WithAlpha(0.55f), Backplate: plate.WithAlpha(0.50f),
            EdgeHigh: XrColor.White.WithAlpha(0.22f), Edge: XrColor.White.WithAlpha(0.10f), EdgeLow: edgeLow,
            Hairline: XrColor.White.WithAlpha(0.08f),
            NearGlow: accent.WithAlpha(0.70f), PressedFill: XrColor.FromArgb(0xFF020306).WithAlpha(0.55f),
            TonalFill: edgeLow, ButtonBase: XrColor.Transparent, Scrim: XrColor.Transparent));
    }

    private static XrTheme MakeDisplayGlasses()
    {
        XrColor primary = XrColor.FromArgb(0xFF9BBFFF), surface = XrColor.FromArgb(0xFF262626);
        return new XrTheme("display-glasses", new XrColors(
            XrColor.FromArgb(0xFFF5F5F5), XrColor.FromArgb(0xFFE3E3E3), XrColor.FromArgb(0xFFBDBDBD), XrColor.FromArgb(0xFF8A8A8A),
            primary, XrColor.FromArgb(0xFF7AD48F), XrColor.FromArgb(0xFFF2C24E), XrColor.FromArgb(0xFFF57082),
            Panel: surface, Backplate: XrColor.Transparent,
            EdgeHigh: XrColor.Transparent, Edge: XrColor.Transparent, EdgeLow: XrColor.Transparent,
            Hairline: XrColor.White.WithAlpha(0.12f),
            NearGlow: primary.WithAlpha(0.35f), PressedFill: primary.WithAlpha(0.26f),
            TonalFill: surface, ButtonBase: XrColor.Transparent, Scrim: XrColor.Transparent),
            DisabledAlpha: 0.38f);
    }

    private static XrTheme MakeHighContrast()
    {
        XrColor accent = XrColor.FromArgb(0xFF6FE3FF);
        return new XrTheme("high-contrast", new XrColors(
            XrColor.White, XrColor.FromArgb(0xFFF2F2F2), XrColor.FromArgb(0xFFD9D9D9), XrColor.FromArgb(0xFF9E9E9E),
            accent, XrColor.FromArgb(0xFF6BF09A), XrColor.FromArgb(0xFFFFD23F), XrColor.FromArgb(0xFFFF7A8A),
            Panel: XrColor.Black, Backplate: XrColor.Black,
            EdgeHigh: XrColor.White, Edge: XrColor.White, EdgeLow: XrColor.White,
            Hairline: XrColor.FromArgb(0xFF8A8A8A),
            NearGlow: accent, PressedFill: XrColor.Black.WithAlpha(0.6f),
            TonalFill: XrColor.FromArgb(0xFF1F1F1F), ButtonBase: XrColor.Black, Scrim: XrColor.Transparent),
            DisabledAlpha: 0.5f);
    }

    private static XrTheme MakePassthrough()
    {
        XrColor plate = XrColor.FromArgb(0xFF1B2027).WithAlpha(0.94f);
        return new XrTheme("passthrough", new XrColors(
            TextHi, Text, Meta, Faint, Accent, Pass, Warn, XrColor.FromArgb(0xFFFF8A96),
            Panel: plate, Backplate: plate,
            EdgeHigh: XrColor.White.WithAlpha(0.22f), Edge: XrColor.White.WithAlpha(0.12f), EdgeLow: XrColor.White.WithAlpha(0.05f),
            Hairline: XrColor.White.WithAlpha(0.12f),
            NearGlow: Accent.WithAlpha(0.45f), PressedFill: Accent.WithAlpha(0.22f),
            TonalFill: XrColor.White.WithAlpha(0.10f), ButtonBase: plate,
            Scrim: XrColor.FromArgb(0xFF1B2027).WithAlpha(0.72f)));
    }
}
