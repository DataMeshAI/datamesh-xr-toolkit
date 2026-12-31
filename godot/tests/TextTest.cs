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

        var panel = XrPanel.Create(new Vector2(0.1f, 0.04f), 0.01f, Colors.Black, Colors.White);
        AddChild(panel);
        panel.Progress = 1.5f;
        Check("panel progress clamps", panel.Progress == 1 && (float)panel.Material.GetShaderParameter("progress") == 1);
        Check("panel quad size", panel.Mesh is QuadMesh q && q.Size == new Vector2(0.1f, 0.04f));
        await Frames(2);
    }
}
