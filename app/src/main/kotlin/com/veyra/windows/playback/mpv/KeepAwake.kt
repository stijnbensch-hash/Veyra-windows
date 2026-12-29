package com.veyra.windows.playback.mpv

import com.sun.jna.Library
import com.sun.jna.Native

/**
 * Houdt het scherm en de pc wakker zolang er een film of serie speelt.
 *
 * Op een tv die via HDMI aan de pc hangt, valt het beeld anders na de ingestelde wachttijd in
 * sluimerstand. Apple zet tijdens het kijken de idle timer uit; op Windows doet
 * `SetThreadExecutionState(ES_CONTINUOUS | ES_SYSTEM_REQUIRED | ES_DISPLAY_REQUIRED)` hetzelfde.
 * Bij pauzeren of sluiten wordt de vlag teruggezet, zodat de pc weer gewoon in slaap valt.
 *
 * Buiten Windows (de tests draaien op de Mac) is dit een vriendelijke no-op; de bibliotheek wordt
 * pas geladen als de vlag echt gezet wordt.
 */
object KeepAwake {
    private const val ES_CONTINUOUS = 0x80000000.toInt()
    private const val ES_SYSTEM_REQUIRED = 0x00000001
    private const val ES_DISPLAY_REQUIRED = 0x00000002

    private val isWindows = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)

    private val kernel32: Kernel32Power? by lazy {
        if (!isWindows) {
            null
        } else {
            runCatching { Native.load("kernel32", Kernel32Power::class.java) }.getOrNull()
        }
    }

    @Volatile
    private var held = false

    /** Zet de vlag aan (een tweede aanroep tijdens het spelen doet niets extra). */
    @Synchronized
    fun hold() {
        if (held) return
        held = true
        runCatching { kernel32?.SetThreadExecutionState(ES_CONTINUOUS or ES_SYSTEM_REQUIRED or ES_DISPLAY_REQUIRED) }
    }

    /** Haalt de vlag weg; daarna mag het scherm weer in sluimerstand. */
    @Synchronized
    fun release() {
        if (!held) return
        held = false
        runCatching { kernel32?.SetThreadExecutionState(ES_CONTINUOUS) }
    }

    /** `EXECUTION_STATE SetThreadExecutionState(EXECUTION_STATE)` uit de Windows-API. */
    private interface Kernel32Power : Library {
        fun SetThreadExecutionState(flags: Int): Int
    }
}
