// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using System.Threading.Tasks;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// The view transition of <see cref="XrUiHost"/> (docs/render.md, "Switching views"), as Kotlin's host has it: a checked
/// view waits while a hand is busy, the old view's owners are released, a card with the same ID that has not moved keeps
/// its place, and the other cards fade in, taking no pointer input until they have.
/// </summary>
public partial class XrUiHost
{
    private XrUiView? pendingView;
    private TaskCompletionSource<bool>? pendingShown;
    private XrUiPlacement? lastPlacement;
    private string?[] lastCardIds = System.Array.Empty<string?>();
    private bool fadesIn;
    private bool settles;
    private bool[] keptCards = System.Array.Empty<bool>();

    /// <summary>
    /// How a new view replaces the shown one: by default an <see cref="XrUiViewTransition"/> without an arbiter, which
    /// waits only while a finger or pinch holds one of the view's controls down, and fades the new view's cards in. Give
    /// it the app's <see cref="Interaction.InputArbiter"/> (<c>new XrUiViewTransition(arbiter: arbiter)</c>) so a view
    /// also waits while another engine (a hand menu, a stick, an object being moved) has a hand.
    /// <see cref="XrUiViewTransition.None"/> swaps at once without a fade. Set it before the first submit.
    /// </summary>
    public XrUiViewTransition Transition { get; set; } = new();

    /// <summary>The ID of a checked view waiting for the hands, or null.</summary>
    public string? PendingViewId => pendingView?.Doc.Id;

    /// <summary>Whether the cards of the current view are still fading in (they take no pointer input until they have).</summary>
    public bool FadingIn { get; private set; }

    /// <summary>Which cards of the current view kept their place from the view before (by index): they do not fade.</summary>
    public IReadOnlyList<bool> KeptCards => keptCards;

    /// <summary>Offers a checked view to <see cref="Transition"/>; the task says whether it was shown (false when a later view or a clear replaced it).</summary>
    private Task<bool> Offer(XrUiView view)
    {
        CancelPending();
        XrUiViewTransition tr = Transition;
        if (ReferenceEquals(tr, XrUiViewTransition.None)) return Swap(view, fades: false, fromPrevious: false);
        (HashSet<string> nodes, string?[] ids) = XrUiViewTransition.Ids(view.Cards);
        foreach (string? id in ids) if (id != null) nodes.Add(id);
        if (tr.Submit(view.Doc.Id, nodes)) return Swap(view, fades: false, fromPrevious: false);
        pendingView = view;
        pendingShown = new TaskCompletionSource<bool>();
        Task<bool> shown = pendingShown.Task;
        StepTransition();
        return shown;
    }

    /// <summary>Swaps the waiting view in when <see cref="Transition"/> lets it (called every frame while one waits).</summary>
    private void StepTransition()
    {
        if (pendingView is not XrUiView next) return;
        if (!Transition.Update(XrHandSource.Clock(), HoldingControl())) return;
        TaskCompletionSource<bool>? done = pendingShown;
        pendingView = null;
        pendingShown = null;
        Swap(next, fades: Transition.Config.FadeMs > 0, fromPrevious: true);
        done?.TrySetResult(true);
    }

    /// <summary>Shows <paramref name="view"/>: <paramref name="fromPrevious"/> when the transition swapped it in for a view shown before (its cards may keep their place).</summary>
    private Task<bool> Swap(XrUiView view, bool fades, bool fromPrevious)
    {
        fadesIn = fades;
        settles = fromPrevious;
        Show(view);
        EmitSignal(SignalName.ViewShown, view.Doc.Id);
        return Task.FromResult(true);
    }

    /// <summary>Drops the waiting view, if any: its submit returns false.</summary>
    private void CancelPending()
    {
        pendingView = null;
        TaskCompletionSource<bool>? done = pendingShown;
        pendingShown = null;
        done?.TrySetResult(false);
    }

    /// <summary>Forgets the transition's views and the last placement (on <see cref="Clear"/> and <see cref="Configure"/>).</summary>
    private void ResetTransition()
    {
        CancelPending();
        if (!ReferenceEquals(Transition, XrUiViewTransition.None)) Transition.Clear();
        lastPlacement = null;
        lastCardIds = System.Array.Empty<string?>();
        fadesIn = false;
        settles = false;
        FadingIn = false;
    }

    /// <summary>Whether a finger or pinch holds one of the current view's controls down: its engines have a hand.</summary>
    private bool HoldingControl()
    {
        foreach (var b in buttons) if (b.Button.RawDown) return true;
        foreach (var t in toggles) if (t.Button.RawDown) return true;
        return false;
    }

    /// <summary>
    /// The cards of the view being built that keep their place from the last one (by index), and the placement with
    /// those cards at their old poses: same card ID, slot and size, placed from the same centre of view, moved no more
    /// than <see cref="XrUiViewTransitionConfig.MaxJumpDeg"/> and overlapping no card placed anew. Without limits (no
    /// poses), a card keeps its place when its ID is in both views.
    /// </summary>
    private XrUiPlacement? Settle(XrUiView view, XrUiPlacement? placement)
    {
        string?[] ids = XrUiViewTransition.Ids(view.Cards).Cards;
        keptCards = new bool[view.Cards.Count];
        XrUiViewTransition tr = Transition;
        if (settles && !ReferenceEquals(tr, XrUiViewTransition.None))
        {
            if (placement != null)
            {
                (placement, keptCards) = XrUiViewTransition.Settle(lastPlacement, lastCardIds, placement, ids, tr.Config.MaxJumpDeg);
            }
            else
            {
                for (int i = 0; i < ids.Length; i++) keptCards[i] = ids[i] is string id && tr.Retained.Contains(id);
            }
        }
        lastPlacement = placement;
        lastCardIds = ids;
        FadingIn = fadesIn && System.Array.IndexOf(keptCards, false) >= 0;
        return placement;
    }

    /// <summary>Whether the controls on <paramref name="card"/> wait for the fade.</summary>
    private bool FadeLocked(Node3D? card)
    {
        if (!FadingIn) return false;
        int i = card == null ? -1 : cards.IndexOf(card);
        return i < 0 || i >= keptCards.Length || !keptCards[i];
    }

    /// <summary>Advances the fade; at its end the cards take pointer input again (once armed).</summary>
    private void UpdateFade()
    {
        if (!FadingIn) return;
        float alpha = Transition.Fade(XrHandSource.Clock());
        ApplyFade(alpha);
        if (alpha < 1f) return;
        FadingIn = false;
        SetLocked(Arming);
    }

    private void ApplyFade(float alpha)
    {
        for (int i = 0; i < cards.Count; i++)
        {
            if (i < keptCards.Length && keptCards[i]) continue;
            Opacity(cards[i], alpha);
        }
    }

    /// <summary>Sets the opacity of everything drawn under <paramref name="node"/>: panels by their shader's <c>opacity</c>, the rest by its transparency.</summary>
    private static void Opacity(Node node, float alpha)
    {
        if (node is XrPanel p) p.Material.SetShaderParameter("opacity", alpha);
        else if (node is GeometryInstance3D g) g.Transparency = 1f - alpha;
        foreach (Node child in node.GetChildren()) Opacity(child, alpha);
    }
}
