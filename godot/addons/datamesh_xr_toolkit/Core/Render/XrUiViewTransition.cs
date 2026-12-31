// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using DataMesh.Xr.Spec;

namespace DataMesh.Xr.Render;

/// <summary>The thresholds of <see cref="XrUiViewTransition"/>. Starting points; tune them on a device.</summary>
public sealed record XrUiViewTransitionConfig
{
    /// <summary>The thresholds.</summary>
    /// <param name="deferMaxMs">How long a new view waits for the hands to let go, milliseconds (0 or more). After that it is swapped in anyway; the new view's controls still trigger nothing until the hands let go.</param>
    /// <param name="fadeMs">How long the new view's cards fade in, milliseconds (0 or more; 0 for no fade).</param>
    /// <param name="maxJumpDeg">How far, seen from the eye, a card with the same ID in both views may have moved and still be kept where it was, degrees (0 or more).</param>
    /// <exception cref="ArgumentException">A negative value.</exception>
    public XrUiViewTransitionConfig(long deferMaxMs = 2000, long fadeMs = 200, double maxJumpDeg = 2.0)
    {
        if (deferMaxMs < 0) throw new ArgumentException($"deferMaxMs must not be negative: {deferMaxMs}");
        if (fadeMs < 0) throw new ArgumentException($"fadeMs must not be negative: {fadeMs}");
        if (!(maxJumpDeg >= 0)) throw new ArgumentException($"maxJumpDeg must not be negative: {maxJumpDeg}");
        DeferMaxMs = deferMaxMs;
        FadeMs = fadeMs;
        MaxJumpDeg = maxJumpDeg;
    }

    /// <summary>How long a new view waits for the hands, milliseconds.</summary>
    public long DeferMaxMs { get; }

    /// <summary>How long the new view's cards fade in, milliseconds.</summary>
    public long FadeMs { get; }

    /// <summary>How far a card with the same ID may have moved and still keep its place, degrees.</summary>
    public double MaxJumpDeg { get; }
}

/// <summary>
/// Swaps generated views in so that a hand still on the old view never triggers anything in the new one
/// (docs/render.md, "Switching views"), as Kotlin's <c>XrUiViewTransition</c>. Pure logic; time is the caller's
/// millisecond clock.
/// <list type="bullet">
/// <item><b>Wait for the hands.</b> A view submitted while a hand has an owner in the arbiter, or while the caller says
/// it is busy, is queued (only the latest one is kept) and swapped in on the first <see cref="Update"/> with the hands
/// free, or <see cref="XrUiViewTransitionConfig.DeferMaxMs"/> after it was first queued (<see cref="Forced"/> says which).</item>
/// <item><b>Release.</b> On a swap, every owner the old view registered with <see cref="Own"/> is released from both
/// hands. Owners of other engines keep their hands.</item>
/// <item><b>Same IDs.</b> Nodes keep their identity by the IDs they carry (<see cref="NodeIds"/>): <see cref="Retained"/>
/// is the IDs in both views. Every card of the new view that does not keep its place fades in over
/// <see cref="XrUiViewTransitionConfig.FadeMs"/> (<see cref="Alpha"/>).</item>
/// </list>
/// The first view is shown at once, without a fade. Use it from one thread.
/// </summary>
public sealed class XrUiViewTransition
{
    private readonly InputArbiter? arbiter;
    private View? shown;
    private View? pending;
    private long pendingSinceMs = long.MinValue;
    private long shownAtMs = long.MinValue;
    private bool fades;
    private readonly List<object> owners = new();

    /// <summary>A transition.</summary>
    /// <param name="config">The thresholds; null for the defaults.</param>
    /// <param name="arbiter">The hands' owners, or null when the caller passes <see cref="Update"/>'s <c>busy</c> itself.</param>
    public XrUiViewTransition(XrUiViewTransitionConfig? config = null, InputArbiter? arbiter = null)
    {
        Config = config ?? new XrUiViewTransitionConfig();
        this.arbiter = arbiter;
    }

    /// <summary>
    /// No transition: every view swaps in at once, without waiting for the hands, without a fade and without keeping
    /// cards in place. The new view's controls still wait for the hands. For tests and tools.
    /// </summary>
    public static readonly XrUiViewTransition None = new(new XrUiViewTransitionConfig(0, 0, 0.0));

    /// <summary>The thresholds.</summary>
    public XrUiViewTransitionConfig Config { get; }

    /// <summary>The view shown now, or null before the first one and after <see cref="Clear"/>.</summary>
    public string? ShownId => shown?.Id;

    /// <summary>The view waiting for the hands, or null.</summary>
    public string? PendingId => pending?.Id;

    /// <summary>Whether the last swap came after <see cref="XrUiViewTransitionConfig.DeferMaxMs"/> with a hand still busy.</summary>
    public bool Forced { get; private set; }

    /// <summary>The node IDs of the view shown now that the view before it had too; empty for the first view.</summary>
    public IReadOnlySet<string> Retained { get; private set; } = new HashSet<string>();

    /// <summary>Whether a hand has an owner in the arbiter.</summary>
    public bool HandsBusy => arbiter != null && (arbiter.Owner(HandSide.Left) != null || arbiter.Owner(HandSide.Right) != null);

    /// <summary>
    /// Queues the view <paramref name="viewId"/> with the node IDs <paramref name="nodeIds"/>. Returns true when it is
    /// shown at once: the first view, or right after <see cref="Clear"/>. Otherwise it waits for the next
    /// <see cref="Update"/>, replacing any view still waiting (the wait is counted from the first view queued).
    /// </summary>
    public bool Submit(string viewId, IReadOnlySet<string> nodeIds)
    {
        var v = new View(viewId, nodeIds);
        if (shown == null && pending == null)
        {
            shown = v;
            Retained = new HashSet<string>();
            Forced = false;
            fades = false;
            return true;
        }
        pending = v;
        return false;
    }

    /// <summary><see cref="Submit(string, IReadOnlySet{string})"/> with <paramref name="doc"/>'s ID and its <see cref="NodeIds"/>.</summary>
    public bool Submit(XrUiDoc doc, XrUiSlot defaultSlot = XrUiSlot.Below) => Submit(doc.Id, NodeIds(doc, defaultSlot));

    /// <summary>Registers <paramref name="owner"/> (an engine of the view shown now): it is released from both hands when the next view is swapped in.</summary>
    public void Own(object owner)
    {
        if (!owners.Contains(owner)) owners.Add(owner);
    }

    /// <summary>
    /// Swaps the waiting view in when the hands are free (no owner in the arbiter, and not <paramref name="busy"/>) or
    /// when it has waited <see cref="XrUiViewTransitionConfig.DeferMaxMs"/>. Returns true on the update that swaps.
    /// </summary>
    public bool Update(long timeMs, bool busy = false)
    {
        if (pending is not View next) return false;
        if (pendingSinceMs == long.MinValue) pendingSinceMs = timeMs;
        bool waiting = busy || HandsBusy;
        if (waiting && timeMs - pendingSinceMs < Config.DeferMaxMs) return false;
        View? old = shown;
        ReleaseOwners();
        var retained = new HashSet<string>();
        if (old != null) foreach (string id in next.Ids) if (old.Ids.Contains(id)) retained.Add(id);
        Retained = retained;
        shown = next;
        pending = null;
        pendingSinceMs = long.MinValue;
        shownAtMs = timeMs;
        Forced = waiting;
        fades = old != null && Config.FadeMs > 0;
        return true;
    }

    /// <summary>How far the view shown now has faded in at <paramref name="timeMs"/>, 0 to 1: 1 for the first view and once the fade is over.</summary>
    public float Fade(long timeMs)
    {
        if (!fades) return 1f;
        return Math.Clamp((float)(timeMs - shownAtMs) / Config.FadeMs, 0f, 1f);
    }

    /// <summary>The opacity at <paramref name="timeMs"/> of a card of the view shown now: 1 when it keeps its place, otherwise <see cref="Fade"/>.</summary>
    public float Alpha(bool keeps, long timeMs) => keeps ? 1f : Fade(timeMs);

    /// <summary>Forgets every view: the next one submitted is shown at once. Releases the owners registered with <see cref="Own"/>.</summary>
    public void Clear()
    {
        ReleaseOwners();
        shown = null;
        pending = null;
        pendingSinceMs = long.MinValue;
        Retained = new HashSet<string>();
        Forced = false;
        fades = false;
    }

    private void ReleaseOwners()
    {
        if (arbiter != null)
        {
            foreach (object o in owners)
            {
                arbiter.Release(HandSide.Left, o);
                arbiter.Release(HandSide.Right, o);
            }
        }
        owners.Clear();
    }

    private sealed record View(string Id, IReadOnlySet<string> Ids);

    /// <summary>
    /// The IDs that identify <paramref name="doc"/>'s nodes across views (docs/render.md, "Node IDs"): a button or a
    /// switch by its action (<c>action:&lt;id&gt;</c>), a value by its data (<c>data:&lt;id&gt;</c>), a card by its slot and
    /// its anchor (<c>card:&lt;slot&gt;:anchor:&lt;id&gt;</c>), or without an anchor by its slot and the first identified
    /// node in it (<c>card:&lt;slot&gt;:&lt;that ID&gt;</c>). A root column's child that is not a card is a card in
    /// <paramref name="defaultSlot"/>. A key that two nodes of the view share identifies neither: it is left out.
    /// </summary>
    public static IReadOnlySet<string> NodeIds(XrUiDoc doc, XrUiSlot defaultSlot = XrUiSlot.Below)
    {
        (HashSet<string> nodes, string?[] cards) = Ids(XrUiCards.Of(doc, defaultSlot, new List<XrUiIssue>()));
        foreach (string? c in cards) if (c != null) nodes.Add(c);
        return nodes;
    }

    /// <summary>The unique node IDs of <paramref name="cards"/> (cards excluded), and each card's ID or null.</summary>
    internal static (HashSet<string> Nodes, string?[] Cards) Ids(IReadOnlyList<XrUiRenderCard> cards)
    {
        var counts = new Dictionary<string, int>(StringComparer.Ordinal);
        var perCard = new List<List<string>>(cards.Count);
        foreach (XrUiRenderCard card in cards)
        {
            var keys = new List<string>();
            foreach (XrUiNode child in card.Children) Keys(child, keys);
            perCard.Add(keys);
            foreach (string k in keys) counts[k] = counts.TryGetValue(k, out int n) ? n + 1 : 1;
        }
        var nodes = new HashSet<string>(counts.Where(p => p.Value == 1).Select(p => p.Key), StringComparer.Ordinal);
        var cardKeys = new string?[cards.Count];
        for (int i = 0; i < cards.Count; i++)
        {
            string slot = cards[i].Slot.ToJson();
            cardKeys[i] = cards[i].AnchorId is string a ? $"card:{slot}:anchor:{a}"
                : perCard[i].FirstOrDefault(nodes.Contains) is string first ? $"card:{slot}:{first}" : null;
        }
        var cardCounts = new Dictionary<string, int>(StringComparer.Ordinal);
        foreach (string? k in cardKeys) if (k != null) cardCounts[k] = cardCounts.TryGetValue(k, out int n) ? n + 1 : 1;
        for (int i = 0; i < cardKeys.Length; i++) if (cardKeys[i] is string k && cardCounts[k] != 1) cardKeys[i] = null;
        return (nodes, cardKeys);
    }

    private static void Keys(XrUiNode node, List<string> output)
    {
        switch (node)
        {
            case XrUiButton b: output.Add("action:" + b.ActionId); break;
            case XrUiToggle t: output.Add("action:" + t.ActionId); break;
            case XrUiValue v: output.Add("data:" + v.DataId); break;
            case XrUiKitNode k:
                if (k.Fallback is { } f) Keys(f, output);
                break;
            default:
                foreach (XrUiNode c in node.Children) Keys(c, output);
                break;
        }
    }

    /// <summary>
    /// Which cards of <paramref name="next"/> keep their place from <paramref name="previous"/>, and
    /// <paramref name="next"/> with those cards at their old poses. A card keeps its place when both views were placed
    /// from the same centre of view, it has the same card ID, slot and size, it moved no more than
    /// <paramref name="maxJumpDeg"/> seen from the eye, and at its old place it overlaps none of the cards that do not
    /// keep theirs.
    /// </summary>
    internal static (XrUiPlacement Placement, bool[] Keeps) Settle(XrUiPlacement? previous, IReadOnlyList<string?> previousIds,
        XrUiPlacement next, IReadOnlyList<string?> nextIds, double maxJumpDeg)
    {
        var keeps = new bool[next.Cards.Count];
        if (previous == null || previous.Head != next.Head) return (next, keeps);
        Vec3 eye = next.Head.Position;
        var from = new int[next.Cards.Count];
        Array.Fill(from, -1);
        var used = new bool[previous.Cards.Count];
        for (int i = 0; i < next.Cards.Count; i++)
        {
            XrUiCardPose card = next.Cards[i];
            if (i >= nextIds.Count || nextIds[i] is not string id) continue;
            if (card.Pose is not Pose3 pose) continue;
            int j = -1;
            for (int k = 0; k < previousIds.Count; k++) if (!used[k] && previousIds[k] == id) { j = k; break; }
            if (j < 0 || j >= previous.Cards.Count) continue;
            XrUiCardPose old = previous.Cards[j];
            if (old.Pose is not Pose3 oldPose) continue;
            if (old.Slot != card.Slot || old.SizeDp != card.SizeDp) continue;
            if (AngleDeg(oldPose.Position - eye, pose.Position - eye) > maxJumpDeg) continue;
            used[j] = true;
            from[i] = j;
            keeps[i] = true;
        }
        // A kept card must not overlap a card placed anew; dropping one places it anew too, so repeat until none does.
        bool changed = true;
        while (changed)
        {
            changed = false;
            for (int i = 0; i < keeps.Length; i++)
            {
                if (!keeps[i]) continue;
                XrUiCardPose old = previous.Cards[from[i]];
                for (int k = 0; k < next.Cards.Count; k++)
                {
                    if (k != i && !keeps[k] && next.Cards[k].Pose != null && Overlaps(old, next.Cards[k]))
                    {
                        keeps[i] = false;
                        changed = true;
                        break;
                    }
                }
            }
        }
        var cards = new List<XrUiCardPose>(next.Cards.Count);
        for (int i = 0; i < next.Cards.Count; i++)
        {
            if (!keeps[i]) { cards.Add(next.Cards[i]); continue; }
            XrUiCardPose o = previous.Cards[from[i]];
            cards.Add(new XrUiCardPose(i, o.Slot, o.AnchorId, o.SizeDp, o.Pose, o.DistanceM, o.MetresPerDp, o.WidthM, o.HeightM,
                o.LeftDeg, o.RightDeg, o.TopDeg, o.BottomDeg, o.NearestToCentreDeg, o.ClearOfKeepOut, o.InRowInstead));
        }
        return (new XrUiPlacement(next.Head, next.Reference, cards, next.SpanHDeg, next.SpanVDeg, next.InBudget, next.ClearOfKeepOut, next.Notes, next.ViewBudgetHDeg), keeps);
    }

    /// <summary>Whether two cards placed from the same centre of view overlap in view (their angular boxes).</summary>
    private static bool Overlaps(XrUiCardPose a, XrUiCardPose b) =>
        Span(a.LeftDeg, a.RightDeg, b.LeftDeg, b.RightDeg) && Span(a.TopDeg, a.BottomDeg, b.TopDeg, b.BottomDeg);

    private static bool Span(double a0, double a1, double b0, double b1) =>
        Math.Min(a0, a1) < Math.Max(b0, b1) && Math.Min(b0, b1) < Math.Max(a0, a1);

    private static double AngleDeg(Vec3 a, Vec3 b)
    {
        float la = a.Length, lb = b.Length;
        if (la < 1e-6f || lb < 1e-6f) return 0.0;
        return Math.Acos(Math.Clamp((double)(a.Dot(b) / (la * lb)), -1.0, 1.0)) * 180 / Math.PI;
    }
}

/// <summary>
/// The arm delay of a new view's controls: clicks count only once <c>armDelayMs</c> has passed since the first update
/// (and since <see cref="Reset"/>) with nothing held, from the next update on, so the release of a press held while
/// waiting counts not. Kotlin's <c>XrUiArmGate</c>.
/// </summary>
internal sealed class XrUiArmGate
{
    private long firstMs = long.MinValue;

    public bool Armed { get; private set; }

    /// <summary>Whether a click on this update counts.</summary>
    public bool Pass(long timeMs, bool holding, long armDelayMs)
    {
        if (Armed) return true;
        if (firstMs == long.MinValue) firstMs = timeMs;
        if (timeMs - firstMs >= armDelayMs && !holding) Armed = true;
        return false;
    }

    public void Reset()
    {
        Armed = false;
        firstMs = long.MinValue;
    }
}
