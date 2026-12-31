// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.industrial

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.datamesh.xr.toolkit.render.XrActionRegistry
import com.datamesh.xr.toolkit.render.XrUiCheck
import com.datamesh.xr.toolkit.render.XrUiData
import com.datamesh.xr.toolkit.render.XrUiHost
import com.datamesh.xr.toolkit.render.XrUiKitRenderer
import com.datamesh.xr.toolkit.render.XrUiPreDisplayCheck
import com.datamesh.xr.toolkit.render.XrUiRejection
import com.datamesh.xr.toolkit.spec.LayoutLimits
import kotlinx.coroutines.Dispatchers

/**
 * A host for tests under the compose rule, like `rememberXrUiHost`, but preparing views on the test's own thread
 * ([Dispatchers.Unconfined] as the worker). The rule's composition coroutines do not hop back to the main thread
 * after work on another one: with the default worker, the host's submit coroutine carried on on a
 * `Dispatchers.Default` thread, and the frame it set off recomposed and touched views there
 * (`CalledFromWrongThreadException`, now and then). In an app the composition's scope is main-dispatched, so the hop
 * back happens; `ResumeThreadTest` checks both.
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
