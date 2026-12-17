---
name: wintodo-caldav-interop
description: Verify Wintodo's shared VTODO cases and two-client CalDAV behavior for lossless edits, attachments, recurrence, offline queues, moves and conflicts. Does not administer personal calendars or hosted subscriptions.
---

# Verify a change across two clients

This Wintodo-maintained skill starts with the [client contracts](../../../contracts/README.md). Identify the
observable change: what should the second device read, what remains local, and
which older client must still be able to save the task? A local row ID, a
notification permission, or a file path cannot identify or transport task
content on another device.

- **Format edits:** run the [rename-with-step case](../../../contracts/cases/rename-with-step.json)
  against the existing fixture. Add a small case when the behavior differs.
  Keep stable UIDs, date-only deadlines, step links, and opaque properties
  on the correct component, even when the current UI can't edit them.
- **Attachments:** inspect a synthetic attachment's `ATTACH` value. A local file
  URI does not deliver its bytes. Exercise the [fresh-device attachment check](../../../docs/adr/ADR-028-client-repository-topology.md#what-the-subscription-buys)
  before claiming that a managed account transfers files.
- **Sync edits:** follow the [sync policy](../../../docs/adr/ADR-002-caldav-webdav-sync.md) and [cross-list move recovery](../../../docs/adr/ADR-017-recoverable-synced-task-moves.md).
  Test an offline edit through restart and reconnect. Then change the same
  revision on the second client; a stale ETag must not cause a silent overwrite.
  Keep collection sync tokens, per-resource ETags and task UIDs distinct.
- **Provider claims:** start with a disposable VTODO collection. Reuse the
  [Radicale and Nextcloud procedure](../../../docs/guides/release-checklist.md#m13-real-server-convergence-and-conflicts)
  and record client/server versions and observed results. A fixture or loopback
  pass does not establish live convergence. Hosted provisioning and billing
  belong to the [separate service](../../../docs/adr/ADR-028-client-repository-topology.md);
  the public client should pass the same task tests with BYO CalDAV.

Use [RFC 5545 §3.6.2 (VTODO)](https://datatracker.ietf.org/doc/html/rfc5545#section-3.6.2),
[RFC 4791 §5.2.3 (component support)](https://datatracker.ietf.org/doc/html/rfc4791#section-5.2.3),
[RFC 6578 §3 (collection synchronization)](https://datatracker.ietf.org/doc/html/rfc6578#section-3)
and [HTTP If-Match](https://datatracker.ietf.org/doc/html/rfc9110#section-13.1.1) for the protocol.
When an accepted sync ADR or supported provider changes, compare it to the relevant IETF section,
update the affected shared case and rerun it. Use a designated test account for live gates.
