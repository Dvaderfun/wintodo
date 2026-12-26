# Safe sync: bring your own server and Wintodo Cloud

Owner direction, 2026-12-01. Offline use and bring-your-own CalDAV stay free. Wintodo Cloud sells hosting; both connections exchange the same CalDAV task resources. See the [client contract](../../contracts/README.md) and [Cloud design](../adr/ADR-028-client-repository-topology.md).

## First connection

On Windows and Android the user first sees two named options. **Custom CalDAV server** asks for an address, username and password or app password. **Wintodo Cloud Sync** signs in to the managed Univera service in the system browser; it never asks the user for a CalDAV password. A build without a Cloud registration explains its availability. Neither route signs in to Microsoft To Do import.

Discovery may download server tasks. It must never publish a device list because its name matches a calendar. Present the destination account and distinguish **On this device** from **On the server**. Turning on a device list explicitly publishes its existing tasks and steps, including subsequent edits. Do not deduplicate tasks by title.

| Device | Server | Expected result |
|---|---|---|
| Empty | Has tasks | Download the server's task lists; keep task and step UIDs. |
| Has tasks | Empty | Offer to publish individual lists. Leaving them off sends nothing. |
| Has tasks | Has tasks | Show server and local lists separately, even two named Tasks. Make upload an explicit choice. |
| Empty | Empty | Offer a first synced Tasks list. If the server denies calendar creation, say so and retain the local list. |

Reconnecting to the same account and calendar restores its former identity. Switching accounts starts a new binding; old resource addresses, ETags and sync tokens are never proof of deletion on the new server. Disconnect keeps local tasks and never deletes the server's calendars. A lost network response must not cause a duplicate upload or authorize overwriting a pre-existing calendar.

## Wintodo Cloud Sync

1. Choose **Wintodo Cloud Sync** and sign in through the system browser. The Wintodo backend connects directly to the providers enabled for this stage: personal Microsoft accounts and Google first; Apple when iOS is ready. Both devices use the same provider web registration. The server maps a verified issuer and subject to its own Cloud account; a matching email never links accounts. An existing account returns to its access status; an eligible new user sees **Start 7-day free trial**. Sign-in does not start a trial and is independent of the billing store and Microsoft To Do import.
2. Explicit activation starts the eligible account's trial once on the service clock. No purchase or automatic charge is required to start. Show the end date. The service provisions/reuses a calendar home and issues an individually revocable device credential held in the platform credential store. On a pristine device, quick capture uses the account's canonical Tasks calendar even if it was renamed elsewhere. On a populated device the local default and the explicit local-list choice above remain in place.
3. **Monthly** and **Annual** purchases use Microsoft Store on Windows, Google Play on Android and StoreKit on Apple platforms. Display the native store's price, renewal interval and terms. Bind verified purchases and renewals to the Cloud account; signing in on another supported platform must not charge again. Restore purchases and manage renewal through the originating store. Keep the existing verified-membership direction separate from a free trial.
4. On trial expiry, pause **Cloud sync only**. Show why, the saved local edits, and how to subscribe or restore. Cancellation takes effect at the store-confirmed date. Do not erase local data, reset the queue or silently rebill. Resume the same calendars after purchase. Publish retention, export and deletion terms before accepting payment.

## Work and release gates

| Work | Pass condition |
|---|---|
| Windows binding and reconnection | A private list with a remote namesake makes zero uploads on connect. A previously synced task survives switching from server A to an empty B. A still owns its copy. Reconnecting to A preserves its identity, including after restart. Explicitly published tasks/steps transfer without replaying deletes from another account. |
| Mixed calendars | Pull supported VTODOs alongside ordinary events. A known task URL that changes component type, becomes unreadable, or gains separate recurring exceptions never authorizes deleting or overwriting it. Show which calendar needs review and continue processing unrelated tasks. |
| Android first sync | Select an existing remote calendar, or explicitly publish a local list/create a first one on an empty server. Retrying a lost response must not duplicate a calendar or task. Unselected and previously disconnected content stays private. |
| Everyday use | Show when no list is syncing, when a connection is offline and when an edit needs review. Check simultaneous edits and deletes, offline restart, unknown fields, steps, date-only values, recurrence and cross-list moves. Never promise attachment transfer until an attached file opens on a fresh device. |
| Hosted activation | Test registration, trial initiation/retry, exact expiry, already-paid and expired states, credential revocation, and isolation between accounts. Hosted accounts and store verification live in the private service. |
| Native customer journey | Complete real sign-in with each provider. Buy monthly/annual, restore on another device/platform, cancel, renew, refund and resume offline edits. Use store test accounts and separately prove two installed clients converge over independent networks. Do not advertise Cloud or enable purchases on a platform until its gates pass. |
| Other clients | iOS needs network sync before purchase. macOS and Linux need runnable clients. Qualify each separately; file exchange and a loopback library handoff do not prove a device or storefront. |

Use the [Windows–Android handoff](../../mobile/tools/caldav-gate/README.md) on Radicale, Nextcloud and the hosted implementation. Exercise an account with a realistic existing library and expose capacity or unsupported-task errors without claiming everything synced. Follow [the release checklist](../guides/release-checklist.md) and the private service's account/billing gates. Never run desktop automation on the host.

## Order of rollout

1. **BYO CalDAV on Windows and Android.** Qualify the four first-connection cases above, the packaged Windows interface, the phone interface, and a real device-to-device handoff on separate networks. Ship the privacy fixes independently of Cloud. On Android also track read-only calendar handling and turning off a single connected list in the [client guide](../../mobile/androidApp/README.md).
2. **Cloud trial qualification.** Verify every enabled provider, explicit trial activation, expiry with offline edits, recovery of a missing device password, and a second device joining the same account. Follow the [client registration and two-device checklist](../guides/wintodo-identity-providers.md). The account service and hosted deployment are qualified separately.
3. **Native subscriptions, one store at a time.** Start with the Windows [Store API decision](../adr/ADR-031-native-windows-cloud-billing.md). Link the store's test products to the private service; buy monthly and annual, restore, cancel, renew and refund. Repeat for Google Play and Apple before enabling each store. A paid user who signs in elsewhere must receive the existing entitlement without repurchasing. Publish retention, export and deletion terms before taking money.
4. **Qualify each additional client.** Bring iOS from file exchange to network sync, then test on Apple hardware. Apply the same first-connection and recovery cases before exposing Cloud. Keep platform availability and attachment support explicit in user-facing claims.

**Billing delivery:** The [Windows qualification build](../guides/windows-store-qualification.md)
uses the Microsoft Store for localized prices and purchase confirmation. It
checks for an existing verified subscription before offering to buy, and
Restore never requests a charge. Only the server can grant access to the
signed-in Cloud account. Ordinary Store
and DEV packages keep checkout disabled while the publisher registration,
Store products and full lifecycle tests are outstanding. See [ADR-031](../adr/ADR-031-native-windows-cloud-billing.md).

## Implementation evidence

### Windows account deletion and cross-device checks — 2026-12-26

The Windows client verifies the confirmed account ID using the new browser
session before sending DELETE. It keeps the verified ID and optional name of
an unconnected registration in memory, allowing deletion after declining a
trial. No session token is saved. A missing account, changed identity or
invalid status leaves the local link intact.

In `WintodoTest`, the configured browser fixture passed cancellation, deletion
without a trial or a device, rejection of a different ID with the same name,
and verified deletion with local tasks retained. The ordinary M13 suite passed
19 checks in the same run (`run-sync-sign-in-gate-20261225-232829.log`).
All ten configured checks passed again on the qualification source
(`run-sync-sign-in-gate-20261226-004545.log`). The packaged app shared only
the selected list, retained an offline completion across restart and received
a new peer task on reconnect without a manual refresh
(`run-foreground-cloud-gate-20261226-004244.log`). The newer-schema guard
passed all five checks including closing and reopening without writing
(`run-schema-guard-gate-20261226-004925.log`).

The [two-library handoff](../../mobile/tools/caldav-gate/README.md) also
passed against the disposable in-memory service on Windows. It covered
selected lists, task and step IDs, offline restart, conflicts, resubscription
and interrupted creates. Repeat the [hosted checks](../guides/cloud-sync-pilot.md)
with disposable accounts before public access.

### Large-library restart and recovery — 2026-12-07

In disposable fixtures, both client libraries converged after restart and
restored the same account. A Windows publisher, a fresh Windows reader, and
fresh and returning Android readers preserved all 359 task and step UIDs.
The unselected list stayed private. These tests used synthetic data and did
not qualify the installed apps against the hosted service. Android retains
its session download budget for custom servers. Managed clients can follow
continuation pages without an overall library size limit.

### SQL library quotas removed — 2026-12-04

Managed SQL no longer imposes task count, list count or total library payload
quotas. Windows and Android negotiate complete paged listings and retain their
old checkpoint if a continuation fails. The disposable SQL handoff published
358 tasks and a step with over 2 MiB of synthetic notes. Fresh Windows and both
fresh and returning Android stores followed real continuation pages, preserving
all resource UIDs, task titles, notes and the step relationship. The unselected
list stayed private, and repeated syncs made no changes.

The Windows x64 solution built cleanly; all 836 tests passed. Android unit
tests, lint and the Debug build passed. The [handoff guide](../../mobile/tools/caldav-gate/README.md)
describes the fixture. These checks establish local interoperability; installed
clients on independent networks and hosted SQL performance remain separate.

### Capacity and retry regressions — 2026-12-04

A previous disposable server fixture saved 256 of 358 synthetic tasks before
returning HTTP 507. The Windows regression verifies that a successful earlier
upload remains on the server, a rejected task stays queued across restart, and
retry completes when the server accepts it. Android distinguishes temporary
HTTP 429/503 from 507 and leaves unsent changes queued.

### Cloud setup and connected Settings — 2026-12-03

Both clients distinguish Custom CalDAV from Cloud sign-in. An unconfigured build
explains why the browser action is unavailable. Configured builds sign in,
check access, and offer explicit trial activation. Disconnect explains that
local tasks remain; private list publication requires confirmation.

The Windows isolated gate passed 18 custom CalDAV checks and six configured
Cloud checks. Cancelling sign-in restored the chooser. Declining the trial
created no trial or device. Turning off a linked list while Cloud access was
paused persisted without contacting the server. Android passed 13 checks
against a disposable service, including cancellation, selected-list publication
and returning to a saved account after discovery failed. The browser tests use
synthetic identities.

Compare [configured Settings](../design/windows-cloud-sign-in.png),
[Settings without registration](../design/windows-sync-options.png),
and the [connected Android screen](../../mobile/docs/android-connected-sync.png).
See the [Windows fixture procedure](../guides/cloud-sync-pilot.md#test-the-sign-in-screens-without-a-personal-account)
and [isolated Android runner](../../mobile/tools/pixel-sync/README.md).

### Interoperability and remaining release gates

The Windows–Android library handoff passed on Radicale, Nextcloud, and the
disposable server with SQL Server and MongoDB. The handoff checks that a lost
first response does not duplicate a published list and that both clients keep
the original task and step UIDs.

A configured native client uses OAuth server metadata and S256 PKCE to receive
a Wintodo session. Registration and unit tests reject a mismatched issuer or
token endpoint, preserve the separate legacy discovery path, and require the
signed-in account before recovering a device credential.

The two-device provider gate, hosted recovery and load qualification, native
purchases and cross-device restore, iOS network sync, and attachment byte
transfer are still open. Public signup and billing are not available.
