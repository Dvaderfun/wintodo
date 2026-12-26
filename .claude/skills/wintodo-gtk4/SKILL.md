---
name: wintodo-gtk4
description: Qualify Wintodo's .NET task libraries for its GTK 4 Linux client and verify task row identity when GTK recycles rows. Use for the Wintodo Linux port, not general GTK or GNOME development.
---

This Wintodo-maintained check supplements the [Linux project guide](../../../desktop/linux/README.md) and [shared client contracts](../../../contracts/README.md). Inspect the actual Linux project, target runtime, GTK/libadwaita versions and binding before naming build commands. A project guide alone is not a runnable target.

**Qualify reuse on Linux.** A C# shell may reuse Wintodo.Core, Data and Sync. [Gir.Core](https://gircore.github.io/) is a candidate, not a selected dependency. On the target distribution verify that GTK and native SQLite load, FTS5 works, package locks cover the runtime and attachment paths work on a case-sensitive filesystem. Use the [XDG directory rules](https://specifications.freedesktop.org/basedir/latest/) for local task data and an OS credential store for an account; an offline-only user must not need a keyring.

**Exercise row reuse.** With a [GTK signal list item factory](https://docs.gtk.org/gtk4/class.SignalListItemFactory.html), connect item-specific handlers on bind and disconnect them on unbind. Resolve completion against the bound task UID. On an isolated Linux display, scroll until a row has been recycled, complete it by keyboard and verify the stored UID. Keep blocking store or sync work off the [GTK main thread](https://docs.gtk.org/gtk4/section-threading.html).

**When the binding, distro baseline or GTK major version changes:** use its actual API surface together with the [GTK reference](https://docs.gtk.org/gtk4/), [libadwaita reference](https://gnome.pages.gitlab.gnome.org/libadwaita/doc/1-latest/) and [GNOME HIG](https://developer.gnome.org/hig/). Check each API's availability against the oldest supported release and rerun the affected Linux check before updating this skill. A Windows test pass cannot qualify the Linux binding.
