// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using DataMesh.Xr.Entity;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Solvers;
using DataMesh.Xr.Spec;

namespace DataMesh.Xr.Render;

/// <summary>
/// Tuning of <see cref="XrUiPlacement"/>, in metres. Starting points: tune them on your device. Every distance is kept
/// inside the layout limits' <c>PanelDistanceM</c>.
/// </summary>
/// <param name="DistanceM">How far from the eye the <c>below</c> and <c>dock</c> cards are.</param>
/// <param name="WorldDistanceM">How far ahead the <c>world</c> cards are.</param>
/// <param name="WithinReach">
/// Put the <c>below</c> and <c>dock</c> cards near enough that every corner is within arm's reach (the limits'
/// <c>NearReachM</c>) instead of at <paramref name="DistanceM"/>, for an app whose cards are poked; the nearest allowed
/// distance when that is closer than <c>PanelDistanceM</c> allows.
/// </param>
/// <param name="AnchorGapDeg">The gap between an anchored entity's edge and its <c>beside-anchor</c> card, seen from the eye, degrees.</param>
/// <param name="RowTopDeg">
/// Where the top of the <c>below</c> and <c>dock</c> row goes, degrees below the centre of view, for an app that puts
/// that row somewhere of its own; null for the larger of the band's top and the keep-out, lowered until clear of the
/// keep-out.
/// </param>
/// <param name="Reference">
/// The line the <c>below</c> and <c>dock</c> row is centred on, and its keep-out, band and angles measured from:
/// <see cref="XrUiPlacementReference.AnchoredEntity"/> (the line of sight to the view's anchored entity, when one has a
/// fix; the heading otherwise) or <see cref="XrUiPlacementReference.Heading"/>.
/// </param>
public sealed record XrUiPlacementConfig(
    float DistanceM = 1.0f,
    float WorldDistanceM = 1.5f,
    bool WithinReach = false,
    float AnchorGapDeg = 2f,
    double? RowTopDeg = null,
    XrUiPlacementReference Reference = XrUiPlacementReference.AnchoredEntity)
{
    /// <summary>The default tuning.</summary>
    public static readonly XrUiPlacementConfig Default = new();
}

/// <summary>
/// What the centre of view is when <see cref="XrUiPlacement"/> places the <c>below</c> and <c>dock</c> row: the line the
/// row is centred on and lowered from, the keep-out's centre and the line the card angles are measured from.
/// </summary>
public enum XrUiPlacementReference
{
    /// <summary>The head's heading, level.</summary>
    Heading,

    /// <summary>
    /// The line of sight from the eye to the view's anchored entity, with its pitch: the first of the document's
    /// <c>anchors</c> whose entity has a found fix. The heading when none has one, or when the entity is at the eye or
    /// nearly straight above or below it.
    /// </summary>
    AnchoredEntity,
}

/// <summary>The layout limits as the thresholds of the toolkit's entity anchoring.</summary>
public static class XrUiEntityLimits
{
    /// <summary>
    /// <see cref="BesideAnchorConfig"/> from the limits, as Kotlin's <c>LayoutLimits.besideAnchorConfig</c>: the card's
    /// distance inside <c>PanelDistanceM</c>, and the card within the device's field of view about the gaze, across and up
    /// and down: half the field of view less <see cref="LayoutLimits.FovEdgeMarginDeg"/> on each axis the device profile
    /// gives, half the view budget on an axis it does not (<see cref="Solvers.BesideAnchorConfig.HalfLimitDeg"/>).
    /// </summary>
    public static BesideAnchorConfig BesideAnchorConfig(this LayoutLimits limits, float gapDeg = 2f, bool preferRight = true,
        float defaultExtentM = 0.3f) =>
        new(gapDeg, (float)limits.PanelDistanceM.Start, (float)limits.PanelDistanceM.EndInclusive,
            Solvers.BesideAnchorConfig.HalfLimitDeg(limits.Device?.Display.FovHDeg?.Value, limits.ViewBudgetHDeg),
            preferRight, defaultExtentM,
            Solvers.BesideAnchorConfig.HalfLimitDeg(limits.Device?.Display.FovVDeg?.Value, limits.ViewBudgetVDeg));
}

/// <summary>
/// One card of a view and where <see cref="XrUiPlacement"/> put it. Angles are degrees from the centre of view
/// (<see cref="XrUiPlacement.Head"/>), seen from the eye: <see cref="LeftDeg"/> and <see cref="RightDeg"/> across (right
/// positive), <see cref="TopDeg"/> and <see cref="BottomDeg"/> up and down (up positive). They are NaN when
/// <see cref="Pose"/> is null.
/// </summary>
public sealed class XrUiCardPose
{
    internal XrUiCardPose(int index, XrUiSlot slot, string? anchorId, XrUiSizeDp sizeDp, Pose3? pose, float distanceM,
        float metresPerDp, float widthM, float heightM, double leftDeg, double rightDeg, double topDeg, double bottomDeg,
        double nearestToCentreDeg, bool clearOfKeepOut, bool inRowInstead)
    {
        Index = index;
        Slot = slot;
        AnchorId = anchorId;
        SizeDp = sizeDp;
        Pose = pose;
        DistanceM = distanceM;
        MetresPerDp = metresPerDp;
        WidthM = widthM;
        HeightM = heightM;
        LeftDeg = leftDeg;
        RightDeg = rightDeg;
        TopDeg = topDeg;
        BottomDeg = bottomDeg;
        NearestToCentreDeg = nearestToCentreDeg;
        ClearOfKeepOut = clearOfKeepOut;
        InRowInstead = inRowInstead;
    }

    /// <summary>The card's index in the view, in document order (<see cref="XrUiCards.Of"/>).</summary>
    public int Index { get; }

    /// <summary>The card's slot.</summary>
    public XrUiSlot Slot { get; }

    /// <summary>The card's <c>anchor</c>, or null.</summary>
    public string? AnchorId { get; }

    /// <summary>The card's size by the layout estimate (text scaled by the limits' <c>FontScale</c>): the panel is this large.</summary>
    public XrUiSizeDp SizeDp { get; }

    /// <summary>
    /// The card's centre, its +Z facing the eye and its +Y as near world up as it can be; null for a <c>hand</c> card
    /// (it follows the hand) and for a <c>world</c> card the limits do not allow.
    /// </summary>
    public Pose3? Pose { get; }

    /// <summary>The card's distance from the eye, metres; 0 without a pose.</summary>
    public float DistanceM { get; }

    /// <summary>The metres one dp covers at <see cref="DistanceM"/> (a dp is an angle); 0 without a pose.</summary>
    public float MetresPerDp { get; }

    /// <summary>The card's width as drawn, metres.</summary>
    public float WidthM { get; }

    /// <summary>The card's height as drawn, metres.</summary>
    public float HeightM { get; }

    /// <summary>The card's left edge, degrees.</summary>
    public double LeftDeg { get; }

    /// <summary>The card's right edge, degrees.</summary>
    public double RightDeg { get; }

    /// <summary>The card's top edge, degrees.</summary>
    public double TopDeg { get; }

    /// <summary>The card's bottom edge, degrees.</summary>
    public double BottomDeg { get; }

    /// <summary>The true angle from the centre of view to the card's nearest point (0 when it covers the centre); NaN without a pose.</summary>
    public double NearestToCentreDeg { get; }

    /// <summary>
    /// Whether <see cref="NearestToCentreDeg"/> is at least the limits' <c>CentralKeepOutDeg</c>. Always true for the
    /// slots the keep-out exempts (<c>beside-anchor</c>, <c>hand</c>, <c>world</c>) and without a pose; a
    /// <c>beside-anchor</c> card <see cref="InRowInstead"/> is not exempt.
    /// </summary>
    public bool ClearOfKeepOut { get; }

    /// <summary>
    /// Whether this <c>beside-anchor</c> card was put in the <c>below</c> row instead, as a <c>below</c> card: its entity
    /// was not found, or it fitted on neither side of it within the field of view (<see cref="XrUiPlacement.Notes"/> says
    /// which).
    /// </summary>
    public bool InRowInstead { get; }

    /// <summary>Whether this card counts in the view span: it has a pose and is not in the <c>hand</c> or <c>world</c> slot.</summary>
    public bool InView => Pose != null && Slot != XrUiSlot.Hand && Slot != XrUiSlot.World;

    /// <inheritdoc/>
    public override string ToString() =>
        $"XrUiCardPose(#{Index} {Slot.ToJson()}, {(Pose is { } p ? p.Position.ToString() : "not placed")}, {F(DistanceM)} m, " +
        $"{F(LeftDeg)}..{F(RightDeg)} x {F(TopDeg)}..{F(BottomDeg)} deg)";

    internal static string F(double d) => double.IsNaN(d) ? "-" : d.ToString("0.0", CultureInfo.InvariantCulture);
}

/// <summary>
/// Where every card of a view goes: the C# port of toolkit-render's <c>XrUiPlacement</c> (docs/render.md, "Slot
/// poses"), on the same inputs with the same results (the <c>ui-place</c> conformance cases). Pure math, no engine types.
/// </summary>
public sealed class XrUiPlacement
{
    /// <summary>The gap between two cards side by side, dp: the layout estimate's (docs/spec/validation.md).</summary>
    public const double CardsGapDp = 24.0;

    internal XrUiPlacement(Pose3 head, XrUiPlacementReference reference, IReadOnlyList<XrUiCardPose> cards, double spanHDeg, double spanVDeg, bool inBudget, bool clearOfKeepOut,
        IReadOnlyList<string> notes, double viewBudgetHDeg)
    {
        ViewBudgetHDeg = viewBudgetHDeg;
        Head = head;
        Reference = reference;
        Cards = cards;
        SpanHDeg = spanHDeg;
        SpanVDeg = spanVDeg;
        InBudget = inBudget;
        ClearOfKeepOut = clearOfKeepOut;
        Notes = notes;
    }

    /// <summary>
    /// What the placement changed from the slots, in English: a <c>beside-anchor</c> card put in the row because its
    /// entity was not found or it fitted on neither side of it (<see cref="XrUiCardPose.InRowInstead"/>).
    /// </summary>
    public IReadOnlyList<string> Notes { get; }

    /// <summary>
    /// The centre of view the cards were placed from and their angles are measured from: at the eye, its -Z the head's
    /// heading, level, or the line of sight to the anchored entity (<see cref="Reference"/>), its +X level.
    /// </summary>
    public Pose3 Head { get; }

    /// <summary>The centre of view used: <see cref="XrUiPlacementReference.AnchoredEntity"/> only when an anchored entity had a fix.</summary>
    public XrUiPlacementReference Reference { get; }

    /// <summary>Each card's pose, in document order.</summary>
    public IReadOnlyList<XrUiCardPose> Cards { get; }

    /// <summary>The in-view cards' horizontal span (<see cref="XrUiCardPose.InView"/>), leftmost edge to rightmost; 0 without one.</summary>
    public double SpanHDeg { get; }

    /// <summary>Their vertical span, highest edge to lowest; 0 without one.</summary>
    public double SpanVDeg { get; }

    /// <summary>Whether the span is within the limits' view budget, as the validator's <c>V-LAYOUT-001</c> estimated.</summary>
    public bool InBudget { get; }

    /// <summary>Whether every card is <see cref="XrUiCardPose.ClearOfKeepOut"/>.</summary>
    public bool ClearOfKeepOut { get; }

    /// <summary>The limits' horizontal view budget: an entity's box wider than this is not checked by <see cref="Covers"/>.</summary>
    internal double ViewBudgetHDeg { get; }

    /// <summary>
    /// A rough, conservative check of which in-view cards may cover which of <paramref name="entities"/>, as Kotlin's
    /// <c>XrUiPlacement.covers</c> (docs/render.md, "Pre-display checks"), seen from the eye at <see cref="Head"/>: the
    /// card's corners as yaw and pitch from the centre of view against the yaw and pitch of the corners of each entity's
    /// box (<see cref="EntityFix.ExtentM"/> along its own axes, or a cube of <see cref="XrUiCoverConfig.DefaultExtentM"/>)
    /// in front of the eye, widened by a margin that depends on the fix's confidence. A card may cover an entity when the
    /// two overlap by more than 0.05 degrees across and up and down; depth does not count. Not checked, with a note: a
    /// lost fix, an entity whose box holds the eye or is wider than the view budget, and <c>world</c> cards; <c>hand</c>
    /// cards are not checked. It shows neither that the entity stays visible nor that it is covered.
    /// </summary>
    /// <param name="entities">The fixes of the scene's entities, by entity ID, from the moment of <see cref="Head"/>.</param>
    /// <param name="config">The margins; <see cref="XrUiCoverConfig.Default"/> when null.</param>
    public XrUiCoverReport Covers(IReadOnlyDictionary<string, EntityFix> entities, XrUiCoverConfig? config = null) =>
        XrUiCovers.Check(this, entities, config ?? XrUiCoverConfig.Default);

    /// <inheritdoc/>
    public override string ToString() =>
        $"XrUiPlacement({XrUiCardPose.F(SpanHDeg)} x {XrUiCardPose.F(SpanVDeg)} deg{(InBudget ? "" : ", over budget")}" +
        $"{(ClearOfKeepOut ? "" : ", in keep-out")}:\n" + string.Join("\n", Cards) + string.Concat(Notes.Select(n => "\nnote: " + n));

    /// <summary>
    /// Places every card of <paramref name="doc"/> from <paramref name="head"/> under <paramref name="limits"/>, as
    /// Kotlin does:
    /// <list type="bullet">
    /// <item><c>below</c> and <c>dock</c>: one row, in document order, <see cref="CardsGapDp"/> apart and centred on the
    /// centre of view (<see cref="XrUiPlacementConfig.Reference"/>: the line of sight to the view's anchored entity when
    /// it has a fix, the head's heading otherwise), at <see cref="XrUiPlacementConfig.DistanceM"/>. The tallest card's
    /// top is at the larger of the <c>below</c> band's top and the keep-out below that line, lowered until no point of
    /// any card is inside the keep-out.</item>
    /// <item><c>beside-anchor</c>: beside its entity (<paramref name="entityPose"/> of the card's anchor), placed by
    /// <see cref="BesideAnchor"/> from the centre of view, with the limits' <see cref="XrUiEntityLimits.BesideAnchorConfig"/>:
    /// of the sides that fit within the field of view (the right first), the first that overlaps none of the row and
    /// keeps the view within its budget, otherwise the first (the row then moves aside). When neither side fits, the card
    /// goes in the row as a <c>below</c> card (<see cref="XrUiCardPose.InRowInstead"/>, <see cref="XrUiPlacement.Notes"/>).
    /// So does a card whose entity is not found.</item>
    /// <item><c>hand</c>: not placed: it follows the hand.</item>
    /// <item><c>world</c>: when the limits allow it, a row ahead at <see cref="XrUiPlacementConfig.WorldDistanceM"/>,
    /// its bottom at the keep-out above the centre of view.</item>
    /// </list>
    /// Sizes come from the layout estimate (<see cref="XrUiLayout.SizeDp(XrUiNode, double, IReadOnlyCollection{string}?)"/> with the limits' <c>FontScale</c>).
    /// </summary>
    /// <param name="doc">The view.</param>
    /// <param name="limits">The effective layout limits.</param>
    /// <param name="head">The head pose, taken once; never derived from a panel.</param>
    /// <param name="entityPose">Where an anchor's entity is (an <see cref="IEntityLocator"/>'s latest fix), or null when it is not known.</param>
    /// <param name="config">The tuning; <see cref="XrUiPlacementConfig.Default"/> when null.</param>
    /// <param name="defaultSlot">The slot of cards without one; the limits' default slot when null.</param>
    public static XrUiPlacement Place(XrUiDoc doc, LayoutLimits limits, Pose3 head, Func<XrUiAnchor, EntityFix?>? entityPose = null,
        XrUiPlacementConfig? config = null, XrUiSlot? defaultSlot = null) =>
        Place(doc, limits, head, entityPose, config, defaultSlot, null);

    /// <summary>
    /// <see cref="Place(XrUiDoc, LayoutLimits, Pose3, Func{XrUiAnchor, EntityFix?}?, XrUiPlacementConfig?, XrUiSlot?)"/>
    /// with the app's registered <paramref name="actions"/>: a button whose action needs a confirmation is sized with its
    /// registered name beside it, as the host draws it. Without the registry, every button is sized as if nothing were
    /// registered.
    /// </summary>
    /// <param name="doc">The view.</param>
    /// <param name="limits">The effective layout limits.</param>
    /// <param name="head">The head pose, taken once; never derived from a panel.</param>
    /// <param name="entityPose">Where an anchor's entity is, or null when it is not known.</param>
    /// <param name="config">The tuning; <see cref="XrUiPlacementConfig.Default"/> when null.</param>
    /// <param name="defaultSlot">The slot of cards without one; the limits' default slot when null.</param>
    /// <param name="actions">The app's registry, or null for none.</param>
    public static XrUiPlacement Place(XrUiDoc doc, LayoutLimits limits, Pose3 head, Func<XrUiAnchor, EntityFix?>? entityPose,
        XrUiPlacementConfig? config, XrUiSlot? defaultSlot, XrActionRegistry? actions)
    {
        config ??= XrUiPlacementConfig.Default;
        IReadOnlyDictionary<string, XrUiConfirm> levels = actions?.Levels ?? new Dictionary<string, XrUiConfirm>();
        IReadOnlyDictionary<string, string> names = actions?.Names ?? new Dictionary<string, string>();
        Func<XrUiAnchor, EntityFix?> locate = entityPose ?? (_ => null);
        List<XrUiRenderCard> cards = XrUiCards.Of(doc, defaultSlot ?? limits.DefaultSlot, new List<XrUiIssue>());
        var inputs = new List<SlotPlacer.Input>(cards.Count);
        for (int i = 0; i < cards.Count; i++)
        {
            XrUiRenderCard c = cards[i];
            inputs.Add(new SlotPlacer.Input(i, c.Slot, c.AnchorId, XrUiLayout.SizeDp(c.AsNode(), limits.FontScale, null, levels, names)));
        }
        EntityFix? referenceFix = null;
        if (config.Reference == XrUiPlacementReference.AnchoredEntity)
        {
            foreach (XrUiAnchor a in doc.Anchors)
            {
                if (locate(a) is { Found: true } f) { referenceFix = f; break; }
            }
        }
        var anchors = new Dictionary<string, XrUiAnchor>(StringComparer.Ordinal);
        foreach (XrUiAnchor a in doc.Anchors) anchors.TryAdd(a.Id, a);
        return new SlotPlacer(limits, head, config, referenceFix, id => anchors.TryGetValue(id, out XrUiAnchor? a) ? locate(a) : null).Place(inputs);
    }
}

/// <summary>The geometry of <see cref="XrUiPlacement.Place(XrUiDoc, LayoutLimits, Pose3, Func{XrUiAnchor, EntityFix?}?, XrUiPlacementConfig?, XrUiSlot?)"/>: Kotlin's <c>SlotPlacer</c>, operation for operation.</summary>
internal sealed class SlotPlacer
{
    /// <summary><paramref name="InRow"/>: a <c>beside-anchor</c> card whose entity is not found or that fits beside it on neither side, placed in the row as <c>below</c>.</summary>
    internal sealed record Input(int Index, XrUiSlot Slot, string? AnchorId, XrUiSizeDp Size, bool InRow = false);

    private sealed record Placed(Input Input, XrUiSlot PlacedAs, Pose3? Pose, float DistanceM, float MPerDp);

    private const double EpsDeg = 1e-3;

    /// <summary>The steepest line of sight to an anchored entity that is still a centre of view, degrees.</summary>
    internal const double MaxReferencePitchDeg = 80.0;
    private const int EdgeSamples = 16;
    private const int AxisAcross = 0, AxisUp = 1, AxisCentre = 2;

    /// <summary>Radians one dp covers, as a flat card facing the eye draws it: the layout estimate's dp.</summary>
    private static readonly double DpRad = Rad(XrUiLayout.DegPerDp);

    private readonly LayoutLimits limits;
    private readonly XrUiPlacementConfig config;
    private readonly Func<string, EntityFix?> entity;
    private readonly Vec3 eye;

    /// <summary>The head's heading, level, at the eye: where <c>world</c> cards go.</summary>
    private readonly Pose3 headingFrame;

    /// <summary>The centre of view: -Z the line of sight to the reference entity (no roll), or <see cref="headingFrame"/>.</summary>
    private readonly Pose3 frame;

    private readonly XrUiPlacementReference reference;
    private readonly double keepOut;
    private readonly double gapDeg;
    private readonly Vec3 fr, fu, ff;
    private readonly float ex, ey, ez;

    public SlotPlacer(LayoutLimits limits, Pose3 head, XrUiPlacementConfig config, EntityFix? referenceFix, Func<string, EntityFix?> entity)
    {
        this.limits = limits;
        this.config = config;
        this.entity = entity;
        eye = head.Position;
        headingFrame = Heading(head);
        // A flag, not a comparison: Pose3 is a value, and a line of sight dead ahead equals the heading.
        Pose3? toward = referenceFix?.Pose is Pose3 rp ? Toward(eye, rp.Position) : null;
        frame = toward ?? headingFrame;
        reference = toward != null ? XrUiPlacementReference.AnchoredEntity : XrUiPlacementReference.Heading;
        keepOut = limits.CentralKeepOutDeg;
        gapDeg = AngleOfDp(XrUiPlacement.CardsGapDp);
        fr = frame.Right;
        fu = frame.Up;
        ff = frame.Forward;
        ex = eye.X; ey = eye.Y; ez = eye.Z;
    }

    public XrUiPlacement Place(List<Input> inputs)
    {
        var output = new Placed?[inputs.Count];
        // beside-anchor cards whose entity is found and that fit beside it; the others join the row as below cards.
        var beside = new List<(Input Card, EntityFix Fix)>();
        var row = new List<Input>();
        var world = new List<Input>();
        var notes = new List<string>();
        foreach (Input c in inputs)
        {
            switch (c.Slot)
            {
                case XrUiSlot.Below:
                case XrUiSlot.Dock:
                    row.Add(c);
                    break;
                case XrUiSlot.BesideAnchor:
                    // A beside-anchor card that fits on neither side of its entity goes in the row as a below card.
                    EntityFix? e = c.AnchorId != null ? entity(c.AnchorId) : null;
                    if (e is not { Found: true })
                    {
                        row.Add(c with { InRow = true });
                        notes.Add($"card {c.Index} (beside-anchor, anchor {c.AnchorId ?? "null"}): its entity is not found; placed in the below row");
                    }
                    else if (BesideSides(c, e).Count > 0) beside.Add((c, e));
                    else
                    {
                        row.Add(c with { InRow = true });
                        BesideAnchorConfig bc = limits.BesideAnchorConfig();
                        notes.Add($"card {c.Index} (beside-anchor, anchor {c.AnchorId ?? "null"}) fits on neither side of its entity within " +
                            $"{XrUiCardPose.F(bc.MaxYawFromGazeDeg)} degrees across and {XrUiCardPose.F(bc.MaxPitchFromGazeDeg)} up and down: " +
                            "placed in the below row");
                    }
                    break;
                case XrUiSlot.Hand:
                    output[c.Index] = new Placed(c, XrUiSlot.Hand, null, 0f, 0f);
                    break;
                case XrUiSlot.World:
                    if (limits.AllowWorld) world.Add(c);
                    else output[c.Index] = new Placed(c, XrUiSlot.World, null, 0f, 0f);
                    break;
            }
        }
        float rowDistance;
        if (config.WithinReach)
        {
            double widest = 0.0;
            bool any = false;
            foreach (Input c in row) { double h = HalfDiagonalDeg(c); widest = any ? Math.Max(widest, h) : h; any = true; }
            // Every corner within reach: the centre nearer by the cosine of the widest half diagonal.
            rowDistance = ClampDistance((float)(limits.NearReachM * Math.Cos(Rad(widest))));
        }
        else
        {
            rowDistance = ClampDistance(config.DistanceM);
        }
        List<Placed> rowPoses = PlaceRow(row, rowDistance, 0.0);
        var besidePoses = new List<Placed>(beside.Count);
        foreach ((Input card, EntityFix fix) in beside) besidePoses.Add(PlaceBeside(card, fix, rowPoses));
        // An entity in the band can leave its card on the row whichever side it takes: move the row aside instead.
        double shift = 0.0;
        for (int i = 0; i < 6; i++)
        {
            double delta = RowShift(rowPoses, besidePoses);
            if (delta == 0.0) break;
            shift += delta;
            rowPoses = PlaceRow(row, rowDistance, shift);
        }
        foreach (Placed p in rowPoses) output[p.Input.Index] = p;
        foreach (Placed p in besidePoses) output[p.Input.Index] = p;
        foreach (Placed p in PlaceWorld(world)) output[p.Input.Index] = p;

        var cards = new XrUiCardPose[output.Length];
        for (int i = 0; i < output.Length; i++) cards[i] = Measure(output[i]!);
        double l = double.MaxValue, r = -double.MaxValue, t = -double.MaxValue, b = double.MaxValue;
        int inView = 0;
        foreach (XrUiCardPose c in cards)
        {
            if (!c.InView) continue;
            inView++;
            l = Math.Min(l, c.LeftDeg); r = Math.Max(r, c.RightDeg); t = Math.Max(t, c.TopDeg); b = Math.Min(b, c.BottomDeg);
        }
        double spanH = inView == 0 ? 0.0 : r - l;
        double spanV = inView == 0 ? 0.0 : t - b;
        bool inBudget = spanH <= limits.ViewBudgetHDeg + EpsDeg && spanV <= limits.ViewBudgetVDeg + EpsDeg;
        return new XrUiPlacement(frame, reference, cards, spanH, spanV, inBudget, cards.All(c => c.ClearOfKeepOut), notes, limits.ViewBudgetHDeg);
    }

    private static bool InBand(Input c) => c.Slot == XrUiSlot.Below || c.Slot == XrUiSlot.Dock || c.InRow;

    private List<Placed> PlaceRow(List<Input> row, float d, double shiftDeg)
    {
        if (row.Count == 0) return new List<Placed>();
        float mPerDp = MetresPerDp(d);
        List<Input> band = row.Where(InBand).ToList();
        if (band.Count == 0) return Side(row, _ => 0.0, d, mPerDp, XrUiSlot.Below, shiftDeg);
        double tallest = band.Max(c => AngleOfDp(c.Size.Height));
        if (config.RowTopDeg is double top0)
            return Side(row, c => InBand(c) ? -(top0 + tallest / 2) : 0.0, d, mPerDp, XrUiSlot.Below, shiftDeg);
        double top = Math.Max(limits.BelowBandDeg.Start, keepOut);
        double pitch = -(top + tallest / 2);
        List<Placed> placed = new();
        for (int k = 0; k < 8; k++)
        {
            double p = pitch;
            placed = Side(row, c => InBand(c) ? p : 0.0, d, mPerDp, XrUiSlot.Below, shiftDeg);
            double nearest = placed.Where(q => InBand(q.Input)).Min(Nearest);
            if (nearest >= keepOut - EpsDeg) return placed;
            pitch -= keepOut - nearest + 0.01;
        }
        return placed;
    }

    private static double HalfDiagonalDeg(Input c)
    {
        double w = AngleOfDp(c.Size.Width) / 2, h = AngleOfDp(c.Size.Height) / 2;
        return Deg(Math.Atan(Math.Sqrt(Math.Tan(Rad(w)) * Math.Tan(Rad(w)) + Math.Tan(Rad(h)) * Math.Tan(Rad(h)))));
    }

    private List<Placed> PlaceWorld(List<Input> world)
    {
        if (world.Count == 0) return new List<Placed>();
        float d = ClampDistance(config.WorldDistanceM);
        double tallest = world.Max(c => AngleOfDp(c.Size.Height));
        return Side(world, _ => keepOut + tallest / 2, d, MetresPerDp(d), XrUiSlot.World, on: headingFrame);
    }

    /// <summary>
    /// The placements of a <c>beside-anchor</c> card beside its entity (<see cref="BesideAnchor"/>, from the centre of view)
    /// that fit within the field of view: on its right and on its left, the right first; empty when neither fits.
    /// </summary>
    private List<Placed> BesideSides(Input c, EntityFix fix)
    {
        // The card's size depends on its distance, which is the entity's kept inside the range.
        float d = ClampDistance(fix.Pose!.Value.Position.DistanceTo(eye));
        float mPerDp = MetresPerDp(d);
        var output = new List<Placed>(2);
        foreach (bool right in new[] { true, false })
        {
            var anchor = new BesideAnchor(limits.BesideAnchorConfig(gapDeg: config.AnchorGapDeg, preferRight: right));
            if (anchor.Update(frame, fix, (float)(c.Size.Width * mPerDp), (float)(c.Size.Height * mPerDp)) is not Pose3 pose) continue;
            // A fresh solver takes the other side itself when its side does not fit and the other does.
            if (anchor.Fits && anchor.OnRight == right) output.Add(new Placed(c, XrUiSlot.BesideAnchor, pose, pose.Position.DistanceTo(eye), mPerDp));
        }
        return output;
    }

    /// <summary>
    /// A <c>beside-anchor</c> card beside its entity: on the first side of <see cref="BesideSides"/> that overlaps none of
    /// the row and keeps the view within its budget, or on the first side (the row then moves aside).
    /// </summary>
    private Placed PlaceBeside(Input c, EntityFix fix, List<Placed> row)
    {
        List<Placed> sides = BesideSides(c, fix);
        foreach (Placed p in sides)
            if (Fits(p, row)) return p;
        return sides[0];
    }

    /// <summary>
    /// How far to move the row across (degrees, right positive) so that it clears the first <c>beside-anchor</c> card it
    /// overlaps: to that card's far side's gap; 0 when it overlaps none.
    /// </summary>
    private double RowShift(List<Placed> row, List<Placed> beside)
    {
        if (row.Count == 0) return 0.0;
        List<XrUiCardPose> rows = row.Select(Measure).ToList();
        double l = rows.Min(a => a.LeftDeg), r = rows.Max(a => a.RightDeg);
        foreach (Placed p in beside)
        {
            if (p.Pose == null) continue;
            XrUiCardPose b = Measure(p);
            bool hit = rows.Any(a => a.LeftDeg < b.RightDeg && b.LeftDeg < a.RightDeg && a.BottomDeg < b.TopDeg && b.BottomDeg < a.TopDeg);
            if (!hit) continue;
            return (b.LeftDeg + b.RightDeg) / 2 >= (l + r) / 2 ? b.LeftDeg - gapDeg - r : b.RightDeg + gapDeg - l;
        }
        return 0.0;
    }

    /// <summary>Whether <paramref name="p"/> overlaps none of <paramref name="row"/> and keeps the in-view span within the horizontal budget.</summary>
    private bool Fits(Placed p, List<Placed> row)
    {
        XrUiCardPose a = Measure(p);
        double l = a.LeftDeg, r = a.RightDeg;
        foreach (Placed o in row)
        {
            XrUiCardPose b = Measure(o);
            if (a.LeftDeg < b.RightDeg && b.LeftDeg < a.RightDeg && a.BottomDeg < b.TopDeg && b.BottomDeg < a.TopDeg) return false;
            l = Math.Min(l, b.LeftDeg); r = Math.Max(r, b.RightDeg);
        }
        return r - l <= limits.ViewBudgetHDeg + EpsDeg;
    }

    private List<Placed> Side(List<Input> cards, Func<Input, double> pitchOf, float d, float mPerDp, XrUiSlot keep, double shiftDeg = 0.0,
        Pose3? on = null)
    {
        Pose3 basis = on ?? frame;
        var widths = new double[cards.Count];
        double total = 0.0;
        for (int i = 0; i < cards.Count; i++) { widths[i] = AngleOfDp(cards[i].Size.Width); total += widths[i]; }
        total += gapDeg * (cards.Count - 1);
        double at = -total / 2 + shiftDeg;
        var placed = new List<Placed>(cards.Count);
        for (int i = 0; i < cards.Count; i++)
        {
            Input card = cards[i];
            double across = Rad(at + widths[i] / 2);
            at += widths[i] + gapDeg;
            double x = Math.Sin(across), y = Math.Sin(Rad(pitchOf(card)));
            var local = new Vec3((float)x, (float)y, (float)-Math.Sqrt(Math.Max(0.0, 1 - x * x - y * y)));
            Vec3 dir = basis.Rotation.Rotate(local);
            XrUiSlot placedAs = keep != XrUiSlot.Below ? keep : card.InRow ? XrUiSlot.Below : card.Slot;
            placed.Add(new Placed(card, placedAs, new Pose3(eye + dir * d, Quat.LookRotation(dir)), d, mPerDp));
        }
        return placed;
    }

    private XrUiCardPose Measure(Placed p)
    {
        XrUiSizeDp size = p.Input.Size;
        float wM = (float)(size.Width * p.MPerDp);
        float hM = (float)(size.Height * p.MPerDp);
        if (p.Pose is not Pose3 pose)
            return new XrUiCardPose(p.Input.Index, p.Input.Slot, p.Input.AnchorId, size, null, 0f, 0f, 0f, 0f,
                double.NaN, double.NaN, double.NaN, double.NaN, double.NaN, true, p.Input.InRow);
        var face = new Face(pose);
        double l = double.MaxValue, r = -double.MaxValue, t = -double.MaxValue, b = double.MaxValue;
        // The edges' extreme angles are not all at their corners: sample along each edge.
        for (int i = 0; i <= EdgeSamples; i++)
        {
            float s = (float)i / EdgeSamples - 0.5f;
            for (int e = 0; e < 4; e++)
            {
                float x = e switch { 0 => -wM / 2, 1 => wM / 2, _ => s * wM };
                float y = e switch { 2 => hM / 2, 3 => -hM / 2, _ => s * hM };
                double across = Angle(face, x, y, AxisAcross);
                double up = Angle(face, x, y, AxisUp);
                l = Math.Min(l, across); r = Math.Max(r, across); t = Math.Max(t, up); b = Math.Min(b, up);
            }
        }
        double near = Nearest(pose, face, wM, hM);
        bool exempt = p.PlacedAs is XrUiSlot.BesideAnchor or XrUiSlot.Hand or XrUiSlot.World;
        return new XrUiCardPose(p.Input.Index, p.Input.Slot, p.Input.AnchorId, size, pose, p.DistanceM, p.MPerDp, wM, hM,
            l, r, t, b, near, exempt || near >= keepOut - EpsDeg, p.Input.InRow);
    }

    private double Nearest(Placed p)
    {
        Pose3 pose = p.Pose!.Value;
        return Nearest(pose, new Face(pose), (float)(p.Input.Size.Width * p.MPerDp), (float)(p.Input.Size.Height * p.MPerDp));
    }

    /// <summary>The true angle from the centre of view to the nearest point of a card at <paramref name="pose"/>.</summary>
    private double Nearest(Pose3 pose, Face face, float wM, float hM)
    {
        // Where the line of sight meets the card's plane: the nearest point when it is inside the card.
        Vec3 n = pose.Rotation.Rotate(new Vec3(0f, 0f, 1f));
        float denom = ff.Dot(n);
        if (Math.Abs(denom) > 1e-6f)
        {
            float t = (pose.Position - eye).Dot(n) / denom;
            if (t > 0f)
            {
                Vec3 local = pose.InverseTransformPoint(eye + ff * t);
                if (Math.Abs(local.X) <= wM / 2 && Math.Abs(local.Y) <= hM / 2) return 0.0;
            }
        }
        // Otherwise on an edge: the angle along a straight edge has one minimum, so a ternary search finds it.
        double best = double.MaxValue;
        for (int e = 0; e < 4; e++)
        {
            float ax = e == 0 || e == 3 ? -wM / 2 : wM / 2, ay = e < 2 ? hM / 2 : -hM / 2;
            float bx = e == 0 || e == 1 ? wM / 2 : -wM / 2, by = e == 0 || e == 3 ? hM / 2 : -hM / 2;
            float lo = 0f, hi = 1f;
            for (int k = 0; k < 40; k++)
            {
                float m1 = lo + (hi - lo) / 3, m2 = hi - (hi - lo) / 3;
                double a1 = Angle(face, ax + (bx - ax) * m1, ay + (by - ay) * m1, AxisCentre);
                double a2 = Angle(face, ax + (bx - ax) * m2, ay + (by - ay) * m2, AxisCentre);
                if (a1 < a2) hi = m2; else lo = m1;
            }
            float m = (lo + hi) / 2;
            best = Math.Min(best, Angle(face, ax + (bx - ax) * m, ay + (by - ay) * m, AxisCentre));
        }
        return best;
    }

    /// <summary>A card's face: its centre and its right and up axes, as floats.</summary>
    private readonly struct Face
    {
        public readonly float Cx, Cy, Cz, Rx, Ry, Rz, Ux, Uy, Uz;

        public Face(Pose3 pose)
        {
            Cx = pose.Position.X; Cy = pose.Position.Y; Cz = pose.Position.Z;
            Vec3 r = pose.Right, u = pose.Up;
            Rx = r.X; Ry = r.Y; Rz = r.Z;
            Ux = u.X; Uy = u.Y; Uz = u.Z;
        }
    }

    /// <summary>The angle of the point (x, y) of a face, seen from the eye, degrees.</summary>
    private double Angle(Face face, float x, float y, int axis)
    {
        float dx = face.Cx + face.Rx * x + face.Ux * y - ex;
        float dy = face.Cy + face.Ry * x + face.Uy * y - ey;
        float dz = face.Cz + face.Rz * x + face.Uz * y - ez;
        double len = Math.Sqrt((double)(dx * dx + dy * dy + dz * dz));
        if (len < 1e-9) return 0.0;
        return axis switch
        {
            AxisAcross => Deg(Math.Asin(Math.Clamp((dx * fr.X + dy * fr.Y + dz * fr.Z) / len, -1.0, 1.0))),
            AxisUp => Deg(Math.Asin(Math.Clamp((dx * fu.X + dy * fu.Y + dz * fu.Z) / len, -1.0, 1.0))),
            _ => Deg(Math.Acos(Math.Clamp((dx * ff.X + dy * ff.Y + dz * ff.Z) / len, -1.0, 1.0))),
        };
    }

    private float ClampDistance(float d) => (float)Math.Clamp((double)d, limits.PanelDistanceM.Start, limits.PanelDistanceM.EndInclusive);

    public static float MetresPerDp(float d) => (float)(d * Math.Tan(DpRad));

    /// <summary>The angle a card <paramref name="dp"/> wide covers, facing the eye.</summary>
    public static double AngleOfDp(double dp) => Deg(2 * Math.Atan(dp * Math.Tan(DpRad) / 2));

    /// <summary>The head's heading: its forward flattened onto the floor (its up, when looking straight up or down).</summary>
    public static Pose3 Heading(Pose3 head)
    {
        Vec3 f = head.Forward;
        Vec3 flat = new Vec3(f.X, 0f, f.Z).Normalized();
        if (flat == Vec3.Zero)
        {
            Vec3 u = head.Up * (f.Y < 0f ? 1f : -1f);
            flat = new Vec3(u.X, 0f, u.Z).Normalized();
            if (flat == Vec3.Zero) flat = Vec3.Forward;
        }
        return new Pose3(head.Position, Quat.LookRotation(flat));
    }

    /// <summary>
    /// The frame at <paramref name="eye"/> whose -Z points at <paramref name="target"/>, with no roll; null when the
    /// target is at the eye or within <see cref="MaxReferencePitchDeg"/> of straight above or below it.
    /// </summary>
    public static Pose3? Toward(Vec3 eye, Vec3 target)
    {
        Vec3 to = target - eye;
        if (to.Length < 1e-3f) return null;
        Vec3 dir = to.Normalized();
        if (Math.Abs(dir.Y) > Math.Sin(Rad(MaxReferencePitchDeg))) return null;
        return new Pose3(eye, Quat.LookRotation(dir));
    }

    public static double Rad(double deg) => deg * Math.PI / 180;

    public static double Deg(double rad) => rad * 180 / Math.PI;
}
