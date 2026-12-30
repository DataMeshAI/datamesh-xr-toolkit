// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Threading.Tasks;
using DataMesh.Xr.Nodes;
using DataMesh.Xr.Spec;
using Godot;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// Device-profile detection in the engine: families map to built-in profiles, the blend mode and a projection's field
/// of view override them as runtime values, an override wins, and headless (no XR) falls back to GenericOpenXr.
/// </summary>
public partial class DeviceProfilesTest : XrTest
{
    private static bool Near(double a, double b) => Math.Abs(a - b) < 1e-2;

    /// <inheritdoc />
    protected override Task Run()
    {
        // Headless: no XR interface.
        XrDetectedDevice headless = XrDeviceProfiles.Detected;
        Check("headless falls back to GenericOpenXr", headless.Profile.Id == BuiltInDeviceProfiles.GenericOpenXrId && headless.MatchedBy == XrDeviceMatch.Fallback, headless);
        Check("current is the detected profile", XrDeviceProfiles.Current == headless.Profile);
        XrDeviceProfiles.Override = BuiltInDeviceProfiles.GalaxyXr;
        Check("override wins", XrDeviceProfiles.Current == BuiltInDeviceProfiles.GalaxyXr);
        XrDeviceProfiles.Override = null;
        Check("back to detection", XrDeviceProfiles.Current.Id == BuiltInDeviceProfiles.GenericOpenXrId);

        // Families.
        XrDetectedDevice quest = XrDeviceProfiles.Resolve(XrDeviceFamily.MetaQuest, "Oculus", "Quest 3", "", null, null);
        Check("Meta Quest -> meta-quest-3", quest.Profile == BuiltInDeviceProfiles.MetaQuest3 && quest.MatchedBy == XrDeviceMatch.Family, quest);
        XrDetectedDevice aura = XrDeviceProfiles.Resolve(XrDeviceFamily.AndroidXr, "Android XR", "XREAL One", "", null, null);
        Check("Android XR with XREAL -> xreal-aura", aura.Profile == BuiltInDeviceProfiles.XrealAura, aura);
        XrDetectedDevice android = XrDeviceProfiles.Resolve(XrDeviceFamily.AndroidXr, "Android XR", "", "", null, null);
        Check("other Android XR -> generic-android-xr", android.Profile == BuiltInDeviceProfiles.GenericAndroidXr, android);
        XrDetectedDevice pico = XrDeviceProfiles.Resolve(XrDeviceFamily.Pico, "Pico", "", "", null, null);
        Check("Pico -> generic-openxr", pico.Profile == BuiltInDeviceProfiles.GenericOpenXr && pico.MatchedBy == XrDeviceMatch.Fallback, pico);

        // The blend mode is a runtime value.
        XrDetectedDevice vr = XrDeviceProfiles.Resolve(XrDeviceFamily.Unknown, "", "", "", XRInterface.EnvironmentBlendModeEnum.Opaque, null);
        Check("opaque -> OpaqueVr, runtime", vr.Profile.Display.Kind.Value == DisplayKind.OpaqueVr && vr.Profile.Display.Kind.Source == Source.MeasuredRuntime
            && vr.MatchedBy == XrDeviceMatch.Runtime && vr.Profile.Id == BuiltInDeviceProfiles.GenericOpenXrId, vr);
        XrDetectedDevice pass = XrDeviceProfiles.Resolve(XrDeviceFamily.Pico, "", "", "", XRInterface.EnvironmentBlendModeEnum.AlphaBlend, null);
        Check("alpha blend -> video passthrough, not additive", pass.Profile.Display.Kind.Value == DisplayKind.VideoPassthrough
            && pass.Profile.Display.AdditiveBlack?.Value == false, pass);
        XrDetectedDevice add = XrDeviceProfiles.Resolve(XrDeviceFamily.MetaQuest, "", "", "", XRInterface.EnvironmentBlendModeEnum.Additive, null);
        Check("additive -> optical see-through, comfort values kept", add.Profile.Display.SeeThrough && add.Profile.Comfort.ViewBudgetHDeg?.Value == 80.0, add);

        // The field of view from projections.
        (double H, double V)? sym = XrDeviceProfiles.FieldOfView(new[] { Projection.CreatePerspective(90f, 1f, 0.05f, 100f, false) });
        Check("symmetric 90 degrees", sym is { } s && Near(s.H, 90) && Near(s.V, 90), sym);
        // Two eyes: each 40 degrees out and 50 degrees in, so 100 degrees over both; 45 up, 55 down.
        float T(double deg) => (float)(Math.Tan(deg * Math.PI / 180) * 0.05);
        float t40 = T(40), t50 = T(50), t45 = T(45), t55 = T(55);
        Projection leftEye = Projection.CreateFrustum(-t40, t50, -t55, t45, 0.05f, 100f);
        Projection rightEye = Projection.CreateFrustum(-t50, t40, -t55, t45, 0.05f, 100f);
        (double H, double V)? both = XrDeviceProfiles.FieldOfView(new[] { leftEye, rightEye });
        Check("asymmetric eyes", both is { } b && Near(b.H, 100) && Near(b.V, 100), both);
        Check("not a perspective -> null", XrDeviceProfiles.FieldOfView(new[] { Projection.CreateOrthogonal(-1f, 1f, -1f, 1f, 0.05f, 100f) }) == null);

        XrDetectedDevice withFov = XrDeviceProfiles.Resolve(XrDeviceFamily.Unknown, "", "", "", null, (96.0, 90.0));
        Check("plausible field of view is a runtime value", withFov.Profile.Display.FovHDeg?.Value == 96.0 && withFov.Profile.Display.FovVDeg?.Source == Source.MeasuredRuntime, withFov);
        XrDetectedDevice badFov = XrDeviceProfiles.Resolve(XrDeviceFamily.Unknown, "", "", "", null, (0.5, 200.0));
        Check("implausible field of view ignored", badFov.Profile.Display.FovHDeg == null && badFov.MatchedBy == XrDeviceMatch.Fallback, badFov);

        // The profiles feed the validator's limits.
        LimitsResult limits = LayoutLimits.Of(RuleProfiles.IndustrialGlasses, quest.Profile);
        Check("limits from a detected profile", limits is LimitsResult.Ok ok && ok.Limits.ViewBudgetHDeg == 60.0, limits);

        // The hand menu profile reads the device profile.
        Check("hand menu profile from a device profile", XrHandMenuProfile.For(BuiltInDeviceProfiles.MetaQuest3) == XrHandMenuProfile.SystemGesture
            && XrHandMenuProfile.For(BuiltInDeviceProfiles.GenericOpenXr) == XrHandMenuProfile.Default);
        return Task.CompletedTask;
    }
}
