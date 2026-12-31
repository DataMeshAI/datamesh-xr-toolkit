// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

// Debug builds only: an export in release (the ExportRelease configuration, which does not define DEBUG) does not
// contain this class at all. godot/tests/check-release-build.sh checks that.
#if DEBUG
#nullable enable
using System.Collections.Generic;
using System.Linq;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// Debug keys for checking a build on a device, for example sent with <c>adb shell input keyevent</c>. Results go to
/// the log, each line starting with <c>XRCHECK</c>:
/// <list type="bullet">
///   <item><c>0</c>: shapes every translated message of <see cref="Locales"/> and logs the ones with characters the
///   fonts cannot draw (<see cref="XrText.MissingGlyphs(IEnumerable{string}, bool)"/>), then a summary;</item>
///   <item><c>7</c> and <c>8</c>: with OpenXR running, lower and raise its render target size multiplier by 0.1, then log the render
///   target size, the multiplier, the runtime and the connected gamepads.</item>
/// </list>
/// The class exists only in debug builds (the <c>DEBUG</c> symbol: the editor and debug exports), so a release export
/// cannot ship it. Add it from code inside <c>#if DEBUG</c>, not in a scene, which a release build could not load.
/// </summary>
public partial class XrDeviceCheck : Node
{
    /// <summary>The locales the glyph check covers, or empty (the default) for every loaded locale.</summary>
    [Export] public string[] Locales { get; set; } = System.Array.Empty<string>();

    /// <summary>Whether the glyph check uses the system CJK fallback for each locale (<see cref="XrText.UseCjkFallback"/>), as the app does.</summary>
    [Export] public bool UseCjkFallback { get; set; } = true;

    /// <summary>How much one key press changes the render target size multiplier.</summary>
    public const double RenderScaleStep = 0.1;

    /// <inheritdoc />
    public override void _UnhandledInput(InputEvent e)
    {
        if (e is not InputEventKey { Pressed: true, Echo: false } k) return;
        switch (k.PhysicalKeycode)
        {
            case Key.Key0: CheckGlyphs(); break;
            case Key.Key7: ChangeRenderScale(-RenderScaleStep); break;
            case Key.Key8: ChangeRenderScale(RenderScaleStep); break;
            default: return;
        }
        GetViewport().SetInputAsHandled();
    }

    /// <summary>The glyph check: logs each message with missing characters and a summary; returns the messages found.</summary>
    public IReadOnlyList<(string Locale, string Text, string Missing)> CheckGlyphs()
    {
        string[] locales = Locales.Length > 0 ? Locales : TranslationServer.GetLoadedLocales();
        var found = XrText.MissingGlyphs(locales, UseCjkFallback);
        foreach (var (locale, text, missing) in found) GD.Print($"XRCHECK missing {locale} \"{missing}\": {text}");
        GD.Print($"XRCHECK glyphs: {found.Count} messages with missing characters in {locales.Length} locales (CJK fallback {(UseCjkFallback ? "on" : "off")})");
        return found;
    }

    /// <summary>Changes the OpenXR render target size multiplier by <paramref name="by"/> (not below 0.1) and logs the state; false without OpenXR.</summary>
    public bool ChangeRenderScale(double by)
    {
        if (XRServer.FindInterface("OpenXR") is not OpenXRInterface xr || !xr.IsInitialized())
        {
            GD.Print("XRCHECK render scale: no OpenXR session");
            return false;
        }
        xr.RenderTargetSizeMultiplier = Mathf.Max(0.1, xr.RenderTargetSizeMultiplier + by);
        var (runtime, system, model) = XrDevice.Describe();
        string pads = string.Join(", ", Godot.Input.GetConnectedJoypads().Select(i => Godot.Input.GetJoyName(i)));
        GD.Print($"XRCHECK render target {xr.GetRenderTargetSize()} multiplier {xr.RenderTargetSizeMultiplier:F1} runtime \"{runtime}\" system \"{system}\" model \"{model}\" gamepads [{pads}]");
        return true;
    }
}
#endif
