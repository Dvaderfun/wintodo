package com.univera.wintodo.shared

import java.util.Locale

// An opt-in host measurement. Publishing the snapshot also keeps its construction observable to the JVM.
@Volatile private var publishedBoard: TaskBoard? = null
@Volatile private var observedCount = 0

fun main() {
    val today = "2026-11-29"
    val lists = List(100) { TaskCollection("list:$it", "List $it", it == 0) }
    val tasks = buildList {
        repeat(10_000) { i ->
            val root = TaskItem("task:$i", lists[i % lists.size].id, "Task $i", "", if (i % 3 == 0) 1 else 0,
                today.takeIf { i % 4 == 0 }, today.takeIf { i % 5 == 0 }, null, 1L.takeIf { i % 7 == 0 })
            add(root)
            if (i % 10 == 0) add(root.copy(id = "step:$i", parentId = root.id))
        }
    }
    val views = listOf(TaskViews.myDay, TaskViews.important, TaskViews.planned, TaskViews.all, TaskViews.completed) +
        lists.take(5).map { it.id }
    val builds = LongArray(51)
    val reads = LongArray(builds.size)
    for (i in -60 until builds.size) {
        val start = System.nanoTime()
        publishedBoard = TaskBoard(lists, tasks, today, Appearance.SYSTEM, true)
        val board = checkNotNull(publishedBoard)
        val ready = System.nanoTime()
        val checksum = views.sumOf(board::count)
        val end = System.nanoTime()
        observedCount = checksum
        if (i >= 0) {
            builds[i] = ready - start
            reads[i] = end - ready
        }
    }
    fun medianMicros(samples: LongArray) = samples.sorted()[samples.size / 2] / 1_000.0
    System.out.printf(Locale.ROOT, "Snapshot median %.3f us; ten badges median %.3f us; checksum %d%n",
        medianMicros(builds), medianMicros(reads), observedCount)
}
