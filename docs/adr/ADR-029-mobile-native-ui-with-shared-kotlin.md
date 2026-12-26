# ADR-029 — Build both mobile apps with shared Kotlin and native UI

- **Status:** proposed; first Tasks preview implemented
- **Date:** 2026-11-28
- **Supersedes:** nothing; implements the mobile split in [ADR-028](ADR-028-client-repository-topology.md)

## Context

Android and iOS need to agree on task edits, offline recovery and CalDAV.
They also need platform conventions for navigation, typing, accessibility
and system integrations. The supplied Microsoft To Do beta APK showed the
welcome screen and required a connection to proceed in a fresh emulator.
The public [Android](https://play.google.com/store/apps/details?id=com.microsoft.todos)
and [iOS](https://apps.apple.com/us/app/microsoft-to-do/id1212616790) screenshots
show the task patterns we want to keep: a clear list title, completion and
importance actions, and task rows without a crowded toolbar.

## Decision

Use Gradle with a pinned wrapper and version catalog under [mobile/](../../mobile/README.md).
The Android application uses the Android Gradle Plugin's built-in Kotlin
support and Jetpack Compose with Material 3 Expressive. The `shared` library
uses the dedicated Android KMP plugin and builds a static Kotlin/Native
framework for SwiftUI. Xcode builds it directly through the wrapper. Android
CLI remains useful for Android SDK management, emulator work and inspection.

Keep task rules, storage and sync in the UI-free Kotlin library. The apps own
their navigation, accessibility and OS integrations. Match the flow and
results across platforms: capture from the bottom, complete by task identity,
and reopen from Completed with the same importance. Use native interaction
and presentation on each platform. The preview needs no account and only
keeps tasks for the session; it does not establish a database or sync format.

Use stable versions that fit the [Kotlin compatibility matrix](https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html).
Gradle and Xcode have separate Android and iOS checks. The existing
[VTODO and two-device cases](../../contracts/README.md) become required
when durable edits and sync are implemented.

## Alternatives and consequences

- **Compose Multiplatform on both platforms** can share views and is viable
  on iOS. It makes sense if identical UI or a single UI implementation
  becomes the priority. Here it would trade SwiftUI's system navigation,
  controls and updates for more shared rendering code. Keep the two thin
  screens first; revisit for a specific feature if maintaining equivalent
  native views becomes costly.
- **JetBrains Kotlin Toolchain** is a promising declarative build system.
  It is still [alpha](https://kotlinlang.org/docs/multiplatform/kotlin-toolchain.html).
  Gradle has the supported Android/KMP plugin and documented Xcode framework
  integration we need now.
- **Independent Kotlin and Swift implementations** would avoid a framework
  boundary, but would duplicate the rules that must match for offline edits
  and sync. Keep the Swift-facing API small and verify it on a Mac.
