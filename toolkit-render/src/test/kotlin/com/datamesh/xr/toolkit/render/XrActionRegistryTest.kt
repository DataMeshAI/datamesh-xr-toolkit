// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.spec.XrUiConfirm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class XrActionRegistryTest {
    private val calls = mutableListOf<XrActionCall>()
    private val registry = XrActionRegistry()
        .register(XrAction("view.sensor", XrUiConfirm.NONE) { calls += it })
        .register(XrAction("alarm.ack", XrUiConfirm.CONFIRM) { calls += it })
        .register(XrAction("record.submit", XrUiConfirm.HOLD) { calls += it })

    @Test fun keepsIdsInOrder() {
        assertEquals(listOf("view.sensor", "alarm.ack", "record.submit"), registry.ids)
        assertTrue("view.sensor" in registry)
        assertFalse("view.nothing" in registry)
        assertEquals(XrUiConfirm.HOLD, registry.consequenceOf("record.submit"))
        assertNull(registry.consequenceOf("view.nothing"))
    }

    @Test fun refusesATakenIdAndABadId() {
        assertThrows(IllegalArgumentException::class.java) { registry.register(XrAction("view.sensor", XrUiConfirm.HOLD) {}) }
        assertEquals("a taken ID keeps its first consequence", XrUiConfirm.NONE, registry.consequenceOf("view.sensor"))
        assertThrows(IllegalArgumentException::class.java) { XrAction("", XrUiConfirm.NONE) {} }
        assertThrows(IllegalArgumentException::class.java) { XrAction("has space", XrUiConfirm.NONE) {} }
        assertThrows(IllegalArgumentException::class.java) { XrAction("x".repeat(129), XrUiConfirm.NONE) {} }
    }

    @Test fun aCommandRunsTheAction() {
        val command = registry.toCommand("view.sensor", "Sensor location")
        assertEquals("Sensor location", command.label)
        command.onClick()
        assertEquals(listOf("view.sensor"), calls.map { it.actionId })
        assertEquals(XrUiConfirm.NONE, calls.single().confirmedBy)
        assertNull(calls.single().viewId)
    }

    @Test fun anActionThatNeedsAConfirmationIsNeverACommand() {
        assertThrows(IllegalArgumentException::class.java) { registry.toCommand("record.submit", "Submit") }
        assertThrows(IllegalArgumentException::class.java) { registry.toCommand("alarm.ack", "Acknowledge") }
        assertThrows(IllegalArgumentException::class.java) { registry.toCommand("view.nothing", "Nothing") }
    }

    @Test fun appCodeCannotRunAnActionDirectly() {
        val exposed = XrAction::class.java.methods.filter { kotlin.jvm.functions.Function1::class.java.isAssignableFrom(it.returnType) }
            .filter { java.lang.reflect.Modifier.isPublic(it.modifiers) && !it.name.contains('$') }
        assertTrue("no public member hands out what an action does: $exposed", exposed.isEmpty())
    }

    @Test fun invokingNeverSkipsTheRegisteredConfirmation() {
        assertFalse(registry.invoke("record.submit", "v", null, XrUiConfirm.NONE))
        assertFalse(registry.invoke("record.submit", "v", null, XrUiConfirm.CONFIRM))
        assertFalse(registry.invoke("alarm.ack", "v", null, XrUiConfirm.NONE))
        assertFalse(registry.invoke("view.nothing", "v", null, XrUiConfirm.HOLD))
        assertTrue(calls.isEmpty())
        assertTrue(registry.invoke("alarm.ack", "v", null, XrUiConfirm.HOLD))
        assertTrue(registry.invoke("record.submit", "v", null, XrUiConfirm.HOLD))
        assertEquals(listOf("alarm.ack", "record.submit"), calls.map { it.actionId })
        assertEquals("v", calls.last().viewId)
        assertTrue(calls.last().fields.isEmpty())
    }

    @Test fun strongestOfRegisteredAndDescribed() {
        assertEquals(XrUiConfirm.HOLD, strongest(XrUiConfirm.NONE, XrUiConfirm.HOLD))
        assertEquals(XrUiConfirm.HOLD, strongest(XrUiConfirm.HOLD, XrUiConfirm.NONE))
        assertEquals(XrUiConfirm.CONFIRM, strongest(XrUiConfirm.CONFIRM, null))
        assertEquals(XrUiConfirm.NONE, strongest(XrUiConfirm.NONE, null))
    }
}
