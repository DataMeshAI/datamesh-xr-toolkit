// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;
using DataMesh.Xr.Themes;
using Godot;

namespace DataMesh.Xr.Nodes;

// Scrolling a long `list` with a hand ray and a pinch (docs/godot.md, "Showing a view"): a list whose items are taller
// than its 280 dp box shows the items wholly inside the box and scrolls the rest in. Label3D has no clip rectangle, so
// an item is drawn whole or not at all.
public partial class XrUiHost
{
    private sealed class ScrollItem
    {
        public required Node3D Face, Controls;
        public double Top, Bottom;
    }

    private sealed class ScrollList
    {
        public required XrUiScroll Scroll;
        public required Node3D Card;
        public required XrButtonGroup Group;
        public required XrUiBox Box;
        public float M, W, H;
        public readonly List<ScrollItem> Items = new();
        public readonly List<XrButton3D> Buttons = new();
        public XrPanel? Thumb;
        public double AppliedDp;
    }

    private readonly List<ScrollList> lists = new();
    private readonly Dictionary<XrButton3D, (ScrollList List, ScrollItem Item)> listed = new();
    // The card being drawn: for each of its boxes in order, the scrolling item it belongs to (or null).
    private ScrollItem?[] boxItem = System.Array.Empty<ScrollItem?>();
    private ScrollList?[] boxList = System.Array.Empty<ScrollList?>();
    private int boxCursor;

    /// <summary>The tuning of list scrolling. Set it before a view is shown.</summary>
    public XrUiScrollConfig ScrollConfig { get; set; } = new();

    /// <summary>The scroll of each list of the current view that has more items than fit its box, in document order.</summary>
    public IReadOnlyList<XrUiScroll> Scrolls
    {
        get
        {
            var output = new XrUiScroll[lists.Count];
            for (int i = 0; i < output.Length; i++) output[i] = lists[i].Scroll;
            return output;
        }
    }

    /// <summary>Called by <c>DrawCard</c> before its boxes: finds the lists to scroll and makes their items' holders.</summary>
    private void BeginScroll(List<XrUiBox> boxes, Node3D card, XrButtonGroup group, float m, float w, float h)
    {
        boxCursor = 0;
        boxItem = new ScrollItem?[boxes.Count];
        boxList = new ScrollList?[boxes.Count];
        for (int i = 0; i < boxes.Count; i++)
        {
            if (boxes[i].Node is not XrUiList) continue;
            XrUiBox box = boxes[i];
            // Its items: the boxes after it that are nested deeper, each of its children starting one.
            var items = new List<(int First, int Last, double Top, double Bottom)>();
            int k = i + 1;
            for (; k < boxes.Count && boxes[k].Depth > box.Depth; k++)
            {
                XrUiBox b = boxes[k];
                double top = b.Y - box.Y, bottom = top + b.Height;
                if (b.Depth == box.Depth + 1) items.Add((k, k, top, bottom));
                else if (items.Count > 0) items[^1] = (items[^1].First, k, items[^1].Top, System.Math.Max(items[^1].Bottom, bottom));
            }
            double content = items.Count > 0 ? items[^1].Bottom : 0;
            var scroll = new XrUiScroll(box.Height, content, ScrollConfig);
            if (scroll.Scrollable)
            {
                var list = new ScrollList { Scroll = scroll, Card = card, Group = group, Box = box, M = m, W = w, H = h };
                foreach ((int first, int last, double top, double bottom) in items)
                {
                    var face = new Node3D { Name = $"List{lists.Count}Item{list.Items.Count}" };
                    var controls = new Node3D { Name = face.Name };
                    card.AddChild(face);
                    group.AddChild(controls);
                    var item = new ScrollItem { Face = face, Controls = controls, Top = top, Bottom = bottom };
                    list.Items.Add(item);
                    for (int j = first; j <= last; j++)
                    {
                        boxItem[j] = item;
                        boxList[j] = list;
                    }
                }
                // A thin bar in the card's padding beside the list: where the box is in the content.
                XrColors c = XrStyle.Theme.Colors;
                list.Thumb = XrPanel.Create(new Vector2(3 * m, (float)(box.Height * box.Height / scroll.ContentDp) * m), 1.5f * m, c.Meta.ToGodot(), c.Meta.ToGodot());
                list.Thumb.Name = $"List{lists.Count}Scrollbar";
                list.Thumb.BorderWidth = 0;
                card.AddChild(list.Thumb);
                lists.Add(list);
                ApplyScroll(list);
            }
            i = k - 1;
        }
    }

    /// <summary>
    /// Called by <c>DrawCard</c> after each box: moves what the box drew (the card's children from
    /// <paramref name="drawn"/>, the group's from <paramref name="drawnControls"/>) into its list item's holders, and
    /// lists its controls for focus and the screen reader.
    /// </summary>
    private void AfterBox(XrUiBox b, Node3D card, XrButtonGroup group, int drawn, int drawnControls)
    {
        int at = boxCursor++;
        for (int i = drawnControls; i < group.GetChildCount(); i++)
        {
            if (group.GetChild(i) is not XrButton3D button) continue;
            focusOrder.Add(button);
            if (b.Node is XrUiButton bn) AttachAccessibility(button, bn);
            else AttachAccessibility(button, null);
        }
        if (at >= boxItem.Length || boxItem[at] is not ScrollItem item || boxList[at] is not ScrollList list) return;
        Reparent(card, drawn, item.Face);
        int before = list.Buttons.Count;
        for (int i = drawnControls; i < group.GetChildCount(); i++)
            if (group.GetChild(i) is XrButton3D button) list.Buttons.Add(button);
        Reparent(group, drawnControls, item.Controls);
        for (int i = before; i < list.Buttons.Count; i++) listed[list.Buttons[i]] = (list, item);
        ApplyScroll(list);
    }

    private static void Reparent(Node from, int first, Node3D to)
    {
        var moved = new List<Node>();
        for (int i = first; i < from.GetChildCount(); i++)
        {
            Node child = from.GetChild(i);
            if (child != to) moved.Add(child);
        }
        foreach (Node child in moved)
        {
            from.RemoveChild(child);
            to.AddChild(child);
        }
    }

    /// <summary>Draws <paramref name="list"/> at its offset: the items wholly inside the box, moved up by the offset; the others hidden.</summary>
    private static void ApplyScroll(ScrollList list)
    {
        XrUiScroll s = list.Scroll;
        list.AppliedDp = s.OffsetDp;
        float up = (float)s.OffsetDp * list.M;
        foreach (ScrollItem item in list.Items)
        {
            bool shown = s.Shows(item.Top, item.Bottom);
            item.Face.Visible = item.Controls.Visible = shown;
            item.Face.Position = item.Controls.Position = new Vector3(0, up, 0);
        }
        if (list.Thumb is XrPanel thumb)
        {
            XrUiBox box = list.Box;
            double thumbDp = box.Height * box.Height / s.ContentDp;
            double topDp = box.Y + (box.Height - thumbDp) * (s.MaxOffsetDp > 0 ? s.OffsetDp / s.MaxOffsetDp : 0);
            float x = (float)(box.X + box.Width + XrUiMetrics.CardPadding / 2) * list.M - list.W / 2;
            float y = list.H / 2 - (float)(topDp + thumbDp / 2) * list.M;
            thumb.Position = new Vector3(x, y, 0.001f);
        }
    }

    /// <summary>Each frame: feeds every far pointer to every scrolling list, and keeps a dragging list's controls from being pressed.</summary>
    private void UpdateScroll()
    {
        foreach (ScrollList list in lists)
        {
            if (!list.Card.IsVisibleInTree()) continue;
            bool changed = false;
            Transform3D toCard = list.Card.GlobalTransform.AffineInverse();
            foreach (XrFarPointer pointer in XrFarPointer.All)
            {
                FarPointerResult? r = pointer.Result;
                double? y = null;
                bool over = false;
                if (r?.Ray is Ray3 ray && !pointer.NearActive)
                {
                    Vector3 o = toCard * ray.Origin.ToGodot(), d = toCard.Basis * ray.Direction.ToGodot();
                    // The card's plane, from its front.
                    if (o.Z > 0 && d.Z < 0)
                    {
                        Vector3 p = o + d * (-o.Z / d.Z);
                        double xDp = (p.X + list.W / 2) / list.M, yDp = (list.H / 2 - p.Y) / list.M - list.Box.Y;
                        y = yDp;
                        over = pointer.HitGroup == list.Group && xDp >= list.Box.X && xDp <= list.Box.X + list.Box.Width && yDp >= 0 && yDp <= list.Box.Height;
                    }
                }
                changed |= list.Scroll.Update(pointer.Side, y, r?.Pinching ?? false, over);
            }
            // Also an offset the app set (XrUiScroll.Set).
            if (changed || list.Scroll.OffsetDp != list.AppliedDp) ApplyScroll(list);
            bool dragging = list.Scroll.Dragging;
            foreach (XrButton3D b in list.Buttons) b.Suppressed = dragging;
            // A pinch that began on the list is the list's (a press or a scroll), never a stick.
            if (list.Scroll.Owner is HandSide side) XrHandClaims.Claim(side);
        }
    }

    /// <summary>Scrolls the list <paramref name="button"/> is in so it shows (for key focus).</summary>
    private void ScrollIntoView(XrButton3D button)
    {
        if (!listed.TryGetValue(button, out var at)) return;
        if (at.List.Scroll.EnsureVisible(at.Item.Top, at.Item.Bottom)) ApplyScroll(at.List);
    }

    private void ClearScroll()
    {
        lists.Clear();
        listed.Clear();
        boxItem = System.Array.Empty<ScrollItem?>();
        boxList = System.Array.Empty<ScrollList?>();
        boxCursor = 0;
    }
}
