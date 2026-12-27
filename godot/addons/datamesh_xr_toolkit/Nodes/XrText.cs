// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// Text helpers for spatial UI: right-to-left detection and an explicit CJK fallback font taken from the system.
/// </summary>
/// <remarks>
/// Godot finds fallback fonts by script, one run at a time. Next to Latin text a full-width bracket can be matched to a
/// font without CJK glyphs, and on some headsets the text then shows as blank boxes (the desktop looks fine). Setting
/// the system CJK font as the default font's fallback avoids that. The font is read from the system, never bundled;
/// when none is found the engine's own lookup stays in charge.
/// </remarks>
public static class XrText
{
    private static readonly string[] RtlLanguages = { "ar", "he", "fa", "ur", "ps", "yi", "dv", "ug", "ckb", "sd" };
    private static readonly Dictionary<string, FontFile?> cjkFonts = new();

    /// <summary>The locale text follows: <see cref="TranslationServer.GetLocale"/>.</summary>
    public static string CurrentLocale => TranslationServer.GetLocale();

    /// <summary>Whether <paramref name="locale"/> (for example <c>ar</c> or <c>he_IL</c>) is written right to left.</summary>
    public static bool IsRightToLeft(string locale)
    {
        string language = Language(locale);
        return Array.IndexOf(RtlLanguages, language) >= 0;
    }

    /// <summary>
    /// The CJK variant for <paramref name="locale"/>: <c>zh_CN</c>, <c>zh_TW</c>, <c>ja</c>, <c>ko</c>, or null when the
    /// locale does not use CJK glyphs. Traditional Chinese covers Taiwan, Hong Kong, Macau and the <c>Hant</c> script.
    /// </summary>
    public static string? CjkVariant(string locale)
    {
        switch (Language(locale))
        {
            case "ja": return "ja";
            case "ko": return "ko";
            case "zh":
                return locale.Contains("Hant") || locale.Contains("TW") || locale.Contains("HK") || locale.Contains("MO") ? "zh_TW" : "zh_CN";
            default: return null;
        }
    }

    /// <summary>
    /// Sets the system CJK font for <paramref name="locale"/> (default: the current locale) as the fallback of the
    /// default font, or clears the fallbacks for a non-CJK locale. Returns the font used, or null when there is none.
    /// Call it at start-up and after changing the locale.
    /// </summary>
    public static FontFile? UseCjkFallback(string? locale = null)
    {
        string? variant = CjkVariant(locale ?? CurrentLocale);
        FontFile? font = variant == null ? null : LoadCjkFont(variant);
        ThemeDB.FallbackFont.Fallbacks = font == null ? new() : new() { font };
        return font;
    }

    /// <summary>
    /// The system font for the CJK <paramref name="variant"/> (see <see cref="CjkVariant"/>), cached, or null when the
    /// system has none.
    /// </summary>
    public static FontFile? LoadCjkFont(string variant)
    {
        if (cjkFonts.TryGetValue(variant, out FontFile? cached)) return cached;
        FontFile? found = null;
        (string script, string sample, int face) = variant switch
        {
            "ja" => ("Jpan", "\u3042", 0),
            "ko" => ("Kore", "\uD55C", 1),
            "zh_TW" => ("Hant", "\u4E2D", 3),
            _ => ("Hans", "\u4E2D", 2),
        };
        // The system's pick for the text first; if the engine cannot read that file (some desktop systems ship their
        // CJK UI font in a newer format), common CJK families by name.
        var paths = new List<string>(OS.GetSystemFontPathForText("sans-serif", sample, variant, script));
        foreach (string family in Families(variant))
        {
            string path = OS.GetSystemFontPath(family);
            if (path != "" && !paths.Contains(path)) paths.Add(path);
        }
        foreach (string path in paths)
        {
            byte[] data = FileAccess.GetFileAsBytes(path);
            if (data.Length == 0) continue;
            var font = new FontFile { Data = data };
            // Android's Noto CJK collection holds Japanese, Korean, Simplified, Traditional, Hong Kong, in that order.
            if (path.Contains("CJK")) font.SetFaceIndex(0, face);
            // Chinese text mixes in full-width punctuation: the font must have it too.
            if (font.HasChar(sample[0]) && (variant.StartsWith("zh", StringComparison.Ordinal) ? font.HasChar('\uFF08') : true))
            {
                found = font;
                break;
            }
        }
        cjkFonts[variant] = found;
        return found;
    }

    private static string[] Families(string variant) => variant switch
    {
        "ja" => new[] { "Noto Sans CJK JP", "Hiragino Sans", "Yu Gothic" },
        "ko" => new[] { "Noto Sans CJK KR", "Apple SD Gothic Neo", "Malgun Gothic" },
        "zh_TW" => new[] { "Noto Sans CJK TC", "Heiti TC", "Microsoft JhengHei" },
        _ => new[] { "Noto Sans CJK SC", "Hiragino Sans GB", "Heiti SC", "Microsoft YaHei" },
    };

        private static string Language(string locale)
    {
        int cut = locale.IndexOfAny(new[] { '_', '-' });
        return (cut < 0 ? locale : locale[..cut]).ToLowerInvariant();
    }
}
