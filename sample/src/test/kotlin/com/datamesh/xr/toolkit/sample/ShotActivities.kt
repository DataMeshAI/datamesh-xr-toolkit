// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import java.time.Duration
import org.junit.rules.ExternalResource
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowChoreographer

/**
 * Activities for the Robolectric screenshot tests, torn down after each test: every activity [launch] made is paused,
 * stopped and destroyed (disposing its composition, so the simulator's ticker and every Compose effect is cancelled),
 * and the main looper then runs the last resumptions those cancellations post. Nothing is left in flight when
 * Robolectric resets the looper for the next test, so the test classes can share one JVM: a dispatch cut off by that
 * reset would stall the next test's Compose effects, and a ticker left running would shift its clock.
 *
 * ```kotlin
 * @get:Rule val activities = ShotActivities()
 * val activity = activities.launch()
 * ```
 */
class ShotActivities : ExternalResource() {
    private val controllers = mutableListOf<ActivityController<ComponentActivity>>()

    /** A new resumed [ComponentActivity], destroyed after the test. */
    fun launch(): ComponentActivity =
        Robolectric.buildActivity(ComponentActivity::class.java).setup().also { controllers += it }.get()

    override fun after() {
        if (controllers.isEmpty()) return
        controllers.asReversed().forEach { c -> if (!c.get().isDestroyed) c.pause().stop().destroy() }
        controllers.clear()
        // The short sleeps let work on other threads (Compose's) finish what the cancellations started.
        val looper = shadowOf(Looper.getMainLooper())
        repeat(5) { Thread.sleep(50); looper.idleFor(Duration.ofMillis(50)) }
        looper.idle()
        // A test may pause the choreographer (frames only as it moves the clock); the next one starts with it running.
        ShadowChoreographer.setPaused(false)
    }
}
