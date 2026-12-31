// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiKitNode
import com.datamesh.xr.toolkit.spec.XrUiLayout
import com.datamesh.xr.toolkit.spec.XrUiVersion
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The kit extension point ([XrUiKitRenderer]): no kit is today's renderer; an installed kit draws its nodes. */
@OptIn(ExperimentalCoroutinesApi::class)
class XrUiKitHostTest {
    private val calls = mutableListOf<XrActionCall>()
    private val rejected = mutableListOf<XrUiRejection>()
    private val aura = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
    private val voice = XrUiVoiceConfirm(listOf("Confirm"), prompt = { "Say Confirm to $it" })

    private fun TestScope.host(kits: List<XrUiKitRenderer> = emptyList(), limits: LayoutLimits? = aura) = XrUiHost(
        Pump.actions(calls), Pump.data(), this, limits = limits, check = XrUiPreDisplayCheck(audit = true),
        onRejected = { rejected += it }, worker = StandardTestDispatcher(testScheduler), kits = kits,
    )

    /** What a view shows, as text: its cards, their slots and nodes, the commands and the voice commands. */
    private fun shape(host: XrUiHost): String {
        val v = host.current ?: return "none"
        return v.cards.joinToString(" | ") { c -> "${c.slot}:${c.anchorId}:" + c.children.joinToString(",") { it.type } } +
            " ; " + host.commands.joinToString(",") { it.label } + " ; " + host.voiceCommands.joinToString(",") { it.label } +
            " ; scene=" + host.sceneContent.size + " kit=" + host.kitBindings.size
    }

    @Test fun withoutKitsEveryViewIsAsBefore() = runTest {
        // The same views, the same issues and the same pre-display reports with no kits as with a host made without
        // the kits parameter, and with a kit the descriptions do not declare at a version it draws.
        for (name in Pump.views) {
            val plain = XrUiHost(Pump.actions(calls), Pump.data(), this, limits = aura, check = XrUiPreDisplayCheck(audit = true),
                worker = StandardTestDispatcher(testScheduler))
            plain.submit(Pump.json(name)).join()
            val none = host()
            none.submit(Pump.json(name)).join()
            val newer = host(listOf(FakeKit(version = XrUiVersion(2, 0))))
            newer.submit(Pump.json(name)).join()
            assertNotNull(name, plain.doc)
            assertEquals(name, shape(plain), shape(none))
            assertEquals(name, shape(plain), shape(newer))
            assertEquals(name, 0, none.kitBindings.size)
        }
        assertTrue(rejected.joinToString(), rejected.isEmpty())
    }

    @Test fun withoutKitsTheChecksAndPosesAreAsBefore() = runTest {
        val head = Pose3(Vec3(0f, 1.6f, 0f))
        for (name in Pump.views) {
            val doc = XrUiDoc.parse(Pump.json(name)).doc!!
            val before = XrUiPlacement.place(doc, aura, head)
            val after = XrUiPlacement.place(doc, aura, head, kits = emptyList())
            assertEquals(name, before.cards.map { it.sizeDp to it.pose }, after.cards.map { it.sizeDp to it.pose })
            val probe = XrUiProbe(aura)
            assertEquals(name, probe.probe(doc, Pump.actions()).issues.map { it.code + it.path },
                probe.probe(doc, Pump.actions(), kits = emptyList()).issues.map { it.code + it.path })
        }
    }

    @Test fun anInstalledKitDrawsItsNodesInsteadOfTheirFallbacks() = runTest {
        val kit = FakeKit()
        val host = host(listOf(kit))
        host.submit(Pump.json("pump-details")).join()
        assertTrue(rejected.joinToString(), rejected.isEmpty())
        val trend = host.kitBindings.single()
        assertEquals("industrial.trend", trend.node.type)
        assertTrue(host.current!!.has(trend.node))
        assertFalse("the fallback is not drawn", host.current!!.has((trend.node as XrUiKitNode).fallback!!))
        assertTrue(host.sceneContent.isEmpty())
    }

    @Test fun aRootColumnsKitNodeIsSceneContentNotACard() = runTest {
        val host = host(listOf(FakeKit()))
        host.submit(Pump.json("pump-sensor")).join()
        assertTrue(rejected.joinToString(), rejected.isEmpty())
        assertEquals(listOf("industrial.cutaway"), host.sceneContent.map { it.node.type })
        // Without the kit the cutaway's fallback is a card of its own; with it, only the label card is.
        assertEquals(1, host.current!!.cards.size)
        val doc = host.doc!!
        val placement = XrUiPlacement.place(doc, aura, Pose3(Vec3(0f, 1.6f, 0f)), kits = host.kits)
        assertEquals(1, placement.cards.size)
    }

    @Test fun theKitsSizesAreTheEstimateTheChecksAndPosesUse() = runTest {
        val kit = FakeKit()
        val doc = XrUiDoc.parse(Pump.json("pump-record")).doc!!
        val placement = XrUiPlacement.place(doc, aura, Pose3(Vec3(0f, 1.6f, 0f)), kits = listOf(kit))
        val card = doc.root
        assertEquals(XrUiLayout.sizeDp(card, aura.fontScale, setOf("industrial"), kit.sizes), placement.cards.single().sizeDp)
        // The nominal 160 dp would not fit the Aura's band; the kit's 56 dp does.
        val host = host(listOf(kit))
        host.submit(Pump.json("pump-record")).join()
        assertTrue(rejected.joinToString(), rejected.isEmpty())
        assertEquals("pump-alarm.record", host.doc?.id)
    }

    @Test fun aKitDeclaredAtANewerMinorShowsTheFallbacks() = runTest {
        val host = host(listOf(FakeKit()))
        host.submit(Pump.json("pump-details").replace("industrial/1.0", "industrial/1.3")).join()
        assertTrue(host.kitBindings.isEmpty())
        assertEquals(1, host.current!!.cards.size)
    }

    @Test fun theKitsCheckRefusesTheWholeView() = runTest {
        val host = host(listOf(FakeKit(refuse = "industrial.trend")))
        host.submit(Pump.json("pump-overview")).join()
        host.submit(Pump.json("pump-details")).join()
        assertEquals("pump-alarm.overview", host.doc?.id)
        val issue = rejected.single().errors.single()
        assertEquals("fake.refused", issue.code)
        assertEquals("root.children[0].children[0].children[1]", issue.path)
    }

    @Test fun aNodeTheKitDoesNotHaveOrInTheWrongPlaceRefusesTheView() = runTest {
        val host = host(listOf(FakeKit()), limits = null)
        host.submit(Pump.json("pump-details").replace("industrial.trend", "industrial.gauge")).join()
        assertEquals("render.unsupported", rejected.last().errors.single().code)
        // A cutaway (3D content) inside a card, and a card node at the root column.
        host.submit(Pump.json("pump-details").replace("industrial.trend", "industrial.cutaway")).join()
        assertEquals("render.unsupported", rejected.last().errors.single().code)
        host.submit(Pump.json("pump-sensor").replace("industrial.cutaway", "industrial.trend")).join()
        assertEquals("render.unsupported", rejected.last().errors.single().code)
        assertNull(host.doc)
    }

    @Test fun confirmedFieldsGoToEveryActionAndStayAcrossViews() = runTest {
        val host = host(listOf(FakeKit()))
        host.submit(Pump.json("pump-note")).join()
        val field = host.kitBindings.single()
        assertTrue(host.onUnmatchedSpeech("valve leaking"))
        assertTrue("heard is not confirmed", host.fields.isEmpty())
        // The field's confirm word comes first, ahead of the view's own buttons.
        assertEquals("Done", host.voiceCommands.first().label)
        val done = host.voiceCommands.first { it.label == "Done" }
        done.onClick()
        assertEquals(mapOf("observation" to "valve leaking"), host.fields)
        assertTrue(calls.isEmpty())
        // The view's "Save note" goes back to the record; the field goes with it, and with the record submitted from the
        // next view.
        host.voiceCommands.first { it.label == "Save note" }.onClick()
        assertEquals("view.record", calls.single().actionId)
        assertEquals(mapOf("observation" to "valve leaking"), calls.single().fields)
        host.submit(Pump.json("pump-record")).join()
        val submit = host.current!!.cards.single().children.last().children.first() as com.datamesh.xr.toolkit.spec.XrUiButton
        assertTrue(host.held(submit))
        assertEquals(mapOf("observation" to "valve leaking"), calls.last().fields)
        host.clearFields()
        assertTrue(host.fields.isEmpty())
        assertFalse(field === host.kitBindings.single())
    }

    @Test fun aButtonWaitingForItsVoiceConfirmationTakesSpeechFirst() = runTest {
        val host = host(listOf(FakeKit()))
        host.voiceConfirm = voice
        host.submit(Pump.json("pump-record")).join()
        val field = host.kitBindings.single() as FakeKit.FakeBinding
        // "Submit" arms the held button; "Confirm" then runs it, and is not dictated into the field.
        host.voiceCommands.first { it.label == "Submit" }.onClick()
        assertEquals("Submit record", host.awaitingConfirmation)
        assertTrue(host.onUnmatchedSpeech("Confirm"))
        assertEquals("record.submit", calls.single().actionId)
        assertTrue(field.speech.isEmpty())
        // Armed again, other speech cancels it and is not dictated either.
        host.voiceCommands.first { it.label == "Submit" }.onClick()
        assertFalse(host.onUnmatchedSpeech("eighty six"))
        assertNull(host.awaitingConfirmation)
        assertTrue(field.speech.isEmpty())
        // With nothing armed, the field takes it.
        assertTrue(host.onUnmatchedSpeech("86.4"))
        assertEquals(listOf("86.4"), field.speech)
    }

    @Test fun aCapturingNodeTakesAllSpeechAndTheViewsCommandsStepAside() = runTest {
        val host = host(listOf(FakeKit()))
        host.submit(Pump.json("pump-note")).join()
        val field = host.kitBindings.single() as FakeKit.FakeBinding
        assertTrue(host.voiceCommands.any { it.label == "Save note" })
        field.capturing = true
        field.onSpeech("valve leaking")
        // Only the capturing node's own commands: the view's "Save note" button is not one now.
        assertEquals(listOf("Done"), host.voiceCommands.map { it.label })
        field.heard = null
        assertTrue(host.voiceCommands.isEmpty())
        assertTrue(host.onUnmatchedSpeech("runs back to normal"))
        assertEquals("runs back to normal", field.speech.last())
        // The focus list and buttons are not affected.
        assertTrue(host.commands.any { it.label == "Save note" })
        field.capturing = false
        assertTrue(host.voiceCommands.any { it.label == "Save note" })
    }

    @Test fun aFieldHeardButNotConfirmedIsLostOnANewView() = runTest {
        val host = host(listOf(FakeKit()))
        host.submit(Pump.json("pump-note")).join()
        host.onUnmatchedSpeech("valve leaking")
        host.submit(Pump.json("pump-record")).join()
        assertTrue(host.fields.isEmpty())
        assertTrue("the new view's field heard nothing", (host.kitBindings.single() as FakeKit.FakeBinding).speech.isEmpty())
    }

    @Test fun theProbeSkipsSceneContentAndSizesKitNodes() = runTest {
        val kit = FakeKit()
        val doc = XrUiDoc.parse(Pump.json("pump-sensor")).doc!!
        val fix = EntityFix(Pose3(Vec3(0f, 0.6f, -5f)), Vec3(1f, 1f, 1f), FixConfidence.LOCKED, 0)
        val config = XrUiProbeConfig(entityPose = { fix })
        val with = XrUiProbe(aura, config).probe(doc, Pump.actions(), kits = listOf(kit))
        val without = XrUiProbe(aura, config).probe(doc, Pump.actions())
        assertTrue(with.toString(), with.ok)
        assertEquals("the cutaway's fallback card is not probed with the kit", without.targets.size, with.targets.size)
    }
}
