# Wintodo for Linux

Planned native [GTK 4](https://docs.gtk.org/gtk4/) desktop client. This directory is its home; there is no runnable Linux target yet. [Libadwaita](https://gnome.pages.gitlab.gnome.org/libadwaita/doc/1-latest/) is a good fit for GNOME navigation, dialogs and adaptive layouts.

Start by trying a C# GTK 4 shell against the existing [`Wintodo.Core`, `Wintodo.Data` and `Wintodo.Sync` libraries](../../ARCHITECTURE.md#projects). They target .NET rather than WinUI. If they run on Linux, fixes to recurrence, SQLite persistence and CalDAV conflicts can benefit both desktops. Verify the GTK bindings, native SQLite/FTS5 dependency, package locks and filesystem behavior on Linux before choosing a binding or distribution format. The Linux app owns its data directory, desktop notifications and credential store (Secret Service on supported desktops).

**First milestone:** on a Linux runner, open a GTK window, create a task offline, quit, and find it again on launch. Then sync a selected list against a real CalDAV server with the Windows app as the second client. Use the [client compatibility contract](../../contracts/README.md) and its fixtures to check that changing a title preserves calendar fields the Linux UI doesn't expose.

See the [client repository decision](../../docs/adr/ADR-028-client-repository-topology.md) for build and release boundaries.
The [GTK agent skill](../../.agents/skills/wintodo-gtk4/SKILL.md) covers binding selection, row recycling and verification on Linux.
