// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.xr.runtime.Session
import androidx.xr.runtime.math.FloatSize2d
import androidx.xr.runtime.math.Pose
import androidx.xr.runtime.math.Quaternion
import androidx.xr.runtime.math.Vector3
import androidx.xr.scenecore.Entity
import androidx.xr.scenecore.GltfModel
import androidx.xr.scenecore.GltfModelEntity
import androidx.xr.scenecore.PanelEntity
import androidx.xr.scenecore.scene
import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.entity.FixedPoseLocator
import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.input.isHeadTracked
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.render.XrUiData
import com.datamesh.xr.toolkit.render.XrUiHeadLatch
import com.datamesh.xr.toolkit.render.XrUiPlacement
import com.datamesh.xr.toolkit.solvers.EntityHighlight
import com.datamesh.xr.toolkit.solvers.HighlightFrame
import com.datamesh.xr.toolkit.solvers.HighlightStyle
import com.datamesh.xr.toolkit.solvers.RenderedPanelProbe
import com.datamesh.xr.toolkit.spec.XrUiLevel
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.HighlightTone
import com.datamesh.xr.toolkit.ui.XrEntityHighlight
import com.datamesh.xr.toolkit.ui.xrHighlightPanel
import com.datamesh.xr.toolkit.ui.XrHighlightPanel
import com.datamesh.xr.toolkit.ui.XrHighlightCaption
import com.datamesh.xr.toolkit.ui.XrHighlightCaptionContent
import com.datamesh.xr.toolkit.ui.XrHighlightModels
import com.datamesh.xr.toolkit.ui.xrHighlightCaptions
import com.datamesh.xr.toolkit.ui.xrHighlightGlb
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import java.nio.file.Paths
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Where the three pumps go: a row on the floor in front of the wearer, at full size, each on a low concrete pad,
 * placed once from the head pose. Each pump is turned a little, so the wearer sees its motor, nameplate and suction
 * side at once. The row fits in the glasses' horizontal view budget; the card goes in the band below the gaze toward
 * pump B, so looking at the pump puts the card just under it.
 */
object PumpLayout {
    /** The glTF model in the app's assets: a generic centrifugal pump (see model/README.md). */
    const val Asset = "models/pump.glb"

    /**
     * Pump B's cutaway model, shown in its place for the sensor view (`industrial.cutaway`, [PumpCutaways]): the same
     * pump, its front half of the casing and the discharge cut away to show the sensor's probe (see model/README.md).
     * Illustrative, not to scale.
     */
    const val CutawayAsset = "models/pump-cutaway.glb"

    /**
     * The low concrete pad under each pump, with a soft contact shadow round it (see model/README.md): 1.3 m by
     * 0.75 m, [PadHeightM] high, its origin the middle of its top face, so it goes at the pump's pose.
     */
    const val PadAsset = "models/pad.glb"
    const val PadHeightM = 0.18f

    /** The floor this far below the eye: a standing wearer. */
    const val EyeHeightM = 1.6f

    /** Full size: the model is in metres, about 1.04 m long, 0.66 m high and 0.5 m deep. */
    const val Scale = 1f
    const val DistanceM = 5.0f
    const val SpacingM = 1.55f

    /** The turn of each pump about the vertical, so its suction end points towards the wearer's right. */
    const val YawDeg = -35f

    /** The pumps' base this far below the eye: on its pad on the floor. */
    const val BelowEyeM = EyeHeightM - PadHeightM

    /**
     * The box of a pump on its pad, in the pump's axes, and the box's centre from the pump's origin (the base's
     * underside, the pad's top): the entity a fix and its outline stand for, so the outline is in front of the pad too.
     */
    val Extent: Vec3 = Vec3(1.3f, 0.86f, 0.75f)
    val BoxCentre: Vec3 = Vec3(0f, 0.25f, 0f)

    /** The status strip this far beside the rightmost card. */
    const val StatusGapDp = 32f

    /** The status strip's text, as a fraction of the cards' text, seen from the eye. */
    const val StatusTextScale = 0.8f

    /**
     * The label of each pump (its name and temperature), sized by angle: its text is [LabelTextScale] times the
     * profile's smallest text (`minTextArcmin`) as seen from the eye, laid out [LabelWidthDp] x [LabelHeightDp] with
     * [LabelTextDp] text and scaled to fit the panel. It sits above the pump's highlight as drawn (the outline frame
     * and the widest line or glow round it, [xrHighlightPanel]), [LabelGapDeg] clear of it as seen from the eye and
     * [LabelNearerM] in front of it, so it never covers the red frame of a pump in alarm, and it stays low enough that
     * the row of cards below the pumps and the labels above them fit in the view budget together.
     */
    const val LabelTextScale = 2.0
    const val LabelTextDp = 24f
    const val LabelWidthDp = 240f
    const val LabelHeightDp = 44f
    const val LabelNearerM = 0.05f

    /** The gap between a label's bottom edge and the top of its pump's drawn highlight, seen from the eye, degrees. */
    const val LabelGapDeg = 0.5

    /** The smallest text when there are no layout limits, arcminutes (the Aura's industrial-glasses value). */
    const val DefaultMinTextArcmin = 30.0

    /** The wearer's heading (level), from an [eye] in ActivitySpace (+Y up, -Z ahead). */
    private fun ahead(eye: Pose3): Vec3 {
        val f = eye.forward
        val heading = atan2(-f.x, -f.z)
        return Vec3(-sin(heading), 0f, -cos(heading))
    }

    /**
     * The pose of each pump's origin (the middle of its base's underside) for an [eye] in ActivitySpace: [DistanceM]
     * ahead on the eye's heading, [BelowEyeM] down, [SpacingM] apart from left to right, turned by [YawDeg].
     */
    fun poses(eye: Pose3): List<Pose3> {
        val ahead = ahead(eye)
        val right = Vec3(-ahead.z, 0f, ahead.x)
        val rotation = Quat.lookRotation(ahead) * Quat.axisAngle(Vec3.UP, Math.toRadians(YawDeg.toDouble()).toFloat())
        val centre = eye.position + ahead * DistanceM + Vec3(0f, -BelowEyeM, 0f)
        return Pump.entries.mapIndexed { i, _ -> Pose3(centre + right * ((i - 1) * SpacingM), rotation) }
    }

    /** The temperature sensor's entity on pump B, as the sensor view anchors it. */
    const val SensorEntity = "pump-b/part:temp-sensor"

    /**
     * Where the temperature sensor is on the model, in the model's axes: the tip of its probe, on the discharge's axis,
     * where both models have it (the probe enters the discharge from the back; the cutaway shows it).
     */
    val SensorAt: Vec3 = Vec3(0.345f, 0.5f, -0.169f)

    /**
     * The sensor's fix on a pump at [pose]: approximate, since the model is generic and the spot illustrative, so its
     * highlight is dashed and captioned "Approximate position".
     */
    fun sensorFix(pose: Pose3, timeMs: Long): EntityFix =
        EntityFix(Pose3(pose.position + pose.rotation.rotate(SensorAt * Scale), pose.rotation), Vec3(0.12f, 0.12f, 0.12f), FixConfidence.APPROXIMATE, timeMs)

    /** The fix of a pump at [pose]: the centre of its box, its extent, locked (the app placed it, so it knows). */
    fun fix(pose: Pose3, timeMs: Long): EntityFix =
        EntityFix(Pose3(pose.position + pose.rotation.rotate(BoxCentre * Scale), pose.rotation), Extent * Scale, FixConfidence.LOCKED, timeMs)

    /**
     * Where the status strip (Listen and the detected device, a panel of its own) goes for a [placement] of the current
     * view: beside the rightmost card in view, level with it and at its distance, so nothing is drawn behind the pumps
     * or far from the view; facing the eye as the cards do, with no roll. Null when no card has a pose.
     */
    fun statusPose(placement: XrUiPlacement, stripWidthM: Float): Pose3? {
        val card = placement.cards.filter { it.inView && it.pose != null }.maxByOrNull { it.rightDeg } ?: return null
        val pose = card.pose!!
        val right = pose.rotation.rotate(Vec3(1f, 0f, 0f))
        val at = pose.position + right * (card.widthM / 2 + StatusGapDp * card.metresPerDp + stripWidthM / 2)
        // Facing the eye (+Z towards it), its +X level: no roll.
        return Pose3(at, Quat.lookRotation(at - placement.head.position))
    }

    /** The strip's metres per dp: [StatusTextScale] of the card's, so its text looks that fraction of the cards'. */
    fun statusMetresPerDp(placement: XrUiPlacement): Float? =
        placement.cards.filter { it.inView && it.pose != null }.maxByOrNull { it.rightDeg }?.let { it.metresPerDp * StatusTextScale }

    /**
     * Where a pump's label goes and how large it is, for a pump at [pump] seen from [eye] with the profile's smallest
     * text [minTextArcmin]: centred above the top of the pump's drawn highlight ([highlightTopM] of its [fix]), its
     * bottom edge [LabelGapDeg] above it as seen from the eye, [LabelNearerM] nearer the eye, facing it; its size in
     * metres keeps its text [LabelTextScale] times [minTextArcmin] at that distance.
     */
    fun label(pump: Pose3, eye: Pose3, minTextArcmin: Double = DefaultMinTextArcmin): Label {
        val frame = HighlightFrame.of(eye.position, fix(pump, 0L))!!
        val centre = frame.pose.position
        val top = highlightTopM(frame, fix(pump, 0L))
        val gapM = frame.sizeForAngleM(LabelGapDeg.toFloat())
        // On the frame's plane: the label's bottom edge the gap above the highlight's top. The label is then moved
        // along the line of sight towards the eye, which keeps its angles, and sized for its own distance; its
        // height on the frame's plane depends on that distance, so it is worked out twice.
        var heightOnFrame = 0f
        var at = centre
        var metresPerDp = 0f
        repeat(2) {
            val onFrame = centre + Vec3(0f, top + gapM + heightOnFrame / 2, 0f)
            val toEye = eye.position - onFrame
            at = onFrame + toEye.normalized() * LabelNearerM
            val d = (at - eye.position).length
            metresPerDp = (d * tan(Math.toRadians(minTextArcmin * LabelTextScale / 60.0))).toFloat() / LabelTextDp
            heightOnFrame = LabelHeightDp * metresPerDp * toEye.length / d
        }
        return Label(Pose3(at, frame.pose.rotation), LabelWidthDp * metresPerDp, LabelHeightDp * metresPerDp)
    }

    /**
     * How far above the centre of [frame] the pump's highlight reaches as drawn, metres on the frame: half the frame's
     * height plus the widest halo the scene draws round it (a glow's; the outline's line is thinner).
     */
    fun highlightTopM(frame: HighlightFrame, fix: EntityFix): Float =
        xrHighlightPanel(frame, EntityHighlight.of(HighlightStyle.GLOW, fix)).heightM / 2

    /** A pump label's [pose] (facing the eye) and size, metres. */
    class Label(val pose: Pose3, val widthM: Float, val heightM: Float)

    /**
     * The panel an entity's outline is drawn on, for the highlight [style] a view asks for, seen from [eye]: the frame
     * ([HighlightFrame.of]) grown only by what that style draws round it ([xrHighlightPanel]).
     */
    fun outlinePanel(eye: Vec3, fix: EntityFix, style: HighlightStyle): XrHighlightPanel? {
        val frame = HighlightFrame.of(eye, fix) ?: return null
        return xrHighlightPanel(frame, EntityHighlight.of(style, fix))
    }

    /**
     * The captions of an entity's outline on [panel] for [highlight], each on a small panel of its own
     * ([xrHighlightCaptions]): the approximate one for the sensor. The line itself is a glTF model
     * ([com.datamesh.xr.toolkit.ui.xrHighlightGlb]), which takes no pointer, so it never catches a ray meant for the
     * card in front of it.
     */
    fun outlineCaptions(panel: XrHighlightPanel, highlight: EntityHighlight): List<XrHighlightCaption> =
        xrHighlightCaptions(panel, highlight)

    /**
     * An eye estimated in front of the main panel: for the emulator only, whose head pose is fixed and not where its
     * camera is (docs/android-xr-gotchas.md, "Turning things to face the emulator's head"). The app uses it only when
     * launched with `--ez eye_from_panel true`.
     */
    fun eyeFromPanel(panel: Pose3, panelWidthM: Float): Pose3 {
        val distance = (panelWidthM * 0.55f).coerceIn(0.9f, 2.5f)
        val normal = panel.rotation.rotate(Vec3(0f, 0f, 1f))
        val flat = Vec3(normal.x, 0f, normal.z).normalized().takeIf { it.length > 0.5f } ?: Vec3(0f, 0f, 1f)
        return Pose3(panel.position + flat * distance, Quat.lookRotation(-flat))
    }
}

/** Where the pump models are. */
enum class SceneStatus { NO_XR, WAITING_FOR_HEAD, LOADING, SHOWN, FAILED }

/**
 * Shows the three pumps as SceneCore glTF entities, each with a small label, in [session]'s ActivitySpace. Placed
 * once, in Full Space, from the head pose [hands] report once it has been tracked for several frames ([XrUiHeadLatch];
 * docs/android-xr-gotchas.md, "Place from the head pose, not the main panel"); with [eyeFromPanel] (the emulator), from an eye in front of the main panel instead.
 * [onEye] gets that eye, once: the renderer places the view's cards from it too.
 *
 * The pumps' poses go into [locator], and each pump the current view anchors to with a highlight ([highlights], by
 * entity ID: pump B in the overview) is outlined with a glTF model ([xrHighlightGlb]), which takes no system pointer.
 * The outline only shows roughly where the pump
 * is (docs/entity-anchoring.md). Pump B's cutaway model is placed with it, hidden, and shown in place of the whole
 * pump while [cutaways] shows it (the industrial kit asks, for the sensor view); its label is hidden meanwhile, as the
 * cutaway's caption goes there. An outline's caption panel (the sensor's) is enabled only while it shows: a panel takes
 * the system's pointer even where it draws nothing. The labels are sized by angle from [minTextArcmin] ([PumpLayout.label]).
 */
@Composable
fun PumpScene(
    session: Session?,
    hands: HandSource?,
    data: XrUiData,
    locator: FixedPoseLocator,
    highlights: Map<String, HighlightStyle>,
    eyeFromPanel: Boolean,
    cutaways: PumpCutaways? = null,
    minTextArcmin: Double = PumpLayout.DefaultMinTextArcmin,
    onEye: (Pose3) -> Unit = {},
): SceneStatus {
    if (session == null) return SceneStatus.NO_XR
    val currentHighlights = rememberUpdatedState(highlights)
    val activity = LocalContext.current as ComponentActivity
    val parent = rememberCompositionContext()
    val currentHands by rememberUpdatedState(hands)
    var status by remember(session) { mutableStateOf(SceneStatus.WAITING_FOR_HEAD) }
    val currentColors = rememberUpdatedState(LocalXrTheme.current.colors)
    // The caption each outline shows now, by entity (the sensor's "Approximate position"), for its panel's content.
    val outlineCaptionShown = remember(session) { mutableStateOf(emptyMap<String, XrHighlightCaption>()) }
    LaunchedEffect(session) {
        awaitFullSpace(session)
        val eye = if (eyeFromPanel) {
            runCatching {
                val p = RenderedPanelProbe(session, session.scene.mainPanelEntity).read()
                PumpLayout.eyeFromPanel(p.pose, p.widthM)
            }.onFailure { Log.w(PumpDevice.LogTag, "main panel not read", it) }.getOrNull()
        } else {
            // The head once, from several tracked frames in a row (XrUiHeadLatch): never a stale pose kept from
            // before Full Space, nor the origin a runtime reports before it knows the head. The pumps then stay where
            // they are, for the whole session.
            var source = currentHands
            while (source == null) { delay(200); source = currentHands }
            val latch = XrUiHeadLatch()
            val since = SystemClock.uptimeMillis()
            val hands = source
            hands.frames.first { latch.offer(it, hands.isHeadTracked(), fullSpace = true) != null }
            val how = if (latch.timedOut) "TIMED OUT waiting for a tracked head: the last pose known, which may be stale" else "tracked"
            Log.i(PumpDevice.LogTag, "head taken after ${SystemClock.uptimeMillis() - since} ms ($how)")
            latch.head
        }
        if (eye == null) {
            status = SceneStatus.FAILED
            return@LaunchedEffect
        }
        status = SceneStatus.LOADING
        val model = loadModel(session, PumpLayout.Asset)
        val pad = loadModel(session, PumpLayout.PadAsset)
        val cutawayModel = if (cutaways != null) loadModel(session, PumpLayout.CutawayAsset) else null
        if (model == null) {
            status = SceneStatus.FAILED
            return@LaunchedEffect
        }
        val entities = mutableListOf<Entity>()
        val models = XrHighlightModels(session)
        try {
            val poses = PumpLayout.poses(eye)
            val whole = HashMap<String, Entity>()
            val cut = HashMap<String, Entity>()
            val labels = HashMap<String, Entity>()
            for ((i, pump) in Pump.entries.withIndex()) {
                if (pad != null) entities += GltfModelEntity.create(session, pad, poses[i].toRuntime(), session.scene.activitySpace)
                val e = GltfModelEntity.create(session, model, poses[i].toRuntime(), session.scene.activitySpace)
                e.setScale(PumpLayout.Scale)
                e.contentDescription = pump.label
                entities += e
                whole[pump.id] = e
                if (cutawayModel != null && cutaways?.has(pump.id) == true) {
                    val c = GltfModelEntity.create(session, cutawayModel, poses[i].toRuntime(), session.scene.activitySpace)
                    c.setScale(PumpLayout.Scale)
                    c.contentDescription = "${pump.label}, cutaway"
                    c.setEnabled(false)
                    entities += c
                    cut[pump.id] = c
                }
                val fix = PumpLayout.fix(poses[i], SystemClock.uptimeMillis())
                locator.set(pump.id, fix)
                val place = PumpLayout.label(poses[i], eye, minTextArcmin)
                composePanel(session, activity, parent, pump.label, place.widthM to place.heightM) {
                    FitContent(PumpLayout.LabelWidthDp, PumpLayout.LabelHeightDp) { PumpLabel(pump, data) }
                }?.let { label ->
                    // The size set divided by the panel's drawn scale, so the text covers the angle intended.
                    val scale = runCatching { RenderedPanelProbe(session, label).read().scale }.getOrNull()?.takeIf { it > 0f } ?: 1f
                    if (scale != 1f) label.size = FloatSize2d(place.widthM / scale, place.heightM / scale)
                    label.setPose(place.pose.toRuntime())
                    label.setEnabled(true)
                    labels[pump.id] = label
                    entities += label
                }
            }
            // The outlines: a frame at the near side of each entity's box, facing the eye, drawn only while the
            // current view anchors to that entity with a highlight. The sensor's spot is approximate (dashed).
            val sensor = PumpLayout.sensorFix(poses[1], SystemClock.uptimeMillis())
            locator.set(PumpLayout.SensorEntity, sensor)
            val outlined = Pump.entries.map { Triple(it.id, it.label, it.temp) } +
                Triple(PumpLayout.SensorEntity, "Pump B temperature sensor", null)
            // Each outline's line is a glTF model (xrHighlightGlb): a model takes no system pointer, unlike a panel,
            // which takes it wherever it is, drawn or not (on the Aura the pointer went to pump B's outline panel while on
            // the card in front of it). Only the sensor's caption ("Approximate position") is on a panel, as small as
            // its text, and enabled only while shown. The model follows the view's style, the fix and the alarm colour.
            for ((entity, label, temp) in outlined) {
                val caption = composePanel(session, activity, parent, "$label caption", 0.1f to 0.05f) {
                    val c = outlineCaptionShown.value[entity]
                    if (c != null) XrHighlightCaptionContent(c, contentDescription = "$label, ${c.text}")
                }?.also { entities += it }
                launch {
                    val level = temp?.let { data.observe(it) } ?: flowOf(null)
                    combine(snapshotFlow { currentHighlights.value[entity] ?: HighlightStyle.NONE }, locator.locate(entity), level, snapshotFlow { currentColors.value }) { style, fix, datum, colors ->
                        Triple(EntityHighlight.of(style, fix), fix to style, if (datum?.level == XrUiLevel.ALARM) colors.fail else colors.accent)
                    }.collect { (h, fixStyle, color) ->
                        val panel = if (h.visible) PumpLayout.outlinePanel(eye.position, fixStyle.first, fixStyle.second) else null
                        models.show(entity, panel?.let { xrHighlightGlb(h, it.frame, color) }, panel?.pose ?: Pose3())
                        val c = panel?.let { PumpLayout.outlineCaptions(it, h).firstOrNull() }
                        outlineCaptionShown.value = outlineCaptionShown.value - entity + (if (c != null) mapOf(entity to c) else emptyMap())
                        caption?.let { e ->
                            runCatching {
                                if (c == null) e.setEnabled(false) else {
                                    e.size = FloatSize2d(c.widthM, c.heightM)
                                    e.setPose(c.pose.toRuntime())
                                    e.setEnabled(true)
                                }
                            }
                        }
                    }
                }
            }
            onEye(eye)   // after the fixes are in the locator, so the first placement of the cards finds pump B
            Log.i(PumpDevice.LogTag, "pumps placed from eye ${eye.position}, first at ${poses[0].position}")
            status = SceneStatus.SHOWN
            // The cutaway in place of the whole pump while the kit shows it; the whole pump again after.
            if (cutaways == null) kotlinx.coroutines.awaitCancellation()
            snapshotFlow { cutaways.showing }.collect { showing ->
                for ((id, c) in cut) {
                    val on = id in showing
                    c.setEnabled(on)
                    whole[id]?.setEnabled(!on)
                    // The cutaway's own caption goes where the label is; the card gives the temperature meanwhile.
                    labels[id]?.setEnabled(!on)
                    Log.i(PumpDevice.LogTag, "$id: ${if (on) "cutaway" else "whole"} model shown")
                }
            }
            kotlinx.coroutines.awaitCancellation()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(PumpDevice.LogTag, "pumps not placed", e)
            status = SceneStatus.FAILED
        } finally {
            for (e in entities) runCatching { e.setEnabled(false) }
            runCatching { models.close() }
            runCatching { model.close() }
            runCatching { pad?.close() }
            runCatching { cutawayModel?.close() }
        }
    }
    return status
}

/** A pump's label: its name and temperature, with the alarm colour when it is in alarm. */
@Composable
fun PumpLabel(pump: Pump, data: XrUiData) {
    val colors = LocalXrTheme.current.colors
    val datum by data.observe(pump.temp).collectAsState()
    val alarm = datum?.level == XrUiLevel.ALARM
    Box(
        Modifier.fillMaxSize().background(colors.panel, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        val text = pump.label + (datum?.let { "  ${it.text} °C" } ?: "")
        // The text's size in dp (a dp is an angle here, PumpLayout.label), whatever the system's font scale.
        val size = with(LocalDensity.current) { PumpLayout.LabelTextDp.dp.toSp() }
        Text(text, style = XrType.Title.copy(fontSize = size), color = if (alarm) colors.fail else colors.textHi, maxLines = 1)
    }
}

/** Loads the model, trying again when a renderer restart cancels the load; null (logged) when it cannot. */
private suspend fun loadModel(session: Session, asset: String): GltfModel? {
    repeat(5) { attempt ->
        try {
            return GltfModel.create(session, Paths.get(asset))
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            Log.i(PumpDevice.LogTag, "model load cancelled by the renderer (attempt ${attempt + 1}), trying again")
            delay(500)
        } catch (e: Exception) {
            Log.w(PumpDevice.LogTag, "model $asset not loaded", e)
            return null
        }
    }
    return null
}

/** A SceneCore panel in ActivitySpace, [size] (width, height) metres, showing [content], hidden until enabled. */
internal fun composePanel(
    session: Session,
    activity: ComponentActivity,
    parent: androidx.compose.runtime.CompositionContext,
    name: String,
    size: Pair<Float, Float>,
    content: @Composable () -> Unit,
): PanelEntity? {
    val view = ComposeView(activity).apply {
        setViewTreeLifecycleOwner(activity)
        setViewTreeSavedStateRegistryOwner(activity)
        setParentCompositionContext(parent)
        setContent(content)
    }
    return runCatching {
        PanelEntity.create(
            session, debugPointerLog(view, name), FloatSize2d(size.first, size.second), name, Pose.Identity,
            session.scene.activitySpace,
        ).also {
            it.cornerRadius = 0f
            it.setEnabled(false)
        }
    }.onFailure { Log.w(PumpDevice.LogTag, "label $name not created", it) }.getOrNull()
}

/** A toolkit pose as a Jetpack XR pose (both in metres, the same axes). */
internal fun Pose3.toRuntime(): Pose =
    Pose(Vector3(position.x, position.y, position.z), Quaternion(rotation.x, rotation.y, rotation.z, rotation.w))
