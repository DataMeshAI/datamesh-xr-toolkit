// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;

namespace DataMesh.Xr.Spec;

/// <summary>
/// The five built-in device profiles (docs/spec/device-profiles.md), the same values and sources as the Kotlin
/// <c>BuiltInDeviceProfiles</c>. Every value names its <see cref="Source"/>; a value nobody has a source for is left out
/// (null) rather than guessed. Profile values are data: a minor release may change one, and the changelog says which.
/// </summary>
public static class BuiltInDeviceProfiles
{
    /// <summary><see cref="XrealAura"/>'s ID.</summary>
    public const string XrealAuraId = "xreal-aura";

    /// <summary><see cref="GalaxyXr"/>'s ID.</summary>
    public const string GalaxyXrId = "galaxy-xr";

    /// <summary><see cref="MetaQuest3"/>'s ID.</summary>
    public const string MetaQuest3Id = "meta-quest-3";

    /// <summary><see cref="GenericAndroidXr"/>'s ID.</summary>
    public const string GenericAndroidXrId = "generic-android-xr";

    /// <summary><see cref="GenericOpenXr"/>'s ID.</summary>
    public const string GenericOpenXrId = "generic-openxr";

    private const string Devices = "https://developer.android.com/develop/xr/devices";
    private const string GotchasDoc = "docs/android-xr-gotchas.md";
    private const string AuraPress = "https://tomshardware.com/peripherals/wearable-tech/xreal-aura-review, " +
        "https://m.gsmarena.com/xreal_aura_glasses_unveiled_with_android_xr_and_the_new_snapdragon_reality_elite-news-73315.php";
    private const string GalaxyPress = "https://heise.de/-10793691, " +
        "https://www.macrumors.com/2025/10/21/samsung-galaxy-xr-headset/, " +
        "https://www.androidcentral.com/gaming/virtual-reality/samsung-galaxy-xr";
    private const string GalaxyNote = "press reports only: Samsung's own page was not read";
    private const string Quest = "https://www.meta.com/quest/products/quest-3/, " +
        "https://developers.meta.com/horizon/resources/compare-devices/";

    /// <summary>Gotchas of every Jetpack XR device: anchors of headings in docs/android-xr-gotchas.md.</summary>
    private static readonly string[] JetpackGotchas =
    {
        "small-panels-lose-their-corners",
        "full-space-draws-a-panel-larger-than-it-reports",
        "no-head-pose-without-device-tracking",
        "the-systems-cursor-passes-through-3d-models",
        "the-palm-up-gesture-is-shared-with-the-system",
    };

    /// <summary>Gotchas of the Godot plugin on passthrough.</summary>
    private static readonly string[] GodotGotchas = { "additive-glows-turn-into-black-squares-over-passthrough" };

    private static Sourced<IReadOnlyList<string>> Gestures(string gesture, Source source, string reference = "", string? note = null) =>
        new(new[] { gesture }, source, reference, note);

    /// <summary>XREAL Aura: wired Android XR glasses (optical see-through, additive) with a compute unit. **Tested** with the Kotlin libraries; the Godot plugin has not run on it. Its only field-of-view figure, 70 degrees, is from the press and not confirmed to be diagonal; the horizontal and vertical fields of view (about 61 x 41 degrees) are derived from it and the 16:10 panels, not measured. Its near reach is left to the rule profile: models about 0.6 m from the eye were grabbed by hand, but the farthest comfortable reach was not measured. Its view budget (55 x 30 degrees) is the toolkit's layout budget, not the field of view. The profile has no pinch threshold: the toolkit keeps its 20 mm default (<c>PinchConfig</c>); a game on the Aura starts its pinch at 25 mm, a value not yet confirmed on a device with the toolkit.</summary>
    public static readonly DeviceProfile XrealAura = new DeviceProfile.Builder(XrealAuraId)
        .Tier(XrStack.JetpackXr, SupportTier.Tested)
        .Tier(XrStack.OpenXrGodot, SupportTier.Expected)
        .DisplayKind(new Sourced<DisplayKind>(DisplayKind.OpticalSeeThrough, Source.PlatformDoc, $"{Devices}: wired XR glasses are additive"))
        .AdditiveBlack(new Sourced<bool>(true, Source.PlatformDoc, $"{Devices}: black is transparent on wired XR glasses"))
        .FovDiagDeg(new Sourced<double>(70.0, Source.Press, AuraPress, "press only; that 70 degrees is diagonal is not confirmed"))
        .FovHDeg(new Sourced<double>(61.4, Source.Assumed, AuraPress,
            "derived from the press diagonal (70 degrees) and a 16:10 aspect (the press's 1920 x 1200 per eye), " +
                "assuming a flat projection; not measured"))
        .FovVDeg(new Sourced<double>(40.7, Source.Assumed, AuraPress,
            "derived from the press diagonal (70 degrees) and a 16:10 aspect (the press's 1920 x 1200 per eye), " +
                "assuming a flat projection; not measured"))
        .ResolutionPerEye(new Sourced<PixelSize>(new PixelSize(1920, 1200), Source.Press, AuraPress, "press only; Sony Micro-OLED"))
        .RefreshHz(new Sourced<double>(120.0, Source.Press, AuraPress, "press only"))
        .Hands(new Sourced<HandTracking>(HandTracking.Good, Source.Measured, "the sample's hand menu and manipulation on an Aura"))
        .Controllers(new Sourced<Controllers>(Controllers.None, Source.Assumed, "none ship with the Aura", "not checked against a source"))
        .SystemPointerOnPanels(new Sourced<bool>(true, Source.Measured, $"{GotchasDoc}#the-systems-cursor-is-not-your-ray"))
        .SystemPointerOn3dNeedsInteractable(new Sourced<bool>(true, Source.Measured, $"{GotchasDoc}#the-systems-cursor-passes-through-3d-models"))
        .SystemGestures(Gestures(SystemGestures.PalmPinchLauncher, Source.Measured,
            $"{GotchasDoc}#the-palm-up-gesture-is-shared-with-the-system"))
        .HeadsetRegistersAsGamepad(new Sourced<bool>(true, Source.Measured, $"{GotchasDoc}#xreal-glasses-register-as-a-gamepad"))
        .ViewBudgetHDeg(new Sourced<double>(55.0, Source.Assumed, $"{GotchasDoc}#keep-a-screens-panels-inside-the-field-of-view",
            "our layout budget, not the field of view; on the device we confirmed only that the sample's " +
                "panels stay in view, not that 55 degrees is comfortable"))
        .ViewBudgetVDeg(new Sourced<double>(30.0, Source.Assumed, "our starting value"))
        .MinTargetDeg(new Sourced<double>(2.0, Source.Assumed, "CHANGELOG 0.10.1 (the sample's handles: about 2 degrees across, reaching 2.5 degrees)",
            "the handles were taken with the system's pointer on an Aura; a lone 2-degree target was not tested"))
        .FontScale(new Sourced<double>(1.3, Source.Measured, $"{GotchasDoc}#content-enlarged-for-the-headset-overflows-fixed-panels"))
        .IndicatorHalfFovHDeg(new Sourced<double>(25.0, Source.Assumed, "derived from the 55-degree view budget"))
        .IndicatorHalfFovVDeg(new Sourced<double>(15.0, Source.Assumed, "derived from the 30-degree view budget"))
        .Anchors(new Sourced<bool>(true, Source.Measured, "the sample's tap to place (ARCore for Jetpack XR)"))
        .Planes(new Sourced<bool>(true, Source.Measured, "the sample's tap to place hit-tests planes"))
        .FullSpaceScale(new Sourced<double>(1.75, Source.Measured, $"{GotchasDoc}#full-space-draws-a-panel-larger-than-it-reports"))
        .Gotchas(JetpackGotchas.Append("xreal-glasses-register-as-a-gamepad"))
        .Build();

    /// <summary>Samsung Galaxy XR: an Android XR headset (video passthrough). **Expected to work (untested)** with both the Kotlin libraries and the Godot plugin. Its hardware figures are press reports; its comfort values are the toolkit's.</summary>
    public static readonly DeviceProfile GalaxyXr = new DeviceProfile.Builder(GalaxyXrId)
        .Tier(XrStack.JetpackXr, SupportTier.Expected)
        .Tier(XrStack.OpenXrGodot, SupportTier.Expected)
        .DisplayKind(new Sourced<DisplayKind>(DisplayKind.VideoPassthrough, Source.PlatformDoc, $"{Devices}: XR headsets use video passthrough"))
        .AdditiveBlack(new Sourced<bool>(false, Source.PlatformDoc, $"{Devices}: XR headset displays are opaque"))
        .FovHDeg(new Sourced<double>(109.0, Source.Press, GalaxyPress, GalaxyNote))
        .FovVDeg(new Sourced<double>(100.0, Source.Press, GalaxyPress, GalaxyNote))
        .ResolutionPerEye(new Sourced<PixelSize>(
            new PixelSize(3552, 3840), Source.Press, GalaxyPress,
            $"{GalaxyNote}; the total pixel count is reported as both 27 and 29 million"))
        .RefreshHz(new Sourced<double>(72.0, Source.Press, GalaxyPress, $"{GalaxyNote}; 72 Hz by default, 60 optional, 90 on request"))
        .Hands(new Sourced<HandTracking>(HandTracking.Good, Source.PlatformDoc, $"{Devices}: XR headsets track hands", "not run on one"))
        .Controllers(new Sourced<Controllers>(Controllers.Optional, Source.Press, GalaxyPress, "sold separately"))
        .EyeTracking(new Sourced<bool>(true, Source.Press, GalaxyPress, "four eye-tracking cameras"))
        .SystemPointerOnPanels(new Sourced<bool>(true, Source.Assumed, "the same platform as the XREAL Aura"))
        .SystemPointerOn3dNeedsInteractable(new Sourced<bool>(true, Source.Assumed, "the same platform as the XREAL Aura"))
        .SystemGestures(Gestures(SystemGestures.PalmPinchLauncher, Source.Assumed, "the same platform as the XREAL Aura"))
        .ViewBudgetHDeg(new Sourced<double>(80.0, Source.Assumed, "our starting value for a headset"))
        .MinTargetDeg(new Sourced<double>(1.5, Source.Assumed, "our starting value for a headset"))
        .Anchors(new Sourced<bool>(true, Source.Assumed, "ARCore for Jetpack XR, the same platform as the XREAL Aura"))
        .Planes(new Sourced<bool>(true, Source.Assumed, "ARCore for Jetpack XR, the same platform as the XREAL Aura"))
        .Gotchas(JetpackGotchas)
        .Build();

    /// <summary>Meta Quest 3 (and 3S): a Horizon OS headset (video passthrough), for the Godot plugin only. **Expected to work (untested)**. Meta's pages disagree on the horizontal field of view (110 or 104 degrees). Its comfort values are the toolkit's.</summary>
    public static readonly DeviceProfile MetaQuest3 = new DeviceProfile.Builder(MetaQuest3Id)
        .Tier(XrStack.JetpackXr, SupportTier.NotSupported)
        .Tier(XrStack.OpenXrGodot, SupportTier.Expected)
        .DisplayKind(new Sourced<DisplayKind>(DisplayKind.VideoPassthrough, Source.VendorSpec, Quest, "colour passthrough"))
        .AdditiveBlack(new Sourced<bool>(false, Source.VendorSpec, Quest, "opaque displays"))
        .FovHDeg(new Sourced<double>(110.0, Source.VendorSpec, Quest, "Meta's US product page gives 104 degrees"))
        .FovVDeg(new Sourced<double>(96.0, Source.VendorSpec, Quest))
        .ResolutionPerEye(new Sourced<PixelSize>(new PixelSize(2064, 2208), Source.VendorSpec, Quest))
        .Ppd(new Sourced<double>(25.0, Source.VendorSpec, Quest, "the passthrough image is about 18 pixels per degree"))
        .Hands(new Sourced<HandTracking>(HandTracking.Good, Source.Assumed, "docs/godot.md: XR_EXT_hand_tracking", "not run on a Quest"))
        .Controllers(new Sourced<Controllers>(Controllers.Standard, Source.Assumed, "Touch controllers ship with the headset"))
        .EyeTracking(new Sourced<bool>(false, Source.Assumed, "not checked against a source"))
        .SystemGestures(Gestures(SystemGestures.PalmPinchSystemMenu, Source.Assumed, "docs/godot.md", "not run on a Quest"))
        .ViewBudgetHDeg(new Sourced<double>(80.0, Source.Assumed, "our starting value for a headset"))
        .MinTargetDeg(new Sourced<double>(1.5, Source.Assumed, "our starting value for a headset"))
        .PassthroughControl(new Sourced<bool>(true, Source.Assumed, "the Godot OpenXR Vendors plugin (Meta passthrough)"))
        .Gotchas(GodotGotchas)
        .Build();

    /// <summary>An Android XR device the model table does not know. Treated as optical see-through, the most conservative case, unless the runtime reports another display. Its view budget is 40 degrees.</summary>
    public static readonly DeviceProfile GenericAndroidXr = new DeviceProfile.Builder(GenericAndroidXrId)
        .Tier(XrStack.JetpackXr, SupportTier.Expected)
        .Tier(XrStack.OpenXrGodot, SupportTier.Expected)
        .DisplayKind(new Sourced<DisplayKind>(DisplayKind.OpticalSeeThrough, Source.Assumed, "the most conservative display kind"))
        .AdditiveBlack(new Sourced<bool>(true, Source.Assumed, "the most conservative display kind"))
        .SystemPointerOnPanels(new Sourced<bool>(true, Source.Assumed, "the Android XR platform, as on the XREAL Aura"))
        .SystemGestures(Gestures(SystemGestures.PalmPinchLauncher, Source.Assumed, "the Android XR platform, as on the XREAL Aura"))
        .ViewBudgetHDeg(new Sourced<double>(40.0, Source.Assumed, Devices, "about 55/70 of the 50 degrees at the low end of wired XR glasses"))
        .ViewBudgetVDeg(new Sourced<double>(30.0, Source.Assumed, "the most conservative built-in value (XREAL Aura)"))
        .MinTargetDeg(new Sourced<double>(2.0, Source.Assumed, "the most conservative built-in value (XREAL Aura)"))
        .Gotchas(JetpackGotchas)
        .Build();

    /// <summary>An OpenXR device the plugin does not know (its family is <c>Unknown</c>); Pico 4 Ultra maps here for now. The plugin reads the display kind from the OpenXR blend mode at run time and treats the device as optical see-through when it cannot. Its comfort values are the most conservative of the built-in profiles.</summary>
    public static readonly DeviceProfile GenericOpenXr = new DeviceProfile.Builder(GenericOpenXrId)
        .Tier(XrStack.JetpackXr, SupportTier.NotSupported)
        .Tier(XrStack.OpenXrGodot, SupportTier.Expected)
        .DisplayKind(new Sourced<DisplayKind>(DisplayKind.OpticalSeeThrough, Source.Assumed, "when the runtime's blend mode cannot be read"))
        .AdditiveBlack(new Sourced<bool>(true, Source.Assumed, "when the runtime's blend mode cannot be read"))
        .ViewBudgetHDeg(new Sourced<double>(40.0, Source.Assumed, "the most conservative built-in value (GenericAndroidXr)"))
        .ViewBudgetVDeg(new Sourced<double>(30.0, Source.Assumed, "the most conservative built-in value (XREAL Aura)"))
        .MinTargetDeg(new Sourced<double>(2.0, Source.Assumed, "the most conservative built-in value (XREAL Aura)"))
        .Gotchas(GodotGotchas)
        .Build();

    /// <summary>All five, in the order above.</summary>
    public static IReadOnlyList<DeviceProfile> All { get; } = Array.AsReadOnly(new[] { XrealAura, GalaxyXr, MetaQuest3, GenericAndroidXr, GenericOpenXr });

    /// <summary>The built-in profile with this <see cref="DeviceProfile.Id"/>, or null.</summary>
    public static DeviceProfile? ById(string id) => All.FirstOrDefault(p => p.Id == id);
}
