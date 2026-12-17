@file:OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)

package com.univera.wintodo.shared

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlin.native.HiddenFromObjC

object TaskViews {
    const val myDay = "view:day"
    const val important = "view:important"
    const val planned = "view:planned"
    const val all = "view:all"
    const val completed = "view:completed"
}

enum class Appearance { SYSTEM, LIGHT, DARK }
@HiddenFromObjC enum class HomeLayout { LIST, CLASSIC }
@HiddenFromObjC enum class ListColorMode { LIST_COLORS, MATERIAL_YOU }
enum class DayChange { KEEP, ADD, REMOVE }
enum class PlannedPeriod { OVERDUE, TODAY, TOMORROW, WEEK, LATER }
data class PlannedSection(val period: PlannedPeriod, val items: List<TaskItem>)

enum class SuggestionPeriod { EARLIER, LATER, TODAY, YESTERDAY, RECENT, UNDATED }
data class SuggestedSection(val period: SuggestionPeriod, val items: List<TaskItem>)

enum class TaskSort { MANUAL, TITLE, DUE, IMPORTANCE, CREATED }
enum class CompletedVisibility { DEFAULT, SHOW, HIDE }
// Database names are stable; PLUM and CORAL predate the full desktop palette.
enum class ListTone(internal val calendarName: String?) {
    DEFAULT(null), BLUE("Blue"), GREEN("Green"), PLUM("Purple"), CORAL("Red"),
    ORANGE("Orange"), YELLOW("Yellow"), TEAL("Teal"), LIME("Lime"), PINK("Pink"),
    OLIVE("Olive"), GRAPHITE("Graphite"), NAVY("Navy");

    internal companion object {
        fun fromCalendar(name: String?) = entries.firstOrNull { it.calendarName.equals(name, ignoreCase = true) } ?: DEFAULT
    }
}
data class ListGroup(val id: String, val name: String)
data class TaskCollection(
    val id: String, val name: String, val isDefault: Boolean,
    val emoji: String = "", val tone: ListTone = ListTone.DEFAULT, val groupId: String? = null,
    val sort: TaskSort = TaskSort.MANUAL, val descending: Boolean = false,
    val visibility: CompletedVisibility = CompletedVisibility.DEFAULT,
)
data class CaptureDefaults(val listId: String, val dueDate: String?, val important: Boolean, val pinned: Boolean)

data class TaskItem(
    val id: String,
    val listId: String,
    val title: String,
    val notes: String,
    val priority: Int,
    val dueDate: String?,
    internal val pinnedOn: String?,
    internal val dismissedOn: String?,
    internal val completedAt: Long?,
    val parentId: String? = null,
    internal val position: Long = 0,
    internal val created: String = "",
    val reminderAtMillis: Long? = null,
    val reminderUid: String? = null,
    val repeatRule: String? = null,
    internal val modified: String = created,
) {
    val isCompleted: Boolean get() = completedAt != null
    val isImportant: Boolean get() = priority in 1..4
    // Detail reads these on demand; loading a list needn't parse timestamps for every row.
    @HiddenFromObjC val createdAtMillis: Long? get() = epochMillis(created)
    @HiddenFromObjC val updatedAtMillis: Long? get() = epochMillis(modified)
    @HiddenFromObjC val completedAtMillis: Long? get() = completedAt
    private fun epochMillis(iso: String): Long? = if (iso.isEmpty()) null else Instant.parse(iso).toEpochMilliseconds()
    fun belongsToDay(day: String, deadline: String?): Boolean =
        pinnedOn == day || (deadline == day && dismissedOn != day)
}

class TaskBoard internal constructor(
    val collections: List<TaskCollection>,
    private val tasks: List<TaskItem>,
    val today: String,
    val appearance: Appearance,
    val showCompleted: Boolean,
    val groups: List<ListGroup> = emptyList(),
    val undoToken: String? = null,
    val firstWeekday: Int = 0,
    private val zone: TimeZone = TimeZone.UTC,
    private val collapsed: Set<String> = emptySet(),
    @HiddenFromObjC val homeLayout: HomeLayout = HomeLayout.LIST,
    @HiddenFromObjC val listColorMode: ListColorMode = ListColorMode.LIST_COLORS,
    @HiddenFromObjC val syncedListIds: Set<String> = emptySet(),
    private val groupedTaskSources: Set<String> = emptySet(),
) {
    private val byId = tasks.associateBy { it.id }
    private val listsById = collections.associateBy { it.id }
    private val pinnedTasks = collections.firstOrNull { it.isDefault }?.id
    @HiddenFromObjC val navigationCollections = if (groupedTaskSources.isEmpty()) collections
        else collections.filterNot { it.id in groupedTaskSources }
    private val roots = tasks.filter { it.parentId == null }
    private val reminders = roots.filter { !it.isCompleted && it.reminderAtMillis != null }
        .sortedWith(compareBy({ it.reminderAtMillis }, { it.id }))
    private val children = buildMap<String, MutableList<TaskItem>> {
        for (task in tasks) {
            val parent = task.parentId ?: continue
            getOrPut(parent) { mutableListOf() }.add(task)
        }
        values.forEach { it.sortBy(TaskItem::position) }
    }

    // Build the badge counts with the committed snapshot, before either UI binds its list rows.
    private val counts = buildMap<String, Int> {
        var myDay = 0
        var important = 0
        var planned = 0
        var completed = 0
        for (task in roots) {
            if (task.isCompleted) {
                completed++
            } else {
                put(task.listId, getOrElse(task.listId) { 0 } + 1)
                if (task.matches(TaskViews.myDay)) myDay++
                if (task.matches(TaskViews.important)) important++
                if (task.matches(TaskViews.planned)) planned++
            }
        }
        put(TaskViews.myDay, myDay)
        put(TaskViews.important, important)
        put(TaskViews.planned, planned)
        put(TaskViews.all, roots.size - completed)
        put(TaskViews.completed, completed)
    }

    fun task(id: String): TaskItem? = byId[id]
    fun activeReminders(): List<TaskItem> = reminders
    fun collection(id: String): TaskCollection? = listsById[id]
    fun steps(id: String): List<TaskItem> = children[id].orEmpty()
    fun captureDefaults(view: String): CaptureDefaults = CaptureDefaults(
        collection(view)?.id ?: collections.first { it.isDefault }.id,
        today.takeIf { view == TaskViews.planned }, view == TaskViews.important, view == TaskViews.myDay,
    )

    private fun TaskItem.matches(view: String): Boolean = when (view) {
        TaskViews.myDay -> belongsToDay(today, dueDate)
        TaskViews.important -> isImportant
        TaskViews.planned -> dueDate != null
        TaskViews.all -> true
        TaskViews.completed -> isCompleted
        else -> listId == view || (view == pinnedTasks && listId in groupedTaskSources)
    }

    fun suggestions(): List<SuggestedSection> {
        val day = LocalDate.parse(today)
        val candidates = roots.filterNot { it.isCompleted || it.belongsToDay(today, it.dueDate) }
        val sections = candidates.groupBy { task ->
            when {
                task.dueDate != null && task.dueDate < today -> SuggestionPeriod.EARLIER
                task.dueDate != null && task.dueDate > today -> SuggestionPeriod.LATER
                task.dueDate == today -> SuggestionPeriod.TODAY
                task.pinnedOn?.let { LocalDate.parse(it).daysUntil(day) == 1 } == true -> SuggestionPeriod.YESTERDAY
                task.created.isNotEmpty() && Instant.parse(task.created).toLocalDateTime(zone).date.daysUntil(day) in 0..3 -> SuggestionPeriod.RECENT
                else -> SuggestionPeriod.UNDATED
            }
        }
        return SuggestionPeriod.entries.mapNotNull { period -> sections[period]?.let {
            SuggestedSection(period, it.sortedWith(compareBy({ row -> row.dueDate }, { row -> row.id })))
        } }
    }

    private val groupedActiveCount = groupedTaskSources.sumOf { counts[it] ?: 0 }
    fun count(view: String): Int = (counts[view] ?: 0) + if (view == pinnedTasks) groupedActiveCount else 0
    @HiddenFromObjC fun countInCollection(id: String): Int = counts[id] ?: 0
    fun activeIn(view: String): List<TaskItem> {
        val active = roots.filter { !it.isCompleted && it.matches(view) }
        val list = collection(view)
        val sorted = when (list?.sort) {
            TaskSort.MANUAL -> active.sortedBy { it.position }
            TaskSort.TITLE -> active.sortedBy { it.title.lowercase() }
            TaskSort.DUE -> active.sortedWith(compareBy({ it.dueDate == null }, { it.dueDate }))
            TaskSort.IMPORTANCE -> active.sortedByDescending { it.isImportant }
            TaskSort.CREATED -> active.sortedBy { it.created }
            null -> if (view == TaskViews.planned) active.sortedBy { it.dueDate } else active
        }
        return if (list?.descending == true) sorted.asReversed() else sorted
    }

    /** ISO weekday (Monday = 1) comes from the user's calendar. Tomorrow wins at a week boundary. */
    fun plannedSections(firstWeekdayIso: Int): List<PlannedSection> {
        require(firstWeekdayIso in 1..7)
        val date = LocalDate.parse(today)
        val start = firstWeekday.takeIf { it in 1..7 } ?: firstWeekdayIso
        val remaining = 6 - (date.dayOfWeek.isoDayNumber - start + 7) % 7
        val groups = activeIn(TaskViews.planned).groupBy { task ->
            val offset = date.daysUntil(LocalDate.parse(checkNotNull(task.dueDate)))
            when {
                offset < 0 -> PlannedPeriod.OVERDUE
                offset == 0 -> PlannedPeriod.TODAY
                offset == 1 -> PlannedPeriod.TOMORROW
                offset <= remaining -> PlannedPeriod.WEEK
                else -> PlannedPeriod.LATER
            }
        }
        return PlannedPeriod.entries.mapNotNull { period -> groups[period]?.let { PlannedSection(period, it) } }
    }

    fun completedIn(view: String): List<TaskItem> =
        if (view != TaskViews.completed && !showsCompleted(view)) emptyList()
        else roots.filter { it.isCompleted && it.matches(view) }.sortedByDescending { it.completedAt }

    fun completedCollapsed(view: String): Boolean = view != TaskViews.completed && view in collapsed

    fun showsCompleted(view: String) = when (collection(view)?.visibility) {
        CompletedVisibility.SHOW -> true
        CompletedVisibility.HIDE -> false
        else -> showCompleted
    }
}
