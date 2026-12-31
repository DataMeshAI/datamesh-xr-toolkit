// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using DataMesh.Xr.Input;
using DataMesh.Xr.Nodes;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;
using Godot;
using Pose = DataMesh.Xr.Nodes.XrHandSim.HandPose;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// The renderer's list scrolling, key focus and screen-reader steps in the engine, with simulated hands on the 16 ms
/// virtual clock: a long list shows the items that fit and scrolls with a far ray and a pinch (a drag past the slop
/// presses nothing, even a hold button held still afterwards); the focus keys move the focus and scroll it into view; the
/// confirm key clicks a button on release and holds a hold button (a short press, an echo, another key, the window losing
/// focus and a new view all run nothing); the screen reader's arm and confirm actions run a hold button in two steps.
/// </summary>
public partial class UiFocusScrollTest : XrTest
{
    private XrHandSim sim = null!;

    private const string View = """
        {"schema":"datamesh-xr-ui/1.0","id":"long","root":{"type":"card","children":[
          {"type":"text","role":"title","text":"Choose a pump"},
          {"type":"button","label":"Top","action":"view.top"},
          {"type":"list","children":[
            {"type":"button","label":"Pump 0","action":"pick.0"},{"type":"button","label":"Pump 1","action":"pick.1"},
            {"type":"button","label":"Pump 2","action":"pick.2"},{"type":"button","label":"Pump 3","action":"pick.3"},
            {"type":"button","label":"Pump 4","action":"pick.4"},{"type":"button","label":"Pump 5","action":"pick.5"},
            {"type":"button","label":"Pump 6","action":"pick.6"},{"type":"button","label":"Pump 7","action":"pick.7"},
            {"type":"button","label":"Discard","action":"line.discard"}]},
          {"type":"row","children":[{"type":"button","label":"Done","action":"view.done"},{"type":"button","label":"Stop","action":"line.stop"}]}]}}
        """;

    /// <inheritdoc />
    protected override async Task Run()
    {
        sim = new XrHandSim { KeyboardEnabled = false };
        AddChild(sim);
        sim.FixedStepMs = 16;
        var calls = new List<XrActionCall>();
        var actions = new XrActionRegistry();
        for (int i = 0; i < 8; i++) actions.Register(new XrAction($"pick.{i}", XrUiConfirm.None, calls.Add));
        actions.Register(new XrAction("view.done", XrUiConfirm.None, calls.Add));
        actions.Register(new XrAction("view.top", XrUiConfirm.None, calls.Add));
        actions.Register(new XrAction("line.stop", XrUiConfirm.Hold, calls.Add));
        actions.Register(new XrAction("line.discard", XrUiConfirm.Hold, calls.Add));
        var pointer = new XrFarPointer { Side = HandSide.Right };
        AddChild(pointer);
        var host = new XrUiHost { Sounds = false };
        AddChild(host);
        host.Configure(actions, new MutableXrUiData());
        var stick = new XrPinchStick { Side = HandSide.Right, FollowCamera = false };
        AddChild(stick);
        int stickStarts = 0;
        stick.Started += () => stickStarts++;
        sim.SetHand(true, new Vector3(-0.4f, -0.5f, 0), Pose.Open);
        sim.SetHand(false, new Vector3(0.4f, -0.5f, 0), Pose.Open);
        Check("the long list is shown", await host.Submit(View));
        await Settle(host);
        XrButton3D B(string label) => host.Buttons.Single(b => b.Node.Label == label).Button;

        // The list shows the items that fit its box; the rest are hidden and cannot be pressed.
        Check("one list scrolls", host.Scrolls.Count == 1 && host.Scrolls[0].Scrollable && host.Scrolls[0].OffsetDp == 0, host.Scrolls.Count);
        XrUiScroll scroll = host.Scrolls[0];
        Check("the first items show, the last ones do not", B("Pump 0").IsVisibleInTree() && !B("Discard").IsVisibleInTree() && !B("Pump 7").IsVisibleInTree());
        Check("the scroll bar is drawn", host.Cards[0].FindChild("List0Scrollbar", true, false) != null);
        Check("controls outside the list show", B("Done").IsVisibleInTree() && B("Stop").IsVisibleInTree());

        // Hidden items take no hits: at offset 0 the items below the box lie over the row under it, which still clicks
        // by ray and by poke.
        await Aim(B("Done").GlobalPosition, false, 6);
        await Aim(B("Done").GlobalPosition, true, 4);
        await Aim(B("Done").GlobalPosition, false, 3);
        Check("a far pinch reaches the row under the hidden items", calls.Count == 1 && calls[0].ActionId == "view.done", string.Join(", ", calls));
        await Aim(new Vector3(0.6f, 0.4f, -1f), false, 20);
        await Poke(B("Done"));
        Check("a poke reaches it too", calls.Count == 2 && calls[1].ActionId == "view.done", string.Join(", ", calls));
        calls.Clear();
        await Aim(new Vector3(0.6f, 0.4f, -1f), false, 20);

        // A pinch on an item without moving clicks it, as before.
        await Aim(B("Pump 1").GlobalPosition, false, 6);
        await Aim(B("Pump 1").GlobalPosition, true, 4);
        await Aim(B("Pump 1").GlobalPosition, false, 3);
        Check("a pinch without a drag clicks the item", calls.Count == 1 && calls[0].ActionId == "pick.1", string.Join(", ", calls));
        calls.Clear();

        // A pinch dragged up the list scrolls it and presses nothing. (It starts within the click's debounce, so it
        // presses nothing even before the drag: the list still keeps the hand from starting a stick.)
        Vector3 start = B("Pump 1").GlobalPosition;
        await Aim(start, false, 6);
        await Aim(start, true, 3);
        for (int i = 1; i <= 20; i++) await Aim(start + new Vector3(0, 0.006f * i, 0), true, 1);
        Check("the drag scrolls", scroll.OffsetDp > 50 && scroll.Dragging, scroll.OffsetDp);
        Check("a drag is not a stick", stickStarts == 0, stickStarts);
        await Aim(start + new Vector3(0, 0.12f, 0), false, 3);
        Check("a drag clicks nothing", calls.Count == 0 && !scroll.Dragging, string.Join(", ", calls));
        Check("later items come in, earlier ones go", B("Pump 7").IsVisibleInTree() || !B("Pump 0").IsVisibleInTree(), scroll.OffsetDp);
        // Dragged down past the top, it stops at the first item.
        start = B(host.Buttons.First(b => b.Button.IsVisibleInTree() && b.Node.ActionId.StartsWith("pick")).Node.Label).GlobalPosition;
        await Aim(start, false, 6);
        await Aim(start, true, 3);
        for (int i = 1; i <= 40; i++) await Aim(start - new Vector3(0, 0.006f * i, 0), true, 1);
        await Aim(start - new Vector3(0, 0.24f, 0), false, 3);
        Check("the offset is clamped to the content", scroll.OffsetDp == 0 && calls.Count == 0, scroll.OffsetDp);

        // A hold button in the list: a pinch on it that drags, then stays, runs nothing.
        scroll.Set(scroll.MaxOffsetDp);
        await Frames(2);
        Check("a scroll set in code shows the last item", B("Discard").IsVisibleInTree() && !B("Pump 0").IsVisibleInTree());
        // The items scrolled out above the box lie over the button above the list, which still clicks.
        await Aim(B("Top").GlobalPosition, false, 20);
        await Aim(B("Top").GlobalPosition, true, 4);
        await Aim(B("Top").GlobalPosition, false, 3);
        Check("a far pinch reaches the button above the hidden items", calls.Count == 1 && calls[0].ActionId == "view.top", string.Join(", ", calls));
        calls.Clear();
        await Aim(new Vector3(0.6f, 0.4f, -1f), false, 20);
        Vector3 discard = B("Discard").GlobalPosition;
        await Aim(discard, false, 6);
        await Aim(discard, true, 3);
        // Up, past the slop: the list is at its end, so nothing moves, but the drag still keeps the button from firing.
        for (int i = 1; i <= 4; i++) await Aim(discard + new Vector3(0, 0.003f * i, 0), true, 1);
        await Aim(discard + new Vector3(0, 0.012f, 0), true, 60);
        Check("a drag at the end of the list moves nothing", scroll.OffsetDp == scroll.MaxOffsetDp && scroll.Dragging);
        await Aim(discard + new Vector3(0, 0.012f, 0), false, 3);
        Check("a drag on a hold button never fires it", calls.Count == 0, string.Join(", ", calls));
        await Aim(discard, false, 20);
        // Held still, the same button fires once.
        await Aim(discard, true, 60);
        await Aim(discard, false, 3);
        Check("a still pinch holds a list button", calls.Count == 1 && calls[0].ActionId == "line.discard" && calls[0].ConfirmedWith == XrConfirmInput.PointerHold,
            string.Join(", ", calls));
        calls.Clear();
        await Aim(new Vector3(0.6f, 0.4f, -1f), false, 6);

        // Key focus: nothing focused until the first focus key; then document order, scrolling the focus into view.
        host.CancelConfirmation();
        Check("a new view has no focus", (await Reshow(host)).FocusedControl == null);
        scroll = host.Scrolls[0];
        Push(Action("ui_down"));
        Check("the first focus key focuses the first control", host.FocusedControl == B("Top") && B("Top").Focused);
        await Frames(1);
        Check("the focused border is wider", B("Top").Face.BorderWidth > B("Done").Face.BorderWidth);
        for (int i = 0; i < 9; i++) Push(Action("ui_down"));
        await Frames(1);
        Check("focus moved to the last item scrolls it into view", host.FocusedControl == B("Discard") && B("Discard").IsVisibleInTree() && scroll.OffsetDp > 0, scroll.OffsetDp);
        Push(Action("ui_up"));
        Push(Action("ui_up"));
        Check("ui_up goes back", host.FocusedControl == B("Pump 6"));

        // The confirm key clicks a button on its release, once.
        Push(Enter(true));
        await Frames(2);
        Check("no click while the key is down", calls.Count == 0);
        Push(Enter(false));
        await Frames(2);
        Check("the release clicks the focused button", calls.Count == 1 && calls[0].ActionId == "pick.6" && calls[0].ConfirmedWith == null, string.Join(", ", calls));
        calls.Clear();

        // A hold button: a short press runs nothing, a full hold runs it once, by the key.
        for (int i = 0; i < 4; i++) Push(Action("ui_focus_next"));
        XrButton3D stop = B("Stop");
        Check("focus reaches Stop", host.FocusedControl == stop);
        Push(Enter(true));
        await Frames(10);
        Push(Enter(false));
        await Frames(3);
        Check("a short key press runs nothing", calls.Count == 0, string.Join(", ", calls));
        Push(Enter(true));
        await Frames(20);
        Check("the hold bar fills while the key is held", stop.Progress > 0.2f && stop.Progress < 1f, stop.Progress);
        for (int i = 0; i < 40; i++) { Push(Enter(true, echo: true)); await Frames(1); }
        Check("a full key hold runs it once, confirmed by the key", calls.Count == 1 && calls[0].ActionId == "line.stop"
            && calls[0].ConfirmedBy == XrUiConfirm.Hold && calls[0].ConfirmedWith == XrConfirmInput.KeyHold, string.Join(", ", calls));
        Push(Enter(false));
        await Frames(3);
        calls.Clear();

        // A key already down before the focus came never starts a hold: its echoes are ignored.
        Push(Action("ui_left"));
        Check("focus on Done", host.FocusedControl == B("Done"));
        Push(Enter(true));
        Push(Action("ui_right"));
        for (int i = 0; i < 50; i++) { Push(Enter(true, echo: true)); await Frames(1); }
        Push(Enter(false));
        await Frames(3);
        Check("a key held across a focus move runs nothing", calls.Count == 0 && host.FocusedControl == stop && stop.Progress == 0, string.Join(", ", calls));

        // Another key, the window losing focus and a new view cancel a hold.
        Push(Enter(true));
        await Frames(10);
        Push(new InputEventKey { Keycode = Key.A, PhysicalKeycode = Key.A, Pressed = true });
        for (int i = 0; i < 50; i++) { Push(Enter(true, echo: true)); await Frames(1); }
        Push(Enter(false));
        await Frames(3);
        Check("another key cancels the hold", calls.Count == 0, string.Join(", ", calls));
        Push(Enter(true));
        await Frames(10);
        host.Notification((int)Node.NotificationApplicationFocusOut);
        for (int i = 0; i < 50; i++) { Push(Enter(true, echo: true)); await Frames(1); }
        Push(Enter(false));
        await Frames(3);
        Check("the window losing focus cancels the hold", calls.Count == 0, string.Join(", ", calls));
        Push(Enter(true));
        await Frames(10);
        await Reshow(host);
        Push(Action("ui_up"));
        Check("the new view's Stop is focused", host.FocusedControl == B("Stop"));
        for (int i = 0; i < 60; i++) { Push(Enter(true, echo: true)); await Frames(1); }
        Push(Enter(false));
        await Frames(3);
        Check("a key held across a new view runs nothing", calls.Count == 0 && B("Stop").Progress == 0, string.Join(", ", calls));

        // The screen reader's two steps: arm, then confirm. A click does nothing.
        GD.Print($"AccessibilityServer.IsSupported() = {AccessibilityServer.IsSupported()}");
        host.AccessibilityConfirm = new XrUiAccessibilityConfirm(l => $"{l}, needs confirmation", l => $"Confirm {l}", "Cancel", l => $"Choose Confirm {l} to finish");
        XrUiButton stopNode = host.Buttons.Single(b => b.Node.Label == "Stop").Node;
        Check("every control has an accessibility element", host.FocusOrder.All(c => c.GetNodeOrNull("Accessible") != null), host.FocusOrder.Count);
        IReadOnlyList<XrUiAccessibilityAction> offered = host.AccessibilityActions(stopNode);
        Check("a hold button offers arm", offered.Count == 1 && offered[0].Name == "Stop, needs confirmation", string.Join(", ", offered.Select(a => a.Name)));
        Check("a click on it does nothing", !B("Stop").ActivateByKey() && calls.Count == 0);
        offered[0].Run();
        await Frames(2);
        var bar = host.GetNode<XrMessageBar>("Prompt");
        Check("arming shows the prompt", host.AwaitingConfirmation == "Stop" && bar.Visible && bar.CurrentText == "Choose Confirm Stop to finish", bar.CurrentText);
        offered = host.AccessibilityActions(stopNode);
        Check("then it offers confirm and cancel", offered.Select(a => a.Name).SequenceEqual(new[] { "Confirm Stop", "Cancel" }), string.Join(", ", offered.Select(a => a.Name)));
        Check("a voice confirm word does not run it", !host.OnUnmatchedSpeech("Confirm") && host.AwaitingConfirmation == "Stop");
        offered[0].Run();
        await Frames(2);
        Check("confirm runs it, confirmed by the screen reader", calls.Count == 1 && calls[0].ConfirmedWith == XrConfirmInput.Accessibility && !bar.Visible,
            string.Join(", ", calls));

        // A card kept across a view change (the same view again, from the same head, on the Aura's limits) keeps its
        // pose only: as in Kotlin, where the card's contents are drawn anew for each view, its list's scroll and the
        // focus start fresh.
        host.QueueFree();
        var placed = new XrUiHost { Sounds = false, HeadOverride = Transform3D.Identity };
        AddChild(placed);
        // Placed by the limits, but not checked: the industrial profile refuses a list this long (V-LAYOUT-002, V-TGT-002).
        placed.Configure(actions, new MutableXrUiData(), LayoutLimits.Of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).OrThrow(),
            check: (_, _) => System.Array.Empty<XrUiIssue>());
        var refused = new List<XrUiRejection>();
        placed.OnRejected += refused.Add;
        Check("the long list is shown on the Aura's limits", await placed.Submit(View), refused.FirstOrDefault());
        await Settle(placed);
        Vector3 cardAt = placed.Cards[0].GlobalPosition;
        placed.Scrolls[0].Set(100);
        placed.MoveFocus(1);
        await Frames(2);
        Check("scrolled and focused before the change", placed.Scrolls[0].OffsetDp == 100 && placed.FocusedControl != null);
        Check("the same view again is shown", await placed.Submit(View), refused.FirstOrDefault());
        Check("its card is kept in place", placed.KeptCards.Count == 1 && placed.KeptCards[0] && placed.Cards[0].GlobalPosition.DistanceTo(cardAt) < 1e-5f,
            placed.Cards[0].GlobalPosition);
        Check("the kept card's list starts at the top, with no focus", placed.Scrolls.Count == 1 && placed.Scrolls[0].OffsetDp == 0 && placed.FocusedControl == null
            && placed.FocusOrder.All(c => !c.Focused), placed.Scrolls.Count > 0 ? placed.Scrolls[0].OffsetDp : -1);
    }

    private async Task<XrUiHost> Reshow(XrUiHost host)
    {
        Check("the view is shown again", await host.Submit(View));
        await Settle(host);
        return host;
    }

    private async Task Poke(XrButton3D b)
    {
        Transform3D t = b.GlobalTransform;
        for (float z = 0.04f; z >= -0.012f; z -= 0.004f) { sim.SetHand(false, t * new Vector3(0, 0, z), Pose.Point); await Frames(1); }
        for (float z = -0.012f; z <= 0.04f; z += 0.004f) { sim.SetHand(false, t * new Vector3(0, 0, z), Pose.Point); await Frames(1); }
        sim.SetHand(false, new Vector3(0.4f, -0.5f, 0), Pose.Open);
        await Frames(5);
    }

    private void Push(InputEvent e)
    {
        GetViewport().PushInput(e);
        e.Dispose();
    }

    private static InputEventAction Action(string name) => new() { Action = name, Pressed = true };

    private static InputEventKey Enter(bool pressed, bool echo = false) =>
        new() { Keycode = Key.Enter, PhysicalKeycode = Key.Enter, Pressed = pressed, Echo = echo };

    private async Task Settle(XrUiHost host)
    {
        for (int i = 0; i < 60 && host.Arming; i++) await Frames(1);
    }

    private async Task Aim(Vector3 at, bool pinch, int frames)
    {
        for (int i = 0; i < frames; i++)
        {
            sim.AimAt(false, at, pinch);
            await Frames(1);
        }
    }
}
