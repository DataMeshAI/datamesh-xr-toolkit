// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;

namespace DataMesh.Xr.Spec;

/// <summary>
/// The fixed sizes of the layout estimate (docs/spec/validation.md, "Layout estimate"), in dp. A renderer draws nodes
/// no larger than these; the validator turns them into angles.
/// </summary>
internal static class XrUiMetrics
{
    /// <summary>Millimetres one dp covers at 1 m on Android XR: a dp is an angle.</summary>
    public const double MmPerDpAt1m = 0.868;

    /// <summary>Degrees one dp covers.</summary>
    public static readonly double DegPerDp = Math.Atan(MmPerDpAt1m / 1000.0) * (180.0 / Math.PI);

    // The sizes of toolkit-ui's components that the Kotlin renderer draws (XrSlate, DockButton, XrSwitch, XrSayItHint,
    // XrType): the estimate describes them, so the renderer's own measurements stay within it.
    public const double CardPadding = 24.0;
    public const double CardGap = 12.0;
    public const double RowGap = 8.0;
    public const double CardMinWidth = 120.0;
    public const double WrapWidth = 320.0;
    public const double ButtonHeight = 64.0;
    public const double ButtonRing = 3.0;
    public const double ButtonInset = 16.0;
    public const double HoldBar = 12.0;

    /// <summary>The gap between a button that needs a confirmation and its action's registered name, beside it.</summary>
    public const double NameGap = 8.0;

    /// <summary>The widest a registered name beside its button is drawn; a longer one is cut with an ellipsis.</summary>
    public const double NameMaxWidth = 200.0;
    public const double ToggleHeight = 48.0;
    public const double ToggleInset = 12.0;
    public const double ToggleLabelGap = 16.0;
    public const double TargetGap = 12.0;

    public const double ListGap = 8.0;
    public const double ListMaxHeight = 280.0;
    public const double CardsGap = 24.0;
    public const int PlaceholderChars = 8;
    public const double Dot = 12.0;
    public const double StatusGap = 10.0;
    public const double ValueGap = 8.0;
    public const double ValueLineGap = 2.0;
    public const double HintInsetH = 12.0;
    public const double HintInsetV = 6.0;
    public const double Icon = 24.0;
    public const double Switch = 44.0;
    public const double Divider = 1.0;
    public const double KitWidth = 320.0;
    public const double KitHeight = 160.0;
    public const double WrapFill = 0.9;
    public const double Narrow = 0.6;
    public const double Wide = 1.0;

    // Text sizes (sp) and line heights (sp), as XrType draws them: Title, Body, Meta.
    public const double TitleSp = 22.0;
    public const double TitleLine = 28.0;
    public const double BodySp = 17.0;
    public const double BodyLine = 25.0;
    public const double CaptionSp = 14.0;
    public const double CaptionLine = 20.0;

    /// <summary>A button's label; its width is estimated at body size.</summary>
    public const double ButtonLabelSp = 14.0;

    public static double Deg(double dp) => dp * DegPerDp;

    /// <summary>The smallest view: a card with one line of body text and one button, as (width, height) degrees.</summary>
    public static (double W, double H) SmallestViewDeg(double fontScale)
    {
        double w = 2 * CardPadding + ButtonHeight;
        double h = 2 * CardPadding + BodyLine * fontScale + CardGap + ButtonHeight;
        return (Deg(w), Deg(h));
    }

    /// <summary>One decimal, as Java's <c>%.1f</c> writes it: the shortest digits of the double, rounded half up.</summary>
    public static string Fmt(double d)
    {
        if (!double.IsFinite(d) || Math.Abs(d) >= 1e27) return d.ToString("F1", CultureInfo.InvariantCulture);
        decimal m = decimal.Parse(d.ToString("R", CultureInfo.InvariantCulture), NumberStyles.Float, CultureInfo.InvariantCulture);
        string s = Math.Round(m, 1, MidpointRounding.AwayFromZero).ToString("0.0", CultureInfo.InvariantCulture);
        return d < 0 && s == "0.0" ? "-0.0" : s;
    }
}

/// <summary>A size in dp from the layout estimate.</summary>
/// <param name="Width">The width, dp.</param>
/// <param name="Height">The height, dp.</param>
public readonly record struct XrUiSizeDp(double Width, double Height)
{
    /// <summary>For example <c>120.0 x 80.0 dp</c>.</summary>
    public override string ToString() => $"{XrUiMetrics.Fmt(Width)} x {XrUiMetrics.Fmt(Height)} dp";
}

/// <summary>
/// The layout estimate (docs/spec/validation.md, "Layout estimate"): a pure function from a node to its size, with a
/// fixed formula per node type. It needs no rendering and no device. It is a contract in both directions: a renderer
/// draws each node no larger than its estimate, and its text, targets and the gaps between targets no smaller than the
/// estimate's sizes. The validator turns the sizes into angles; a dp is an angle (<see cref="DegPerDp"/>).
/// </summary>
public static class XrUiLayout
{
    /// <summary>Degrees one dp covers: 0.868 mm at 1 m.</summary>
    public static readonly double DegPerDp = XrUiMetrics.DegPerDp;

    /// <summary>
    /// The estimated size of <paramref name="node"/>, with text scaled by <paramref name="fontScale"/>. A kit node is
    /// the size of its fallback, or, when <paramref name="installedKits"/> holds its kit, a nominal 320 x 160 dp; a kit
    /// node shown as neither has no size.
    /// </summary>
    public static XrUiSizeDp SizeDp(XrUiNode node, double fontScale = 1.0, IReadOnlyCollection<string>? installedKits = null)
    {
        if (!(fontScale > 0.0)) throw new ArgumentException("fontScale must be positive");
        return new Estimator(fontScale, new HashSet<string>(installedKits ?? Array.Empty<string>(), StringComparer.Ordinal)).Size(node);
    }

    /// <summary>
    /// <see cref="SizeDp(XrUiNode, double, IReadOnlyCollection{string}?)"/> with the app's registered
    /// <paramref name="actions"/> (their levels) and <paramref name="names"/> (the names it registered for them,
    /// <c>XrAction.Name</c>): a button whose action needs a confirmation (the stronger of its registered level and its
    /// <c>confirm</c> is <c>confirm</c> or <c>hold</c>) and has a registered name shows that name beside its face, on one
    /// line, which makes it wider by the name (at most 200 dp, plus an 8 dp gap). In a row the faces still share the
    /// width evenly and the name takes its own width on top. The other overload sizes every button as if nothing were
    /// registered.
    /// </summary>
    public static XrUiSizeDp SizeDp(XrUiNode node, double fontScale, IReadOnlyCollection<string>? installedKits,
        IReadOnlyDictionary<string, XrUiConfirm> actions, IReadOnlyDictionary<string, string> names)
    {
        if (!(fontScale > 0.0)) throw new ArgumentException("fontScale must be positive");
        return new Estimator(fontScale, new HashSet<string>(installedKits ?? Array.Empty<string>(), StringComparer.Ordinal),
            XrUiActionNames.Lookup(actions, names)).Size(node);
    }
}

/// <summary>Which buttons show their action's registered name (docs/spec/validation.md, "Layout estimate").</summary>
internal static class XrUiActionNames
{
    /// <summary>Nothing registered: no button shows a name.</summary>
    public static readonly Func<XrUiButton, string?> None = _ => null;

    public static bool Consequential(XrUiConfirm registered, XrUiConfirm? described) =>
        registered != XrUiConfirm.None || (described != null && described != XrUiConfirm.None);

    public static Func<XrUiButton, string?> Lookup(IReadOnlyDictionary<string, XrUiConfirm> actions, IReadOnlyDictionary<string, string> names) =>
        names.Count == 0 ? None : b =>
            actions.TryGetValue(b.ActionId, out XrUiConfirm c) && Consequential(c, b.Confirm) && names.TryGetValue(b.ActionId, out string? n) ? n : null;
}

/// <summary>The formulas of the layout estimate. <c>installedKits</c> holds kit names.</summary>
internal sealed class Estimator
{
    private readonly double fontScale;
    private readonly HashSet<string> installedKits;
    private readonly Func<XrUiButton, string?> nameLine;

    public Estimator(double fontScale, HashSet<string> installedKits, Func<XrUiButton, string?>? nameLine = null)
    {
        this.fontScale = fontScale;
        this.installedKits = installedKits;
        this.nameLine = nameLine ?? XrUiActionNames.None;
    }

    private double Em(double sp) => sp * fontScale;

    /// <summary>The node that shows for <paramref name="node"/>: itself, or its fallback when it is a kit node whose kit is not installed.</summary>
    public XrUiNode? Shown(XrUiNode node) =>
        node is XrUiKitNode k && (k.Kit == null || !installedKits.Contains(k.Kit)) ? k.Fallback : node;

    public XrUiSizeDp Size(XrUiNode node)
    {
        switch (node)
        {
            case XrUiCard card:
            {
                XrUiSizeDp c = Stack(card.Children, XrUiMetrics.CardGap);
                return new XrUiSizeDp(Math.Max(XrUiMetrics.CardMinWidth, c.Width + 2 * XrUiMetrics.CardPadding), c.Height + 2 * XrUiMetrics.CardPadding);
            }
            case XrUiColumn column:
                return Stack(column.Children, XrUiMetrics.CardGap);
            case XrUiRow row:
            {
                // Controls share the row's width evenly, so each is as wide as the widest; a button's registered name,
                // beside it, takes its own width on top.
                double widest = 0;
                foreach (XrUiNode child in row.Children)
                {
                    XrUiNode? s = Shown(child);
                    if (s != null && IsControl(s)) widest = Math.Max(widest, ControlWidth(s));
                }
                double w = 0, h = 0;
                XrUiNode? prev = null;
                foreach (XrUiNode child in row.Children)
                {
                    XrUiNode? s = Shown(child);
                    if (s == null) continue;
                    XrUiSizeDp z = Size(s);
                    if (prev != null) w += Gap(prev, s, XrUiMetrics.RowGap);
                    w += IsControl(s) ? widest + (s is XrUiButton nb ? NameWidth(nb) : 0.0) : z.Width;
                    h = Math.Max(h, z.Height);
                    prev = s;
                }
                return new XrUiSizeDp(w, h);
            }
            case XrUiList list:
            {
                XrUiSizeDp s = Stack(list.Children, XrUiMetrics.ListGap, listGaps: true);
                return new XrUiSizeDp(s.Width, Math.Min(s.Height, XrUiMetrics.ListMaxHeight));
            }
            case XrUiText t:
                return Text(t.Text, RoleSp(t.Role), RoleLine(t.Role), XrUiMetrics.WrapWidth);
            case XrUiValue v:
            {
                double label = Width(v.Label, XrUiMetrics.CaptionSp);
                double line = XrUiMetrics.Dot + XrUiMetrics.ValueGap + XrUiMetrics.PlaceholderChars * XrUiMetrics.Narrow * Em(XrUiMetrics.TitleSp)
                    + (v.Unit != null ? XrUiMetrics.ValueGap + Width(v.Unit, XrUiMetrics.BodySp) : 0.0);
                return new XrUiSizeDp(Math.Min(Math.Max(label, line), XrUiMetrics.WrapWidth),
                    Em(XrUiMetrics.CaptionLine) + XrUiMetrics.ValueLineGap + Em(XrUiMetrics.TitleLine));
            }
            case XrUiStatus st:
            {
                double inline = XrUiMetrics.Dot + XrUiMetrics.StatusGap;
                XrUiSizeDp t = Text(st.Text, XrUiMetrics.BodySp, XrUiMetrics.BodyLine, XrUiMetrics.WrapWidth - inline);
                return new XrUiSizeDp(inline + t.Width, Math.Max(XrUiMetrics.Dot, t.Height));
            }
            case XrUiHint hint:
            {
                // A pill of one line: XrSayItHint never wraps (a longer text is cut with an ellipsis).
                double inset = 2 * XrUiMetrics.HintInsetH;
                return new XrUiSizeDp(Math.Min(inset + Width(hint.Text, XrUiMetrics.CaptionSp), XrUiMetrics.WrapWidth),
                    2 * XrUiMetrics.HintInsetV + Em(XrUiMetrics.CaptionLine));
            }
            case XrUiIcon:
                return new XrUiSizeDp(XrUiMetrics.Icon, XrUiMetrics.Icon);
            case XrUiButton b:
            {
                // A button that needs a confirmation shows its action's registered name beside its face, on one line.
                double name = NameWidth(b);
                return new XrUiSizeDp(FaceWidth(b) + name, name > 0.0 ? Math.Max(FaceHeight(b), Em(XrUiMetrics.CaptionLine)) : FaceHeight(b));
            }
            case XrUiToggle tg:
                return new XrUiSizeDp(
                    2 * XrUiMetrics.ToggleInset + Width(tg.Label, XrUiMetrics.BodySp) + XrUiMetrics.ToggleLabelGap + XrUiMetrics.Switch,
                    Math.Max(XrUiMetrics.ToggleHeight, Em(XrUiMetrics.BodyLine) + 16.0));
            case XrUiDivider:
                return new XrUiSizeDp(0.0, XrUiMetrics.Divider);
            case XrUiKitNode k:
            {
                XrUiNode? s = Shown(k);
                if (ReferenceEquals(s, k)) return new XrUiSizeDp(XrUiMetrics.KitWidth, XrUiMetrics.KitHeight);
                return s != null ? Size(s) : new XrUiSizeDp(0.0, 0.0);
            }
            default:
                return new XrUiSizeDp(0.0, 0.0);
        }
    }

    /// <summary>Children one above the other.</summary>
    private XrUiSizeDp Stack(IReadOnlyList<XrUiNode> children, double spacing, bool listGaps = false)
    {
        double w = 0, h = 0;
        XrUiNode? prev = null;
        foreach (XrUiNode child in children)
        {
            XrUiNode? s = Shown(child);
            if (s == null) continue;
            XrUiSizeDp z = Size(s);
            if (prev != null) h += listGaps ? spacing : Gap(prev, s, spacing);
            h += z.Height;
            w = Math.Max(w, z.Width);
            prev = s;
        }
        return new XrUiSizeDp(w, h);
    }

    /// <summary>
    /// The size of <paramref name="node"/>'s target, dp: the smaller side of a button's face (inside its 3 dp ring) or
    /// of a switch's row; 0 for other nodes.
    /// </summary>
    public double TargetDp(XrUiNode node) => node switch
    {
        XrUiButton b => Math.Min(FaceWidth(b), XrUiMetrics.ButtonHeight) - 2 * XrUiMetrics.ButtonRing,
        XrUiToggle => Math.Min(Size(node).Width, Size(node).Height),
        _ => 0.0,
    };

    private static bool IsControl(XrUiNode n) => n is XrUiButton or XrUiToggle;

    /// <summary>A button's face: its label (and icon) inside its insets, at least as wide as it is tall.</summary>
    public double FaceWidth(XrUiButton b)
    {
        double icon = b.Icon != null ? XrUiMetrics.Icon + XrUiMetrics.RowGap : 0.0;
        return Math.Max(XrUiMetrics.ButtonHeight, 2 * XrUiMetrics.ButtonInset + icon + Width(b.Label, XrUiMetrics.BodySp));
    }

    /// <summary>A button's face height: with an icon, a held button is taller by its hold bar.</summary>
    public static double FaceHeight(XrUiButton b) => XrUiMetrics.ButtonHeight + (b.Icon != null ? XrUiMetrics.HoldBar : 0.0);

    /// <summary>
    /// The width a button's registered name takes beside its face, gap included: one line of caption text, at most
    /// <see cref="XrUiMetrics.NameMaxWidth"/>; 0 for a button that shows none.
    /// </summary>
    public double NameWidth(XrUiButton b)
    {
        string? name = nameLine(b);
        return name == null ? 0.0 : XrUiMetrics.NameGap + Math.Min(Width(name, XrUiMetrics.CaptionSp), XrUiMetrics.NameMaxWidth);
    }

    /// <summary>The registered name <paramref name="b"/> shows beside it, or null.</summary>
    public string? NameOf(XrUiButton b) => nameLine(b);

    /// <summary>The part of a control that shares a row's width: a button's face, or a switch's whole row.</summary>
    private double ControlWidth(XrUiNode n) => n is XrUiButton b ? FaceWidth(b) : Size(n).Width;

    /// <summary>The gap between two siblings: <see cref="XrUiMetrics.TargetGap"/> when both hold targets, else <paramref name="spacing"/>.</summary>
    public double Gap(XrUiNode a, XrUiNode b, double spacing) => HoldsTarget(a) && HoldsTarget(b) ? XrUiMetrics.TargetGap : spacing;

    public bool HoldsTarget(XrUiNode n) => n switch
    {
        XrUiButton or XrUiToggle => true,
        XrUiRow or XrUiColumn or XrUiCard => n.Children.Any(c => Shown(c) is { } s && HoldsTarget(s)),
        _ => false,
    };

    public static double RoleSp(XrUiTextRole role) => role switch
    {
        XrUiTextRole.Title => XrUiMetrics.TitleSp,
        XrUiTextRole.Body => XrUiMetrics.BodySp,
        _ => XrUiMetrics.CaptionSp,
    };

    private static double RoleLine(XrUiTextRole role) => role switch
    {
        XrUiTextRole.Title => XrUiMetrics.TitleLine,
        XrUiTextRole.Body => XrUiMetrics.BodyLine,
        _ => XrUiMetrics.CaptionLine,
    };

    /// <summary>Text wrapped at <paramref name="wrap"/> dp: each paragraph takes ceil(width / (0.9 wrap)) lines, at most <paramref name="wrap"/> wide.</summary>
    private XrUiSizeDp Text(string s, double sp, double line, double wrap)
    {
        double w = 0;
        int lines = 0;
        foreach (string para in s.Split('\n'))
        {
            double pw = Width(para, sp);
            w = Math.Max(w, Math.Min(pw, wrap));
            lines += Math.Max(1, (int)Math.Ceiling(pw / (wrap * XrUiMetrics.WrapFill)));
        }
        return new XrUiSizeDp(w, lines * Em(line));
    }

    /// <summary>The width of <paramref name="s"/> on one line: 0.6 em per code point, 1 em for wide ones, 8 code points per placeholder.</summary>
    public double Width(string s, double sp)
    {
        double units = 0;
        int i = 0;
        while (i < s.Length)
        {
            if (string.CompareOrdinal(s, i, "{data:", 0, 6) == 0 && i + 6 <= s.Length)
            {
                int end = s.IndexOf('}', i);
                if (end > 0)
                {
                    units += XrUiMetrics.PlaceholderChars * XrUiMetrics.Narrow;
                    i = end + 1;
                    continue;
                }
            }
            int cp = char.IsHighSurrogate(s[i]) && i + 1 < s.Length && char.IsLowSurrogate(s[i + 1]) ? char.ConvertToUtf32(s[i], s[i + 1]) : s[i];
            units += IsWide(cp) ? XrUiMetrics.Wide : XrUiMetrics.Narrow;
            i += cp > 0xFFFF ? 2 : 1;
        }
        return units * Em(sp);
    }

    private static bool IsWide(int cp) =>
        cp is (>= 0x1100 and <= 0x115F) or (>= 0x2E80 and <= 0xA4CF) or (>= 0xAC00 and <= 0xD7A3) or (>= 0xF900 and <= 0xFAFF)
            or (>= 0xFE30 and <= 0xFE4F) or (>= 0xFF00 and <= 0xFF60) or (>= 0xFFE0 and <= 0xFFE6) or (>= 0x1F300 and <= 0x1FAFF)
            or (>= 0x20000 and <= 0x3FFFD);
}
