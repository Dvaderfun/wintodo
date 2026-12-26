# Mobile audit: icons, dependency versions and Windows parity

**Checked 2026-11-29 against `faff7ed` on `dev`.** Mobile is an offline organizer with a working Android build and a SwiftUI host awaiting its first Mac build. The most useful next addition is a task with steps that both Windows and mobile can read and edit without losing data. The build system is not blocking that work.

## Follow-up on dev: what changed after this audit

The tables below record the original preview at `faff7ed`. The following
items are implemented in shared Kotlin and the indicated native hosts. The
SwiftUI simulator gate still needs a Mac.

| Area | Implemented since the audit | Still open |
|---|---|---|
| Icons and capture | Pinned [Google Material Symbols Rounded](https://github.com/google/material-design-icons/tree/10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7/symbols/web) command assets, bundled licence, original Glide launchers. Lists start with a floating add button. The editor supports a real destination, date, importance, My Day and note. | iPhone render, VoiceOver, TalkBack and device accessibility qualification. |
| Daily organization | One level of editable, orderable steps; list grouping, renaming, colors, emoji and ordering; root task ordering; family moves; soft delete and undo, including bulk actions. | Detail-note autosave, editing/deleting groups as entities, backgrounds and attachments. |
| Finding and planning | Grouped FTS results, per-list sort and completed visibility, My Day Suggestions and preferred first weekday. Android task details can set reminders and repeat schedules. Completing a repeat advances the same task in shared storage. | Timed deadlines, iOS reminder/repeat controls and delivery, and notification actions for Complete/Snooze. |
| Handing a list to another client | Settings imports/exports standalone task `.ics` files. Shared tests cover the Windows [rename-with-step case](../../contracts/cases/rename-with-step.json) and a [weekly task with a reminder](../../tests/fixtures/ical/mobile-recurring-reminder.ics). Offline replay, Windows completion, checklist conflicts and reconnect passed the [Radicale and Nextcloud handoff](../../mobile/tools/caldav-gate/README.md). | Connected-list outbound moves, iOS sync, full backup, Microsoft account import, hosted accounts and share extensions. |

The CLI/build pins in the original audit still apply. The JVM contract test
now depends on `kotlinx-serialization-json` 1.13.0 to read the shared JSON case;
the new file importer and icons introduce no production dependency.
[Current mobile guide](../../mobile/README.md) · [Android visual](../../mobile/docs/android-task-capture.png).

## Where the icons came from in the original preview

- **Android:** the [drawable directory](../../mobile/androidApp/src/main/res/drawable) contains ten small UI vectors authored for the preview: sun, calendar, list, completed, settings, add, back, chevron and the two star states. [Compose loads the XML paths](../../mobile/androidApp/src/main/kotlin/com/univera/wintodo/ListsHome.kt) and applies the theme color. Material 3 supplies components such as the checkbox, switch and date picker and their standard visuals. The ten vectors are neither an imported Material Symbols pack nor assets extracted from the To Do APK.
- **iOS:** the [SwiftUI views](../../mobile/iosApp/WintodoApp.swift) request Apple's [SF Symbols](https://developer.apple.com/sf-symbols/) by name, including `sun.max.fill`, `star`, `calendar` and `gearshape`. They are supplied by iOS.
- **App identity is separate from UI icons.** Android's [launcher icon](../../mobile/androidApp/src/main/res/drawable/ic_wintodo.xml) is a generic check in a circle; the iOS target has no app icon asset catalog yet. Windows uses Segoe Fluent Icons for commands and the original [Glide artwork](../adr/ADR-021-store-package-icon-proposal.md) for the app identity. For mobile release, use Glide for the two home-screen icons. For Android commands, my recommendation is to use just the needed [Google Material Symbols](https://developers.google.com/fonts/docs/material_symbols) in a consistent style, keeping SF Symbols on iOS. A personal list's own emoji or color should still identify it on either platform.

## Are we current?

Checked the [Gradle release feed](https://services.gradle.org/versions/current), [Kotlin compatibility table](https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html), Google Maven and Maven Central. Compared them with the [version catalog](../../mobile/gradle/libs.versions.toml), the [wrapper](../../mobile/gradle/wrapper/gradle-wrapper.properties) and Gradle's resolved dependencies. “Latest” below means a stable release, excluding alpha, beta and RC builds.

| Build tool or direct library | Wintodo | Latest stable |
|---|---:|---:|
| Gradle | 9.7.0 | **9.9.3** |
| Android Gradle Plugin (app and KMP library) | 9.3.1 | **9.5.3** |
| Kotlin and its Compose/serialization compiler plugins | 2.4.21 | 2.4.21 |
| Compose BOM | 2026.11.01 | 2026.11.01 |
| Compose UI / Foundation | 1.13.0 | 1.13.0 |
| Compose Material 3 | 1.5.0 | 1.5.0 |
| Activity Compose | 1.13.0 | 1.13.0 |
| Lifecycle ViewModel | 2.11.1 | 2.11.1 |
| Navigation 3 UI | 1.2.2 | 1.2.2 |
| AndroidX SQLite bundled | 2.7.1 | 2.7.1 |
| kotlinx.coroutines | 1.11.0 | 1.11.0 |
| kotlinx-datetime | 0.8.0 | 0.8.0 |

**Keep the two build pins for now.** For Kotlin 2.4.20–2.4.21, JetBrains lists Gradle **7.6.3–9.7.0**, AGP **8.5.2–9.3.1** and Xcode **26.4** as fully supported. Newer versions might work; they are outside that tested combination. Recheck the table on the next stable Kotlin release and upgrade the wrapper and plugins together when Android and Xcode builds pass. SwiftUI and SF Symbols come with Apple's SDK; there is no Swift package version to bump.

**Indirect dependencies differ.** I resolved the Android debug runtime and the iPhone and simulator Kotlin compile graphs. Of 130 distinct group/artifact/selected-version entries, 38 had a newer stable upstream version; that count includes separate Android/JVM/Apple variants of the same library. For example, AndroidX Core resolves to **1.19.0** (latest **1.19.1**), while kotlinx-serialization-core resolves to **1.7.3 on Android** and **1.6.2 on Apple** (latest **1.13.0**). This runtime is separate from the Kotlin **2.4.21** compiler plugin. Android's routes use its `@Serializable` annotation via a transitive dependency. If we take direct ownership of that runtime, declare it explicitly and test saved navigation across process recreation. I would not override every transitive version just to match its release feed.

To repeat the check, use `:androidApp:dependencies --configuration debugRuntimeClasspath` and `:shared:dependencies --configuration iosArm64CompileKlibraries` (also `iosSimulatorArm64CompileKlibraries`). Use `dependencyInsight` on the same configuration to see which parent selected a version. The [published BOM](https://dl.google.com/dl/android/maven2/androidx/compose/compose-bom/2026.11.01/compose-bom-2026.11.01.pom), [AndroidX releases](https://developer.android.com/jetpack/androidx/versions) and [Maven Central](https://central.sonatype.com/) are the upstream references.

## What the desktop specification has that mobile lacks

The baseline is Windows [v1 scope and milestones M3–M7](../../PLAN.md), [screen and interaction spec](../DESIGN.md), [data model](../DATA-MODEL.md) and [implemented UX packages](../UX-PLAN.md#status). The [current-state table](../PROGRESS.md#current-state) distinguishes implemented behavior on `dev` from pending gates; a newer desktop feature need not be in the public Store build. Mobile behavior is bounded by its [repository operations](../../mobile/shared/src/commonMain/kotlin/com/univera/wintodo/shared/TaskRepository.kt), [schema](../../mobile/shared/src/commonMain/kotlin/com/univera/wintodo/shared/TaskDatabase.kt) and the two native hosts.

| Area | Mobile today | What a desktop user would miss on a phone |
|---|---|---|
| Tasks and details | Create, edit title/note, star, complete/reopen, pin/unpin My Day, set an all-day deadline. Details use an explicit Save. | Checklist steps (add/edit/check/reorder/remove), move between lists, manual task order, soft delete and undo, multiselect and bulk operations, note autosave, and attachments. |
| Lists and capture | A fixed Tasks list, create personal lists and see counts. Smart-list capture sets the right default flags. | Rename/delete/reorder lists, list groups, personal emoji/colors/backgrounds; select a different destination for one smart-list capture and set due/reminder/repeat while typing. |
| Finding work | Five smart views and Planned's date buckets. Completed stays reachable when hidden elsewhere. | Full-text search across lists with grouped results, persistent per-list sorting and completed visibility/collapse, and rule-based My Day Suggestions. Mobile has one global visibility setting and reads tasks newest-first by default. |
| Time and reminders | Civil dates and local-day rollover; pinning and dismissing are separate from the deadline. | Timed deadlines, reminder scheduling and native Complete/Snooze actions, and repeating tasks. Completing a repeat must advance the **same UID** and retain its occurrence history. |
| Settings and native integration | System/light/dark appearance and completed visibility. Native controls and accessibility labels. | Week start, reminder and snooze defaults, confirmation and ordering preferences, data export and About/licences, incoming text/URL share. Verify TalkBack/VoiceOver, contrast, large text, reduced motion and large lists on the phones. Windows Mica, jump lists and launch at login are not phone requirements. |
| Import, backup and sync | Local SQLite plus an atomic edit journal. No account or network transport. | Per-list VTODO `.ics` import/export and backup; one-way Microsoft To Do import; opt-in CalDAV discovery and sync, credentials in each OS vault, conditional writes, offline replay and conflict recovery. A journal row cannot yet deliver a task to Windows. |

**Not mobile parity debt:** one-level steps are implemented on Windows; arbitrary-depth project trees (M11) and tags/saved filters (M12) are not. The custom My Day reset time, natural-language capture and global hotkey were skipped on Windows. Hosted Wintodo Cloud Sync is planned separately. Windows CalDAV has automated coverage; the live Radicale/Nextcloud convergence check is still listed as open.

## Priorities recorded at the time of the audit

1. **Steps plus the existing [rename-with-step case](../../contracts/cases/rename-with-step.json).** Edit a parent's title on mobile and preserve both UIDs, the child link, the all-day date and the unknown vendor field. Run the SwiftUI simulator build on a Mac alongside this work.
2. **Finish daily list management.** Add safe delete/undo and move, rename/reorder lists, full-text search and per-list sort. These help even if the phone never connects to a server.
3. **Prove the [Windows–phone handoff](../../contracts/README.md#a-first-case-on-two-devices).** Capture offline, restart, reconnect over CalDAV, complete the same UID on Windows and verify convergence. Test conflicting edits before treating either client as a reliable second device. Give recurrence, notification actions and attachment transfer their own checks before promising full parity.
