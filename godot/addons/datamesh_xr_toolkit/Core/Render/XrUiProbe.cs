// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Globalization;
using System.Linq;
using DataMesh.Xr.Entity;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Spec;

namespace DataMesh.Xr.Render;

/// <summary>
/// The settings of the <see cref="XrUiProbe"/>. The defaults are Kotlin's <c>XrUiProbeConfig</c> defaults.
/// </summary>
/// <param name="Head">The head pose the view is placed from; null for 1.6 m up, looking ahead. Only relative positions matter.</param>
/// <param name="BelowTopDeg">Where the top edge of the <c>below</c> and <c>dock</c> row is, degrees below the line of sight; null for where <see cref="XrUiPlacement"/> puts it. Set it to where your app puts the panel.</param>
/// <param name="EntityPose">Where an anchor's entity is, or null when it is not known (the default: <c>beside-anchor</c> cards then join the row).</param>
/// <param name="Reference">The centre of view of the <c>below</c> and <c>dock</c> row. With an anchored entity's fix, the field of view and the keep-out are checked about the line of sight to it.</param>
public sealed record XrUiProbeConfig(
    Pose3? Head = null,
    double? BelowTopDeg = null,
    Func<XrUiAnchor, EntityFix?>? EntityPose = null,
    XrUiPlacementReference Reference = XrUiPlacementReference.AnchoredEntity)
{
    /// <summary>The default head pose: the eye 1.6 m up, looking ahead (-Z).</summary>
    public static readonly Pose3 DefaultHead = new(new Vec3(0f, 1.6f, 0f), new Quat(0f, 0f, 0f, 1f));

    /// <summary>The default settings.</summary>
    public static readonly XrUiProbeConfig Default = new();
}

/// <summary>What the <see cref="XrUiProbe"/> found for one view.</summary>
public sealed class XrUiProbeReport
{
    internal XrUiProbeReport(string viewId, IReadOnlyList<XrUiIssue> issues, IReadOnlyList<string> notes, long elapsedNanos)
    {
        ViewId = viewId;
        Issues = issues;
        Notes = notes;
        ElapsedNanos = elapsedNanos;
    }

    /// <summary>The description's <c>id</c>.</summary>
    public string ViewId { get; }

    /// <summary>The problems: <c>probe.fov</c> and <c>probe.keep-out</c>, at the levels of <c>V-LAYOUT-001</c> and <c>V-LAYOUT-002</c>.</summary>
    public IReadOnlyList<XrUiIssue> Issues { get; }

    /// <summary>What the probe could not check as specified, in English: <c>fov unknown, used view budget</c> when the device profile lacks a horizontal or vertical field of view.</summary>
    public IReadOnlyList<string> Notes { get; }

    /// <summary>How long the probe took, nanoseconds (wall clock).</summary>
    public long ElapsedNanos { get; }

    /// <summary>Whether no issue is an error.</summary>
    public bool Ok => Issues.All(i => i.Severity != XrUiSeverity.Error);

    /// <inheritdoc/>
    public override string ToString() =>
        $"XrUiProbeReport({ViewId})" + string.Concat(Issues.Select(i => "\n  " + i)) + string.Concat(Notes.Select(n => "\n  note: " + n));
}

/// <summary>
/// The geometry probe, the second of the pre-display checks (docs/render.md, "Pre-display checks"), as far as the
/// Godot plugin ports Kotlin's <c>XrUiProbe</c>: it places the view's cards in front of the head where the renderer
/// does (<see cref="XrUiPlacement"/>, at the layout estimate's sizes) and checks them against the device's field of
/// view (<c>probe.fov</c>; without a horizontal and vertical field of view, the view budget: each card within half the
/// horizontal budget plus <see cref="SpanBulge"/>, and all the cards within the vertical budget, a span) and the central
/// keep-out (<c>probe.keep-out</c>, for <c>below</c> and <c>dock</c> cards and <c>beside-anchor</c> cards put in the
/// row). Kotlin's checks of each control (<c>probe.size</c>) and its runs of the input engines are not ported. Pure C#,
/// on any thread.
/// </summary>
public sealed class XrUiProbe
{
    /// <summary>
    /// How much wider than the layout estimate's span a placed view may measure, as a fraction: a flat card tilted back
    /// to face the eye reaches a little farther across at its lower corners than at its edges' middles (up to about 1 %).
    /// </summary>
    public const double SpanBulge = 0.01;

    /// <summary>Angles within this of a limit pass: the placement is exact only to float precision, degrees.</summary>
    private const double AngleSlack = 0.05;

    private const double Pad = 24.0;
    private const double CardMin = 120.0;

    private readonly LayoutLimits limits;
    private readonly XrUiProbeConfig config;

    /// <summary>A probe.</summary>
    /// <param name="limits">The effective layout limits (rule profile and device profile).</param>
    /// <param name="config">The settings; null for <see cref="XrUiProbeConfig.Default"/>.</param>
    public XrUiProbe(LayoutLimits limits, XrUiProbeConfig? config = null)
    {
        this.limits = limits;
        this.config = config ?? XrUiProbeConfig.Default;
    }

    /// <summary>Probes <paramref name="doc"/>; a card without a slot goes to <paramref name="defaultSlot"/> (the limits' default slot when null).</summary>
    public XrUiProbeReport Probe(XrUiDoc doc, XrUiSlot? defaultSlot = null) => Probe(doc, defaultSlot, null);

    /// <summary>
    /// Probes <paramref name="doc"/> with the app's registered <paramref name="actions"/>: a button whose action needs a
    /// confirmation is sized with its registered name beside it, as the host draws it.
    /// </summary>
    public XrUiProbeReport Probe(XrUiDoc doc, XrUiSlot? defaultSlot, XrActionRegistry? actions)
    {
        IReadOnlyDictionary<string, XrUiConfirm> levels = actions?.Levels ?? new Dictionary<string, XrUiConfirm>();
        IReadOnlyDictionary<string, string> names = actions?.Names ?? new Dictionary<string, string>();
        long start = Stopwatch.GetTimestamp();
        XrUiSlot slot = defaultSlot ?? limits.DefaultSlot;
        Pose3 head = config.Head ?? XrUiProbeConfig.DefaultHead;
        var placementConfig = XrUiPlacementConfig.Default with { RowTopDeg = config.BelowTopDeg, Reference = config.Reference };
        XrUiPlacement placement = XrUiPlacement.Place(doc, limits, head, config.EntityPose, placementConfig, slot, actions);
        Pose3 centre = placement.Reference == XrUiPlacementReference.AnchoredEntity ? placement.Head : head;
        List<Card> cards = Cards(doc, slot, levels, names);
        var placed = new List<Placed>();
        for (int i = 0; i < cards.Count; i++)
        {
            if (i >= placement.Cards.Count) break;
            XrUiCardPose p = placement.Cards[i];
            // The cards in view only: hand controls are on the hand menu, and world cards are the app's to place.
            if (!p.InView || p.Pose is not Pose3 panel) continue;
            Card c = cards[i];
            float m = p.MetresPerDp, w = (float)c.Width, h = (float)c.Height;
            // The card's face in the panel's frame, as Kotlin's PanelMapping maps the dp rectangle (0, 0, w, h).
            var rect = new RectM((0f - w / 2) * m, (h / 2 - h) * m, (w - w / 2) * m, (h / 2 - 0f) * m);
            placed.Add(new Placed(c.Path, c.Slot, panel, rect, p));
        }
        var issues = new List<XrUiIssue>();
        var notes = new List<string>();
        FieldOfView(placed, centre, issues, notes);
        foreach (Placed c in placed) KeepOut(c, centre, issues);
        long nanos = (long)((Stopwatch.GetTimestamp() - start) * (1e9 / Stopwatch.Frequency));
        return new XrUiProbeReport(doc.Id, issues, notes, nanos);
    }

    private sealed record Card(string Path, XrUiSlot Slot, double Width, double Height);

    private sealed record Placed(string Path, XrUiSlot Slot, Pose3 Panel, RectM Rect, XrUiCardPose Pose);

    /// <summary>The view's cards with their paths and sizes, as Kotlin's probe lists them.</summary>
    private List<Card> Cards(XrUiDoc doc, XrUiSlot defaultSlot, IReadOnlyDictionary<string, XrUiConfirm> levels, IReadOnlyDictionary<string, string> names)
    {
        double fontScale = limits.FontScale;
        Card Of(XrUiCard n, string path)
        {
            XrUiSizeDp s = XrUiLayout.SizeDp(n, fontScale, null, levels, names);
            return new Card(path, n.Slot ?? defaultSlot, s.Width, s.Height);
        }
        var list = new List<Card>();
        if (doc.Root is XrUiCard root)
        {
            list.Add(Of(root, "root"));
            return list;
        }
        for (int i = 0; i < doc.Root.Children.Count; i++)
        {
            XrUiNode child = doc.Root.Children[i];
            string path = $"root.children[{i}]";
            XrUiNode? shown = child is XrUiKitNode k ? k.Fallback : child;
            switch (shown)
            {
                case null:
                    break;
                case XrUiCard c:
                    list.Add(Of(c, ReferenceEquals(c, child) ? path : path + ".fallback"));
                    break;
                default:
                    XrUiSizeDp s = XrUiLayout.SizeDp(shown, fontScale, null, levels, names);
                    list.Add(new Card(path + ".fallback", defaultSlot, Math.Max(CardMin, s.Width + 2 * Pad), s.Height + 2 * Pad));
                    break;
            }
        }
        return list;
    }

    /// <summary>
    /// The cards' angles against the field of view. Without a horizontal and vertical field of view in the device
    /// profile, the view budget stands in: each card within half the horizontal budget of the line of sight, and all
    /// the cards together no taller than the vertical budget (a span: the <c>below</c> band starts under the keep-out).
    /// </summary>
    private void FieldOfView(List<Placed> cards, Pose3 centre, List<XrUiIssue> issues, List<string> notes)
    {
        if (cards.Count == 0) return;
        double? fovH = limits.Device?.Display.FovHDeg?.Value;
        double? fovV = limits.Device?.Display.FovVDeg?.Value;
        if (fovH is double fh && fovV is double fv)
        {
            foreach (Placed c in cards)
            {
                Angles a = Angles.Of(centre, c.Panel, c.Rect);
                double outH = Math.Max(Math.Abs(a.YawMin), Math.Abs(a.YawMax)) - fh / 2;
                double outV = Math.Max(Math.Abs(a.PitchMin), Math.Abs(a.PitchMax)) - fv / 2;
                if (outH > AngleSlack || outV > AngleSlack)
                {
                    Rule("V-LAYOUT-001", issues, "probe.fov", c.Path, $"the card reaches {Fmt(Math.Max(outH, outV))} degrees past the " +
                        $"{Fmt(fh)} x {Fmt(fv)} degree field of view as placed: make the view narrower or shorter");
                }
            }
            return;
        }
        notes.Add("fov unknown, used view budget");
        double h = limits.ViewBudgetHDeg, v = limits.ViewBudgetVDeg;
        double top = -double.MaxValue, bottom = double.MaxValue;
        foreach (Placed c in cards)
        {
            top = Math.Max(top, c.Pose.TopDeg);
            bottom = Math.Min(bottom, c.Pose.BottomDeg);
            double outH = Math.Max(Math.Abs(c.Pose.LeftDeg), Math.Abs(c.Pose.RightDeg)) - h / 2 * (1 + SpanBulge);
            if (outH > AngleSlack)
            {
                Rule("V-LAYOUT-001", issues, "probe.fov", c.Path, $"the card reaches {Fmt(outH)} degrees past half the {Fmt(h)} degree " +
                    "horizontal view budget as placed (the field of view is not known): make the view narrower");
            }
        }
        if (top - bottom > v + AngleSlack)
        {
            Rule("V-LAYOUT-001", issues, "probe.fov", "root", $"the cards span {Fmt(top - bottom)} degrees vertically as placed and the " +
                $"view budget is {Fmt(v)} (the field of view is not known): make the view shorter");
        }
    }

    /// <summary>A <c>below</c> or <c>dock</c> card (or a <c>beside-anchor</c> card put in the row) against the central keep-out.</summary>
    private void KeepOut(Placed c, Pose3 centre, List<XrUiIssue> issues)
    {
        if (c.Slot != XrUiSlot.Below && c.Slot != XrUiSlot.Dock && !c.Pose.InRowInstead) return;
        double keepOut = limits.CentralKeepOutDeg;
        double r = Angles.NearestToCentreDeg(centre, c.Panel, c.Rect);
        if (r < keepOut - AngleSlack)
        {
            Rule("V-LAYOUT-002", issues, "probe.keep-out", c.Path, $"the card comes within {Fmt(r)} degrees of the centre of view " +
                $"as placed and the keep-out is {Fmt(keepOut)}: place the \"{c.Slot.ToJson()}\" panel lower");
        }
    }

    private void Rule(string rule, List<XrUiIssue> issues, string code, string path, string message)
    {
        XrUiSeverity severity;
        switch (limits.LevelOf(rule))
        {
            case RuleLevel.Error: severity = XrUiSeverity.Error; break;
            case RuleLevel.Warning: severity = XrUiSeverity.Warning; break;
            default: return;
        }
        issues.Add(new XrUiIssue(severity, code, path, message, 0, 0));
    }

    /// <summary>Two decimals at most, trailing zeros dropped, as Kotlin's probe writes numbers.</summary>
    internal static string Fmt(double v)
    {
        string s = v.ToString("F2", CultureInfo.InvariantCulture);
        return s.Contains('.') ? s.TrimEnd('0').TrimEnd('.') : s;
    }

    /// <summary>A card's extent as seen from the eye, degrees (yaw right, pitch up).</summary>
    private readonly record struct Angles(double YawMin, double YawMax, double PitchMin, double PitchMax)
    {
        public static Angles Of(Pose3 head, Pose3 panel, RectM r)
        {
            Vec3 eye = head.Position;
            Quat inv = head.Rotation.Inverse();
            Vec3 Dir(float x, float y) => inv.Rotate(panel.TransformPoint(new Vec3(x, y, 0f)) - eye).Normalized();
            Span<Vec3> corners = stackalloc Vec3[] { Dir(r.Left, r.Bottom), Dir(r.Left, r.Top), Dir(r.Right, r.Bottom), Dir(r.Right, r.Top) };
            double yMin = double.MaxValue, yMax = -double.MaxValue, pMin = double.MaxValue, pMax = -double.MaxValue;
            foreach (Vec3 d in corners)
            {
                double yaw = Deg(Math.Atan2(d.X, -(double)d.Z));
                double pitch = Deg(Math.Atan2(d.Y, Math.Sqrt((double)(d.X * d.X + d.Z * d.Z))));
                yMin = Math.Min(yMin, yaw); yMax = Math.Max(yMax, yaw); pMin = Math.Min(pMin, pitch); pMax = Math.Max(pMax, pitch);
            }
            return new Angles(yMin, yMax, pMin, pMax);
        }

        /// <summary>
        /// The smallest angle between the line of sight and the face <paramref name="r"/> of <paramref name="panel"/>,
        /// degrees: 0 when the line of sight meets the face, otherwise the nearest of 32 points along each edge.
        /// </summary>
        public static double NearestToCentreDeg(Pose3 head, Pose3 panel, RectM r)
        {
            Vec3 forward = head.Forward;
            Ray3 hit = new Ray3(head.Position, forward).ToLocal(panel);
            if (hit.Direction.Z < 0f)
            {
                Vec3 p = hit.At(-hit.Origin.Z / hit.Direction.Z);
                if (p.X >= r.Left && p.X <= r.Right && p.Y >= r.Bottom && p.Y <= r.Top) return 0.0;
            }
            double best = 180.0;
            const int n = 32;
            Span<Vec3> pts = stackalloc Vec3[4];
            for (int i = 0; i <= n; i++)
            {
                float f = (float)i / n;
                float x = r.Left + (r.Right - r.Left) * f;
                float y = r.Bottom + (r.Top - r.Bottom) * f;
                pts[0] = new Vec3(x, r.Bottom, 0f);
                pts[1] = new Vec3(x, r.Top, 0f);
                pts[2] = new Vec3(r.Left, y, 0f);
                pts[3] = new Vec3(r.Right, y, 0f);
                foreach (Vec3 pt in pts) best = Math.Min(best, Angle(forward, (panel.TransformPoint(pt) - head.Position).Normalized()));
            }
            return best;
        }

        private static double Angle(Vec3 a, Vec3 b) => Deg(Math.Acos(Math.Clamp((double)a.Dot(b), -1.0, 1.0)));

        private static double Deg(double rad) => rad * 180 / Math.PI;
    }
}
