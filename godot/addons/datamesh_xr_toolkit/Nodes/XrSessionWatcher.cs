// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>Receives the app's background and foreground notifications for <see cref="XrSession"/>, which adds it.</summary>
internal partial class XrSessionWatcher : Node
{
    /// <inheritdoc />
    public override void _Notification(int what)
    {
        if (what == NotificationApplicationPaused) XrSession.OnBackground(true);
        else if (what == NotificationApplicationResumed) XrSession.OnBackground(false);
    }
}
