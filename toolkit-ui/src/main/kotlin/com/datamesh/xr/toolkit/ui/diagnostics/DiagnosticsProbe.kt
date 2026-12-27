// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.diagnostics

import android.content.Context
import android.os.Debug
import android.os.PowerManager
import java.util.concurrent.Executor

/**
 * Memory use at one moment.
 *
 * @property javaHeapUsedBytes the Java heap in use (`Runtime.totalMemory - freeMemory`).
 * @property javaHeapMaxBytes the most the Java heap may grow to (`Runtime.maxMemory`).
 * @property nativeHeapBytes the native heap allocated (`Debug.getNativeHeapAllocatedSize`), or null when unknown.
 */
public data class MemoryStats(
    val javaHeapUsedBytes: Long = 0L,
    val javaHeapMaxBytes: Long = 0L,
    val nativeHeapBytes: Long? = null,
)

/** The device's thermal status, as `PowerManager` reports it (`THERMAL_STATUS_*`). */
public enum class ThermalLevel {
    /** Not known (no reading yet, or no thermal service). */
    UNKNOWN,

    /** No throttling. */
    NONE,

    /** Light throttling; the user does not notice. */
    LIGHT,

    /** Moderate throttling; performance may drop. */
    MODERATE,

    /** Severe throttling; the device is hot and slower. */
    SEVERE,

    /** The platform is cutting power hard. */
    CRITICAL,

    /** Key components are shutting down. */
    EMERGENCY,

    /** The device is about to shut down. */
    SHUTDOWN,

    ;

    /** Constructors. */
    public companion object {
        /** The level for a `PowerManager.THERMAL_STATUS_*` value; values outside 0..6 give [UNKNOWN]. */
        public fun fromPowerManager(status: Int): ThermalLevel = when (status) {
            PowerManager.THERMAL_STATUS_NONE -> NONE
            PowerManager.THERMAL_STATUS_LIGHT -> LIGHT
            PowerManager.THERMAL_STATUS_MODERATE -> MODERATE
            PowerManager.THERMAL_STATUS_SEVERE -> SEVERE
            PowerManager.THERMAL_STATUS_CRITICAL -> CRITICAL
            PowerManager.THERMAL_STATUS_EMERGENCY -> EMERGENCY
            PowerManager.THERMAL_STATUS_SHUTDOWN -> SHUTDOWN
            else -> UNKNOWN
        }
    }
}

/**
 * Where the diagnostics overlay reads memory and thermal status. [AndroidDiagnosticsProbe] reads the device; tests
 * pass a fake.
 */
public interface DiagnosticsProbe {
    /** Memory use now. Called about twice a second, so keep it cheap. */
    public fun memory(): MemoryStats

    /** The latest thermal status. */
    public fun thermal(): ThermalLevel

    /** Starts listening for changes (for example thermal callbacks). Called when the overlay starts collecting. */
    public fun start() {}

    /** Stops listening. Called when the overlay stops collecting. */
    public fun stop() {}
}

/**
 * Reads the Java heap from `Runtime`, the native heap from `Debug`, and the thermal status from `PowerManager`
 * (`currentThermalStatus` and a status listener while started). No proportional set size (PSS): reading it costs
 * milliseconds.
 *
 * @param context any context; the application context is kept.
 */
public class AndroidDiagnosticsProbe(context: Context) : DiagnosticsProbe {
    private val power = context.applicationContext.getSystemService(PowerManager::class.java)
    private val mainExecutor: Executor = context.applicationContext.mainExecutor

    @Volatile private var level: ThermalLevel = power?.let { ThermalLevel.fromPowerManager(it.currentThermalStatus) } ?: ThermalLevel.UNKNOWN
    private val listener = PowerManager.OnThermalStatusChangedListener { level = ThermalLevel.fromPowerManager(it) }
    private var listening = false

    override fun memory(): MemoryStats {
        val rt = Runtime.getRuntime()
        return MemoryStats(rt.totalMemory() - rt.freeMemory(), rt.maxMemory(), Debug.getNativeHeapAllocatedSize())
    }

    override fun thermal(): ThermalLevel = level

    override fun start() {
        val pm = power ?: return
        if (listening) return
        level = ThermalLevel.fromPowerManager(pm.currentThermalStatus)
        pm.addThermalStatusListener(mainExecutor, listener)
        listening = true
    }

    override fun stop() {
        if (!listening) return
        power?.removeThermalStatusListener(listener)
        listening = false
    }
}
