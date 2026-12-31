// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;
using Godot;

namespace DataMesh.Xr.Nodes;

// The screen reader's two steps (docs/godot.md, "Showing a view"). The logic is XrUiHostState's (AccessibilityActions,
// Arm, ConfirmPending), covered by dotnet test. The engine side gives each control of the view an element in Godot's
// accessibility tree (AccessibilityServer) with its label and actions. It has not been tested with a screen reader.
public partial class XrUiHost
{
    private readonly List<XrUiAccessibleControl> accessible = new();
    private XrUiAccessibilityConfirm? accessibilityConfirm;
    private long? accessibleToken;

    /// <summary>
    /// The app's words for confirming with a screen reader; null (the default) leaves it off. With them, a button that
    /// needs a confirmation offers the action <c>arm</c>, then <c>confirm</c> and <c>cancel</c>
    /// (<see cref="XrUiHostState.AccessibilityActions"/>); a plain activation never runs it.
    /// </summary>
    public XrUiAccessibilityConfirm? AccessibilityConfirm
    {
        get => accessibilityConfirm;
        set
        {
            accessibilityConfirm = value;
            if (state != null) state.AccessibilityConfirm = value;
            QueueAccessible();
        }
    }

    /// <summary>The actions a screen reader offers on <paramref name="button"/> now (see <see cref="XrUiHostState.AccessibilityActions"/>), for the add-on's screen-reader layer.</summary>
    internal IReadOnlyList<XrUiAccessibilityAction> AccessibilityActions(XrUiButton button) =>
        state?.AccessibilityActions(button) ?? Array.Empty<XrUiAccessibilityAction>();

    private void AttachAccessibility(XrButton3D control, XrUiButton? node)
    {
        var a = new XrUiAccessibleControl(control, node == null ? null : () => AccessibilityActions(node)) { Name = "Accessible" };
        control.AddChild(a);
        accessible.Add(a);
    }

    private void UpdateAccessibility()
    {
        if (state != null && state.AccessibilityConfirm != accessibilityConfirm) state.AccessibilityConfirm = accessibilityConfirm;
        long? token = state?.ArmedToken;
        if (token == accessibleToken) return;
        accessibleToken = token;
        QueueAccessible();
    }

    private void QueueAccessible()
    {
        if (!AccessibilityServer.IsSupported()) return;
        foreach (XrUiAccessibleControl a in accessible)
            if (IsInstanceValid(a) && a.IsInsideTree()) a.QueueAccessibilityUpdate();
    }

    private void ClearAccessibility()
    {
        accessible.Clear();
        accessibleToken = null;
        if (state != null) state.AccessibilityConfirm = accessibilityConfirm;
    }
}

/// <summary>
/// A view control's element in Godot's accessibility tree: a button with its label, a click that does what a click on
/// it does (nothing, for a button that needs a confirmation), and the host's custom actions for the screen reader's two
/// steps. Untested with a screen reader.
/// </summary>
internal partial class XrUiAccessibleControl : Node
{
    private readonly XrButton3D control;
    private readonly Func<IReadOnlyList<XrUiAccessibilityAction>>? actions;
    private IReadOnlyList<XrUiAccessibilityAction> offered = Array.Empty<XrUiAccessibilityAction>();

    /// <summary>Godot needs a parameterless constructor; the host uses the other one.</summary>
    public XrUiAccessibleControl() : this(null!, null) { }

    public XrUiAccessibleControl(XrButton3D control, Func<IReadOnlyList<XrUiAccessibilityAction>>? actions)
    {
        this.control = control;
        this.actions = actions;
    }

    public override void _EnterTree()
    {
        if (AccessibilityServer.IsSupported()) QueueAccessibilityUpdate();
    }

    public override void _Notification(int what)
    {
        if (what != NotificationAccessibilityUpdate || control == null) return;
        Rid ae = GetAccessibilityElement();
        if (!ae.IsValid) return;
        AccessibilityServer.UpdateSetRole(ae, AccessibilityServer.AccessibilityRole.Button);
        AccessibilityServer.UpdateSetName(ae, control.Text);
        if (!control.Enabled) AccessibilityServer.UpdateSetFlag(ae, AccessibilityServer.AccessibilityFlags.Disabled, true);
        AccessibilityServer.UpdateAddAction(ae, AccessibilityServer.AccessibilityAction.Click, Callable.From<Variant>(_ => control.ActivateByKey()));
        offered = actions?.Invoke() ?? Array.Empty<XrUiAccessibilityAction>();
        if (offered.Count == 0) return;
        for (int i = 0; i < offered.Count; i++) AccessibilityServer.UpdateAddCustomAction(ae, i, offered[i].Name);
        AccessibilityServer.UpdateAddAction(ae, AccessibilityServer.AccessibilityAction.Custom, Callable.From<Variant>(OnCustom));
    }

    private void OnCustom(Variant data)
    {
        int i = data.VariantType == Variant.Type.Int ? data.AsInt32() : -1;
        IReadOnlyList<XrUiAccessibilityAction> now = offered;
        if (i >= 0 && i < now.Count) now[i].Run();
        QueueAccessibilityUpdate();
    }
}
