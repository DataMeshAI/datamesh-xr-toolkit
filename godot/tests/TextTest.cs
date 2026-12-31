// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Threading.Tasks;
using DataMesh.Xr.Nodes;
using Godot;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>Labels shrink to their width, mirror for right-to-left locales, the CJK fallback hook, the message bar.</summary>
public partial class TextTest : XrTest
{
    /// <inheritdoc />
    protected override async Task Run()
    {
        var label = XrLabel.Create(0.014f, Colors.White, maxWidthM: 0.05f);
        AddChild(label);
        label.Content = "A label far too long for five centimetres";
        Check("long text shrinks", label.FitScale < 1, label.FitScale);
        Check("shrunk pixel size", Mathf.IsEqualApprox(label.PixelSize, 0.014f / label.FontSize * label.FitScale), label.PixelSize);
        float width = XrLabel.MeasureM(label.Content, 0.014f) * label.FitScale;
        Check("fits the width", width <= 0.0501f, width);
        label.Content = "OK";
        Check("short text keeps full size", label.FitScale == 1 && Mathf.IsEqualApprox(label.PixelSize, 0.014f / label.FontSize), label.FitScale);

        label.Locale = "ar";
        Check("Arabic is right to left", label.TextDirection == TextServer.Direction.Rtl);
        label.Locale = "he_IL";
        Check("Hebrew is right to left", label.TextDirection == TextServer.Direction.Rtl);
        label.Locale = "en";
        Check("English is automatic", label.TextDirection == TextServer.Direction.Auto);
        Check("RTL detection", XrText.IsRightToLeft("fa-IR") && !XrText.IsRightToLeft("fr"));

        Check("CJK variants", XrText.CjkVariant("zh") == "zh_CN" && XrText.CjkVariant("zh_TW") == "zh_TW"
            && XrText.CjkVariant("zh_Hant_HK") == "zh_TW" && XrText.CjkVariant("ja_JP") == "ja" && XrText.CjkVariant("ko") == "ko"
            && XrText.CjkVariant("en_US") == null);
        label.Locale = "zh";
        Check("Chinese label language", label.Language == "zh_CN", label.Language);
        // The fallback hook: a CJK font when the system has one (hosted CI runners may not), never a crash.
        FontFile? font = XrText.UseCjkFallback("zh_CN");
        Check("CJK fallback set when found", font == null ? ThemeDB.FallbackFont.Fallbacks.Count == 0
            : ThemeDB.FallbackFont.Fallbacks.Count == 1 && font.HasChar('\u4E2D'));
        GD.Print($"CJK fallback font: {(font == null ? "none on this system" : "found")}");
        XrText.UseCjkFallback("en");
        Check("non-CJK locale clears the fallback", ThemeDB.FallbackFont.Fallbacks.Count == 0);

        var bar = new XrMessageBar();
        AddChild(bar);
        Check("empty bar hidden", !bar.Visible);
        bar.Post("hint", "Pinch a button");
        Check("shows a message", bar.Visible && bar.CurrentText == "Pinch a button");
        bar.Post("warn", "Hand lost", priority: 5);
        bar.Post("hint2", "Another hint");
        Check("most important wins", bar.CurrentId == "warn", bar.CurrentId);
        bar.Remove("warn");
        Check("then the latest of equals", bar.CurrentId == "hint2", bar.CurrentId);
        bar.Post("long", string.Join(" ", new string[40]).Replace(" ", "word "));
        float lineWidth = XrLabel.MeasureM(bar.Label.Text, bar.Label.TextHeightM);
        Check("long message fits two lines", lineWidth <= 2 * (bar.Size.X - 0.02f), lineWidth);
        bar.Clear();
        Check("cleared bar hidden", !bar.Visible);

        // Timed messages, on a clock the test steps.
        Func<long> clock = XrHandSource.Clock;
        long now = 10_000;
        XrHandSource.Clock = () => now;
        try
        {
            bar.Post("hint", "Pinch to fly");
            bar.Post("crash", "Crashed", priority: 9, durationMs: 2000);
            Check("a timed message shows", bar.CurrentId == "crash", bar.CurrentId);
            now += 1999;
            await Frames(1);
            Check("still up before its time", bar.CurrentId == "crash", bar.CurrentId);
            now += 1;
            await Frames(1);
            Check("gone at its time, the next one shows", bar.CurrentId == "hint", bar.CurrentId);
            bar.Post("tip", "Hold to land", 5, 1000);
            now += 800;
            bar.Post("tip", "Hold to land", 5, 1000);
            now += 800;
            await Frames(1);
            Check("posting again starts the time over", bar.CurrentId == "tip", bar.CurrentId);
            now += 200;
            await Frames(1);
            Check("then it goes", bar.CurrentId == "hint", bar.CurrentId);
            bar.Post("tip", "Hold to land", 5, 1000);
            bar.Post("tip", "Hold to land", 5);
            now += 5000;
            await Frames(1);
            Check("posting without a time keeps it", bar.CurrentId == "tip", bar.CurrentId);
            bar.Clear();
        }
        finally
        {
            XrHandSource.Clock = clock;
        }

        // Missing glyphs. A font with no data and no system fallback draws nothing; with the default font as its
        // fallback it draws Latin.
        Font defaultFont = ThemeDB.FallbackFont;
        using (var empty = new FontFile { AllowSystemFallback = false })
        {
            Check("a font without glyphs misses every letter, each once", XrText.MissingGlyphs("Hello, hi", empty) == "Helo,hi",
                XrText.MissingGlyphs("Hello, hi", empty));
            empty.Fallbacks = new() { defaultFont };
            Check("its fallback fills them in", XrText.MissingGlyphs("Hello, hi", empty) == "", XrText.MissingGlyphs("Hello, hi", empty));
            empty.Fallbacks = new();
        }
        using (var bare = new FontFile { AllowSystemFallback = false })
        {
            // A character outside the Basic Multilingual Plane is one code point but two UTF-16 units.
            string missingAfterEmoji = XrText.MissingGlyphs("\U0001F680a", bare);
            Check("code points beyond the BMP are reported whole", missingAfterEmoji == "\U0001F680a", missingAfterEmoji);
        }
        Check("spaces and empty text miss nothing", XrText.MissingGlyphs("", defaultFont) == "" && XrText.MissingGlyphs(" \n", defaultFont) == "");
        // Every message of a locale: the default font has no CJK glyphs; the system CJK fallback, when found, draws them.
        var en = new Translation { Locale = "en" };
        en.AddMessage("TAKEOFF", "Take off");
        en.AddMessage("LAND", "Hold to land");
        var zh = new Translation { Locale = "zh_CN" };
        zh.AddMessage("TAKEOFF", "\u8D77\u98DE");
        zh.AddMessage("LAND", "\u6309\u4F4F\u964D\u843D\uFF08\u7EA6 1 s\uFF09");
        TranslationServer.AddTranslation(en);
        TranslationServer.AddTranslation(zh);
        string localeBefore = TranslationServer.GetLocale();
        try
        {
            ThemeDB.FallbackFont.Fallbacks = new();
            var plain = XrText.MissingGlyphs(new[] { "en", "zh_CN" }, useCjkFallback: false);
            Check("without a CJK font both Chinese messages miss glyphs, English none",
                plain.Count == 2 && plain[0].Locale == "zh_CN" && plain[1].Locale == "zh_CN", plain.Count);
            Check("the missing characters are listed", plain.Count == 2 && plain[0].Missing.Length > 0 && !plain[0].Missing.Contains(' '));
            Check("the full-width brackets are counted", plain.Count == 2 && (plain[0].Missing + plain[1].Missing).Contains('\uFF08'));
            FontFile? cjk = XrText.LoadCjkFont("zh_CN");
            var withFallback = XrText.MissingGlyphs(new[] { "en", "zh_CN" });
            Check("with the system CJK fallback none are missing (when the system has one)", cjk == null ? withFallback.Count == 2 : withFallback.Count == 0,
                withFallback.Count);
            Check("the fallbacks and the locale are restored", ThemeDB.FallbackFont.Fallbacks.Count == 0 && TranslationServer.GetLocale() == localeBefore);
#if DEBUG
            var check = new XrDeviceCheck { Locales = new[] { "zh_CN" }, UseCjkFallback = false };
            AddChild(check);
            Check("the debug device check reports the same", check.CheckGlyphs().Count == 2);
            Check("no OpenXR here: the render scale keys do nothing", !check.ChangeRenderScale(0.1));
            check.QueueFree();
#endif
        }
        finally
        {
            TranslationServer.RemoveTranslation(en);
            TranslationServer.RemoveTranslation(zh);
            TranslationServer.SetLocale(localeBefore);
            en.Dispose();
            zh.Dispose();
        }

        var panel = XrPanel.Create(new Vector2(0.1f, 0.04f), 0.01f, Colors.Black, Colors.White);
        AddChild(panel);
        panel.Progress = 1.5f;
        Check("panel progress clamps", panel.Progress == 1 && (float)panel.Material.GetShaderParameter("progress") == 1);
        Check("panel quad size", panel.Mesh is QuadMesh q && q.Size == new Vector2(0.1f, 0.04f));
        await Frames(2);
    }
}
