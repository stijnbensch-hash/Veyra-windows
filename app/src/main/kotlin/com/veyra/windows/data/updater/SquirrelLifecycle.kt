package com.veyra.windows.data.updater

/**
 * De opstarthaken die Squirrel.Windows en Velopack (de verpakking van Strand) aan de app geven:
 * na het installeren, bijwerken, verwijderen of verouderen start de installateur de app één keer met
 * zo'n vlag. De app hoort die vlag af te handelen (snelkoppelingen maakt de verpakker) en daarna
 * meteen te stoppen; alleen `--squirrel-firstrun` start de app gewoon.
 */
enum class SquirrelHook(val flag: String) {
    Install("--squirrel-install"),
    Updated("--squirrel-updated"),
    Uninstall("--squirrel-uninstall"),
    Obsolete("--squirrel-obsolete"),
    FirstRun("--squirrel-firstrun"),
    ;

    /** Of de app na het afhandelen van deze haak moet stoppen in plaats van een venster te openen. */
    val exitsAfterHandling: Boolean get() = this != FirstRun
}

object SquirrelLifecycle {
    /** Welke haak er in de opstartargumenten zit, of null bij een gewone start. */
    fun detect(args: Array<String>): SquirrelHook? {
        for (arg in args) {
            val normalized = arg.trim()
            val hook = SquirrelHook.entries.firstOrNull { hook ->
                normalized.equals(hook.flag, ignoreCase = true) ||
                    normalized.startsWith(hook.flag + "=", ignoreCase = true)
            }
            if (hook != null) return hook
        }
        return null
    }

    /** True als de app direct na het opstarten netjes moet afsluiten (een haak, niet de eerste start). */
    fun shouldExit(args: Array<String>): Boolean = detect(args)?.exitsAfterHandling == true
}
