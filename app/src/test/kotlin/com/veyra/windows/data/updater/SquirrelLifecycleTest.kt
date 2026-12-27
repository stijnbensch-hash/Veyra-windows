package com.veyra.windows.data.updater

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SquirrelLifecycleTest {
    @Test
    fun herkentDeSquirrelHaken() {
        assertEquals(SquirrelHook.Install, SquirrelLifecycle.detect(arrayOf("--squirrel-install")))
        assertEquals(SquirrelHook.Updated, SquirrelLifecycle.detect(arrayOf("--squirrel-updated=1.0.0")))
        assertEquals(SquirrelHook.Uninstall, SquirrelLifecycle.detect(arrayOf("--squirrel-uninstall")))
        assertEquals(SquirrelHook.Obsolete, SquirrelLifecycle.detect(arrayOf("--squirrel-obsolete")))
        assertEquals(SquirrelHook.FirstRun, SquirrelLifecycle.detect(arrayOf("--squirrel-firstrun")))
        assertNull(SquirrelLifecycle.detect(emptyArray()))
        assertNull(SquirrelLifecycle.detect(arrayOf("--iets-anders")))
    }

    @Test
    fun alleenHakenStoppenDeApp() {
        assertTrue(SquirrelLifecycle.shouldExit(arrayOf("--squirrel-install")))
        assertTrue(SquirrelLifecycle.shouldExit(arrayOf("--squirrel-updated")))
        assertTrue(SquirrelLifecycle.shouldExit(arrayOf("--squirrel-uninstall")))
        assertTrue(SquirrelLifecycle.shouldExit(arrayOf("--squirrel-obsolete")))
        assertFalse(SquirrelLifecycle.shouldExit(arrayOf("--squirrel-firstrun")))
        assertFalse(SquirrelLifecycle.shouldExit(emptyArray()))
    }
}
