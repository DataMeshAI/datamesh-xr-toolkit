// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** One test per rule, a passing and a failing view each; the pump views across profiles; determinism. */
class XrUiValidatorTest {
    private fun assumed(v: Double) = Sourced(v, Source.ASSUMED)

    private val glasses = DeviceProfile.Builder("glasses-stub")
        .displayKind(Sourced(DisplayKind.OPTICAL_SEE_THROUGH, Source.PLATFORM_DOC))
        .viewBudgetHDeg(assumed(55.0)).viewBudgetVDeg(assumed(30.0)).minTargetDeg(assumed(2.0))
        .fontScale(Sourced(1.3, Source.MEASURED)).fullSpaceScale(Sourced(1.75, Source.MEASURED)).build()

    private val headset = DeviceProfile.Builder("headset-stub")
        .displayKind(Sourced(DisplayKind.VIDEO_PASSTHROUGH, Source.PLATFORM_DOC))
        .viewBudgetHDeg(assumed(80.0)).minTargetDeg(assumed(1.5)).build()

    private val generic = DeviceProfile.Builder("generic-stub").viewBudgetHDeg(assumed(40.0)).build()

    private val pumpActions = mapOf(
        "view.sensor" to XrUiConfirm.NONE, "view.record" to XrUiConfirm.NONE, "view.details" to XrUiConfirm.NONE,
        "view.note" to XrUiConfirm.NONE, "view.overview" to XrUiConfirm.NONE, "record.submit" to XrUiConfirm.HOLD,
    )
    private val pumpNames = mapOf("record.submit" to "Submit record")
    private val pumpData = setOf("pump-b.temp", "pump-b.temp.series")

    private fun limits(rule: RuleProfile = RuleProfiles.IndustrialGlasses, device: DeviceProfile? = glasses) =
        LayoutLimits.of(rule, device).orThrow()

    private fun validator(
        rule: RuleProfile = RuleProfiles.IndustrialGlasses,
        device: DeviceProfile? = glasses,
        actions: Map<String, XrUiConfirm> = pumpActions,
        data: Set<String> = pumpData,
        audit: Boolean = true,
        kits: List<String> = emptyList(),
        lightFills: Boolean = false,
        names: Map<String, String> = pumpNames,
    ) = XrUiValidator(limits(rule, device), actions, names, { it in data }, audit, kits, lightFills)

    private fun rules(r: ValidationReport) = r.findings.map { it.rule }.toSet()

    private fun card(vararg children: XrUiNode, slot: XrUiSlot? = XrUiSlot.BELOW) =
        XrUi.doc("t", XrUi.card(*children, slot = slot))

    private val fixtures: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile && File(it, "conformance").isDirectory }.let { File(it, "conformance/ui") }

    private fun pump(name: String) = File(fixtures, "$name.json").readBytes()

    /** The V-LAYOUT-002 message for the tall beside-anchor card on the Aura; the C# validator test holds the same text. */
    private val besideMessage =
        "the card is about 12.6 degrees tall and the \"below\" band has 9.4: a \"beside-anchor\" card moves into that band when its entity is lost, so it must fit there too, and this one would reach into the 10.0 degree keep-out at the centre of view; shorten it"

    @Test fun thePumpViewsPassOnTheAuraWithItsBandClampedToTheFieldOfView() {
        val r = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura) as LimitsResult.Ok
        val fovV = BuiltInDeviceProfiles.XrealAura.display.fovVDeg!!.value
        assertEquals(fovV / 2 - LayoutLimits.FOV_EDGE_MARGIN_DEG, r.limits.belowBandDeg.endInclusive, 1e-9)
        assertEquals(10.0, r.limits.belowBandDeg.start, 0.0)
        assertTrue(r.notes.any { it.startsWith("band clamped to the device FOV") })
        assertTrue("belowBandDeg" in r.limits.unverified)
        val v = XrUiValidator(r.limits, pumpActions, pumpNames, { it in pumpData }, true, emptyList(), false)
        for (view in listOf("pump-overview", "pump-sensor", "pump-record")) {
            val report = v.validate(pump(view))
            assertTrue("$view: ${report.findings}", report.ok)
            assertTrue("$view: ${report.findings}", report.findings.none { it.rule == XrUiRules.LAYOUT_002 })
        }
    }

    @Test fun aFieldOfViewTooShortForTheBandIsIncompatible() {
        val short = DeviceProfile.Builder("short-stub").fovVDeg(assumed(22.0)).build()
        val r = LayoutLimits.of(RuleProfiles.IndustrialGlasses, short)
        assertTrue(r is LimitsResult.Incompatible)
        assertTrue((r as LimitsResult.Incompatible).reasons.any { it.startsWith("belowBandDeg:") })
        // A field of view tall enough leaves the band as the rule profile has it.
        val tall = LayoutLimits.of(RuleProfiles.IndustrialGlasses, DeviceProfile.Builder("tall").fovVDeg(assumed(100.0)).build()) as LimitsResult.Ok
        assertEquals(RuleProfiles.IndustrialGlasses.belowBandDeg, tall.limits.belowBandDeg)
        assertTrue(tall.notes.none { it.startsWith("band clamped") })
    }

    @Test fun thePumpViewsPassUnderEveryProfileAndStubDevice() {
        for (rule in RuleProfiles.all) for (device in listOf(glasses, headset, generic, null)) {
            for (view in listOf("pump-overview", "pump-sensor", "pump-record")) {
                val r = validator(rule, device).validate(pump(view))
                assertTrue("$view ${rule.name} ${device?.id}: $r", r.ok && r.errors.isEmpty())
                assertTrue("$view ${rule.name} ${device?.id}: $r", r.warnings.isEmpty())
            }
        }
    }

    @Test fun structureFindingsComeFromTheParser() {
        val v = validator()
        assertEquals(setOf(XrUiRules.SCHEMA_001), rules(v.validate("{")))
        assertEquals(setOf(XrUiRules.SCHEMA_002), rules(v.validate("""{"schema":"datamesh-xr-ui/2.0"}""")))
        val long = "x".repeat(XrUiFormat.MAX_TEXT + 1)
        assertEquals(setOf(XrUiRules.SCHEMA_004), rules(v.validate("""{"schema":"datamesh-xr-ui/1.0","id":"t","root":{"type":"card","children":[{"type":"text","text":"$long"}]}}""")))
        assertEquals(setOf(XrUiRules.SCHEMA_003), rules(v.validate(ByteArray(XrUiFormat.MAX_BYTES + 1) { ' '.code.toByte() })))
        // A newer minor version is accepted with a warning.
        val minor = v.validate("""{"schema":"datamesh-xr-ui/1.3","id":"t","root":{"type":"card","children":[{"type":"divider"}]}}""")
        assertTrue(minor.ok)
        assertEquals(listOf(XrUiRules.SCHEMA_001), minor.warnings.map { it.rule })
    }

    @Test fun unregisteredActionsAreRefused() {
        val ok = card(XrUi.button("Back", action = "view.overview"))
        val bad = card(XrUi.button("Launch", action = "rocket.launch"))
        assertTrue(validator().validate(ok).ok)
        val r = validator().validate(bad)
        assertEquals(listOf(XrUiRules.ACT_001), r.findings.map { it.rule })
        assertEquals("root.children[0].action", r.findings[0].path)
        val voice = XrUi.doc("t", XrUi.card(XrUi.text("x")), voice = listOf(XrUi.voice("Go", "nowhere")))
        assertEquals("voice[0].action", validator().validate(voice).findings.single().path)
    }

    @Test fun aDescriptionMayStrengthenButNotWeakenConfirmation() {
        val actions = pumpActions + ("alarm.ack" to XrUiConfirm.CONFIRM)
        val v = validator(actions = actions, names = pumpNames + ("alarm.ack" to "Acknowledge alarm") + ("view.overview" to "Overview"))
        assertTrue(v.validate(card(XrUi.button("Acknowledge", action = "alarm.ack", confirm = XrUiConfirm.HOLD))).ok)
        assertTrue(v.validate(card(XrUi.button("Back", action = "view.overview", confirm = XrUiConfirm.CONFIRM))).ok)
        assertTrue(v.validate(card(XrUi.button("Submit", action = "record.submit"))).ok)
        assertEquals(setOf(XrUiRules.ACT_002), rules(v.validate(card(XrUi.button("Acknowledge", action = "alarm.ack", confirm = XrUiConfirm.NONE)))))
        assertEquals(setOf(XrUiRules.ACT_002), rules(v.validate(card(XrUi.button("Submit", action = "record.submit", confirm = XrUiConfirm.CONFIRM)))))
    }

    @Test fun aViewWithoutAnAnchorInAScene() {
        fun v(rule: RuleProfile, device: DeviceProfile?, scene: Boolean) =
            XrUiValidator(limits(rule, device), pumpActions, pumpNames, { it in pumpData }, true, emptyList(), false, null, scene)
        val unanchored = card(XrUi.text("Line 3 running"))
        val anchored = XrUi.doc("t", XrUi.card(XrUi.text("Pump B"), slot = XrUiSlot.BELOW, anchor = "a1"),
            anchors = listOf(XrUi.anchor("a1", "pump-b")))
        val ind = v(RuleProfiles.IndustrialGlasses, glasses, true).validate(unanchored)
        assertTrue(ind.ok)
        assertEquals(listOf(Triple(XrUiRules.ANCHOR_001, XrUiSeverity.WARNING, "root")), ind.findings.map { Triple(it.rule, it.severity, it.path) })
        assertEquals(setOf(XrUiRules.ANCHOR_001), rules(v(RuleProfiles.ImmersiveVR, headset, true).validate(unanchored)))
        assertTrue(v(RuleProfiles.MixedRealityGame, headset, true).validate(unanchored).findings.isEmpty())
        assertTrue(v(RuleProfiles.IndustrialGlasses, glasses, true).validate(anchored).findings.isEmpty())
        assertTrue(v(RuleProfiles.IndustrialGlasses, glasses, false).validate(unanchored).findings.isEmpty())
        // A hand card is not in view: nothing to cover.
        assertTrue(v(RuleProfiles.IndustrialGlasses, glasses, true).validate(card(XrUi.text("Menu"), slot = XrUiSlot.HAND)).findings.isEmpty())
        // The input is in the hash only when true: a validator that does not know about entities hashes as before.
        assertEquals(validator().validate(unanchored).hash, v(RuleProfiles.IndustrialGlasses, glasses, false).validate(unanchored).hash)
        assertNotEquals(validator().validate(unanchored).hash, v(RuleProfiles.IndustrialGlasses, glasses, true).validate(unanchored).hash)
    }

    @Test fun consequentialButtonsNeedARegisteredName() {
        // The label is the model's; the wearer confirms by the registered name, so a consequential action needs one.
        val doc = card(XrUi.button("View", action = "record.submit"))
        assertTrue(validator().validate(doc).ok)
        val ind = validator(names = emptyMap()).validate(doc)
        assertFalse(ind.ok)
        assertEquals(listOf(Triple(XrUiRules.ACT_004, XrUiSeverity.ERROR, "root.children[0].action")),
            ind.findings.map { Triple(it.rule, it.severity, it.path) })
        val vr = validator(RuleProfiles.ImmersiveVR, headset, names = emptyMap()).validate(doc)
        assertTrue(vr.ok)
        assertEquals(listOf(XrUiRules.ACT_004 to XrUiSeverity.WARNING), vr.findings.map { it.rule to it.severity })
        // The effective level counts: a NONE action a description asks to hold needs a name too; one without does not.
        assertEquals(setOf(XrUiRules.ACT_004),
            rules(validator().validate(card(XrUi.button("Back", action = "view.overview", confirm = XrUiConfirm.HOLD)))))
        assertTrue(validator(names = emptyMap()).validate(card(XrUi.button("Back", action = "view.overview"))).ok)
        // The names are an input of the hash.
        assertNotEquals(validator().validate(doc).hash, validator(names = mapOf("record.submit" to "Send")).validate(doc).hash)
    }

    @Test fun aRegisteredNameWidensItsButtonByTheNameBesideIt() {
        val b = XrUi.button("View", action = "record.submit")
        val actions = mapOf("record.submit" to XrUiConfirm.HOLD)
        val names = mapOf("record.submit" to "Submit record")
        val plain = XrUiLayout.sizeDp(b, 1.3)
        val named = XrUiLayout.sizeDp(b, 1.3, emptySet(), null, actions, names)
        // Beside the face: as tall as before, wider by the 8 dp gap and the name in caption text.
        assertEquals(plain.height, named.height, 1e-9)
        assertEquals(plain.width + 8.0 + 13 * 0.6 * 14.0 * 1.3, named.width, 1e-9)
        // A longer name is cut at 200 dp.
        val long = XrUiLayout.sizeDp(b, 1.3, emptySet(), null, actions, mapOf("record.submit" to "Submit the inspection record now"))
        assertEquals(plain.width + 8.0 + 200.0, long.width, 1e-9)
        // In a row the faces still share the width evenly; the name is added on top, so no face shrinks.
        val row = XrUi.row(b, XrUi.button("Add note", action = "view.note"), XrUi.button("Back", action = "view.overview"))
        val rowActions = actions + ("view.note" to XrUiConfirm.NONE) + ("view.overview" to XrUiConfirm.NONE)
        val plainRow = XrUiLayout.sizeDp(row, 1.3, emptySet(), null, rowActions, emptyMap())
        val namedRow = XrUiLayout.sizeDp(row, 1.3, emptySet(), null, rowActions, names)
        assertEquals(plainRow.width + 8.0 + 13 * 0.6 * 14.0 * 1.3, namedRow.width, 1e-9)
        assertEquals(plainRow.height, namedRow.height, 1e-9)
        // Not consequential, not registered or not named: no name.
        val back = XrUi.button("Back", action = "view.overview")
        assertEquals(XrUiLayout.sizeDp(back, 1.3), XrUiLayout.sizeDp(back, 1.3, emptySet(), null,
            mapOf("view.overview" to XrUiConfirm.NONE), mapOf("view.overview" to "Overview")))
        assertEquals(plain, XrUiLayout.sizeDp(b, 1.3, emptySet(), null, emptyMap(), names))
        assertEquals(plain, XrUiLayout.sizeDp(b, 1.3, emptySet(), null, actions, emptyMap()))
    }

    @Test fun consequentialActionsNeedAnAuditSinkUnderIndustrialGlasses() {
        val doc = card(XrUi.button("Submit", action = "record.submit"))
        assertTrue(validator(audit = true).validate(doc).ok)
        val ind = validator(audit = false).validate(doc)
        assertEquals(listOf(XrUiRules.ACT_003 to XrUiSeverity.ERROR), ind.findings.map { it.rule to it.severity })
        val vr = validator(RuleProfiles.ImmersiveVR, headset, audit = false).validate(doc)
        assertTrue(vr.ok)
        assertEquals(listOf(XrUiRules.ACT_003 to XrUiSeverity.WARNING), vr.findings.map { it.rule to it.severity })
        // Actions without consequence need no audit sink.
        assertTrue(validator(audit = false).validate(card(XrUi.button("Back", action = "view.overview"))).findings.isEmpty())
    }

    @Test fun dataMustExist() {
        assertTrue(validator().validate(card(XrUi.value("Temperature", "pump-b.temp"), XrUi.text("Now {data:pump-b.temp}"))).ok)
        val r = validator().validate(card(XrUi.value("Pressure", "pump-b.pressure"), XrUi.text("Now {data:pump-b.flow}")))
        assertEquals(listOf("root.children[0].bind", "root.children[1].text"), r.findings.map { it.path })
        assertEquals(setOf(XrUiRules.DATA_001), rules(r))
    }

    @Test fun aKitNodeNeedsItsKitOrAFallback() {
        val node = XrUi.kitNode("industrial.cutaway", mapOf("mode" to "variant"), fallback = null)
        val doc = XrUi.doc("t", XrUi.column(node, XrUi.card(XrUi.text("Cutaway"))), kits = listOf(XrUi.kit("industrial", 1, 0)))
        assertEquals(setOf(XrUiRules.KIT_001), rules(validator().validate(doc)))
        assertTrue(validator(kits = listOf("industrial/1.0")).validate(doc).ok)
        // An older minor version or another major version of the kit is not enough.
        val newer = XrUi.doc("t", XrUi.column(node, XrUi.card(XrUi.text("Cutaway"))), kits = listOf(XrUi.kit("industrial", 1, 2)))
        assertEquals(setOf(XrUiRules.KIT_001), rules(validator(kits = listOf("industrial/1.1")).validate(newer)))
        assertEquals(setOf(XrUiRules.KIT_001), rules(validator(kits = listOf("industrial/2.0")).validate(doc)))
        try {
            validator(kits = listOf("industrial"))
            throw AssertionError("accepted")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test fun voicePhrasesMustBeClearlyDifferent() {
        val actions = mapOf("a" to XrUiConfirm.NONE, "b" to XrUiConfirm.NONE)
        val v = validator(actions = actions, data = emptySet())
        assertTrue(v.validate(card(XrUi.row(XrUi.button("Start", action = "a"), XrUi.button("Stop", action = "b")))).ok)
        assertEquals(setOf(XrUiRules.VOICE_001), rules(v.validate(card(XrUi.row(XrUi.button("Stop", action = "a"), XrUi.button("Shop", action = "b"))))))
        assertEquals(setOf(XrUiRules.VOICE_001), rules(v.validate(card(XrUi.row(XrUi.button("Next  step", action = "a"), XrUi.button("next step", action = "b"))))))
        assertEquals(setOf(XrUiRules.VOICE_001), rules(v.validate(card(XrUi.row(XrUi.button("Start up", action = "a"), XrUi.button("Startup", action = "b"))))))
        // A different short word is told apart.
        assertTrue(v.validate(card(XrUi.row(XrUi.button("Pump A", action = "a"), XrUi.button("Pump B", action = "b")))).ok)
        assertTrue(v.validate(card(XrUi.row(XrUi.button("Valve 1", action = "a"), XrUi.button("Valve 2", action = "b")))).ok)
        // The same phrase for the same action is not ambiguous.
        val alias = XrUi.doc("t", XrUi.card(XrUi.button("Stop", action = "a")), voice = listOf(XrUi.voice("Stop", "a")))
        assertTrue(v.validate(alias).findings.isEmpty())
        val clash = XrUi.doc("t", XrUi.card(XrUi.button("Stop", action = "a")), voice = listOf(XrUi.voice("Stops", "b")))
        assertEquals("voice[0].phrase", v.validate(clash).findings.single().path)
    }

    private fun buttons(n: Int, label: (Int) -> String): Pair<XrUiNode, Map<String, XrUiConfirm>> {
        val bs = (0 until n).map { XrUi.button(label(it), action = "act.$it") }
        return XrUi.row(*bs.toTypedArray()) to (0 until n).associate { "act.$it" to XrUiConfirm.NONE }
    }

    private val words = listOf("Inlet valve", "Outlet valve", "Bypass line", "Drain cock", "Vent stack", "Cooling loop", "Spare feed")

    @Test fun aViewMustFitTheViewBudget() {
        val (narrow, a1) = buttons(2) { words[it] }
        val (wide, a2) = buttons(7) { words[it] }
        assertTrue(validator(actions = a1, data = emptySet()).validate(card(narrow)).ok)
        assertEquals(setOf(XrUiRules.LAYOUT_001), rules(validator(actions = a2, data = emptySet()).validate(card(wide))))
        assertTrue(validator(RuleProfiles.ImmersiveVR, headset, actions = a2, data = emptySet()).validate(card(wide)).ok)
    }

    private fun lines(n: Int) = (1..n).map { XrUi.text("Step $it of the task") }.toTypedArray()

    @Test fun cardsBelowMustStayOutOfTheCentralKeepOut() {
        assertTrue(validator().validate(card(*lines(6))).ok)
        val tall = validator().validate(card(*lines(10)))
        assertEquals(listOf(XrUiRules.LAYOUT_002 to "root"), tall.findings.map { it.rule to it.path })
        // A beside-anchor card goes in the below row when its entity is lost, so it must fit the band too; under
        // ImmersiveVR the rule is off.
        val beside = XrUi.doc("t", XrUi.card(*lines(10), slot = XrUiSlot.BESIDE_ANCHOR, anchor = "a"),
            anchors = listOf(XrUi.anchor("a", "entity:pump-b")))
        assertEquals(listOf(XrUiRules.LAYOUT_002 to "root"), validator().validate(beside).findings.map { it.rule to it.path })
        assertTrue(validator(RuleProfiles.ImmersiveVR, glasses).validate(card(*lines(10))).ok)
        assertTrue(validator(RuleProfiles.ImmersiveVR, glasses).validate(beside).ok)
        // The same wording as the Godot plugin's C# validator.
        val aura = (LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura) as LimitsResult.Ok).limits
        val tallBeside = XrUiValidator(aura, mapOf("view.sensor" to XrUiConfirm.NONE, "view.overview" to XrUiConfirm.NONE),
            { it == "pump-b.temp" }).validate(pump("validate-beside-tall"))
        assertEquals(listOf(besideMessage), tallBeside.findings.map { it.message })
    }

    @Test fun fullViewPanelsAndTheWorldSlotNeedTheProfileAndTheDevice() {
        val world = card(XrUi.text("Scoreboard"), slot = XrUiSlot.WORLD)
        assertEquals(listOf(XrUiRules.LAYOUT_003 to "root.slot"), validator().validate(world).findings.map { it.rule to it.path })
        assertTrue(validator(RuleProfiles.ImmersiveVR, glasses).validate(world).ok)

        val (row, actions) = buttons(6) { listOf("Pressure", "Flow rate", "Vibration", "Noise", "Leakage", "Heat")[it] }
        val large = card(*lines(6).map { it as XrUiNode }.toTypedArray(), row)
        assertTrue(validator(RuleProfiles.ImmersiveVR, headset, actions = actions).validate(large).ok)
        // The downgrade: ImmersiveVR on optical see-through refuses the full-view panel...
        val down = validator(RuleProfiles.ImmersiveVR, glasses, actions = actions).validate(large)
        assertEquals(listOf(XrUiRules.LAYOUT_003 to "root"), down.findings.map { it.rule to it.path })
        // ...and still shows small views.
        assertTrue(validator(RuleProfiles.ImmersiveVR, glasses).validate(card(XrUi.text("Score 3"))).ok)
    }

    @Test fun cardsAreCountedIncludingFallbacksShownAsCards() {
        val two = XrUi.doc("t", XrUi.column(XrUi.card(XrUi.text("A")), XrUi.card(XrUi.text("B"), slot = XrUiSlot.HAND)))
        val three = XrUi.doc("t", XrUi.column(XrUi.card(XrUi.text("A")), XrUi.card(XrUi.text("B")), XrUi.card(XrUi.text("C"))))
        assertTrue(validator().validate(two).ok)
        assertEquals(setOf(XrUiRules.LAYOUT_004), rules(validator().validate(three)))
        assertTrue(validator(RuleProfiles.ImmersiveVR, headset).validate(three).ok)
        // The sensor view: the cutaway's fallback is a card, so it shows two; with the kit installed, one.
        val sensor = XrUiDoc.parse(pump("pump-sensor")).orThrow()
        val one = RuleProfile.fromJson("""{"schema":"datamesh-xr-rules/1.0","id":"OneCard","version":1,"extends":"IndustrialGlasses@1","maxCards":1}""")
        assertEquals(setOf(XrUiRules.LAYOUT_004), rules(validator(one).validate(sensor)))
        assertTrue(validator(one, kits = listOf("industrial/1.0")).validate(sensor).ok)
    }

    @Test fun textMustBeLargeEnough() {
        val d = DeviceProfile.Builder("d").minTextArcmin(assumed(45.0)).build()
        assertTrue(validator(device = d).validate(card(XrUi.text("Body text"))).ok)
        val r = validator(device = d).validate(card(XrUi.text("Note", XrUiTextRole.CAPTION), XrUi.hint("Say back")))
        assertEquals(listOf("root.children[0].text", "root.children[1].text"), r.findings.map { it.path })
        assertEquals(setOf(XrUiRules.TEXT_001), rules(r))
    }

    @Test fun targetsMustBeLargeEnough() {
        val doc = card(XrUi.button("Back", action = "view.overview"))
        assertTrue(validator().validate(doc).ok)
        val d = DeviceProfile.Builder("d").minTargetDeg(assumed(3.0)).build()
        assertEquals(listOf(XrUiRules.TGT_001 to "root.children[0]"), validator(device = d).validate(doc).findings.map { it.rule to it.path })
    }

    @Test fun targetsMustBeFarEnoughApart() {
        val actions = mapOf("a" to XrUiConfirm.NONE, "b" to XrUiConfirm.NONE)
        val row = card(XrUi.row(XrUi.button("North pump", action = "a"), XrUi.button("South pump", action = "b")))
        val list = card(XrUi.list(XrUi.button("North pump", action = "a"), XrUi.button("South pump", action = "b")))
        assertTrue(validator(actions = actions).validate(row).ok)
        assertEquals(listOf(XrUiRules.TGT_002 to XrUiSeverity.ERROR), validator(actions = actions).validate(list).findings.map { it.rule to it.severity })
        // ImmersiveVR makes it a warning; the list's 8 dp gap is wide enough for the headset's smaller limit.
        val loose = DeviceProfile.Builder("loose").minTargetGapDeg(assumed(0.6)).build()
        val vr = validator(RuleProfiles.ImmersiveVR, loose, actions = actions).validate(list)
        assertTrue(vr.ok)
        assertEquals(listOf(XrUiRules.TGT_002 to XrUiSeverity.WARNING), vr.findings.map { it.rule to it.severity })
        assertTrue(validator(RuleProfiles.ImmersiveVR, headset, actions = actions).validate(list).findings.isEmpty())
    }

    @Test fun lightFillsAreRefusedOnSeeThrough() {
        val doc = card(XrUi.text("Hello"))
        assertEquals(listOf(XrUiRules.SEE_001 to ""), validator(lightFills = true).validate(doc).findings.map { it.rule to it.path })
        assertTrue(validator(device = headset, lightFills = true).validate(doc).ok)
        assertTrue(validator(device = null, lightFills = true).validate(doc).ok)
        assertTrue(validator(lightFills = false).validate(doc).ok)
    }

    @Test fun precisionWordingIsOnlyAWarning() {
        for (rule in RuleProfiles.all) {
            val r = validator(rule, headset).validate(card(XrUi.text("Aligned within ±2 mm"), XrUi.value("Measured flow", "pump-b.temp")))
            assertTrue(r.ok)
            assertEquals(listOf(XrUiRules.CLAIM_001, XrUiRules.CLAIM_001), r.warnings.map { it.rule })
        }
        assertTrue(validator().validate(card(XrUi.text("Position is approximate"))).findings.isEmpty())
        val off = RuleProfile.fromJson("""{"schema":"datamesh-xr-rules/1.0","id":"Quiet","version":1,"extends":"IndustrialGlasses@1","rules":{"V-CLAIM-001":"off"}}""")
        assertTrue(validator(off).validate(card(XrUi.text("Measured"))).findings.isEmpty())
    }

    @Test fun findingsAreSortedErrorsFirstThenPathThenRule() {
        val doc = card(XrUi.text("Measured"), XrUi.button("Go", action = "nope"))
        val r = validator().validate(doc)
        assertEquals(listOf(XrUiSeverity.ERROR, XrUiSeverity.WARNING), r.findings.map { it.severity })
        assertFalse(r.ok)
        assertTrue(r.toString().startsWith("error V-ACT-001 at root.children[1].action"))
    }

    @Test fun theHashIsDeterministic() {
        val bytes = pump("pump-overview")
        val a = validator().validate(bytes)
        val b = validator().validate(String(bytes, Charsets.UTF_8))
        val c = validator().validate(XrUiDoc.parse(bytes).orThrow())
        assertEquals(a.hash, b.hash)
        assertEquals(a.hash, c.hash)
        assertEquals(64, a.hash.length)
        assertNotEquals(a.hash, validator(device = headset).validate(bytes).hash)
        assertNotEquals(a.hash, validator(data = setOf("pump-b.temp.series")).validate(bytes).hash)
        assertNotEquals(a.hash, validator(audit = false).validate(bytes).hash)
        assertEquals(validator().validate("{").hash, validator().validate("{").hash)
        assertNotEquals(validator().validate("{").hash, validator().validate("[").hash)
    }

    @Test fun theEstimateIsAFixedFormula() {
        assertEquals(0.04973, XrUiLayout.DEG_PER_DP, 1e-5)
        // The sizes of toolkit-ui's components: a 64 dp button, body text 17 sp on 25 sp lines.
        assertEquals(XrUiSizeDp(64.0, 64.0), XrUiLayout.sizeDp(XrUi.button("A", action = "a")))
        val b = XrUiLayout.sizeDp(XrUi.button("Submit", action = "a"))
        assertEquals(2 * 16 + 6 * 0.6 * 17, b.width, 1e-9)
        // Wide code points take a full em; text scales with the font.
        val wide = XrUiLayout.sizeDp(XrUi.text("\u6cf5\u6cf5"))
        assertEquals(2 * 17.0, wide.width, 1e-9)
        assertEquals(25 * 1.3, XrUiLayout.sizeDp(XrUi.text("ab"), fontScale = 1.3).height, 1e-9)
        // A long text wraps.
        assertTrue(XrUiLayout.sizeDp(XrUi.text("word ".repeat(30).trim())).height > 3 * 25.0)
        // Controls in a row share its width evenly, so each is as wide as the widest, 12 dp apart.
        val row = XrUiLayout.sizeDp(XrUi.row(XrUi.button("A", action = "a"), XrUi.button("Submit", action = "b")))
        assertEquals(2 * b.width + 12, row.width, 1e-9)
        // A kit node is its fallback, or a nominal box when its kit is installed.
        val kit = XrUi.kitNode("industrial.trend", emptyMap(), XrUi.text("ab", XrUiTextRole.CAPTION))
        assertEquals(XrUiLayout.sizeDp(XrUi.text("ab", XrUiTextRole.CAPTION)), XrUiLayout.sizeDp(kit))
        assertEquals(XrUiSizeDp(320.0, 160.0), XrUiLayout.sizeDp(kit, installedKits = setOf("industrial")))
    }
}
