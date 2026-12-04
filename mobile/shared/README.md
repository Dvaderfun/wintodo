# Shared Kotlin module

Both hosts inject a path into `TaskRepository`. Its suspending operations run
on an I/O dispatcher. Each shareable edit updates the bundled SQLite database
and its local edit journal in one transaction, then returns a committed snapshot.
Stable UIDs identify tasks and lists even when titles match. The first
database schema is described in [ADR-030](../../docs/adr/ADR-030-mobile-offline-store.md).

Quick capture takes a real list ID plus optional date, star, note and My Day
pin in a single transaction. The smart view supplies defaults. Calendar-day
rollover, My Day Suggestions and Planned buckets use the local time zone;
the first weekday can follow the platform calendar or an app preference.
One-level steps retain their own UIDs and never count as root tasks.

Schema v8 remembers the destination and a creation proof for each explicitly
chosen list before attempting to create a CalDAV calendar. Lost replies reuse
that destination; saved passwords, task bytes and unselected lists are not in
this table.

Schema v7 adds a removal marker to list groups. Removing a group clears its
memberships, including on lists that could later be restored by Undo. It does
not change task UIDs, task content, calendar bindings or outstanding edits.

The v1 → v2 migration retains existing UIDs and ordering, adds list/step
metadata and backfills the FTS5 index. A search in a step returns the parent,
with deleted tasks excluded. Moves retain task families. A deletion stamps only
live rows with its batch; undo restores only the most recent batch. Per-list
sort, visibility and section collapse are device preferences. V3 adds the
original calendar properties to each imported task and list. V4 adds a repeat
rule, a reminder time and alarm UID, and local completion history. Completing
a repeating task advances the same UID by one occurrence from its due date
(or today if undated); any reminder advances by the same elapsed time. V5
recognizes all twelve Windows list colors, including previously unrecognized
colors retained in imported calendar headers. The Android accent-mode preference
is local and does not change a list's stored or exported color.

Schema v6 adds [CalDAV bindings and resource state](src/commonMain/kotlin/com/univera/wintodo/shared/DavStore.kt).
Selecting a server collection creates a separate local list; existing device
lists are never implicitly uploaded. The host supplies HTTPS credentials
separately. Each task or step has its own href, strong ETag and acknowledged
journal revision. A collection's sync-token (or CTag) and inventory are
separate from per-resource acknowledgements. The [sync engine](src/commonMain/kotlin/com/univera/wintodo/shared/DavSync.kt)
checks the live local revision before applying a download, and saves the exact
attempted write before sending it. It uses conditional writes and keeps both
versions for explicit review when a peer has edited the same revision.
The comparison distinguishes a deletion from an empty field and includes
the task's My Day pin and the parent of a checklist step.
An omitted href must also return HTTP 404/410 before it can remove a local
task or be treated as a rename. A filtered listing alone cannot erase one.
Incremental deletion entries are checked for a live replacement too:
Nextcloud can report a deletion after the task has already been recreated
at the same URL. A missing entry in a batched read is not proof of deletion.
Unsupported calendars, unsafe UID collisions and unresolved parent
relationships stay untouched on the server and count as skipped.

Disconnecting pauses that account's bindings; the lists and edits remain
locally accessible. Explicitly reselecting the same account and collection
resumes sync. If the detached local list was removed, its deletion batch hides
the copy without recording individual server deletions. Reselecting it restores
the original tracked members and their ETags; pending task edits and explicit
task deletions still replay or conflict normally. Tasks created only on the phone
and discarded with the list stay hidden unless the user chooses Undo.
If a first upload lost its reply, the next sync checks the original resource
URL. A missing resource leaves the discarded draft private; matching
content can acknowledge only the revision that was sent, so later offline
edits survive. An unrelated resource at the same URL is never overwritten.
Neither a matching name nor a bare UID authorizes a different account or calendar
to adopt a task. See [older Android preview recovery](../androidApp/README.md#reconnecting-a-calendar).

Plain local tasks may move into a connected list. Moving a task
out of an actively synced mobile list and deleting the connected list itself
are blocked until a recoverable outbound move protocol is implemented. Once
disconnected, moving a task out or deleting a detached list is a local action:
neither deletes the original server resource.

[Calendar file exchange](src/commonMain/kotlin/com/univera/wintodo/shared/CalendarStore.kt)
imports supported standalone task lists atomically. It rejects unsupported
calendars and UID collisions, including collisions with tombstones. Export
retains unowned properties, folding and parameters, including when a task
moves between lists. A top-level task can carry a daily, weekly, monthly or
yearly `RRULE` (`INTERVAL` 1–999, optional weekly `BYDAY`) and one `DISPLAY`
`VALARM` with an absolute UTC trigger. An imported alarm without a UID gets
one; subsequent edits keep it. Import rejects explicit start dates, timed
deadlines, recurrence exceptions, other repeat rules, relative or multiple
alarms, alarms or repeats on steps, and attachments. Export omits tombstones
and local completion history. The Android host schedules notifications; iOS
preserves reminders without delivering them.

Run `:shared:jvmTest` for SQLite file/reopen, migrations, undo, search, the
[Tasks.org rename case](../../contracts/cases/rename-with-step.json) and the
[weekly reminder handoff](../../tests/fixtures/ical/mobile-recurring-reminder.ics)
read by Windows.
`:shared:testAndroidHostTest` and, on a Mac, `:shared:iosSimulatorArm64Test`
run the common query cases. The simulator also exercises the bundled Apple
driver. See the [VTODO mapping](../../docs/DATA-MODEL.md#4-vtodo-mapping) and
[CalDAV decision](../../docs/adr/ADR-002-caldav-webdav-sync.md).
