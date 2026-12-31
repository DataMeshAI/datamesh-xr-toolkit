// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System.Collections.Generic;
using DataMesh.Xr.Spec;

namespace DataMesh.Xr.Render;

/// <summary>
/// One card of a view as the renderer shows it: its slot (the default slot filled in), its anchor and the nodes on it.
/// A kit node's fallback that is not a card sits alone on a card in the default slot.
/// </summary>
/// <param name="Slot">The card's slot.</param>
/// <param name="AnchorId">The card's <c>anchor</c>, or null.</param>
/// <param name="Children">The nodes on the card, in order.</param>
public sealed record XrUiRenderCard(XrUiSlot Slot, string? AnchorId, IReadOnlyList<XrUiNode> Children)
{
    /// <summary>The card as a card node, for the layout estimate (<see cref="XrUiLayout.SizeDp(XrUiNode, double, IReadOnlyCollection{string}?)"/>).</summary>
    public XrUiCard AsNode() => new(Slot, AnchorId, Children);
}

/// <summary>
/// The cards of a view and the renderer's own check (docs/render.md, "Checks"), as Kotlin's toolkit-render computes
/// them: every node the renderer cannot draw must have a fallback. No kit renderer is installed, so every kit node
/// needs one (<c>render.unsupported</c> otherwise, at the node's <c>type</c>). Pure C#, not per frame.
/// </summary>
public static class XrUiCards
{
    /// <summary>The issue code of a node the renderer cannot draw.</summary>
    public const string Unsupported = "render.unsupported";

    /// <summary>
    /// The cards of <paramref name="doc"/> in document order, with <paramref name="defaultSlot"/> for cards without a
    /// slot; every node the renderer cannot draw is added to <paramref name="issues"/>.
    /// </summary>
    public static List<XrUiRenderCard> Of(XrUiDoc doc, XrUiSlot defaultSlot, List<XrUiIssue> issues)
    {
        var cards = new List<XrUiRenderCard>();
        void Card(XrUiCard node, string path)
        {
            for (int i = 0; i < node.Children.Count; i++) Drawable(node.Children[i], $"{path}.children[{i}]", issues);
            cards.Add(new XrUiRenderCard(node.Slot ?? defaultSlot, node.AnchorId, node.Children));
        }
        switch (doc.Root)
        {
            case XrUiCard root:
                Card(root, "root");
                break;
            case XrUiColumn column:
                for (int i = 0; i < column.Children.Count; i++)
                {
                    XrUiNode child = column.Children[i];
                    string path = $"root.children[{i}]";
                    XrUiNode? shown = child;
                    if (child is XrUiKitNode kit)
                    {
                        shown = kit.Fallback;
                        if (shown == null) Unsupport(kit, path, issues);
                    }
                    switch (shown)
                    {
                        case null:
                            break;
                        case XrUiCard c:
                            Card(c, ReferenceEquals(c, child) ? path : path + ".fallback");
                            break;
                        default:
                            Drawable(shown, path + ".fallback", issues);
                            cards.Add(new XrUiRenderCard(defaultSlot, null, new[] { shown }));
                            break;
                    }
                }
                break;
            default:
                issues.Add(new XrUiIssue(XrUiSeverity.Error, Unsupported, "root", "the root must be a card or a column", 0, 0));
                break;
        }
        return cards;
    }

    /// <summary>The node a renderer without kits draws for <paramref name="node"/>: itself, or its fallback for a kit node.</summary>
    public static XrUiNode? Shown(XrUiNode node) => node is XrUiKitNode k ? k.Fallback is { } f ? Shown(f) : null : node;

    private static void Drawable(XrUiNode node, string path, List<XrUiIssue> issues)
    {
        if (node is XrUiKitNode kit)
        {
            if (kit.Fallback is not { } fallback) { Unsupport(kit, path, issues); return; }
            Drawable(fallback, path + ".fallback", issues);
            return;
        }
        for (int i = 0; i < node.Children.Count; i++) Drawable(node.Children[i], $"{path}.children[{i}]", issues);
    }

    private static void Unsupport(XrUiKitNode node, string path, List<XrUiIssue> issues) =>
        issues.Add(new XrUiIssue(XrUiSeverity.Error, Unsupported, path + ".type",
            $"\"{node.Type}\" is not installed in this renderer and has no fallback: add a fallback of core nodes", 0, 0));
}
