// Copyright 2026 DataMesh Inc.
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import androidx.activity.ComponentActivity
import com.datamesh.xr.toolkit.input.HandAvailability
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Device mode off an Android XR device, and the placement of its far target. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DeviceModeTest {
    @Test fun withoutTheXrSpatialApiThereIsNoSessionAndTheSampleStaysSimulated() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val device = DeviceXr(activity)
        assertFalse(device.xrCapable)
        var ready = false
        device.create { session -> assertNull(session); ready = true }
        assertTrue(ready)
        assertNull(device.session)
        assertEquals(R.string.device_status_no_session, device.status(0L))
        device.start() // no session: nothing to start, no crash
        assertEquals(HandAvailability.OFF, device.hands)
    }

    @Test fun theFarTargetGoesAheadOfTheHeadingAndFacesTheEye() {
        // Head at 1.6 m turned 90 degrees left (facing -X) and pitched down: only the heading counts.
        val head = Pose3(Vec3(1f, 1.6f, 2f), Quat.axisAngle(Vec3.UP, Math.toRadians(90.0).toFloat()) *
            Quat.axisAngle(Vec3.RIGHT, Math.toRadians(-30.0).toFloat()))
        val p = ahead(head, 1.5f, rightM = 0.25f, upM = -0.1f)
        assertEquals(1f - 1.5f, p.position.x, 1e-4f)
        assertEquals(1.5f, p.position.y, 1e-4f)
        assertEquals(2f - 0.25f, p.position.z, 1e-4f)
        // The face (+Z) points back toward the eye, level.
        val face = p.rotation.rotate(Vec3(0f, 0f, 1f))
        assertEquals(1f, face.x, 1e-4f)
        assertEquals(0f, face.y, 1e-4f)
    }
}
