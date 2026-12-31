// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using Godot;

namespace DataMesh.Xr.Nodes;

// Key focus for the view's controls (docs/godot.md, "Showing a view"), for a keyboard, a D-pad or a game pad: Godot's
// UI focus belongs to Control nodes, and the view's controls are 3D nodes, so the host keeps its own focus and reads
// Godot's ui_* input actions. A button that needs a confirmation is held with the confirm key (ui_accept), with the
// same bar and hold time as a hand; one press never runs it.
public partial class XrUiHost
{
    private readonly List<XrButton3D> focusOrder = new();
    private int focusIndex = -1;
    private XrButton3D? keyOn;

    /// <summary>The control with the key focus, or null. Nothing has it until the first focus key is pressed.</summary>
    public XrButton3D? FocusedControl => focusIndex >= 0 && focusIndex < focusOrder.Count ? focusOrder[focusIndex] : null;

    /// <summary>The view's buttons and switches in focus order (document order).</summary>
    public IReadOnlyList<XrButton3D> FocusOrder => focusOrder;

    /// <summary>
    /// Moves the key focus to the next (<paramref name="step"/> 1) or previous (-1) enabled control, wrapping around;
    /// with nothing focused, to the first one (or the last one for -1). Cancels a confirm key held on the old one.
    /// Returns the control now focused, or null when the view has none.
    /// </summary>
    public XrButton3D? MoveFocus(int step)
    {
        CancelKey();
        int n = focusOrder.Count;
        if (n == 0) return null;
        int from = focusIndex >= 0 ? focusIndex : step >= 0 ? -1 : n;
        int dir = step >= 0 ? 1 : -1;
        for (int k = 1; k <= n; k++)
        {
            int i = ((from + dir * k) % n + n) % n;
            if (!focusOrder[i].Enabled) continue;
            SetFocus(i);
            return focusOrder[i];
        }
        return null;
    }

    /// <inheritdoc />
    public override void _UnhandledInput(InputEvent e)
    {
        if (state?.View == null || focusOrder.Count == 0) return;
        if (e.IsAction("ui_accept"))
        {
            // Taken only while a control has focus (or the key went down on one), so other nodes still get it.
            if (FocusedControl == null && keyOn == null) return;
            OnAccept(e);
            GetViewport()?.SetInputAsHandled();
            return;
        }
        if (!e.IsPressed() || e is not (InputEventKey or InputEventJoypadButton or InputEventAction)) return;
        int step = e.IsAction("ui_down") || e.IsAction("ui_right") || e.IsAction("ui_focus_next") ? 1
            : e.IsAction("ui_up") || e.IsAction("ui_left") || e.IsAction("ui_focus_prev") ? -1 : 0;
        // Any other key or button cancels a confirm key held on the focused control.
        CancelKey();
        if (step == 0) return;
        if (MoveFocus(step) != null) GetViewport()?.SetInputAsHandled();
    }

    /// <inheritdoc />
    public override void _Notification(int what)
    {
        // The window losing focus cancels a held confirm key (its release may never arrive).
        if (what == NotificationApplicationFocusOut || what == NotificationWMWindowFocusOut) CancelKey();
    }

    private void OnAccept(InputEvent e)
    {
        XrButton3D? focused = FocusedControl;
        if (e.IsPressed())
        {
            // Only a new press counts: a key still down from before the focus or the view came (its auto-repeat) is ignored.
            if (e.IsEcho() || focused == null || keyOn != null) return;
            ScrollIntoView(focused);
            keyOn = focused;
            focused.KeyHeld = focused.Hold;
            return;
        }
        XrButton3D? down = keyOn;
        CancelKey();
        // A control without a hold runs on the release, as a click does; a hold button only from a completed hold.
        if (down != null && down == focused && !down.Hold) down.ActivateByKey();
    }

    private void SetFocus(int index)
    {
        if (FocusedControl is XrButton3D old) old.Focused = false;
        focusIndex = index;
        if (FocusedControl is not XrButton3D now) return;
        now.Focused = true;
        ScrollIntoView(now);
    }

    private void CancelKey()
    {
        if (keyOn != null) keyOn.KeyHeld = false;
        keyOn = null;
    }

    /// <summary>A new view starts fresh: no focus, held key or scroll carries over from the last one.</summary>
    private void ResetFocusAndScroll()
    {
        CancelKey();
        focusOrder.Clear();
        focusIndex = -1;
        ClearScroll();
        ClearAccessibility();
    }

    /// <summary>Each frame: list scrolling and the screen reader's actions.</summary>
    private void UpdateFocusAndScroll()
    {
        UpdateScroll();
        UpdateAccessibility();
    }
}
