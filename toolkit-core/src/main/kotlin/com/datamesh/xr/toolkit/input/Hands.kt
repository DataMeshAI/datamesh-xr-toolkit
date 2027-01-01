// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/*
 * Hand input: one hand-data interface with three sources (ARCore for Jetpack XR on a device, simulated hands for the
 * emulator and tests, none). Everything downstream (recognizers, the hand menu, poke) reads HandsFrame only, as in
 * MRTK3's hand-input layer.
 *
 * Contract:
 *  - Poses are in ActivitySpace (metres, right-handed, +Y up, -Z ahead). Convert from perception space with
 *    perceptionSpace.transformPoseTo(pose, activitySpace).
 *  - Joint orientation follows OpenXR XR_EXT_hand_tracking, which ARCore's Hand reports: for every joint +Z points from
 *    the fingertip back toward the wrist and +Y points out of the BACK of the hand (dorsal). So the palm normal (the
 *    side the palm faces) is -Y of the PALM joint, and the fingers point along -Z.
 */

/** Which hand. */
public enum class HandSide {
    /** The user's left hand. */
    LEFT,

    /** The user's right hand. */
    RIGHT,
}

/** The 26 hand joints, in `androidx.xr.arcore.HandJointType` order (OpenXR `XrHandJointEXT`). */
public enum class HandJoint {
    /** The centre of the palm. */
    PALM,

    /** The wrist. */
    WRIST,

    /** Thumb metacarpal. */
    THUMB_METACARPAL,

    /** Thumb proximal. */
    THUMB_PROXIMAL,

    /** Thumb distal. */
    THUMB_DISTAL,

    /** Thumb tip. */
    THUMB_TIP,

    /** Index metacarpal. */
    INDEX_METACARPAL,

    /** Index proximal. */
    INDEX_PROXIMAL,

    /** Index intermediate. */
    INDEX_INTERMEDIATE,

    /** Index distal. */
    INDEX_DISTAL,

    /** Index tip: the poking fingertip. */
    INDEX_TIP,

    /** Middle metacarpal. */
    MIDDLE_METACARPAL,

    /** Middle proximal. */
    MIDDLE_PROXIMAL,

    /** Middle intermediate. */
    MIDDLE_INTERMEDIATE,

    /** Middle distal. */
    MIDDLE_DISTAL,

    /** Middle tip. */
    MIDDLE_TIP,

    /** Ring metacarpal. */
    RING_METACARPAL,

    /** Ring proximal. */
    RING_PROXIMAL,

    /** Ring intermediate. */
    RING_INTERMEDIATE,

    /** Ring distal. */
    RING_DISTAL,

    /** Ring tip. */
    RING_TIP,

    /** Little finger metacarpal. */
    LITTLE_METACARPAL,

    /** Little finger proximal. */
    LITTLE_PROXIMAL,

    /** Little finger intermediate. */
    LITTLE_INTERMEDIATE,

    /** Little finger distal. */
    LITTLE_DISTAL,

    /** Little finger tip. */
    LITTLE_TIP,
}

/**
 * One hand at one moment.
 *
 * @property side which hand.
 * @property tracked false means the joints are stale or absent.
 * @property joints joint poses in ActivitySpace (see the axis contract above).
 */
public data class HandFrame(
    val side: HandSide,
    val tracked: Boolean,
    val joints: Map<HandJoint, Pose3>,
) {
    /** The pose of [joint], or null when it is not reported. */
    public operator fun get(joint: HandJoint): Pose3? = joints[joint]
}

/**
 * Both hands and the head at one moment.
 *
 * @property left the left hand, or null when never seen.
 * @property right the right hand, or null when never seen.
 * @property head the head pose in ActivitySpace, or null when unknown.
 * @property timeMs a monotonic clock in milliseconds (for example `SystemClock.uptimeMillis`).
 */
public data class HandsFrame(
    val left: HandFrame? = null,
    val right: HandFrame? = null,
    val head: Pose3? = null,
    val timeMs: Long = 0L,
) {
    /** The hand on [side]. */
    public fun hand(side: HandSide): HandFrame? = if (side == HandSide.LEFT) left else right

    /** Whether at least one hand is tracked. */
    public val anyTracked: Boolean get() = left?.tracked == true || right?.tracked == true

    /** Constants. */
    public companion object {
        /** No hands, no head, time 0. */
        public val EMPTY: HandsFrame = HandsFrame()
    }
}

/** Whether a [HandSource] can deliver hands. */
public enum class HandAvailability {
    /** Not started, or stopped. */
    OFF,

    /** Started; waiting for the runtime (permission answer, session configuration). */
    STARTING,

    /** Hand tracking runs (hands may still be out of view). */
    RUNNING,

    /** The device or runtime has no hand tracking (the session refused hand tracking, or there is no XR session). */
    UNSUPPORTED,

    /** The hand-tracking permission is not granted. */
    NO_PERMISSION,
}

/**
 * A [HandSource] that can tell whether its head pose is tracked. While device tracking is lost a source may keep the
 * last head pose in [HandsFrame.head]; that pose can be stale (with device tracking in `LAST_KNOWN` mode, possibly from
 * before the app entered Full Space), so place nothing from it. [ArCoreHandSource] implements it.
 */
public interface HeadTrackingSource {
    /**
     * Whether the head pose of the latest frame is the device's current tracked pose: false while tracking is lost.
     * Set before the frame it describes is emitted.
     */
    public val headTracked: StateFlow<Boolean>
}

/**
 * Whether this source's latest head pose is tracked: [HeadTrackingSource.headTracked] when it can tell, otherwise true
 * (a source that cannot tell, such as a simulated one, is taken at its word).
 */
public fun HandSource.isHeadTracked(): Boolean = (this as? HeadTrackingSource)?.headTracked?.value ?: true

/** A source of hand data. [start] and [stop] may be called repeatedly; [frames] keeps its last value. */
public interface HandSource {
    /** The latest hands and head. */
    public val frames: StateFlow<HandsFrame>

    /** Whether this source can deliver hands right now. */
    public val availability: StateFlow<HandAvailability>

    /** Starts delivering frames in [scope]. */
    public fun start(scope: CoroutineScope)

    /** Stops delivering frames. */
    public fun stop()
}
