// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Text;

namespace DataMesh.Xr.Spec;

/// <summary>
/// The effective layout limits: a <see cref="RuleProfile"/> intersected with a <see cref="DeviceProfile"/>
/// (docs/spec/validation.md, "Intersecting profiles"). The validator, the renderer's slots and placement all read
/// these. Get them from <see cref="Of"/>.
/// </summary>
/// <remarks>
/// Upper limits take the smaller value, lower limits the larger, ranges intersect, and a switch is on only when the
/// rule profile allows it and the device can do it. A value the device does not give comes from the rule profile.
/// Angles are degrees unless the name says arcminutes; distances are metres.
/// </remarks>
public sealed class LayoutLimits
{
    private LayoutLimits(RuleProfile rule, DeviceProfile? device, double viewBudgetHDeg, double viewBudgetVDeg, int maxCards,
        double minTargetDeg, double minTargetGapDeg, double minTextArcmin, double minStrokeArcmin, DoubleRange panelDistanceM,
        double nearReachM, bool allowFullscreen, bool allowOpaque, bool allowWorld, DisplayKind? displayKind, double fontScale,
        double fullSpaceScale, double? indicatorHalfFovHDeg, double? indicatorHalfFovVDeg, bool? additiveBlack, DoubleRange belowBandDeg,
        IReadOnlyList<string> unverified)
    {
        BelowBandDeg = belowBandDeg;
        Rule = rule;
        Device = device;
        ViewBudgetHDeg = viewBudgetHDeg;
        ViewBudgetVDeg = viewBudgetVDeg;
        MaxCards = maxCards;
        MinTargetDeg = minTargetDeg;
        MinTargetGapDeg = minTargetGapDeg;
        MinTextArcmin = minTextArcmin;
        MinStrokeArcmin = minStrokeArcmin;
        PanelDistanceM = panelDistanceM;
        NearReachM = nearReachM;
        AllowFullscreen = allowFullscreen;
        AllowOpaque = allowOpaque;
        AllowWorld = allowWorld;
        DisplayKind = displayKind;
        FontScale = fontScale;
        FullSpaceScale = fullSpaceScale;
        IndicatorHalfFovHDeg = indicatorHalfFovHDeg;
        IndicatorHalfFovVDeg = indicatorHalfFovVDeg;
        AdditiveBlack = additiveBlack;
        Unverified = unverified;
    }

    /// <summary>The rule profile.</summary>
    public RuleProfile Rule { get; }

    /// <summary>The device profile, or null for the rule profile alone (in CI and tools).</summary>
    public DeviceProfile? Device { get; }

    /// <summary>The widest one view may span.</summary>
    public double ViewBudgetHDeg { get; }

    /// <summary>The tallest one view may span.</summary>
    public double ViewBudgetVDeg { get; }

    /// <summary>The most cards one view may show.</summary>
    public int MaxCards { get; }

    /// <summary>The smallest target.</summary>
    public double MinTargetDeg { get; }

    /// <summary>The smallest gap between two targets.</summary>
    public double MinTargetGapDeg { get; }

    /// <summary>The smallest text, em height.</summary>
    public double MinTextArcmin { get; }

    /// <summary>The thinnest stroke.</summary>
    public double MinStrokeArcmin { get; }

    /// <summary>The distances panels may be at.</summary>
    public DoubleRange PanelDistanceM { get; }

    /// <summary>The farthest comfortable reach.</summary>
    public double NearReachM { get; }

    /// <summary>Whether full-view panels are allowed: never on an optical see-through display.</summary>
    public bool AllowFullscreen { get; }

    /// <summary>Whether opaque backgrounds are allowed: never on an optical see-through display.</summary>
    public bool AllowOpaque { get; }

    /// <summary>Whether the <c>world</c> slot is allowed.</summary>
    public bool AllowWorld { get; }

    /// <summary>The device's display kind, or null without a device.</summary>
    public DisplayKind? DisplayKind { get; }

    /// <summary>The device's text scale, 1 without one.</summary>
    public double FontScale { get; }

    /// <summary>
    /// How much larger the platform draws a panel in Full Space, 1 when unknown. The estimator works at the nominal
    /// size; a renderer in Full Space draws panels smaller by this factor.
    /// </summary>
    public double FullSpaceScale { get; }

    /// <summary>The device's horizontal indicator half angle, or null.</summary>
    public double? IndicatorHalfFovHDeg { get; }

    /// <summary>The device's vertical indicator half angle, or null.</summary>
    public double? IndicatorHalfFovVDeg { get; }

    /// <summary>Whether black is transparent on the device, or null when unknown.</summary>
    public bool? AdditiveBlack { get; }

    /// <summary>
    /// The names of the limits whose value comes from a device value with a <see cref="Source.Press"/> or
    /// <see cref="Source.Assumed"/> source, in a fixed order: they are starting points, not measurements.
    /// </summary>
    public IReadOnlyList<string> Unverified { get; }

    /// <summary>The rule profile's keep-out radius around the centre of view.</summary>
    public double CentralKeepOutDeg => Rule.CentralKeepOutDeg;

    /// <summary>
    /// The band of the <c>below</c> and <c>dock</c> slots, degrees below the centre of view: the rule profile's band, with
    /// its lower edge kept <see cref="FovEdgeMarginDeg"/> inside the bottom of the device's vertical field of view when the
    /// device gives one.
    /// </summary>
    public DoubleRange BelowBandDeg { get; }

    /// <summary>How far inside the bottom edge of the device's vertical field of view the <c>below</c> band must end, degrees.</summary>
    public const double FovEdgeMarginDeg = 1.0;

    /// <summary>The rule profile's default slot.</summary>
    public XrUiSlot DefaultSlot => Rule.DefaultSlot;

    /// <summary>The rule profile's least confirmation for consequential actions.</summary>
    public XrUiConfirm ConsequentialConfirm => Rule.ConsequentialConfirm;

    /// <summary>True when the display is optical see-through.</summary>
    public bool SeeThrough => DisplayKind == Spec.DisplayKind.OpticalSeeThrough;

    /// <summary>The rule profile's level of <paramref name="rule"/> (an <see cref="XrUiRules"/> ID).</summary>
    public RuleLevel LevelOf(string rule) => Rule.LevelOf(rule);

    /// <summary>
    /// The confirmation the renderer uses for an action <paramref name="registered"/> at one level and
    /// <paramref name="described"/> (null when the description does not say): the strongest of the two, raised to
    /// <see cref="ConsequentialConfirm"/> when the action is consequential (registered as anything but
    /// <see cref="XrUiConfirm.None"/>).
    /// </summary>
    public XrUiConfirm ConfirmationFor(XrUiConfirm registered, XrUiConfirm? described)
    {
        XrUiConfirm c = described != null && described.Value > registered ? described.Value : registered;
        if (registered != XrUiConfirm.None && ConsequentialConfirm > c) c = ConsequentialConfirm;
        return c;
    }

    private static readonly string[] KindNames = { "OPTICAL_SEE_THROUGH", "VIDEO_PASSTHROUGH", "OPAQUE_VR" };

    private static string J(double d) => StrictJson.JavaDouble(d);

    private static string J(double? d) => d == null ? "null" : J(d.Value);

    private static string J(bool b) => b ? "true" : "false";

    /// <summary>A canonical text of every value, for hashes and logs: the Kotlin text, number for number.</summary>
    internal string Canonical()
    {
        var b = new StringBuilder();
        b.Append(Rule.ToJson()).Append('|').Append(Device?.Id ?? "-");
        b.Append('|').Append(J(ViewBudgetHDeg)).Append(',').Append(J(ViewBudgetVDeg)).Append(',').Append(MaxCards);
        b.Append('|').Append(J(MinTargetDeg)).Append(',').Append(J(MinTargetGapDeg)).Append(',').Append(J(MinTextArcmin)).Append(',').Append(J(MinStrokeArcmin));
        b.Append('|').Append(J(PanelDistanceM.Start)).Append(',').Append(J(PanelDistanceM.EndInclusive)).Append(',').Append(J(NearReachM));
        b.Append('|').Append(J(AllowFullscreen)).Append(',').Append(J(AllowOpaque)).Append(',').Append(J(AllowWorld));
        b.Append('|').Append(DisplayKind == null ? "null" : KindNames[(int)DisplayKind.Value]).Append(',').Append(J(FontScale)).Append(',').Append(J(FullSpaceScale));
        b.Append(',').Append(J(IndicatorHalfFovHDeg)).Append(',').Append(J(IndicatorHalfFovVDeg)).Append(',')
            .Append(AdditiveBlack == null ? "null" : J(AdditiveBlack.Value));
        b.Append('|').Append(J(BelowBandDeg.Start)).Append(',').Append(J(BelowBandDeg.EndInclusive));
        return b.ToString();
    }

    /// <inheritdoc/>
    public override string ToString() => $"LayoutLimits({Rule.Name} x {Device?.Id ?? "no device"})";

    /// <summary>
    /// Intersects <paramref name="rule"/> with <paramref name="device"/> (null: the rule profile alone). The result is
    /// <see cref="LimitsResult.Incompatible"/> when the intersection is empty: the panel distance ranges do not
    /// overlap, or the view budget is smaller than the smallest view (a card with one line of text and one button, by
    /// the layout estimate). A host then refuses every generated view and shows its own static fallback, or voice only.
    /// </summary>
    /// <remarks>
    /// A switch the device cannot honour is a downgrade, not an empty set: on an optical see-through display full-view
    /// panels and opaque backgrounds are off, with a note, and views that need them fail <c>V-LAYOUT-003</c>.
    /// When the device gives a vertical field of view, the <c>below</c> band ends at most <see cref="FovEdgeMarginDeg"/>
    /// above the bottom of it, with a note; if what is left below the band's top (or the central keep-out, whichever is
    /// lower) is shorter than the smallest view, the result is <see cref="LimitsResult.Incompatible"/>.
    /// </remarks>
    public static LimitsResult Of(RuleProfile rule, DeviceProfile? device)
    {
        ComfortSpec? c = device?.Comfort;
        var unverified = new List<string>();
        var notes = new List<string>();
        var reasons = new List<string>();

        double Upper(string name, double r, Sourced<double>? d)
        {
            if (d == null || d.Value >= r) return r;
            if (d.Unverified) unverified.Add(name);
            return d.Value;
        }

        double Lower(string name, double r, Sourced<double>? d)
        {
            if (d == null || d.Value <= r) return r;
            if (d.Unverified) unverified.Add(name);
            return d.Value;
        }

        double h = Upper("viewBudgetHDeg", rule.ViewBudgetHDeg, c?.ViewBudgetHDeg);
        double v = Upper("viewBudgetVDeg", rule.ViewBudgetVDeg, c?.ViewBudgetVDeg);
        double target = Lower("minTargetDeg", rule.MinTargetDeg, c?.MinTargetDeg);
        double gap = Lower("minTargetGapDeg", rule.MinTargetGapDeg, c?.MinTargetGapDeg);
        double text = Lower("minTextArcmin", rule.MinTextArcmin, c?.MinTextArcmin);
        double stroke = Lower("minStrokeArcmin", rule.MinStrokeArcmin, c?.MinStrokeArcmin);
        double reach = Upper("nearReachM", rule.NearReachM, c?.NearReachM);
        Sourced<DoubleRange>? dr = c?.PanelDistanceM;
        double lo = Math.Max(rule.PanelDistanceM.Start, dr?.Value.Start ?? 0.0);
        double hi = Math.Min(rule.PanelDistanceM.EndInclusive, dr?.Value.EndInclusive ?? double.MaxValue);
        if (dr != null && dr.Unverified && (dr.Value.Start > rule.PanelDistanceM.Start || dr.Value.EndInclusive < rule.PanelDistanceM.EndInclusive))
            unverified.Add("panelDistanceM");
        if (lo > hi)
        {
            reasons.Add($"panelDistanceM: the rule profile's {J(rule.PanelDistanceM.Start)}..{J(rule.PanelDistanceM.EndInclusive)} m " +
                $"and the device's {J(dr!.Value.Start)}..{J(dr.Value.EndInclusive)} m do not overlap");
        }

        DisplayKind? kind = device?.Display.Kind.Value;
        bool seeThrough = kind == Spec.DisplayKind.OpticalSeeThrough;
        if (rule.AllowFullscreen && seeThrough) notes.Add($"fullscreen not possible on optical see-through: full-view panels are off ({device!.Id})");
        if (rule.AllowOpaque && seeThrough) notes.Add($"opaque backgrounds not possible on optical see-through: they are off ({device!.Id})");

        double fontScale = c?.FontScale?.Value ?? 1.0;
        (double sw, double sh) = XrUiMetrics.SmallestViewDeg(fontScale);
        if (sw > h) reasons.Add($"viewBudgetHDeg: {J(h)} degrees is narrower than the smallest view ({XrUiMetrics.Fmt(sw)} degrees)");
        if (sh > v) reasons.Add($"viewBudgetVDeg: {J(v)} degrees is shorter than the smallest view ({XrUiMetrics.Fmt(sh)} degrees)");
        DoubleRange band = rule.BelowBandDeg;
        Sourced<double>? fovV = device?.Display.FovVDeg;
        if (fovV != null)
        {
            double bottom = fovV.Value / 2 - FovEdgeMarginDeg;
            if (bottom < band.EndInclusive)
            {
                double top = Math.Max(band.Start, rule.CentralKeepOutDeg);
                if (bottom - top < sh)
                {
                    reasons.Add($"belowBandDeg: the device's {XrUiMetrics.Fmt(fovV.Value)} degree vertical field of view ends " +
                        $"{XrUiMetrics.Fmt(fovV.Value / 2)} degrees below the centre, which leaves {XrUiMetrics.Fmt(Math.Max(0.0, bottom - top))} " +
                        $"degrees of the \"below\" band, less than the smallest view ({XrUiMetrics.Fmt(sh)} degrees)");
                }
                else
                {
                    notes.Add($"band clamped to the device FOV: \"below\" ends {XrUiMetrics.Fmt(bottom)} degrees below the centre, not " +
                        $"{XrUiMetrics.Fmt(band.EndInclusive)} ({device!.Id}: {XrUiMetrics.Fmt(fovV.Value)} degree vertical field of view)");
                    band = new DoubleRange(band.Start, bottom);
                    if (fovV.Unverified) unverified.Add("belowBandDeg");
                }
            }
        }
        if (reasons.Count > 0) return new LimitsResult.Incompatible(rule, device, reasons.AsReadOnly());

        var limits = new LayoutLimits(rule, device, h, v, rule.MaxCards, target, gap, text, stroke, new DoubleRange(lo, hi), reach,
            rule.AllowFullscreen && !seeThrough, rule.AllowOpaque && !seeThrough, rule.AllowWorld, kind, fontScale,
            device?.Platform.FullSpaceScale?.Value ?? 1.0, c?.IndicatorHalfFovHDeg?.Value, c?.IndicatorHalfFovVDeg?.Value,
            device?.Display.AdditiveBlack?.Value, band, unverified.AsReadOnly());
        return new LimitsResult.Ok(limits, notes.AsReadOnly());
    }
}

/// <summary>The result of <see cref="LayoutLimits.Of"/>: <see cref="Ok"/> or <see cref="Incompatible"/>.</summary>
public abstract class LimitsResult
{
    private protected LimitsResult()
    {
    }

    /// <summary>The limits, or throws <see cref="InvalidOperationException"/> with the reasons.</summary>
    public LayoutLimits OrThrow() => this switch
    {
        Ok ok => ok.Limits,
        _ => throw new InvalidOperationException(ToString()),
    };

    /// <summary>The profiles intersect.</summary>
    public sealed class Ok : LimitsResult
    {
        internal Ok(LayoutLimits limits, IReadOnlyList<string> notes)
        {
            Limits = limits;
            Notes = notes;
        }

        /// <summary>The effective limits.</summary>
        public LayoutLimits Limits { get; }

        /// <summary>Downgrades, in English: switches the rule profile allows that the device cannot honour.</summary>
        public IReadOnlyList<string> Notes { get; }

        /// <inheritdoc/>
        public override string ToString() => $"Ok({Limits}{(Notes.Count == 0 ? "" : ", [" + string.Join(", ", Notes) + "]")})";
    }

    /// <summary>The intersection is empty: no generated view can be shown.</summary>
    public sealed class Incompatible : LimitsResult
    {
        internal Incompatible(RuleProfile rule, DeviceProfile? device, IReadOnlyList<string> reasons)
        {
            Rule = rule;
            Device = device;
            Reasons = reasons;
        }

        /// <summary>The rule profile.</summary>
        public RuleProfile Rule { get; }

        /// <summary>The device profile.</summary>
        public DeviceProfile? Device { get; }

        /// <summary>Why, in English, each starting with the name of the limit.</summary>
        public IReadOnlyList<string> Reasons { get; }

        /// <inheritdoc/>
        public override string ToString() => $"Incompatible({Rule.Name} x {Device?.Id ?? "no device"}: [{string.Join(", ", Reasons)}])";
    }
}
