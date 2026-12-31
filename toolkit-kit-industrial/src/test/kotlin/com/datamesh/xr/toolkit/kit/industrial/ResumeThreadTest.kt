// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.industrial

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.datamesh.xr.toolkit.render.XrUiCheck
import com.datamesh.xr.toolkit.render.XrUiHost
import com.datamesh.xr.toolkit.render.XrUiHostContent
import com.datamesh.xr.toolkit.render.rememberXrUiHost
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiIssue
import com.datamesh.xr.toolkit.spec.XrUiSeverity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Which thread a host carries on on after preparing a view (seen from `onRejected`, which runs right after it): the
 * main thread in an app's composition, and with [rememberTestHost] under the compose rule. Under the rule, a host
 * with the default worker carried on on the worker's thread, which is why the kit's screenshot tests use
 * [rememberTestHost].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ResumeThreadTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    /** Refuses every view after a short wait, so the submit coroutine has suspended before the check returns. */
    private val slowRefusal = XrUiCheck { _, _ ->
        Thread.sleep(20)
        listOf(XrUiIssue(XrUiSeverity.ERROR, "V-TEST-001", "root", "refused", 0, 0))
    }

    @Test fun anAppCarriesOnOnTheMainThread() {
        var thread: Thread? = null
        lateinit var host: XrUiHost
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        // The recomposer an app's window gets (AndroidUiDispatcher.Main), set explicitly: an earlier compose-rule test
        // in the same sandbox may have left its own recomposer factory installed.
        val recomposer = Recomposer(AndroidUiDispatcher.Main)
        val running = CoroutineScope(AndroidUiDispatcher.Main).launch { recomposer.runRecomposeAndApplyChanges() }
        val view = ComposeView(activity)
        view.setParentCompositionContext(recomposer)
        activity.setContentView(view)
        view.setContent {
            host = rememberXrUiHost(Pump.actions(), Pump.data(), check = slowRefusal, onRejected = { thread = Thread.currentThread() })
            XrUiHostContent(host)
        }
        shadowOf(Looper.getMainLooper()).idle()
        host.submit(XrUiDoc.parse(Pump.json("pump-details")).orThrow())
        val end = System.currentTimeMillis() + 10_000
        while (thread == null && System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        recomposer.cancel()
        running.cancel()
        assertEquals(Looper.getMainLooper().thread, thread)
    }

    @Test fun theTestHostCarriesOnOnTheMainThread() {
        var thread: Thread? = null
        lateinit var host: XrUiHost
        rule.setContent {
            host = rememberTestHost(Pump.actions(), Pump.data(), check = slowRefusal, onRejected = { thread = Thread.currentThread() })
            XrUiHostContent(host)
        }
        rule.runOnIdle { host.submit(XrUiDoc.parse(Pump.json("pump-details")).orThrow()) }
        rule.waitUntil(10_000) { thread != null }
        assertEquals(Looper.getMainLooper().thread.name, thread!!.name)
    }
}
