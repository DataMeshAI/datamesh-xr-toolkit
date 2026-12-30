// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;

namespace DataMesh.Xr.Spec;

/// <summary>Where a device value comes from. Limits from <see cref="Press"/> or <see cref="Assumed"/> values are flagged in <see cref="LayoutLimits.Unverified"/>.</summary>
public enum Source
{
    /// <summary>Measured on the device by the toolkit's maintainers.</summary>
    Measured,

    /// <summary>Read from the device's runtime while the app runs.</summary>
    MeasuredRuntime,

    /// <summary>From the platform's documentation.</summary>
    PlatformDoc,

    /// <summary>From the vendor's specification.</summary>
    VendorSpec,

    /// <summary>From a press report: not verified.</summary>
    Press,

    /// <summary>A starting point the toolkit chose: not measured.</summary>
    Assumed,
}

/// <summary>A device value with where it comes from.</summary>
/// <typeparam name="T">The value's type.</typeparam>
public sealed class Sourced<T> : IEquatable<Sourced<T>>
{
    /// <summary>A value with its source.</summary>
    /// <param name="value">The value.</param>
    /// <param name="source">Where it comes from.</param>
    /// <param name="reference">A short reference to the evidence (a document, a checklist item); empty when none.</param>
    /// <param name="note">A remark, for example conflicting sources or what was not verified; null when none.</param>
    public Sourced(T value, Source source, string reference = "", string? note = null)
    {
        Value = value;
        Source = source;
        Ref = reference;
        Note = note;
    }

    /// <summary>The value.</summary>
    public T Value { get; }

    /// <summary>Where it comes from.</summary>
    public Source Source { get; }

    /// <summary>A short reference to the evidence (a document, a checklist item); empty when none.</summary>
    public string Ref { get; }

    /// <summary>A remark, for example conflicting sources or what was not verified; null when none.</summary>
    public string? Note { get; }

    /// <summary>True when <see cref="Source"/> is <see cref="Spec.Source.Press"/> or <see cref="Spec.Source.Assumed"/>.</summary>
    public bool Unverified => Source is Source.Press or Source.Assumed;

    /// <inheritdoc/>
    public bool Equals(Sourced<T>? other) =>
        other != null && EqualityComparer<T>.Default.Equals(other.Value, Value) && other.Source == Source && other.Ref == Ref && other.Note == Note;

    /// <inheritdoc/>
    public override bool Equals(object? obj) => obj is Sourced<T> other && Equals(other);

    /// <inheritdoc/>
    public override int GetHashCode() => HashCode.Combine(Value, Source, Ref);

    /// <inheritdoc/>
    public override string ToString() => $"{(Value is double d ? StrictJson.JavaDouble(d) : Value?.ToString())} ({SourceNames.Of(Source)}{(Ref.Length == 0 ? "" : ", " + Ref)})";
}

internal static class SourceNames
{
    private static readonly string[] Names = { "measured", "measured_runtime", "platform_doc", "vendor_spec", "press", "assumed" };

    public static string Of(Source s) => Names[(int)s];
}

/// <summary>How a device shows content over the room.</summary>
public enum DisplayKind
{
    /// <summary>The room is seen through the optics; the display adds light, so black is transparent (additive).</summary>
    OpticalSeeThrough,

    /// <summary>The room is shown from cameras on an opaque display.</summary>
    VideoPassthrough,

    /// <summary>An opaque display with no view of the room.</summary>
    OpaqueVr,
}

/// <summary>A closed range of doubles, <c>Start..EndInclusive</c>, as Kotlin's <c>ClosedFloatingPointRange</c>.</summary>
/// <param name="Start">The lower end.</param>
/// <param name="EndInclusive">The upper end.</param>
public readonly record struct DoubleRange(double Start, double EndInclusive)
{
    /// <summary><c>start..end</c>, for example <c>0.6..2.5</c>.</summary>
    public override string ToString() => StrictJson.JavaDouble(Start) + ".." + StrictJson.JavaDouble(EndInclusive);
}

/// <summary>A display size in pixels.</summary>
/// <param name="WidthPx">The width.</param>
/// <param name="HeightPx">The height.</param>
public readonly record struct PixelSize(int WidthPx, int HeightPx)
{
    /// <summary><c>WIDTHxHEIGHT</c>.</summary>
    public override string ToString() => $"{WidthPx}x{HeightPx}";
}

/// <summary>A device's display. Values without a source are null.</summary>
public sealed class DisplaySpec
{
    internal DisplaySpec(Sourced<DisplayKind> kind, Sourced<double>? fovHDeg, Sourced<double>? fovVDeg, Sourced<double>? fovDiagDeg,
        Sourced<PixelSize>? resolutionPerEye, Sourced<double>? ppd, Sourced<double>? refreshHz, Sourced<bool>? additiveBlack)
    {
        Kind = kind;
        FovHDeg = fovHDeg;
        FovVDeg = fovVDeg;
        FovDiagDeg = fovDiagDeg;
        ResolutionPerEye = resolutionPerEye;
        Ppd = ppd;
        RefreshHz = refreshHz;
        AdditiveBlack = additiveBlack;
    }

    /// <summary>How it shows the room.</summary>
    public Sourced<DisplayKind> Kind { get; }

    /// <summary>The horizontal field of view, degrees.</summary>
    public Sourced<double>? FovHDeg { get; }

    /// <summary>The vertical field of view, degrees.</summary>
    public Sourced<double>? FovVDeg { get; }

    /// <summary>The diagonal field of view, degrees (kept apart from the horizontal and vertical ones).</summary>
    public Sourced<double>? FovDiagDeg { get; }

    /// <summary>The resolution of each eye's display.</summary>
    public Sourced<PixelSize>? ResolutionPerEye { get; }

    /// <summary>Pixels per degree.</summary>
    public Sourced<double>? Ppd { get; }

    /// <summary>The refresh rate, hertz.</summary>
    public Sourced<double>? RefreshHz { get; }

    /// <summary>Whether black is transparent.</summary>
    public Sourced<bool>? AdditiveBlack { get; }

    /// <summary>True when <see cref="Kind"/> is <see cref="DisplayKind.OpticalSeeThrough"/>.</summary>
    public bool SeeThrough => Kind.Value == DisplayKind.OpticalSeeThrough;
}

/// <summary>
/// A device's comfort starting points, in angles: the toolkit's layout budgets, not the field of view. Values without
/// a source are null; <see cref="LayoutLimits.Of"/> then uses the rule profile's value.
/// </summary>
public sealed class ComfortSpec
{
    internal ComfortSpec(Sourced<double>? viewBudgetHDeg, Sourced<double>? viewBudgetVDeg, Sourced<double>? minTargetDeg,
        Sourced<double>? minTargetGapDeg, Sourced<double>? minTextArcmin, Sourced<double>? minStrokeArcmin, Sourced<DoubleRange>? panelDistanceM,
        Sourced<double>? nearReachM, Sourced<double>? fontScale, Sourced<double>? indicatorHalfFovHDeg, Sourced<double>? indicatorHalfFovVDeg)
    {
        ViewBudgetHDeg = viewBudgetHDeg;
        ViewBudgetVDeg = viewBudgetVDeg;
        MinTargetDeg = minTargetDeg;
        MinTargetGapDeg = minTargetGapDeg;
        MinTextArcmin = minTextArcmin;
        MinStrokeArcmin = minStrokeArcmin;
        PanelDistanceM = panelDistanceM;
        NearReachM = nearReachM;
        FontScale = fontScale;
        IndicatorHalfFovHDeg = indicatorHalfFovHDeg;
        IndicatorHalfFovVDeg = indicatorHalfFovVDeg;
    }

    /// <summary>The widest one view may span, degrees.</summary>
    public Sourced<double>? ViewBudgetHDeg { get; }

    /// <summary>The tallest one view may span, degrees.</summary>
    public Sourced<double>? ViewBudgetVDeg { get; }

    /// <summary>The smallest target, degrees.</summary>
    public Sourced<double>? MinTargetDeg { get; }

    /// <summary>The smallest gap between two targets, degrees.</summary>
    public Sourced<double>? MinTargetGapDeg { get; }

    /// <summary>The smallest text (em height), arcminutes.</summary>
    public Sourced<double>? MinTextArcmin { get; }

    /// <summary>The thinnest stroke, arcminutes.</summary>
    public Sourced<double>? MinStrokeArcmin { get; }

    /// <summary>The range of distances for panels, metres.</summary>
    public Sourced<DoubleRange>? PanelDistanceM { get; }

    /// <summary>The farthest comfortable reach, metres.</summary>
    public Sourced<double>? NearReachM { get; }

    /// <summary>The scale applied to text sizes.</summary>
    public Sourced<double>? FontScale { get; }

    /// <summary>The horizontal half angle a directional indicator treats as in view, degrees.</summary>
    public Sourced<double>? IndicatorHalfFovHDeg { get; }

    /// <summary>The vertical half angle a directional indicator treats as in view, degrees.</summary>
    public Sourced<double>? IndicatorHalfFovVDeg { get; }
}

/// <summary>A device's platform behaviour. Values without a source are null.</summary>
public sealed class PlatformSpec
{
    internal PlatformSpec(Sourced<double>? fullSpaceScale, Sourced<bool>? anchors, Sourced<bool>? planes, Sourced<bool>? sceneMeshes,
        Sourced<bool>? passthroughControl, Sourced<bool>? cameraAccess)
    {
        FullSpaceScale = fullSpaceScale;
        Anchors = anchors;
        Planes = planes;
        SceneMeshes = sceneMeshes;
        PassthroughControl = passthroughControl;
        CameraAccess = cameraAccess;
    }

    /// <summary>How much larger the platform draws a panel in Full Space than its nominal size.</summary>
    public Sourced<double>? FullSpaceScale { get; }

    /// <summary>Whether the app can create world anchors.</summary>
    public Sourced<bool>? Anchors { get; }

    /// <summary>Whether the platform tracks planes (floors, tables, walls).</summary>
    public Sourced<bool>? Planes { get; }

    /// <summary>Whether the platform gives a mesh of the room.</summary>
    public Sourced<bool>? SceneMeshes { get; }

    /// <summary>Whether the app can turn passthrough on and off or change it.</summary>
    public Sourced<bool>? PassthroughControl { get; }

    /// <summary>Whether the app can read the camera image.</summary>
    public Sourced<bool>? CameraAccess { get; }
}

/// <summary>How well a device tracks hands, as a <see cref="DeviceProfile"/> states it (<see cref="InputSpec.Hands"/>).</summary>
public enum HandTracking
{
    /// <summary>No hand tracking.</summary>
    None,

    /// <summary>Hands are tracked, but not as a full joint skeleton for both hands (for example pinch or a pointer only).</summary>
    Basic,

    /// <summary>A full joint skeleton for both hands, as ARCore for Jetpack XR or <c>XR_EXT_hand_tracking</c> gives.</summary>
    Good,
}

/// <summary>Whether a device has handheld controllers (<see cref="InputSpec.Controllers"/>).</summary>
public enum Controllers
{
    /// <summary>None.</summary>
    None,

    /// <summary>Available, but not in the box: an app must not assume them.</summary>
    Optional,

    /// <summary>In the box: most users have them.</summary>
    Standard,
}

/// <summary>The IDs used in <see cref="InputSpec.SystemGestures"/>.</summary>
public static class SystemGestures
{
    /// <summary>Android XR: palm towards you, then pinch, opens the system launcher.</summary>
    public const string PalmPinchLauncher = "palm-pinch-launcher";

    /// <summary>Meta Quest: look at the palm, then pinch, opens the system menu.</summary>
    public const string PalmPinchSystemMenu = "palm-pinch-system-menu";
}

/// <summary>Which toolkit implementation can run on a device (<see cref="DeviceProfile.Stack"/>).</summary>
public enum XrStack
{
    /// <summary>The Kotlin libraries, on Jetpack XR (SceneCore, Compose for XR, ARCore for Jetpack XR).</summary>
    JetpackXr,

    /// <summary>The Godot plugin, on OpenXR.</summary>
    OpenXrGodot,
}

/// <summary>How far the toolkit's support for a device goes. Only a run on the device makes it <see cref="Tested"/>.</summary>
public enum SupportTier
{
    /// <summary>The toolkit has run on the device.</summary>
    Tested,

    /// <summary>The platform's documentation says it should run; we have not run it on that device.</summary>
    Expected,

    /// <summary>It does not run there.</summary>
    NotSupported,
}

/// <summary>
/// The input side of a <see cref="DeviceProfile"/>. Every value is <see cref="Sourced{T}"/>; null means nobody has
/// checked it. Set the values with <see cref="DeviceProfile.Builder"/>.
/// </summary>
public sealed class InputSpec
{
    internal InputSpec(Sourced<HandTracking>? hands, Sourced<Controllers>? controllers, Sourced<bool>? eyeTracking, Sourced<bool>? systemPointerOnPanels,
        Sourced<bool>? systemPointerOn3dNeedsInteractable, Sourced<IReadOnlyList<string>>? systemGestures, Sourced<bool>? headsetRegistersAsGamepad,
        Sourced<bool>? touchpad)
    {
        Hands = hands;
        Controllers = controllers;
        EyeTracking = eyeTracking;
        SystemPointerOnPanels = systemPointerOnPanels;
        SystemPointerOn3dNeedsInteractable = systemPointerOn3dNeedsInteractable;
        SystemGestures = systemGestures;
        HeadsetRegistersAsGamepad = headsetRegistersAsGamepad;
        Touchpad = touchpad;
    }

    /// <summary>How well hands are tracked.</summary>
    public Sourced<HandTracking>? Hands { get; }

    /// <summary>Whether there are handheld controllers.</summary>
    public Sourced<Controllers>? Controllers { get; }

    /// <summary>Whether the device tracks the eyes.</summary>
    public Sourced<bool>? EyeTracking { get; }

    /// <summary>Whether the system draws its own cursor on panels and dispatches clicks there.</summary>
    public Sourced<bool>? SystemPointerOnPanels { get; }

    /// <summary>Whether the system's ray hits a 3D model only when it has an interactable component.</summary>
    public Sourced<bool>? SystemPointerOn3dNeedsInteractable { get; }

    /// <summary>The system's own hand gestures that an app's gestures can collide with (<see cref="Spec.SystemGestures"/> IDs).</summary>
    public Sourced<IReadOnlyList<string>>? SystemGestures { get; }

    /// <summary>Whether the headset or glasses report themselves as a game controller.</summary>
    public Sourced<bool>? HeadsetRegistersAsGamepad { get; }

    /// <summary>Whether the device has a touchpad.</summary>
    public Sourced<bool>? Touchpad { get; }
}

/// <summary>
/// What the toolkit knows about one device: plain data, every value with its source. <see cref="LayoutLimits.Of"/>
/// intersects it with a <see cref="RuleProfile"/>. Build one with <see cref="Builder"/>; a profile is immutable.
/// </summary>
public sealed class DeviceProfile
{
    private readonly IReadOnlyDictionary<XrStack, SupportTier> tiers;

    private DeviceProfile(string id, DisplaySpec display, ComfortSpec comfort, PlatformSpec platform, InputSpec input, IReadOnlyList<string> gotchas,
        IReadOnlyDictionary<XrStack, SupportTier> tiers)
    {
        Id = id;
        Display = display;
        Comfort = comfort;
        Platform = platform;
        Input = input;
        Gotchas = gotchas;
        this.tiers = tiers;
    }

    /// <summary>The profile's ID, for example <c>generic-openxr</c>.</summary>
    public string Id { get; }

    /// <summary>The display.</summary>
    public DisplaySpec Display { get; }

    /// <summary>The comfort starting points.</summary>
    public ComfortSpec Comfort { get; }

    /// <summary>The platform behaviour.</summary>
    public PlatformSpec Platform { get; }

    /// <summary>The input: hands, controllers, the system's pointer and gestures.</summary>
    public InputSpec Input { get; }

    /// <summary>Anchors of the headings in docs/android-xr-gotchas.md that apply to the device, in order.</summary>
    public IReadOnlyList<string> Gotchas { get; }

    /// <summary>The stacks the toolkit supports on the device: those whose <see cref="Tier"/> is not <see cref="SupportTier.NotSupported"/>.</summary>
    public IReadOnlyList<XrStack> Stack => Enum.GetValues<XrStack>().Where(s => Tier(s) != SupportTier.NotSupported).ToArray();

    /// <summary>How far the toolkit's support goes with <paramref name="stack"/> on this device; <see cref="SupportTier.NotSupported"/> when not stated.</summary>
    public SupportTier Tier(XrStack stack) => tiers.TryGetValue(stack, out SupportTier t) ? t : SupportTier.NotSupported;

    /// <summary>
    /// The names of the values (for example <c>comfort.viewBudgetHDeg</c>) whose source is <see cref="Source.Press"/>
    /// or <see cref="Source.Assumed"/>, in field order: what a diagnostics readout should flag as not measured.
    /// </summary>
    public IReadOnlyList<string> UnverifiedValues() => SourcedValues().Where(v => v.Source is Source.Press or Source.Assumed).Select(v => v.Name).ToArray();

    /// <summary>Every value that has a source, with its name (for example <c>display.kind</c>), in field order.</summary>
    internal IEnumerable<(string Name, object? Value, Source Source, string Ref, string? Note)> SourcedValues()
    {
        var all = new (string, object?)[]
        {
            ("display.kind", Display.Kind), ("display.fovHDeg", Display.FovHDeg), ("display.fovVDeg", Display.FovVDeg),
            ("display.fovDiagDeg", Display.FovDiagDeg), ("display.resolutionPerEye", Display.ResolutionPerEye),
            ("display.ppd", Display.Ppd), ("display.refreshHz", Display.RefreshHz), ("display.additiveBlack", Display.AdditiveBlack),
            ("comfort.viewBudgetHDeg", Comfort.ViewBudgetHDeg), ("comfort.viewBudgetVDeg", Comfort.ViewBudgetVDeg),
            ("comfort.minTargetDeg", Comfort.MinTargetDeg), ("comfort.minTargetGapDeg", Comfort.MinTargetGapDeg),
            ("comfort.minTextArcmin", Comfort.MinTextArcmin), ("comfort.minStrokeArcmin", Comfort.MinStrokeArcmin),
            ("comfort.panelDistanceM", Comfort.PanelDistanceM), ("comfort.nearReachM", Comfort.NearReachM),
            ("comfort.fontScale", Comfort.FontScale), ("comfort.indicatorHalfFovHDeg", Comfort.IndicatorHalfFovHDeg),
            ("comfort.indicatorHalfFovVDeg", Comfort.IndicatorHalfFovVDeg),
            ("platform.fullSpaceScale", Platform.FullSpaceScale), ("platform.anchors", Platform.Anchors),
            ("platform.planes", Platform.Planes), ("platform.sceneMeshes", Platform.SceneMeshes),
            ("platform.passthroughControl", Platform.PassthroughControl), ("platform.cameraAccess", Platform.CameraAccess),
            ("input.hands", Input.Hands), ("input.controllers", Input.Controllers), ("input.eyeTracking", Input.EyeTracking),
            ("input.systemPointerOnPanels", Input.SystemPointerOnPanels),
            ("input.systemPointerOn3dNeedsInteractable", Input.SystemPointerOn3dNeedsInteractable),
            ("input.systemGestures", Input.SystemGestures),
            ("input.headsetRegistersAsGamepad", Input.HeadsetRegistersAsGamepad), ("input.touchpad", Input.Touchpad),
        };
        foreach ((string name, object? v) in all)
        {
            switch (v)
            {
                case Sourced<DisplayKind> x: yield return (name, x.Value, x.Source, x.Ref, x.Note); break;
                case Sourced<double> x: yield return (name, x.Value, x.Source, x.Ref, x.Note); break;
                case Sourced<bool> x: yield return (name, x.Value, x.Source, x.Ref, x.Note); break;
                case Sourced<PixelSize> x: yield return (name, x.Value, x.Source, x.Ref, x.Note); break;
                case Sourced<DoubleRange> x: yield return (name, x.Value, x.Source, x.Ref, x.Note); break;
                case Sourced<HandTracking> x: yield return (name, x.Value, x.Source, x.Ref, x.Note); break;
                case Sourced<Spec.Controllers> x: yield return (name, x.Value, x.Source, x.Ref, x.Note); break;
                case Sourced<IReadOnlyList<string>> x: yield return (name, x.Value, x.Source, x.Ref, x.Note); break;
            }
        }
    }

    /// <summary>A builder holding every value of this profile, to derive another (for example with values read at run time).</summary>
    public Builder ToBuilder()
    {
        var b = new Builder(Id);
        b.DisplayKind(Display.Kind).FovHDeg(Display.FovHDeg).FovVDeg(Display.FovVDeg).FovDiagDeg(Display.FovDiagDeg)
            .ResolutionPerEye(Display.ResolutionPerEye).Ppd(Display.Ppd).RefreshHz(Display.RefreshHz).AdditiveBlack(Display.AdditiveBlack);
        b.ViewBudgetHDeg(Comfort.ViewBudgetHDeg).ViewBudgetVDeg(Comfort.ViewBudgetVDeg).MinTargetDeg(Comfort.MinTargetDeg)
            .MinTargetGapDeg(Comfort.MinTargetGapDeg).MinTextArcmin(Comfort.MinTextArcmin).MinStrokeArcmin(Comfort.MinStrokeArcmin)
            .PanelDistanceM(Comfort.PanelDistanceM).NearReachM(Comfort.NearReachM).FontScale(Comfort.FontScale)
            .IndicatorHalfFovHDeg(Comfort.IndicatorHalfFovHDeg).IndicatorHalfFovVDeg(Comfort.IndicatorHalfFovVDeg);
        b.FullSpaceScale(Platform.FullSpaceScale).Anchors(Platform.Anchors).Planes(Platform.Planes).SceneMeshes(Platform.SceneMeshes)
            .PassthroughControl(Platform.PassthroughControl).CameraAccess(Platform.CameraAccess);
        b.Hands(Input.Hands).Controllers(Input.Controllers).EyeTracking(Input.EyeTracking).SystemPointerOnPanels(Input.SystemPointerOnPanels)
            .SystemPointerOn3dNeedsInteractable(Input.SystemPointerOn3dNeedsInteractable).SystemGestures(Input.SystemGestures)
            .HeadsetRegistersAsGamepad(Input.HeadsetRegistersAsGamepad).Touchpad(Input.Touchpad);
        b.Gotchas(Gotchas);
        foreach (KeyValuePair<XrStack, SupportTier> t in tiers) b.Tier(t.Key, t.Value);
        return b;
    }

    /// <inheritdoc/>
    public override string ToString() => $"DeviceProfile({Id})";

    /// <summary>
    /// Builds a <see cref="DeviceProfile"/>. Every value is optional; the display kind defaults to
    /// <see cref="DisplayKind.OpticalSeeThrough"/> (<see cref="Source.Assumed"/>), the most conservative.
    /// </summary>
    public sealed class Builder
    {
        private Sourced<Spec.DisplayKind> kind = new(Spec.DisplayKind.OpticalSeeThrough, Source.Assumed);
        private Sourced<double>? fovHDeg, fovVDeg, fovDiagDeg, ppd, refreshHz;
        private Sourced<PixelSize>? resolutionPerEye;
        private Sourced<bool>? additiveBlack;
        private Sourced<double>? viewBudgetHDeg, viewBudgetVDeg, minTargetDeg, minTargetGapDeg, minTextArcmin, minStrokeArcmin;
        private Sourced<DoubleRange>? panelDistanceM;
        private Sourced<double>? nearReachM, fontScale, indicatorHalfFovHDeg, indicatorHalfFovVDeg, fullSpaceScale;
        private Sourced<bool>? anchors, planes, sceneMeshes, passthroughControl, cameraAccess;
        private Sourced<HandTracking>? hands;
        private Sourced<Spec.Controllers>? controllers;
        private Sourced<bool>? eyeTracking, systemPointerOnPanels, systemPointerOn3dNeedsInteractable, headsetRegistersAsGamepad, touchpad;
        private Sourced<IReadOnlyList<string>>? systemGestures;
        private IReadOnlyList<string> gotchas = Array.Empty<string>();
        private readonly OrderedDictionary<XrStack, SupportTier> tiers = new();

        /// <summary>A builder for the profile <paramref name="id"/>.</summary>
        /// <param name="id">The profile's ID; not blank.</param>
        public Builder(string id)
        {
            if (string.IsNullOrWhiteSpace(id)) throw new ArgumentException("a device profile needs an ID");
            Id = id;
        }

        /// <summary>The profile's ID.</summary>
        public string Id { get; }

        /// <summary>Sets <see cref="DisplaySpec.Kind"/>.</summary>
        public Builder DisplayKind(Sourced<Spec.DisplayKind> v)
        {
            kind = v;
            return this;
        }

        /// <summary>Sets <see cref="DisplaySpec.FovHDeg"/>.</summary>
        public Builder FovHDeg(Sourced<double>? v) => Set(ref fovHDeg, Positive(v, "fovHDeg"));

        /// <summary>Sets <see cref="DisplaySpec.FovVDeg"/>.</summary>
        public Builder FovVDeg(Sourced<double>? v) => Set(ref fovVDeg, Positive(v, "fovVDeg"));

        /// <summary>Sets <see cref="DisplaySpec.FovDiagDeg"/>.</summary>
        public Builder FovDiagDeg(Sourced<double>? v) => Set(ref fovDiagDeg, Positive(v, "fovDiagDeg"));

        /// <summary>Sets <see cref="DisplaySpec.ResolutionPerEye"/>.</summary>
        public Builder ResolutionPerEye(Sourced<PixelSize>? v)
        {
            resolutionPerEye = v;
            return this;
        }

        /// <summary>Sets <see cref="DisplaySpec.Ppd"/>.</summary>
        public Builder Ppd(Sourced<double>? v) => Set(ref ppd, Positive(v, "ppd"));

        /// <summary>Sets <see cref="DisplaySpec.RefreshHz"/>.</summary>
        public Builder RefreshHz(Sourced<double>? v) => Set(ref refreshHz, Positive(v, "refreshHz"));

        /// <summary>Sets <see cref="DisplaySpec.AdditiveBlack"/>.</summary>
        public Builder AdditiveBlack(Sourced<bool>? v)
        {
            additiveBlack = v;
            return this;
        }

        /// <summary>Sets <see cref="ComfortSpec.ViewBudgetHDeg"/>.</summary>
        public Builder ViewBudgetHDeg(Sourced<double>? v) => Set(ref viewBudgetHDeg, Positive(v, "viewBudgetHDeg"));

        /// <summary>Sets <see cref="ComfortSpec.ViewBudgetVDeg"/>.</summary>
        public Builder ViewBudgetVDeg(Sourced<double>? v) => Set(ref viewBudgetVDeg, Positive(v, "viewBudgetVDeg"));

        /// <summary>Sets <see cref="ComfortSpec.MinTargetDeg"/>.</summary>
        public Builder MinTargetDeg(Sourced<double>? v) => Set(ref minTargetDeg, Positive(v, "minTargetDeg"));

        /// <summary>Sets <see cref="ComfortSpec.MinTargetGapDeg"/>.</summary>
        public Builder MinTargetGapDeg(Sourced<double>? v) => Set(ref minTargetGapDeg, NotNegative(v, "minTargetGapDeg"));

        /// <summary>Sets <see cref="ComfortSpec.MinTextArcmin"/>.</summary>
        public Builder MinTextArcmin(Sourced<double>? v) => Set(ref minTextArcmin, Positive(v, "minTextArcmin"));

        /// <summary>Sets <see cref="ComfortSpec.MinStrokeArcmin"/>.</summary>
        public Builder MinStrokeArcmin(Sourced<double>? v) => Set(ref minStrokeArcmin, Positive(v, "minStrokeArcmin"));

        /// <summary>Sets <see cref="ComfortSpec.PanelDistanceM"/>.</summary>
        public Builder PanelDistanceM(Sourced<DoubleRange>? v)
        {
            if (v != null && !(v.Value.Start > 0.0 && v.Value.Start <= v.Value.EndInclusive))
                throw new ArgumentException("panelDistanceM: not a positive range");
            panelDistanceM = v;
            return this;
        }

        /// <summary>Sets <see cref="ComfortSpec.NearReachM"/>.</summary>
        public Builder NearReachM(Sourced<double>? v) => Set(ref nearReachM, Positive(v, "nearReachM"));

        /// <summary>Sets <see cref="ComfortSpec.FontScale"/>.</summary>
        public Builder FontScale(Sourced<double>? v) => Set(ref fontScale, Positive(v, "fontScale"));

        /// <summary>Sets <see cref="ComfortSpec.IndicatorHalfFovHDeg"/>.</summary>
        public Builder IndicatorHalfFovHDeg(Sourced<double>? v) => Set(ref indicatorHalfFovHDeg, Positive(v, "indicatorHalfFovHDeg"));

        /// <summary>Sets <see cref="ComfortSpec.IndicatorHalfFovVDeg"/>.</summary>
        public Builder IndicatorHalfFovVDeg(Sourced<double>? v) => Set(ref indicatorHalfFovVDeg, Positive(v, "indicatorHalfFovVDeg"));

        /// <summary>Sets <see cref="PlatformSpec.FullSpaceScale"/>.</summary>
        public Builder FullSpaceScale(Sourced<double>? v) => Set(ref fullSpaceScale, Positive(v, "fullSpaceScale"));

        /// <summary>Sets <see cref="PlatformSpec.Anchors"/>.</summary>
        public Builder Anchors(Sourced<bool>? v) => SetB(ref anchors, v);

        /// <summary>Sets <see cref="PlatformSpec.Planes"/>.</summary>
        public Builder Planes(Sourced<bool>? v) => SetB(ref planes, v);

        /// <summary>Sets <see cref="PlatformSpec.SceneMeshes"/>.</summary>
        public Builder SceneMeshes(Sourced<bool>? v) => SetB(ref sceneMeshes, v);

        /// <summary>Sets <see cref="PlatformSpec.PassthroughControl"/>.</summary>
        public Builder PassthroughControl(Sourced<bool>? v) => SetB(ref passthroughControl, v);

        /// <summary>Sets <see cref="PlatformSpec.CameraAccess"/>.</summary>
        public Builder CameraAccess(Sourced<bool>? v) => SetB(ref cameraAccess, v);

        /// <summary>Sets <see cref="InputSpec.Hands"/>.</summary>
        public Builder Hands(Sourced<HandTracking>? v)
        {
            hands = v;
            return this;
        }

        /// <summary>Sets <see cref="InputSpec.Controllers"/>.</summary>
        public Builder Controllers(Sourced<Spec.Controllers>? v)
        {
            controllers = v;
            return this;
        }

        /// <summary>Sets <see cref="InputSpec.EyeTracking"/>.</summary>
        public Builder EyeTracking(Sourced<bool>? v) => SetB(ref eyeTracking, v);

        /// <summary>Sets <see cref="InputSpec.SystemPointerOnPanels"/>.</summary>
        public Builder SystemPointerOnPanels(Sourced<bool>? v) => SetB(ref systemPointerOnPanels, v);

        /// <summary>Sets <see cref="InputSpec.SystemPointerOn3dNeedsInteractable"/>.</summary>
        public Builder SystemPointerOn3dNeedsInteractable(Sourced<bool>? v) => SetB(ref systemPointerOn3dNeedsInteractable, v);

        /// <summary>Sets <see cref="InputSpec.SystemGestures"/> (copied).</summary>
        public Builder SystemGestures(Sourced<IReadOnlyList<string>>? v)
        {
            systemGestures = v == null ? null : new Sourced<IReadOnlyList<string>>(Array.AsReadOnly(v.Value.ToArray()), v.Source, v.Ref, v.Note);
            return this;
        }

        /// <summary>Sets <see cref="InputSpec.HeadsetRegistersAsGamepad"/>.</summary>
        public Builder HeadsetRegistersAsGamepad(Sourced<bool>? v) => SetB(ref headsetRegistersAsGamepad, v);

        /// <summary>Sets <see cref="InputSpec.Touchpad"/>.</summary>
        public Builder Touchpad(Sourced<bool>? v) => SetB(ref touchpad, v);

        /// <summary>Sets <see cref="DeviceProfile.Gotchas"/> (copied).</summary>
        public Builder Gotchas(IEnumerable<string> v)
        {
            gotchas = Array.AsReadOnly(v.ToArray());
            return this;
        }

        /// <summary>Sets the support tier for <paramref name="stack"/> (<see cref="DeviceProfile.Tier"/>).</summary>
        public Builder Tier(XrStack stack, SupportTier tier)
        {
            tiers[stack] = tier;
            return this;
        }

        /// <summary>The profile.</summary>
        public DeviceProfile Build() => new(
            Id,
            new DisplaySpec(kind, fovHDeg, fovVDeg, fovDiagDeg, resolutionPerEye, ppd, refreshHz, additiveBlack),
            new ComfortSpec(viewBudgetHDeg, viewBudgetVDeg, minTargetDeg, minTargetGapDeg, minTextArcmin, minStrokeArcmin,
                panelDistanceM, nearReachM, fontScale, indicatorHalfFovHDeg, indicatorHalfFovVDeg),
            new PlatformSpec(fullSpaceScale, anchors, planes, sceneMeshes, passthroughControl, cameraAccess),
            new InputSpec(hands, controllers, eyeTracking, systemPointerOnPanels, systemPointerOn3dNeedsInteractable, systemGestures,
                headsetRegistersAsGamepad, touchpad),
            gotchas,
            new Dictionary<XrStack, SupportTier>(tiers));

        private Builder SetB(ref Sourced<bool>? field, Sourced<bool>? v)
        {
            field = v;
            return this;
        }

        private Builder Set(ref Sourced<double>? field, Sourced<double>? v)
        {
            field = v;
            return this;
        }

        private static Sourced<double>? Positive(Sourced<double>? v, string name)
        {
            if (v != null && !(v.Value > 0.0 && double.IsFinite(v.Value))) throw new ArgumentException($"{name}: not a positive number");
            return v;
        }

        private static Sourced<double>? NotNegative(Sourced<double>? v, string name)
        {
            if (v != null && !(v.Value >= 0.0 && double.IsFinite(v.Value))) throw new ArgumentException($"{name}: negative or not finite");
            return v;
        }
    }
}
