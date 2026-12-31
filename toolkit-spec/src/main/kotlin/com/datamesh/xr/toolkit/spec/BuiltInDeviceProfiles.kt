// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import com.datamesh.xr.toolkit.spec.Source.ASSUMED
import com.datamesh.xr.toolkit.spec.Source.MEASURED
import com.datamesh.xr.toolkit.spec.Source.PLATFORM_DOC
import com.datamesh.xr.toolkit.spec.Source.PRESS
import com.datamesh.xr.toolkit.spec.Source.VENDOR_SPEC

/**
 * The five built-in device profiles (docs/spec/device-profiles.md). Every value names its [Source]; a value nobody
 * has a source for is left out (null) rather than guessed.
 *
 * Only [XrealAura] is [SupportTier.TESTED], and only for the Kotlin libraries. The other profiles are starting points
 * for devices the toolkit has not run on: their comfort values are ours ([Source.ASSUMED]) and their hardware figures
 * come from vendor pages or the press. Profile values are data: a minor release may change one (for example from
 * [Source.PRESS] to [Source.MEASURED]), and the changelog says which, and from what source to what.
 */
public object BuiltInDeviceProfiles {
    /** [XrealAura]'s ID. */
    public const val XREAL_AURA_ID: String = "xreal-aura"

    /** [GalaxyXr]'s ID. */
    public const val GALAXY_XR_ID: String = "galaxy-xr"

    /** [MetaQuest3]'s ID. */
    public const val META_QUEST_3_ID: String = "meta-quest-3"

    /** [GenericAndroidXr]'s ID. */
    public const val GENERIC_ANDROID_XR_ID: String = "generic-android-xr"

    /** [GenericOpenXr]'s ID. */
    public const val GENERIC_OPENXR_ID: String = "generic-openxr"

    private const val DEVICES = "https://developer.android.com/develop/xr/devices"
    private const val GOTCHAS = "docs/android-xr-gotchas.md"
    private const val AURA_PRESS = "https://tomshardware.com/peripherals/wearable-tech/xreal-aura-review, " +
        "https://m.gsmarena.com/xreal_aura_glasses_unveiled_with_android_xr_and_the_new_snapdragon_reality_elite-news-73315.php"
    private const val GALAXY_PRESS = "https://heise.de/-10793691, " +
        "https://www.macrumors.com/2025/10/21/samsung-galaxy-xr-headset/, " +
        "https://www.androidcentral.com/gaming/virtual-reality/samsung-galaxy-xr"
    private const val GALAXY_NOTE = "press reports only: Samsung's own page was not read"
    private const val QUEST = "https://www.meta.com/quest/products/quest-3/, " +
        "https://developers.meta.com/horizon/resources/compare-devices/"

    /**
     * XREAL Aura: wired Android XR glasses (optical see-through, additive) with a compute unit. **Tested** with the
     * Kotlin libraries; the Godot plugin has not run on it.
     *
     * Its only field-of-view figure, 70 degrees, is from the press and not confirmed to be diagonal; the horizontal and
     * vertical fields of view (about 61 x 41 degrees) are derived from it and the 16:10 panels, not measured. Its near
     * reach is left to the rule profile: models about 0.6 m from the eye were grabbed by hand, but the farthest
     * comfortable reach was not measured. Its view budget (55 x 30 degrees) is our layout budget, not the field
     * of view: on the device we confirmed only that the sample's panels stay in view. The profile has no pinch
     * threshold: the toolkit keeps its 20 mm default (`PinchConfig`); a game on the Aura starts its pinch at 25 mm, a
     * value not yet confirmed on a device with the toolkit.
     */
    @JvmField
    public val XrealAura: DeviceProfile = DeviceProfile.Builder(XREAL_AURA_ID).apply {
        tier(XrStack.JETPACK_XR, SupportTier.TESTED)
        tier(XrStack.OPENXR_GODOT, SupportTier.EXPECTED)
        displayKind(Sourced(DisplayKind.OPTICAL_SEE_THROUGH, PLATFORM_DOC, "$DEVICES: wired XR glasses are additive"))
        additiveBlack(Sourced(true, PLATFORM_DOC, "$DEVICES: black is transparent on wired XR glasses"))
        fovDiagDeg(Sourced(70.0, PRESS, AURA_PRESS, "press only; that 70 degrees is diagonal is not confirmed"))
        fovHDeg(Sourced(
            61.4, ASSUMED, AURA_PRESS,
            "derived from the press diagonal (70 degrees) and a 16:10 aspect (the press's 1920 x 1200 per eye), " +
                "assuming a flat projection; not measured",
        ))
        fovVDeg(Sourced(
            40.7, ASSUMED, AURA_PRESS,
            "derived from the press diagonal (70 degrees) and a 16:10 aspect (the press's 1920 x 1200 per eye), " +
                "assuming a flat projection; not measured",
        ))
        resolutionPerEye(Sourced(PixelSize(1920, 1200), PRESS, AURA_PRESS, "press only; Sony Micro-OLED"))
        refreshHz(Sourced(120.0, PRESS, AURA_PRESS, "press only"))
        hands(Sourced(HandTracking.GOOD, MEASURED, "the sample's hand menu and manipulation on an Aura"))
        controllers(Sourced(Controllers.NONE, ASSUMED, "none ship with the Aura", "not checked against a source"))
        systemPointerOnPanels(Sourced(true, MEASURED, "$GOTCHAS#the-systems-cursor-is-not-your-ray"))
        systemPointerOn3dNeedsInteractable(Sourced(true, MEASURED, "$GOTCHAS#the-systems-cursor-passes-through-3d-models"))
        systemGestures(Sourced(
            listOf(SystemGestures.PALM_PINCH_LAUNCHER), MEASURED,
            "$GOTCHAS#the-palm-up-gesture-is-shared-with-the-system",
        ))
        headsetRegistersAsGamepad(Sourced(true, MEASURED, "$GOTCHAS#xreal-glasses-register-as-a-gamepad"))
        viewBudgetHDeg(Sourced(
            55.0, ASSUMED, "$GOTCHAS#keep-a-screens-panels-inside-the-field-of-view",
            "our layout budget, not the field of view; on the device we confirmed only that the sample's " +
                "panels stay in view, not that 55 degrees is comfortable",
        ))
        viewBudgetVDeg(Sourced(30.0, ASSUMED, "our starting value"))
        minTargetDeg(Sourced(
            2.0, ASSUMED, "CHANGELOG 0.10.1 (the sample's handles: about 2 degrees across, reaching 2.5 degrees)",
            "the handles were taken with the system's pointer on an Aura; a lone 2-degree target was not tested",
        ))
        fontScale(Sourced(1.3, MEASURED, "$GOTCHAS#content-enlarged-for-the-headset-overflows-fixed-panels"))
        indicatorHalfFovHDeg(Sourced(25.0, ASSUMED, "derived from the 55-degree view budget"))
        indicatorHalfFovVDeg(Sourced(15.0, ASSUMED, "derived from the 30-degree view budget"))
        anchors(Sourced(true, MEASURED, "the sample's tap to place (ARCore for Jetpack XR)"))
        planes(Sourced(true, MEASURED, "the sample's tap to place hit-tests planes"))
        fullSpaceScale(Sourced(1.75, MEASURED, "$GOTCHAS#full-space-draws-a-panel-larger-than-it-reports"))
        gotchas(JETPACK_GOTCHAS + "xreal-glasses-register-as-a-gamepad")
    }.build()

    /**
     * Samsung Galaxy XR: an Android XR headset (video passthrough). **Expected to work (untested)** with both the
     * Kotlin libraries and the Godot plugin. Its hardware figures are press reports (Samsung's page was not read);
     * reports of the total pixel count differ (27 or 29 million). Its comfort values are ours.
     */
    @JvmField
    public val GalaxyXr: DeviceProfile = DeviceProfile.Builder(GALAXY_XR_ID).apply {
        tier(XrStack.JETPACK_XR, SupportTier.EXPECTED)
        tier(XrStack.OPENXR_GODOT, SupportTier.EXPECTED)
        displayKind(Sourced(DisplayKind.VIDEO_PASSTHROUGH, PLATFORM_DOC, "$DEVICES: XR headsets use video passthrough"))
        additiveBlack(Sourced(false, PLATFORM_DOC, "$DEVICES: XR headset displays are opaque"))
        fovHDeg(Sourced(109.0, PRESS, GALAXY_PRESS, GALAXY_NOTE))
        fovVDeg(Sourced(100.0, PRESS, GALAXY_PRESS, GALAXY_NOTE))
        resolutionPerEye(Sourced(
            PixelSize(3552, 3840), PRESS, GALAXY_PRESS,
            "$GALAXY_NOTE; the total pixel count is reported as both 27 and 29 million",
        ))
        refreshHz(Sourced(72.0, PRESS, GALAXY_PRESS, "$GALAXY_NOTE; 72 Hz by default, 60 optional, 90 on request"))
        hands(Sourced(HandTracking.GOOD, PLATFORM_DOC, "$DEVICES: XR headsets track hands", "not run on one"))
        controllers(Sourced(Controllers.OPTIONAL, PRESS, GALAXY_PRESS, "sold separately"))
        eyeTracking(Sourced(true, PRESS, GALAXY_PRESS, "four eye-tracking cameras"))
        systemPointerOnPanels(Sourced(true, ASSUMED, "the same platform as the XREAL Aura"))
        systemPointerOn3dNeedsInteractable(Sourced(true, ASSUMED, "the same platform as the XREAL Aura"))
        systemGestures(Sourced(listOf(SystemGestures.PALM_PINCH_LAUNCHER), ASSUMED, "the same platform as the XREAL Aura"))
        viewBudgetHDeg(Sourced(80.0, ASSUMED, "our starting value for a headset"))
        minTargetDeg(Sourced(1.5, ASSUMED, "our starting value for a headset"))
        anchors(Sourced(true, ASSUMED, "ARCore for Jetpack XR, the same platform as the XREAL Aura"))
        planes(Sourced(true, ASSUMED, "ARCore for Jetpack XR, the same platform as the XREAL Aura"))
        gotchas(JETPACK_GOTCHAS)
    }.build()

    /**
     * Meta Quest 3 (and 3S): a Horizon OS headset (video passthrough), for the Godot plugin only. **Expected to work
     * (untested)**. That the Kotlin libraries do not run on it is inferred from the Jetpack XR documentation, not tried.
     * Meta's pages disagree on the horizontal field of view (110 or 104 degrees). Its comfort values are ours.
     */
    @JvmField
    public val MetaQuest3: DeviceProfile = DeviceProfile.Builder(META_QUEST_3_ID).apply {
        tier(XrStack.JETPACK_XR, SupportTier.NOT_SUPPORTED)
        tier(XrStack.OPENXR_GODOT, SupportTier.EXPECTED)
        displayKind(Sourced(DisplayKind.VIDEO_PASSTHROUGH, VENDOR_SPEC, QUEST, "colour passthrough"))
        additiveBlack(Sourced(false, VENDOR_SPEC, QUEST, "opaque displays"))
        fovHDeg(Sourced(110.0, VENDOR_SPEC, QUEST, "Meta's US product page gives 104 degrees"))
        fovVDeg(Sourced(96.0, VENDOR_SPEC, QUEST))
        resolutionPerEye(Sourced(PixelSize(2064, 2208), VENDOR_SPEC, QUEST))
        ppd(Sourced(25.0, VENDOR_SPEC, QUEST, "the passthrough image is about 18 pixels per degree"))
        hands(Sourced(HandTracking.GOOD, ASSUMED, "docs/godot.md: XR_EXT_hand_tracking", "not run on a Quest"))
        controllers(Sourced(Controllers.STANDARD, ASSUMED, "Touch controllers ship with the headset"))
        eyeTracking(Sourced(false, ASSUMED, "not checked against a source"))
        systemGestures(Sourced(listOf(SystemGestures.PALM_PINCH_SYSTEM_MENU), ASSUMED, "docs/godot.md", "not run on a Quest"))
        viewBudgetHDeg(Sourced(80.0, ASSUMED, "our starting value for a headset"))
        minTargetDeg(Sourced(1.5, ASSUMED, "our starting value for a headset"))
        passthroughControl(Sourced(true, ASSUMED, "the Godot OpenXR Vendors plugin (Meta passthrough)"))
        gotchas(GODOT_GOTCHAS)
    }.build()

    /**
     * An Android XR device that is not in the [DeviceModelTable]. Treated as optical see-through, the most
     * conservative case (no light fills, no full screen), unless the runtime reports another display. Its view budget,
     * 40 degrees, scales the Aura's budget-to-field-of-view ratio (about 55/70) to the 50 degrees at the low end of the
     * 50 to 70 degrees Android's documentation gives for wired XR glasses.
     */
    @JvmField
    public val GenericAndroidXr: DeviceProfile = DeviceProfile.Builder(GENERIC_ANDROID_XR_ID).apply {
        tier(XrStack.JETPACK_XR, SupportTier.EXPECTED)
        tier(XrStack.OPENXR_GODOT, SupportTier.EXPECTED)
        displayKind(Sourced(DisplayKind.OPTICAL_SEE_THROUGH, ASSUMED, "the most conservative display kind"))
        additiveBlack(Sourced(true, ASSUMED, "the most conservative display kind"))
        systemPointerOnPanels(Sourced(true, ASSUMED, "the Android XR platform, as on the XREAL Aura"))
        systemGestures(Sourced(listOf(SystemGestures.PALM_PINCH_LAUNCHER), ASSUMED, "the Android XR platform, as on the XREAL Aura"))
        viewBudgetHDeg(Sourced(
            40.0, ASSUMED, DEVICES, "about 55/70 of the 50 degrees at the low end of wired XR glasses",
        ))
        viewBudgetVDeg(Sourced(30.0, ASSUMED, "the most conservative built-in value (XREAL Aura)"))
        minTargetDeg(Sourced(2.0, ASSUMED, "the most conservative built-in value (XREAL Aura)"))
        gotchas(JETPACK_GOTCHAS)
    }.build()

    /**
     * An OpenXR device the Godot plugin does not know (its family is `Unknown`); Pico 4 Ultra maps here for now. The
     * plugin reads the display kind from the OpenXR blend mode at run time and treats the device as optical
     * see-through when it cannot. Its comfort values are the most conservative of the built-in profiles.
     */
    @JvmField
    public val GenericOpenXr: DeviceProfile = DeviceProfile.Builder(GENERIC_OPENXR_ID).apply {
        tier(XrStack.JETPACK_XR, SupportTier.NOT_SUPPORTED)
        tier(XrStack.OPENXR_GODOT, SupportTier.EXPECTED)
        displayKind(Sourced(DisplayKind.OPTICAL_SEE_THROUGH, ASSUMED, "when the runtime's blend mode cannot be read"))
        additiveBlack(Sourced(true, ASSUMED, "when the runtime's blend mode cannot be read"))
        viewBudgetHDeg(Sourced(40.0, ASSUMED, "the most conservative built-in value (GenericAndroidXr)"))
        viewBudgetVDeg(Sourced(30.0, ASSUMED, "the most conservative built-in value (XREAL Aura)"))
        minTargetDeg(Sourced(2.0, ASSUMED, "the most conservative built-in value (XREAL Aura)"))
        gotchas(GODOT_GOTCHAS)
    }.build()

    /** All five, in the order above. */
    @JvmField
    public val all: List<DeviceProfile> = listOf(XrealAura, GalaxyXr, MetaQuest3, GenericAndroidXr, GenericOpenXr)

    /** The built-in profile with this [DeviceProfile.id], or null. */
    @JvmStatic
    public fun byId(id: String): DeviceProfile? = all.firstOrNull { it.id == id }
}

/** Gotchas of every Jetpack XR device: anchors of headings in docs/android-xr-gotchas.md. */
private val JETPACK_GOTCHAS = listOf(
    "small-panels-lose-their-corners",
    "full-space-draws-a-panel-larger-than-it-reports",
    "no-head-pose-without-device-tracking",
    "the-systems-cursor-passes-through-3d-models",
    "the-palm-up-gesture-is-shared-with-the-system",
)

/** Gotchas of the Godot plugin on passthrough. */
private val GODOT_GOTCHAS = listOf("additive-glows-turn-into-black-squares-over-passthrough")
