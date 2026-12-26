# Windows–Android task handoff on CalDAV

This test runs against a fresh HTTPS Radicale or Nextcloud server on loopback. It uses the actual
Windows SQLite store and CalDAV service, the Android OkHttp adapter and shared
mobile SQLite code. Both peers trust only the temporary certificate for this
run. It does not need a phone, a real account or a change to system trust.

The original handoff passed on 2026-11-30. The extended run, including the
interrupted first publication below, passed on **Radicale 3.9.2** and
**Nextcloud 33.0.11** on 2026-12-01 with both libraries from the same working tree.

1. Windows creates two local lists and shares only one.
   Android also creates two private lists and deliberately publishes one
   containing an existing task and step. After the server creates the
   calendar, the test reopens SQLite before committing the local binding,
   verifies the exact calendar on retry, and checks that Windows receives
   the same two UIDs. The phone task is pinned to My Day. Windows checks the
   date and sends a second pinned task back; Android checks its UID, list and
   membership in My Day. Neither device's unselected list may appear remotely.
2. Android discovers the selected list and saves a task with a step offline.
   A new repository opens the same SQLite file before going online.
3. Windows receives the two UIDs and completes the parent. Android reads the
   completion and retains the step under the same parent. The previous
   Windows export writer also retains the new completion status when given
   this phone-authored task.
4. Both clients rename the same revision. The server and the Android store
   retain their respective edits until the Android peer explicitly chooses its
   version. Windows then sees the chosen title and original completion.
5. Android deletes the task while Windows edits its checklist step. Before
   the conflict is resolved, Windows can still read both. After a restart,
   Android chooses the server step; both clients can open it under the same parent.
6. Android disconnects, removes the local list and reconnects to the same
   calendar. The original UIDs, completion and edited step reappear.
7. Windows deletes the whole task while Android changes its step. From a
   reopened database, Android explicitly restores the phone version. Windows
   checks both original UIDs, their relationship and the edited step. A
   second Android database that last synced an empty list must also see
   both restored resources, even if the provider reports the intervening
   deletion. In a
   final delete/edit race, Android chooses deletion; after another sync
   Windows verifies that neither resource remains.
8. Windows starts deleting a parent. Android publishes a step change before
   the conditional step deletion reaches the server. The test requires an
   actual HTTP 412, verifies both server resources stay unchanged through
   a Windows restart, and checks **Keep theirs** on both clients.
9. A test adapter interrupts the Android client's first create both before
   sending it and after the provider accepts it. Android removes the disconnected
   list, restarts, then reconnects. Recovery is allowed to GET, but the test
   fails on any PUT or DELETE. A missing draft stays private. An accepted
   task must reappear under the original UID even after Radicale reorders
   properties or refolds lines. A third case changes a vendor property on the
   server after acceptance: the task must stay held and neither copy may be
   overwritten.

The private server's local SQL gate also offers `--capacity-handoff` with
`--wintodo`. Windows publishes 358 existing tasks and a step with more than
2 MiB of synthetic data. A fresh Windows store and fresh and returning Android
stores must read all 359 resources over multiple DAV pages. All readers preserve
task and step identity and notes; an unselected Windows list and task stay
private. The normal Radicale and Nextcloud handoff remains the interoperability
gate.

Both launchers require the repository's .NET SDK, mobile JDK and Gradle wrapper,
and OpenSSL. For Radicale, use
Python with Radicale **3.9.2** in a project-local environment. For example,
from the repository root in PowerShell:

```powershell
python -m venv artifacts/android-caldav-live/venv
& artifacts/android-caldav-live/venv/Scripts/python.exe -m pip install 'radicale==3.9.2'
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
& artifacts/android-caldav-live/venv/Scripts/python.exe mobile/tools/caldav-gate/run.py mobile/gradlew.bat -p mobile/tools/caldav-gate/android run --console=plain
```

For Nextcloud, use Python and rootless Podman with the pinned official Linux
amd64 Apache image. The launcher creates a local fixture account and SQLite
database, publishes only a loopback TLS port, and removes the container, its
anonymous volume and the generated secret when the test finishes. From the
repository root on Linux:

```sh
python3 mobile/tools/caldav-gate/run-nextcloud.py mobile/gradlew -p mobile/tools/caldav-gate/android run --console=plain
```

On Windows with Podman already installed in WSL, prefix the handoff command
with `wsl.exe -d <distribution> --exec podman --` and use
`mobile/gradlew.bat`. Synthetic client databases remain in ignored
`artifacts/android-caldav-live/` directories; neither launcher changes
system trust. Background scheduling on a real phone, attachment transfer and
hosted account provisioning require separate checks.
