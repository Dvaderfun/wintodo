# ADR-030 — Give both phones one local task store

- **Status:** proposed; implemented for the offline organizer
- **Date:** 2026-11-29
- **Supersedes:** nothing; builds on [ADR-028](ADR-028-client-repository-topology.md) and [ADR-029](ADR-029-mobile-native-ui-with-shared-kotlin.md).

## Context

A mobile task must survive process termination before another device can ever
receive it. Losing its UID on restart, confusing a due date with a reminder,
or using an app preference as shared task state would break the desktop contract.

## Decision

Own the mobile database in the UI-free KMP module using AndroidX's bundled
SQLite driver. Android supplies an internal files path; iOS supplies an
Application Support path. Serialize repository operations and run them off
the UI thread. Return the snapshot only after commit. Tests inject a clock,
a time zone and a temporary database. The hosts construct their repository
directly.

Version 1 stores lists and tasks with independent UUIDs, notes, priority,
date-only deadlines, manual My Day dates, local dismissal dates, completion
instants and revision metadata. Each task or list creation and shareable edit
adds a journal entry in the same transaction. An automatic My Day dismissal
alone and appearance/completed-visibility preferences are local. The journal
does not yet implement upload, acknowledgement, conflict resolution or
deletion. Do not advertise sync until the [two-device case](../../contracts/README.md)
passes. Future schema changes require forward migrations; an unknown newer
version is rejected without clearing data.

## Consequences and alternatives

One storage implementation is exercised on real database files and used by
both UIs. The mobile database is private to the client: use VTODO/CalDAV, never
copy database files, to interoperate with Windows. A property bag or two
native stores would duplicate identity, transaction and date behavior.
Room or SQLDelight would add generation tooling for a small schema; reconsider
generated queries or paged reads as the dataset and query set grow. Ordinary
lists and smart views currently come from one in-memory snapshot, so large
account performance is a future measurement, not a release guarantee.
