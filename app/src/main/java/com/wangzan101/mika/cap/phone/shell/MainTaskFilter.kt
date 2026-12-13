package com.wangzan101.mika.cap.phone.shell

/**
 * Pure JVM snapshot and filter separating genuinely active main-display tasks
 * from background apps sitting behind Home/Launcher/Mika in Recent Apps.
 */
data class MainTaskSnapshot(
    val taskId: Int,
    val packages: Set<String>,
    val userId: Int,
    val visible: Boolean?,
    val topActivityType: Int?,
)

internal object MainTaskFilter {
    const val ACTIVITY_TYPE_UNDEFINED = 0
    const val ACTIVITY_TYPE_STANDARD = 1
    const val ACTIVITY_TYPE_HOME = 2
    const val ACTIVITY_TYPE_RECENTS = 3
    const val ACTIVITY_TYPE_ASSISTANT = 4

    fun activeMainTasks(
        tasks: List<MainTaskSnapshot>,
        ownPackage: String,
        homePackages: Set<String>,
    ): List<MainTaskSnapshot> {
        if (tasks.isEmpty()) return emptyList()
        val hasVisibilityFlag = tasks.any { it.visible != null }
        val active = ArrayList<MainTaskSnapshot>()
        for ((index, task) in tasks.withIndex()) {
            val isHomeOrChrome = task.topActivityType == ACTIVITY_TYPE_HOME ||
                task.topActivityType == ACTIVITY_TYPE_RECENTS ||
                task.topActivityType == ACTIVITY_TYPE_ASSISTANT ||
                task.packages.any { it in homePackages }
            val isOwnOrChrome = isHomeOrChrome || ownPackage in task.packages
            val isShown = task.visible ?: (index == 0)

            if (!isShown) {
                if (!hasVisibilityFlag || active.isNotEmpty()) break
                continue
            }
            if (isOwnOrChrome) {
                break
            }
            active += task
        }
        return active
    }

    fun recentBackgroundTaskId(
        tasks: List<MainTaskSnapshot>,
        activeTaskIds: Set<Int>,
        targetPackage: String,
        targetUserId: Int,
    ): Int? = tasks.firstOrNull { task ->
        task.taskId !in activeTaskIds &&
            task.userId == targetUserId &&
            targetPackage in task.packages &&
            (task.topActivityType == null ||
                task.topActivityType == ACTIVITY_TYPE_UNDEFINED ||
                task.topActivityType == ACTIVITY_TYPE_STANDARD)
    }?.taskId
}
