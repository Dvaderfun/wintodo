# Android review after the quick-add date picker fix

The findings below describe the build reviewed before the fixes. The
[repair results](#repair-results) record what was subsequently verified.

Reviewed the Android working tree and the debug build installed on the Pixel on
November 30. The quick-add picker was the only Android dialog found to put two
buttons in a single Material action slot. The broader review found the following
unrelated issues. All 25 existing Android instrumentation tests passed on the
dedicated API 36 emulator; those tests did not cover the cases below.

| Priority | Reproduction and observed effect | What a fix should prove |
|---|---|---|
| First: task and step sync | Delete a task on Android while a second client edits one of its steps. Sync deletes the parent from the server, leaves the step there, and offers a conflict whose **Use server** choice fails. | Keep the parent and its steps recoverable until the conflict is decided. Both choices must leave a consistent result on both clients, including after another sync. |
| First: reminder time | Choose a future reminder. With the minutes at 07, replace the field with 75. Material marks the input invalid but retains 07 as the last valid minute. The app still enables **Save** and reads 07. | Invalid input cannot schedule a reminder or be silently accepted when switching back to the date. Correcting the minutes must enable Save. |
| Next: reconnecting a calendar | Disconnect a calendar containing a task and step, delete the now-local list, then reconnect the same calendar. Both items remain on the server; Android skips both and displays an empty list. | Recover this account's original tasks without accepting an unrelated task that happens to use the same UID. |

The two sync cases were reproduced against the [shared sync engine](../../mobile/shared/src/commonMain/kotlin/com/univera/wintodo/shared/DavSync.kt)
and real SQLite with a disposable in-memory CalDAV peer. Both assertions for the
expected recovery behavior failed. The reminder result was reproduced against
the actual Material 3 1.5.0 time-input state and traced to the [Save action](../../mobile/androidApp/src/main/kotlin/com/univera/wintodo/ReminderControls.kt).
It was not a timed notification delivery test.

## Daily use

- **Groups:** Both home layouts let you create a group and add lists to it.
  Neither lets you rename or remove the group. A typo or an empty group stays
  on Home. See the [group header](../../mobile/androidApp/src/main/kotlin/com/univera/wintodo/ListsHome.kt).
- **Dates:** The first-day-of-week preference affects Planned and the custom
  repeat editor. The quick-add, task-detail and reminder date pickers still
  start the week according to the phone's locale.
- **Task rows:** A reminder-only task looks unscheduled until opened, and
  repeating tasks have no recurrence indicator in the [task row](../../mobile/androidApp/src/main/kotlin/com/univera/wintodo/TaskScreens.kt).
- **Accessibility:** In [List options](../../mobile/androidApp/src/main/kotlin/com/univera/wintodo/OrganizerActions.kt),
  the Reverse order label and switch are separate; the switch has no label
  of its own and tapping the text does nothing.
- **Unsaved edits:** Source inspection found a draft-loss path requiring a
  separate two-client test: start editing a title or note, leave it unsaved,
  and let a deletion of that task arrive from another device. The detail
  screen closes when the task disappears; its draft has not reached the
  journal that the sync conflict resolver reads.

## Unverified on a phone

The [existing Android performance measurement](../PERF.md#android-lists-cost-of-reading-badges-2026-11-29)
measures task-count lookup in a JVM, not Android frame times. Measure scrolling,
opening details, swiping and quick-add with a populated list in a release build
before attributing remaining lag to navigation or to animation durations.
The [Radicale handoff](../../mobile/tools/caldav-gate/README.md) does not establish
Nextcloud interoperability or background sync and reminder timing under Doze.
At the time of review Android CI built the UI test APK without running it.

## Repair results

- **Checklist conflicts:** Android keeps the parent available while a step
  is in conflict. The decision identifies when keeping a step also restores
  its parent. A restart or a second edit does not let a stale decision win.
  The [SQLite regressions](../../mobile/shared/src/jvmTest/kotlin/com/univera/wintodo/shared/DavFamilyConflictTest.kt)
  cover both deletion directions, a newly added step, a reparented step and
  a conditional write rejected during sync. The
  [Windows–Android handoff](../../mobile/tools/caldav-gate/README.md) exercises the real provider.
- **Reconnect and interrupted uploads:** Reselecting the same account and
  calendar restores tracked tasks and steps. Removing a disconnected list
  does not send a batch of server deletions. A step never sent to the server
  stays private. After an interrupted first upload, Android checks the
  original resource URL before acting. The [restart and Undo cases](../../mobile/shared/src/jvmTest/kotlin/com/univera/wintodo/shared/DavDiscardedCreateTest.kt)
  also cover newer offline edits and unrelated content at that URL.
- **Nextcloud's deletion reports:** The first Nextcloud run exposed an
  interrupted read. After that was handled, Windows missed a task that
  Android had restored at its original URL. On Nextcloud 33.0.11 a small
  reproduction returned HTTP 404 for a resource in the sync report and
  HTTP 200 with its restored UID in a direct GET. The multi-resource read
  omitted the genuinely absent trash URL altogether. Both clients check
  current membership before accepting a deletion. Android can retry a
  dropped read once; it does not blindly replay a PUT or DELETE.
- **Unsaved text:** If another device deletes the task, the open title or
  note can be saved as a new task in the local Tasks list. If the other
  device edits the same field instead, Android shows the two versions; a
  second change invalidates the first comparison. Both paths passed on the
  API 36 emulator using the shared sync engine.
- **Daily use:** Invalid reminder minutes block Save. The quick-add, detail
  and reminder calendars honor the selected first weekday. Rows show reminders
  and repeats; tapping the Reverse order label toggles its switch. Group menus
  in both home layouts offer Rename and Remove; removing a group keeps its lists.
- **Regression checks:** All 99 mobile unit tests and 781 Windows tests
  passed. All 32 interaction tests passed on the dedicated API 36
  emulator before the final transport changes. The final debug APK was
  installed in place on the Pixel 10 Pro over wireless ADB. Its on-device
  SHA-256 matched the tested build (`a8f76f40…19cdc193`).
  [Mobile CI](../../.github/workflows/mobile-ci.yml) now includes emulator
  execution and separate Radicale and Nextcloud jobs. Local results do
  not establish a hosted CI pass, Pixel release frame times, or background
  sync and reminder timing under Doze.

After this review, the Android suite grew to 38 interaction tests, including
confirmation after swipe actions, and the Windows suite to 786 tests,
including upgrades with a parent deletion still pending. Both suites and the
two disposable provider runs passed again. See the
[follow-up verification](../PROGRESS-ARCHIVE.md#2026-11-30--review-pending-parent-deletions-after-a-windows-upgrade).
