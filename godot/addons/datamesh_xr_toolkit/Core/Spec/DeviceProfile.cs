// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;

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
    internal PlatformSpec(Sourced<double>? fullSpaceScale) => FullSpaceScale = fullSpaceScale;

    /// <summary>How much larger the platform draws a panel in Full Space than its nominal size.</summary>
    public Sourced<double>? FullSpaceScale { get; }
}

/// <summary>
/// What the toolkit knows about one device: plain data, every value with its source. <see cref="LayoutLimits.Of"/>
/// intersects it with a <see cref="RuleProfile"/>. Build one with <see cref="Builder"/>; a profile is immutable.
/// </summary>
public sealed class DeviceProfile
{
    private DeviceProfile(string id, DisplaySpec display, ComfortSpec comfort, PlatformSpec platform)
    {
        Id = id;
        Display = display;
        Comfort = comfort;
        Platform = platform;
    }

    /// <summary>The profile's ID, for example <c>generic-openxr</c>.</summary>
    public string Id { get; }

    /// <summary>The display.</summary>
    public DisplaySpec Display { get; }

    /// <summary>The comfort starting points.</summary>
    public ComfortSpec Comfort { get; }

    /// <summary>The platform behaviour.</summary>
    public PlatformSpec Platform { get; }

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

        /// <summary>The profile.</summary>
        public DeviceProfile Build() => new(
            Id,
            new DisplaySpec(kind, fovHDeg, fovVDeg, fovDiagDeg, resolutionPerEye, ppd, refreshHz, additiveBlack),
            new ComfortSpec(viewBudgetHDeg, viewBudgetVDeg, minTargetDeg, minTargetGapDeg, minTextArcmin, minStrokeArcmin,
                panelDistanceM, nearReachM, fontScale, indicatorHalfFovHDeg, indicatorHalfFovVDeg),
            new PlatformSpec(fullSpaceScale));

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
