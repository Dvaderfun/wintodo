# What every Wintodo client must preserve

Two clients can use different code and databases and still agree on a task.
Their common format is an iCalendar `VTODO`; the unit of sync is a resource
in a CalDAV collection. A task's `UID` travels between devices. Its local
database row ID does not.

| When implementing… | Use this contract |
|---|---|
| Reading or writing a task | [VTODO field mapping](../docs/DATA-MODEL.md#4-vtodo-mapping), [step, order and unknown-field conventions](../docs/adr/ADR-005-interop-conventions.md) |
| Completing a repeating task | [Recurrence on completion](../docs/adr/ADR-006-recurrence-on-completion.md): advance the same task UID. Test finite repeats alternating between devices. |
| My Day | [Smart-list rules](../docs/DATA-MODEL.md#5-smart-list-queries): a manual pin travels; automatic inclusion depends on the local date and its dismissal is local. |
| Changing a task on two devices | [CalDAV and conditional writes](../docs/adr/ADR-002-caldav-webdav-sync.md) and [recoverable cross-list moves](../docs/adr/ADR-017-recoverable-synced-task-moves.md) |

## A first case to run

[Rename a task with a step](cases/rename-with-step.json) is a language-neutral
input, action and expected result. Resolve its fixture path from [tests/fixtures/](../tests/fixtures/).
Read the existing Tasks.org example, change **only** the parent's title, write
it back, then read it again. Both UIDs, the child's parent link, the all-day
deadline and the original vendor property must survive. A client can pass
this case before it has a UI or a server.

The [.NET test](../tests/Wintodo.Core.Tests/ClientContractTests.cs) consumes
the same JSON and calendar as the [mobile database test](../mobile/shared/src/jvmTest/kotlin/com/univera/wintodo/shared/TaskCalendarTest.kt).
The mobile test imports the list, edits the parent, exports it and opens the result
in a second database. This is a file-exchange gate; network sync has its own gate below. When a new
client finds a behavior difference, add a small case and fix the relevant
implementations. Keep the [calendar corpus and provenance](../tests/fixtures/ical/README.md)
in place; a fixture is evidence about data handling, not a provider certification.

For a repeating task with a reminder, use the [weekly master fixture](../tests/fixtures/ical/mobile-recurring-reminder.ics).
The mobile test starts one week earlier, completes the task in SQLite and
reproduces the fixture: same task UID, next all-day due date, same alarm UID
and its absolute UTC trigger advanced one week. Windows Core reads and rewrites
the result, including the folded vendor field inside the alarm. This covers an
unbounded weekly rule and one DISPLAY alarm; it does not certify finite rules,
relative alarms, OS delivery or live sync.

The [imported note fixture](../tests/fixtures/ical/imported-note-controls.ics) contains
both an encoded control character and literal text resembling its encoding. The
Windows and mobile calendar tests read both, edit the note, then verify that the
output remains valid for CalDAV and that edits by another client survive.

List files use `X-WINTODO-LIST-COLOR` for a chosen desktop list color. Mobile
recognizes all 12 desktop names and preserves an unrecognized color property
when the user leaves the color alone. Android's choice between list accents
and Material You is local and does not rewrite this property.

## Paged Cloud listings

Managed SQL stores complete lists without a task count, list count or total
byte quota. A client requests paging with `Wintodo-DAV-Paging: 1` on a
collection discovery, member inventory or incremental listing. A non-final
response has both a `Wintodo-DAV-Next` header and a `more` element in
`urn:univera:wintodo:caldav`. Repeat the exact request with the header value
in `Wintodo-DAV-Cursor`. The continuation stays on the authenticated origin.
Only the complete inventory or final sync token can update local sync state.
A failed continuation, mismatched marker or stale cursor leaves the old
checkpoint intact. A server may ignore the paging request and return an
ordinary, complete CalDAV response.

Android charges response bytes, including listing metadata, against its
existing 64 MiB session budget for custom servers. That aggregate receive
budget does not apply to managed Cloud; the per-response limit still applies.

## A first case on two devices

Connecting an account discovers its task calendars. A private list with the
same display name stays private. Publishing it requires an explicit choice;
the other client receives the original task and step UIDs. If the server
creates a calendar but its reply is lost, retry the reserved URL and confirm
the independent creation marker and VTODO calendar type before using it.
A changed or missing marker must leave the local list and server contents
untouched. A title, an HTTP conflict, or a matching URL alone is not proof.
For **Wintodo Cloud**, `/dav/{account_id}/tasks/` identifies the canonical
Tasks calendar, even after a rename. On a new device this is the pinned capture
destination for tasks created in My Day. On a device with private tasks, sharing
the **built-in** Tasks list explicitly joins those tasks to the canonical list.
A custom calendar named Tasks stays independent. If an older client published
its pinned list at a different address, show both connected calendars in one
Tasks view on the publishing device. Existing tasks, steps and queued edits
keep their original UIDs and addresses; new captures use the canonical calendar.
Another device cannot infer that history from a title. Its user can include
the exact connected calendar in Tasks, or show it separately again. This is
a local display choice; it does not move or republish tasks. These rules do
not change custom CalDAV accounts.

With both Cloud clients open, creating a task in a connected list should make
it appear in the same open view on the other device. My Day membership travels
as a calendar date, so a task for today also appears in the peer’s My Day.
Visible clients check the managed home’s calendar revisions about every five
seconds when healthy. A revision is a hint: tasks still transfer through the
usual conditional sync, and a failed or incomplete check cannot mark them synced.
Run the [first-connection matrix](../docs/plans/safe-sync.md#first-connection)
for both a private CalDAV server and Wintodo Cloud.

Start with two *local* Windows lists on a populated installation and an empty
test account. Enable sync for one list. A second client must see that list only.
Create an ordinary task offline there, restart the client, reconnect, then
complete it on Windows. After sync, both devices must show one completed task
with the same UID. Repeat with edits to the same revision on both devices:
neither edit may disappear without an explicit conflict decision.

Record both client versions, the server and the outcome. Use the existing
[Radicale and Nextcloud checklist](../docs/guides/release-checklist.md#m13-real-server-convergence-and-conflicts)
before claiming live interoperability. Run the same cases against hosted
CalDAV when available. Hosted onboarding can differ; task behavior cannot.

The [Windows–Android handoff gate](../mobile/tools/caldav-gate/README.md) passed
this case on disposable HTTPS Radicale 3.9.2 and Nextcloud 33.0.11 servers. It exercises the
mobile host's production HTTP adapter on the JVM and the actual Windows sync
and SQLite libraries. A task and its step kept both UIDs through restart,
Windows completion and an explicit conflict decision. It does not exercise
Android OS scheduling or hosted provisioning.

For a checklist conflict, have Android delete the task offline while Windows
edits its step. A retry or restart before review must not delete the parent
on the server. Keeping the server step must keep the parent available with
its original UID; choosing the phone deletion must remove both resources and
converge on the Windows client. Disconnecting and deleting only the local
list is different: reselecting the same account and calendar must recover its
tracked tasks without sending any task deletions. Both provider gates run
these cases with both clients' actual sync implementations.

Also interrupt a phone task's first upload, remove the disconnected local
list, restart, and reconnect. If the server never received the task, it must
stay private until Undo. If the upload succeeded, recovery must retain the UID
without another write. A provider may reorder distinct properties or refold
lines inside the same component. Changing a value, parameter, repeated
property, or the component that owns a property is a different revision.
The restart check must leave different content untouched.

A server's incremental report can describe an intermediate state. On
Nextcloud 33.0.11, deleting a resource and recreating it at the same URL
between two syncs produced a deletion report even though a direct GET
returned the restored task. Verify the current resource before accepting
its deletion. A client that was offline for the entire interval must see the
surviving task and step under their original UIDs.
