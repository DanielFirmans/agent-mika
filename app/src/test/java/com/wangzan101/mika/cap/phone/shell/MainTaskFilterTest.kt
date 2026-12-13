package com.wangzan101.mika.cap.phone.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MainTaskFilterTest {
    private val ownPkg = "com.wangzan101.mika"
    private val homePkgs = setOf("com.android.launcher3")

    @Test fun appBehindMikaInRecentsWithStaleVisibleFlagIsNotInUse() {
        val tasks = listOf(
            MainTaskSnapshot(10, setOf(ownPkg), 0, visible = true, MainTaskFilter.ACTIVITY_TYPE_STANDARD),
            MainTaskSnapshot(9, setOf("com.example.shop"), 0, visible = true, MainTaskFilter.ACTIVITY_TYPE_STANDARD),
        )
        val active = MainTaskFilter.activeMainTasks(tasks, ownPkg, homePkgs)
        assertTrue(active.isEmpty())
        assertEquals(9, MainTaskFilter.recentBackgroundTaskId(tasks, active.map { it.taskId }.toSet(), "com.example.shop", 0))
    }

    @Test fun appBehindHomeLauncherIsNotInUse() {
        val tasks = listOf(
            MainTaskSnapshot(20, setOf("com.android.launcher3"), 0, visible = true, MainTaskFilter.ACTIVITY_TYPE_HOME),
            MainTaskSnapshot(19, setOf("com.example.chat"), 0, visible = true, MainTaskFilter.ACTIVITY_TYPE_STANDARD),
        )
        val active = MainTaskFilter.activeMainTasks(tasks, ownPkg, homePkgs)
        assertTrue(active.isEmpty())
        assertEquals(19, MainTaskFilter.recentBackgroundTaskId(tasks, emptySet(), "com.example.chat", 0))
    }

    @Test fun foregroundAndSplitScreenAppsAreInUseWhileLowerRecentsAreNot() {
        val tasks = listOf(
            MainTaskSnapshot(31, setOf("com.example.browser"), 0, visible = true, MainTaskFilter.ACTIVITY_TYPE_STANDARD),
            MainTaskSnapshot(30, setOf("com.example.notes"), 0, visible = true, MainTaskFilter.ACTIVITY_TYPE_STANDARD),
            MainTaskSnapshot(29, setOf("com.android.launcher3"), 0, visible = false, MainTaskFilter.ACTIVITY_TYPE_HOME),
            MainTaskSnapshot(28, setOf("com.example.music"), 0, visible = true, MainTaskFilter.ACTIVITY_TYPE_STANDARD),
        )
        val active = MainTaskFilter.activeMainTasks(tasks, ownPkg, homePkgs)
        assertEquals(listOf(31, 30), active.map { it.taskId })
        val activeIds = active.map { it.taskId }.toSet()
        assertNull(MainTaskFilter.recentBackgroundTaskId(tasks, activeIds, "com.example.browser", 0))
        assertEquals(28, MainTaskFilter.recentBackgroundTaskId(tasks, activeIds, "com.example.music", 0))
    }

    @Test fun olderApiWithoutVisibilityOnlyTreatsNonOwnTopTaskAsActive() {
        val mikaTop = listOf(
            MainTaskSnapshot(40, setOf(ownPkg), 0, visible = null, MainTaskFilter.ACTIVITY_TYPE_STANDARD),
            MainTaskSnapshot(39, setOf("com.example.video"), 0, visible = null, MainTaskFilter.ACTIVITY_TYPE_STANDARD),
        )
        assertTrue(MainTaskFilter.activeMainTasks(mikaTop, ownPkg, homePkgs).isEmpty())

        val appTop = listOf(
            MainTaskSnapshot(41, setOf("com.example.video"), 0, visible = null, MainTaskFilter.ACTIVITY_TYPE_STANDARD),
            MainTaskSnapshot(40, setOf(ownPkg), 0, visible = null, MainTaskFilter.ACTIVITY_TYPE_STANDARD),
        )
        assertEquals(listOf(41), MainTaskFilter.activeMainTasks(appTop, ownPkg, homePkgs).map { it.taskId })
    }
}
