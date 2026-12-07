# Wintodo for Android and iOS

Wintodo opens on Lists. In a list, tap **+** to add a task. On Android, type
the title above the keyboard and press **Done** or the up arrow. The task goes
into the current list (or **Tasks** from a smart view), and the keyboard stays
ready for the next title. Date, My Day, Important and note are optional.
Closing the editor keeps your draft while you stay in the list. On iOS you
can choose a destination while adding, and saving closes the editor. Completed
is for reviewing and reopening tasks and has no capture button.

Search titles, notes and steps from the Lists toolbar. Task details support a
one-level checklist, move and delete; use **List actions → Select tasks** to
complete, reopen, move or delete a selection. On Android you can also hold a
task to start selecting. **List options** controls the
name, emoji, color, group, order and visibility of completed tasks. My Day
Suggestions helps choose tasks across lists without moving them. Settings
includes the first day of the week, appearance, completed visibility and file
exchange. On Android, a snackbar offers **Undo** immediately after deletion.
**Settings → Licenses** lists software, icons and data used by the app, with
the license texts available offline. No account is required.

Android opens on the [list chooser](docs/android-home-and-my-day.png). Tap the
Wintodo header to expand the [workspace menu](docs/android-workspace-menu.png).
**Settings → Home screen → Classic** restores the previous layout. **Calendar
files** opens import and export. Tap [**Add account**](docs/android-add-sync-account.png), or the **Accounts & sync**
card in [Settings](docs/android-settings.png), to choose **Wintodo Cloud Sync**
(Univera hosting and browser sign-in) or **Custom CalDAV server** (your own
server address, username and password). Settings shows whether sync is off,
an account is waiting for list selection, or [how many lists are connected](docs/android-connected-sync.png).
For Cloud, sign in with the same account and provider as on your other
device. If you’re offered a trial, you can choose **Not now**.
When connecting your server, **Choose task lists** shows server and phone lists
together. Select the server lists you want to download and any rows marked
**Only on this phone** that you want to upload. Each custom phone list gets its own new calendar,
including its tasks and steps. The built-in phone Tasks can join the account’s built-in Cloud Tasks.
**Review upload** shows exactly which phone
lists will go to that account. Tap **Upload and sync** to confirm, or
**Back to lists** to change your choices. Nothing is selected for upload by default, and
matching list names never merge. If the account is empty, you can instead
create an empty synced **Tasks** list and keep everything already on the phone private.
If an older device previously uploaded its built-in Tasks as a separate list,
connect both lists. In **Settings → Accounts & sync**, expand the connected
lists and open the display options beside the older list. **Show in Tasks**
shows its tasks in built-in Tasks on this phone. Check the open-task count
to distinguish lists with the same name. **Show separately** undoes this
choice. Existing tasks stay in their original list on the server.
To share just one existing task, use **More → Move** and choose a connected list.
In both layouts, the folder-plus at the far end of the **New list** bar creates a
group. Use the **+** beside the group's name to add its first list. My Day keeps
**Suggestions** beside the add button. Android list themes color
the background, rows and controls together; switch to wallpaper colors with
**Settings → List theme → Material You**. Swipe right from inside a task row
to add it to My Day, or left to delete it immediately; **Undo**
restores the task and its steps. See the
[task composer](docs/android-task-capture.png) and [task details](docs/android-task-detail.png).

On Android, the menu beside a group lets you rename it or remove it while
keeping its lists and tasks. Task rows show reminders and repeat schedules.
All three date pickers follow your first-day-of-week preference.

| Directory | Owns |
|---|---|
| [shared/](shared/README.md) | Task identity, smart lists, date rules, local database, edit journal and preferences. |
| [androidApp/](androidApp/README.md) | Android application, Jetpack Compose UI and Android integrations. |
| [iosApp/](iosApp/README.md) | iOS application, SwiftUI views and Apple integrations. |

Use the [pinned Gradle wrapper](gradle/wrapper/gradle-wrapper.properties) from
this directory. Use JDK 21 (CI) or Android Studio's bundled JDK 25, with Android
SDK Platform 37.1 and Build Tools 36.0.0 for Android builds. Build and run Android
from Android Studio by opening `mobile/`, or use the
[Android command line](androidApp/README.md). On an Apple Silicon Mac, open the
[Xcode project](iosApp/README.md). [Mobile CI](../.github/workflows/mobile-ci.yml)
defines a separate build check for each platform.

[Mobile UX and stack review](reference-and-stack.md) describes the layouts
decoded from the supplied To Do beta, what we adapted and what we left out.
The [desktop parity and dependency audit](../docs/plans/2026-11-29-mobile-desktop-parity.md)
identifies the icon sources, compares resolved versions with upstream releases,
and lists the Windows features still missing on mobile.
[ADR-029](../docs/adr/ADR-029-mobile-native-ui-with-shared-kotlin.md) explains
why Gradle builds shared Kotlin, Android uses Material 3 Expressive and iOS
uses SwiftUI. [ADR-030](../docs/adr/ADR-030-mobile-offline-store.md) covers
the local store. The reference APK and anything captured or decoded from it stay out of Git. The visual above shows Wintodo.

**Reminders and repeats:** On Android, open a task and use **Remind me** to
choose a time, or **Repeat** to choose a schedule. A reminder works without
a due date. Completing a repeating task advances that same task and its
reminder to the next occurrence. iOS can import and export these schedules;
the reminder and repeat pickers and notification delivery are Android-only.

**File handoff:** Settings → Calendar files imports a UTF-8 `.ics` file into a
new list or exports a list you choose. Files can carry date-only deadlines,
My Day, notes and one level of steps. A top-level task can also repeat daily,
weekly (including selected weekdays), monthly or yearly, with an optional
interval, and can have one reminder at a fixed date and time. Import rejects
unsupported schedules, timed deadlines, attachments, files over 4 MiB and UID
collisions without making partial changes. See the [Windows handoff cases](../contracts/README.md#a-first-case-to-run)
for a renamed task with a step and a weekly task with a reminder. Calendar
files do not include preferences or completion history and do not sync changes.

**Android CalDAV:** Use your server address, username and password (or app
password). Connected lists work offline and sync on open, after edits, with
**Sync now**, and periodically when Android grants background network time.
While Wintodo Cloud is open, it also checks for changes from other devices
about every five seconds, including newly shared lists. Lists you previously
declined stay off. My Day shows tasks marked for today from connected
lists. The pinned Tasks list is the default for quick capture; **All** shows
tasks across lists. Sharing a populated built-in Tasks list combines it with
the account’s built-in Tasks, while custom lists named Tasks stay separate.
Accounts & sync lets you compare conflicting versions, including a deletion,
before choosing one. Disconnecting keeps your tasks on the phone. On Android
17+, a server on your Wi-Fi may need **Allow local network access**. See the
[repeatable Windows–Android handoff](tools/caldav-gate/README.md).

If a task disappears while you are editing its title or note, you can save
that text to a new task in **Tasks** without undoing the deletion on other
devices. If the same field changes, you can compare both texts before saving.

**Limits:** To create a calendar, use a server or account address with calendar
creation permission. A direct calendar URL connects only that calendar.
Moving tasks out of a connected list, timed deadlines, attachments,
Microsoft import and iOS network sync are not supported. Android DEV builds
can enable [Cloud sign-in](androidApp/README.md#wintodo-cloud-sync) with a
publisher registration. In ordinary Release builds, Cloud is visible and explains that
sign-in is unavailable. Purchases are not offered.
The Windows–Android handoff passed on Radicale 3.9.2 and Nextcloud 33.0.11.
Timing under Android battery restrictions and the SwiftUI simulator run remain open.

The [client contracts](../contracts/README.md) define what travels between
devices. See the [client repository decision](../docs/adr/ADR-028-client-repository-topology.md)
for how mobile fits alongside the desktop apps.

For agent-assisted work, start with [Kotlin AI skills](https://kotlinlang.org/docs/kotlin-ai-skills.html)
or [Google's Android skills](https://developer.android.com/tools/agents/android-skills).
Use the wrapper and declared targets. Put portable rules and
their cases in shared code; keep UI, lifecycle and credential access in the hosts.
Changing the Swift-facing API also needs a Swift call site and the declared
scheme/destination on a Mac; an Android build cannot verify that integration.
