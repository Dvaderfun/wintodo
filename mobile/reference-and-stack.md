# Mobile UX and stack review · 2026-11-29

Keep the behavior in Kotlin and the screens native. Wintodo has much more to
gain from agreeing on what a task means than from making a SwiftUI list look
identical to a Material list. For example, a task due today can appear in
My Day without having a manual pin; removing it there must not erase its
deadline or write an outbound change. Both apps now call the same operation.

## What the supplied APK actually showed

The reference was Microsoft To Do beta **2.178.8840.02**. On a fresh offline
emulator we saw onboarding, not an authenticated list. The [public Android
listing](https://play.google.com/store/apps/details?id=com.microsoft.todos)
and [iOS listing](https://apps.apple.com/us/app/microsoft-to-do/id1212616790)
provided separate visual references for populated screens.

For this review we also decoded the APK's compiled resource table and binary
XML with Android Build Tools `aapt2 dump resources` and `aapt2 dump xmltree`,
resolving IDs back to their names. The package had 394 layout entries
(including libraries). We examined eight layout trees and the preferences XML.
They establish the structure below, not which features a signed-in user gets.
We did not decompile DEX into source or reuse artwork, layouts or strings from
the binary. Reference dumps and the original APK remain local.

| Evidence in the beta | Decision for Wintodo |
|---|---|
| `homeview_layout`, `homeview_list_item`, `homeview_settings_list_item`: scrollable lists, titles, counts, and a settings destination. | Give Lists its own home. Promote My Day and surface the four other smart views; keep personal lists, live counts, New list and Settings one tap away. No sign-in wall for local tasks. |
| `task_list_item`: the checkbox and star flank a title and metadata container. | Give complete, open details, and star separate accessible actions. In a smart view show the owning list, date and presence of a note. Keep quick capture above the keyboard. |
| `detailview_body`, `detailview_content`, `detailview_date`, `detailview_note`: My Day, date/reminder/recurrence, and notes are distinct. | Separate a manual My Day choice from the all-day deadline. Edit dates with the platform picker, retain the note, and save a single edit. A due date does not imply a notification. |
| `xml/general_preferences`: includes theme, smart lists, task ordering and completion sounds. | Ship settings with working effects: follow system/light/dark and completed-task visibility. Completed stays reachable even when finished tasks are hidden from ordinary lists. |

The desktop [composer](../src/Wintodo.App/ViewModels/TaskListViewModel.Composer.cs)
and [smart-list rules](../docs/DATA-MODEL.md#5-smart-list-queries), rather than the
reference binary, define task behavior. Adding in Important stars the task;
adding in Planned sets today as its due date; adding in My Day pins it. In a
smart view, the default destination is Tasks. The Android keyboard dock shows
the destination, focuses the title immediately, and stays open after saving.
A personal list captures directly into itself. Move is available in details;
the iOS editor also offers the destination at capture. Each task keeps a real
owning list. Planned uses desktop's Overdue, Today, Tomorrow,
This week and Later groups, with the device calendar's first weekday.
Completing and reopening a task preserves its UID and original list.
One-level steps use independent UIDs and a parent link. Completing a repeating
task advances the same task and its reminder by one occurrence, matching the
desktop rule. Attachments are not yet supported on mobile.

## Android lists and My Day

The supplied home screenshot puts the five smart lists and Tasks before personal
lists. The [Android chooser](docs/android-home-and-my-day.png) follows that order,
keeps counts aligned at the trailing edge. The chevron next to the Wintodo
title indicates that tapping the header expands the workspace menu.
It opens Settings, Calendar files or the CalDAV account flow. The former
layout with a highlighted My Day row remains available under
**Home screen → Classic**. Both layouts keep New list and the New group icon at
opposite ends of the bottom bar. A new group appears immediately with a button to add its first list.

The My Day reference uses notebook lines and places Suggestions beside Add.
Material's segmented shapes give each task a filled surface, with a narrow gap
between neighboring tasks. The list heading uses an emphasized weight. Its
palette also colors the background, rows and buttons; users can opt into their
device palette instead. Swiping right adds a task to My Day without changing its
owning list, or acknowledges that it's already there. Swiping left deletes it
immediately and offers Undo in a snackbar. Notebook lines on My Day and
personal lists are drawn in the empty space, without adding scroll items or
accessibility stops. The bottom controls make room for larger labels, the task
editor and Undo.

## Android settings

The supplied Grok, Univera and UZ examples group related choices and keep a
setting's current value visible without opening an editor. Wintodo applies
those ideas with Android's Material components. An **Accounts & sync** card
comes first and shows whether this device has any connected accounts. Under
**Personalization**, rows show the current appearance, list theme and home
screen; tapping one opens a sheet with the available choices. The **Task
lists** group keeps the completed-task switch directly on its row. Calendar
file exchange and offline licenses sit together under **Data & information**.
The sections use connected tonal surfaces, typography and colors from the
active Material theme.

## Android task details

The supplied To Do screenshot puts the completion circle, wrapping title and
star on one line of controls, with the checklist immediately underneath.
Google Tasks keeps the owning list visible and puts occasional actions in an
overflow menu. Wintodo previously led with a single-line title input and a
page-wide Save command. The move, reorder and delete buttons came before the note.

The [before/after comparison](docs/android-task-detail.png) shows the same
synthetic task rendered from Wintodo’s Compose screens. The Android detail now
opens in reading mode: tap the headline or note to edit only that field.
My Day, Remind me, the due date and Repeat have connected Material rows; the
controls follow the task list's Material theme. Creation, last update, and
completion times sit under the note in device-local time. A task can be completed,
starred or edited without leaving details. Android can notify at a chosen time
even when the task has no deadline. Repeat supports daily, weekdays, weekly,
monthly, yearly and custom intervals. Completing a weekly task due Tuesday,
for example, makes it due the following Tuesday. The shared store also
preserves these schedules when an iOS user exchanges a list as a file; iOS
does not deliver notifications.

## Which tools earn their place

| Choice | Why |
|---|---|
| Gradle wrapper **9.7.0**, Kotlin **2.4.21**, Android Gradle Plugin **9.3.1**, Xcode **26.4** | Gradle invokes the Kotlin compiler and Kotlin/Native. The separately installed JetBrains **Kotlin Toolchain CLI 0.11.0** is a declarative alternative to Gradle; this build does not invoke it. JetBrains still labels it [Alpha](https://kotlinlang.org/docs/multiplatform/kotlin-toolchain.html). The wrapper supports Android Studio, CI and direct Xcode framework integration. These versions sit at the upper end of the [published KMP compatibility range](https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html); Gradle/AGP versions suggested by lint fall outside it. Revisit the CLI when stable support covers both builds and a clean checkout passes the same gates. |
| Jetpack Compose, **Material 3 1.5.0** through BOM **2026.11.01**, Navigation 3 **1.2.2**; SwiftUI on iOS | Material Expressive, wallpaper colors, system bars and saved navigation on Android; native navigation, forms, calendar picker and accessibility on iOS. Compose Multiplatform could remove duplicate screen code, but the two hosts already share every storage and membership decision. Consider sharing a specific complex visual if it pays for itself; no second UI toolkit on iOS today. |
| AndroidX SQLite bundled **2.7.1**, coroutines **1.11.0**, kotlinx-datetime **0.8.0** | One SQLite engine and schema on both targets; off-main transactions and explicit civil dates. Keep durable task edits separate from device-only preferences. |
| Constructor injection | Each native host supplies one repository. Tests supply a temporary file, clock and time zone. A container such as Koin has no scopes or competing implementations to resolve here. Reconsider if accounts, multiple transports and background workers make construction hard to follow. |
| Shared CalDAV protocol; OkHttp **5.5.1** on Android | Shared Kotlin owns discovery, VTODO filtering, conditional writes and sync decisions. The Android adapter supplies HTTPS, Android's certificate trust and XML parsing. The SwiftUI app still exchanges files; an iOS sync host can implement the same transport interface without changing task or conflict semantics. |
| Motion: toolkit transitions | Android pages enter from the trailing edge (260 ms); Back reveals the previous page (210 ms) and follows the finger on a predictive gesture. Pinning shows a check and springs the row back; removing a row lets its neighbors move into place. Writes start on release. The capture surface widens from the FAB to meet the keyboard (280 ms open, 210 ms close). These transitions follow the system animation scale. SwiftUI uses matched geometry with Reduce Motion support. |

[JetBrains Klibs AI](https://klibs.io/ai) is registered in the project's MCP
configs. Its version lookup was used for SQLite, coroutines, Material 3 and
the candidates Koin (4.2.2), Ktor (3.4.4) and Compottie (2.3.3).

For CalDAV, a fresh [Klibs search](https://klibs.io/search?query=caldav) on
2026-11-30 found [Tasks.org's dav4kmp](https://github.com/tasks/dav4kmp)
at 1.0.0-beta03 (JVM 21 and iOS, no stable release listed),
[TriangleOfIce/dav4kmp](https://github.com/TriangleOfIce/dav4kmp) at 0.1.0,
and [Infomaniak's multiplatform calendar](https://github.com/Infomaniak/multiplatform-calendar)
at 0.4.0. The latter ships a Rust bridge and is GPL-3.0.

[Ktor Client](https://ktor.io/docs/client-engines.html) could share our HTTP
adapter. Its [3.6.2 Android OkHttp engine](https://repo.maven.apache.org/maven2/io/ktor/ktor-client-okhttp-jvm/3.6.2/)
uses the same OkHttp 5.5.1 we use directly; its Darwin engine uses NSURLSession.
Maven Central had 3.6.2 on November 30 while Klibs still showed 3.4.4.
Only Android has a network host today. Discovery, the offline journal and
conditional writes are already in shared Kotlin, so we kept the tested Android
adapter. When adding iOS sync, use Ktor for the common request code; iOS
still needs secure credential storage, XML handling and lifecycle integration.
Keep redirect and retry behavior explicit in both engines and re-run the
[real HTTPS handoff](tools/caldav-gate/README.md). The
[version catalog](gradle/libs.versions.toml) records what ships.

The [rename-with-step file case](../contracts/README.md#a-first-case-to-run)
now passes through mobile SQLite. Windows Core can also read the [weekly task
and reminder fixture](../tests/fixtures/ical/mobile-recurring-reminder.ics)
that the mobile store reproduces after completing an occurrence. For network
handoff, an Android user selects existing task calendars on their HTTPS
CalDAV server. Changes to connected lists sync on open, after edits, with
**Sync now**, or in a periodic Android background job that requires a network.
Existing local lists stay local.
See the [Windows/mobile handoff case](../contracts/README.md#a-first-case-on-two-devices)
for the expected offline, restart and simultaneous-edit behavior.
