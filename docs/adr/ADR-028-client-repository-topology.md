# ADR-028 — Keep the official clients together and host Cloud Sync separately

- **Status:** proposed; the client directories are prepared
- **Date:** 2026-11-28
- **Supersedes:** nothing. [Windows v1](../../PLAN.md) keeps its scope and release gates.
- **Owner direction:** prepare this repo for WinUI 3 on Windows, GTK 4 on Linux, a native Mac app, and KMP on Android and iOS. Offer optional paid, managed CalDAV. The implementation and rollout choices below are recommendations.

## Context

Windows already ships. Its [Core, Data and Sync libraries](../../ARCHITECTURE.md)
are separate from WinUI; their current release evidence is for Windows. Adding a
phone or a second desktop should let someone pick up an existing list without
putting a new runtime or an account requirement into the Windows app.

## Decision

Keep all official client code, shared behavior examples and public service
contracts in this repo. Keep the hosted service in a **separate private repo**
(suggested name: `wintodo-cloud`), as [ADR-027](ADR-027-mpl-2-0-open-source-license.md)
already specifies. Building a client must not require access to that repo;
using one offline must not require an account.

| Client | Project home | UI and reuse |
|---|---|---|
| Windows | [src/](../../src/) and [Wintodo.sln](../../Wintodo.sln) | Keep the shipping WinUI 3 app and its .NET libraries in place. |
| Linux | [desktop/linux/](../../desktop/linux/README.md) | Use GTK 4. Try a C# GTK shell over the existing .NET libraries first. Qualify native SQLite, credential storage and filesystem behavior on Linux before depending on this choice. |
| macOS | [desktop/macos/](../../desktop/macos/README.md) | Use Apple's [SwiftUI app lifecycle](https://developer.apple.com/macos/planning/) and AppKit where a Mac interaction needs it. Evaluate consuming the KMP library as a macOS target before creating another sync engine. |
| Android and iOS | [mobile/](../../mobile/README.md) | One KMP project owns both apps' task, persistence and sync logic; Android and iOS own their UI and OS integrations. Start with Compose on Android and SwiftUI on iOS. |

Share implementations where they fit, and [share compatibility cases](../../contracts/README.md)
everywhere. Local database layouts, navigation, notifications, and background
schedules belong to the client. Stable task UIDs, date-only deadlines, recurrence,
step links, lossless edits and conflict outcomes cross the device boundary.
A private database file, a WinUI view model, or a Kotlin class is never a sync format.

### What the subscription buys

Every client should work offline with no account. Connecting a user's own
VTODO-capable CalDAV server stays free. **Wintodo Cloud Sync** sells a hosted
account, so the user need not find a server, enter a URL or manage an app password.

```mermaid
flowchart LR
    Local["Client + local task store"] --> DAV["CalDAV / VTODO"]
    DAV --> Own["User's CalDAV server"]
    DAV --> Hosted["Wintodo hosted CalDAV"]
    Local --> Connect["Connect Wintodo Cloud"]
    Connect --> Account["Sign-in, subscription and provisioning"]
    Account --> Hosted
```

1. **Connect.** One Cloud action starts sign-in and, if needed, the platform purchase or restore flow. The service verifies the entitlement, provisions or reuses the person's calendar, and issues a revocable device credential. The app keeps it in the OS credential store. On a second device, signing in restores the same calendars without another purchase.
2. **Sync.** Use the same CalDAV engine and conditional writes as BYO. On an existing installation, show which local lists will be uploaded and let the user choose; connecting must not silently publish private lists. New offline edits queue until the endpoint is available.
3. **Leave.** Cancellation or an unavailable service must not erase local tasks or disable offline use, export or BYO sync. Define hosted retention, export and deletion terms before taking payments.

Be precise about **fully synced**: today a [local attachment](../DATA-MODEL.md#4-vtodo-mapping)
can be represented by a file URI; CalDAV does not copy those bytes to another
device. Before making that promise, verify that a file attached on one device
opens on a fresh second device, and that list membership, steps, dates and
completion survive a round trip. Managed attachment storage, if needed, belongs
with the hosted service. Device credentials, OS notification permissions and
local preferences stay on the device.

The private repo owns server operations, subscription validation, provisioning,
tenant isolation, backups and restore. Start by evaluating an existing
VTODO-capable CalDAV server against the client tests before writing a server.
Keep the client-visible connection contract and examples here when that API
exists, without production credentials or deployment configuration. Add later
paid features as separate capabilities so ordinary CalDAV servers still work.

### Releases and first proof

Use the same issue tracker, with platform labels and independent release dates.
Preserve the Windows [`v*` release workflow](../../.github/workflows/ci.yml).
When there is a runnable target, add native CI and tags such as `android/v1.0.0`,
`ios/v1.0.0`, `linux/v1.0.0` and `macos/v1.0.0`. A shared behavior change
should exercise every implemented consumer; a Windows build alone cannot
qualify another OS. Test against the released Windows app as well as current code.

Start with a populated Windows list and one phone: capture offline, restart,
reconnect, and complete the same task on Windows. Run it on real Nextcloud
and Radicale calendars using the [existing convergence checklist](../guides/release-checklist.md#m13-real-server-convergence-and-conflicts).
Use that same case for the other phone and both desktop shells. Pilot hosted
onboarding once the ordinary CalDAV path works; make the hosted beta earn its
claim by repeating the journey on a second device without manual server setup.

## Consequences and alternatives

A format change, its examples, and both client implementations can be reviewed
together, even when stores deliver versions at different times. An older client
must preserve newer fields it does not understand. Separate client repos would
make these coordinated changes harder. Moving the current solution into a new
Windows folder would require changing working build and release paths without
helping the first two devices exchange a task. A universal UI or runtime would
also require a Windows rewrite before the new clients have proved what they need.
