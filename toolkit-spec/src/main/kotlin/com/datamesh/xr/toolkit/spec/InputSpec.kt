// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

/** How well a device tracks hands, as a [DeviceProfile] states it ([InputSpec.hands]). */
public enum class HandTracking {
    /** No hand tracking. */
    NONE,

    /** Hands are tracked, but not as a full joint skeleton for both hands (for example pinch or a pointer only). */
    BASIC,

    /** A full joint skeleton for both hands, as ARCore for Jetpack XR or `XR_EXT_hand_tracking` gives. */
    GOOD,
}

/** Whether a device has handheld controllers ([InputSpec.controllers]). */
public enum class Controllers {
    /** None. */
    NONE,

    /** Available, but not in the box: an app must not assume them. */
    OPTIONAL,

    /** In the box: most users have them. */
    STANDARD,
}

/**
 * The input side of a [DeviceProfile]. Every value is [Sourced]; null means nobody has checked it (shown as "?" in
 * the docs' capability matrix). Set the values with [DeviceProfile.Builder].
 *
 * @property hands how well hands are tracked.
 * @property controllers whether there are handheld controllers.
 * @property eyeTracking whether the device tracks the eyes.
 * @property systemPointerOnPanels whether the system draws its own cursor on panels and dispatches clicks there.
 * @property systemPointerOn3dNeedsInteractable whether the system's ray hits a 3D model only when it has an
 *   interactable component (on Android XR: SceneCore's `InteractableComponent`).
 * @property systemGestures the system's own hand gestures that an app's gestures can collide with, as IDs such as
 *   `palm-pinch-launcher` (palm towards you, then pinch, opens the launcher). See [SystemGestures].
 * @property headsetRegistersAsGamepad whether the headset or glasses report themselves as a game controller, so
 *   counting gamepads does not tell whether the user holds one.
 * @property touchpad whether the device has a touchpad.
 */
public class InputSpec internal constructor(
    public val hands: Sourced<HandTracking>?,
    public val controllers: Sourced<Controllers>?,
    public val eyeTracking: Sourced<Boolean>?,
    public val systemPointerOnPanels: Sourced<Boolean>?,
    public val systemPointerOn3dNeedsInteractable: Sourced<Boolean>?,
    public val systemGestures: Sourced<List<String>>?,
    public val headsetRegistersAsGamepad: Sourced<Boolean>?,
    public val touchpad: Sourced<Boolean>?,
)

/** The IDs used in [InputSpec.systemGestures]. */
public object SystemGestures {
    /** Android XR: palm towards you, then pinch, opens the system launcher. */
    public const val PALM_PINCH_LAUNCHER: String = "palm-pinch-launcher"

    /** Meta Quest: look at the palm, then pinch, opens the system menu. */
    public const val PALM_PINCH_SYSTEM_MENU: String = "palm-pinch-system-menu"
}

/** Which toolkit implementation can run on a device ([DeviceProfile.stack]). */
public enum class XrStack {
    /** The Kotlin libraries, on Jetpack XR (SceneCore, Compose for XR, ARCore for Jetpack XR). */
    JETPACK_XR,

    /** The Godot plugin, on OpenXR. */
    OPENXR_GODOT,
}

/**
 * How far the toolkit's support for a device goes. Only a run on the device makes it [TESTED]; the docs and README use
 * the same three words.
 */
public enum class SupportTier {
    /** The toolkit has run on the device. */
    TESTED,

    /** The platform's documentation says it should run; we have not run it on that device. */
    EXPECTED,

    /** It does not run there (for the Kotlin libraries on Meta Quest and Pico this is inferred from the docs). */
    NOT_SUPPORTED,
}
