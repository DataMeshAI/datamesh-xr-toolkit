// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.datamesh.xr.toolkit.spec.LayoutLimits
import kotlinx.coroutines.Dispatchers

/**
 * A host for tests under the compose rule, like [rememberXrUiHost] (the same default checks), but preparing views on
 * the test's own thread ([Dispatchers.Unconfined] as the worker). The host swaps views in on its scope's dispatcher,
 * and the rule's composition scope does not hop back to the main thread after work on another one: with the default
 * worker, the submit coroutine carried on on a `Dispatchers.Default` thread, and a frame it set off could recompose
 * and lay out views there (`CalledFromWrongThreadException`, now and then). An app's composition scope is
 * main-dispatched, so there the hop back happens (toolkit-kit-industrial's `ResumeThreadTest` checks both).
 */
@Composable
internal fun rememberTestHost(
    actions: XrActionRegistry,
    data: XrUiData,
    limits: LayoutLimits? = null,
    check: XrUiCheck? = null,
    onRejected: (XrUiRejection) -> Unit = {},
    kits: List<XrUiKitRenderer> = emptyList(),
): XrUiHost {
    val scope = rememberCoroutineScope()
    return remember(limits, actions, data, scope, kits) {
        XrUiHost(actions, data, scope, limits = limits, check = check ?: limits?.let { XrUiPreDisplayCheck() } ?: XrUiCheck.None,
            onRejected = onRejected, worker = Dispatchers.Unconfined, kits = kits)
    }
}
