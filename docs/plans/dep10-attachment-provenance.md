# DEP-10 — Downloaded attachment provenance

Implemented on 2026-11-08; focused automated checks pass. Guest opening and
final Native AOT acceptance are tracked separately in the deployment plan.

## Observed gap

`MicrosoftTodoReader.DownloadAttachmentsAsync` wrote response bytes to an
ordinary file and `SqliteTaskStore.CopyStagedAttachments` copied that file into
the attachment directory. Neither boundary applied an Internet zone. The
detail command already used Windows `Launcher.LaunchFileAsync`, with path
confinement and Windows file-type restrictions, but did not explicitly request
the Windows untrusted-content warning. Six marker checks failed before the fix;
the two existing cleanup checks passed.

This establishes missing provenance, not an executable exploit. The change
retains the Windows Launcher boundary and does not add shell execution.

## Opening and storage policy

- A completed Graph download receives a `Zone.Identifier` named stream with
  exactly `[ZoneTransfer]\r\nZoneId=3\r\n` on Windows filesystems supporting
  named streams. Zone 3 is Internet origin. No source URL, referrer, account,
  bearer token or machine path is written into provenance metadata.
- The final attachment copy receives the same marker explicitly. Storage does
  not rely solely on an intermediate copy preserving named streams. This also
  marks staged imports made before this fix if they reach the current copy
  boundary. Existing committed files are not rewritten in a migration.
- `LauncherOptions.TreatAsUntrusted = true` applies to every attachment open,
  including locally picked and previously imported attachments. Windows
  supplies its warning and existing file-type/handler restrictions. The app
  does not introduce its own extension allowlist or bypass a Windows denial.
  A false launch result retains the existing localized failure feedback.
- Local `StorageFile.CopyAsync` retains its existing path; the opening warning
  does not depend on assuming that every filesystem preserves its metadata.
- Non-Windows library callers do not write Windows named streams. On Windows,
  only exact `HRESULT_FROM_WIN32(ERROR_INVALID_FUNCTION)` (`0x80070001`) and
  `HRESULT_FROM_WIN32(ERROR_NOT_SUPPORTED)` (`0x80070032`) allow the named-stream
  operation to be omitted. The explicit Launcher warning still applies.
  Other IO or permission failures fail the import; no catch converts them to
  successful provenance preservation.
- Marking requires an already existing completed file. This prevents creation
  of an empty attachment through a named-stream write on a missing base file.
  The staging failure path removes its newly created numbered file. The final
  copy is registered for rollback cleanup before marking; a marking failure
  therefore cannot bypass the existing owned-copy cleanup. Deleting a base
  file also removes its named streams. Filesystem/permission failures can
  still prevent physical cleanup, as documented for the existing import path.

The helper uses BCL file IO only, with an `OperatingSystem.IsWindows()` guard.
No Windows dependency is added to Core, no schema changes, COM activation,
reflection, new NuGet packages or amendments to accepted ADRs are required.

## API evidence

Project-scoped `winapp find-api` against the restored `src/Wintodo.App`
references confirmed both `LaunchFileAsync(IStorageFile, LauncherOptions)` and
the writable Boolean `LauncherOptions.TreatAsUntrusted`. Searches for
AttachmentServices and AttachmentExecute returned no matching project WinRT
API. This result does not assert that Win32 `IAttachmentExecute` is absent
from Windows; using it here would require a separate native COM integration
and review, which this implementation does not add.

Microsoft's documented contracts:

- [LauncherOptions.TreatAsUntrusted](https://learn.microsoft.com/en-us/uwp/api/windows.system.launcheroptions.treatasuntrusted?view=winrt-26100)
  requests the potentially unsafe file/URI warning when launching a handler.
- [Windows file streams](https://learn.microsoft.com/en-us/windows/win32/fileio/file-streams)
  describes the `filename:stream:$DATA` named-stream form.
- [IAttachmentExecute](https://learn.microsoft.com/en-us/windows/win32/api/shobjidl_core/nn-shobjidl_core-iattachmentexecute)
  describes the richer native attachment policy API considered during review.

## Verification and limits

`AttachmentProvenanceTests` passes 11/11 with zero failed/skipped tests using
synthetic bytes and fresh SQLite stores. Coverage checks stage/final zone
contents and byte fidelity, reapplying lost staging metadata, `.txt`/`.pdf`/
`.csv` copies, hostile filename confinement, failed-download cleanup,
failed-save rollback, missing-file no-create, read-only permission failure,
and a deterministic locked-zone IO failure with owned-file cleanup and
preservation of an unrelated existing attachment. The baseline and passing
TRX files are private ignored evidence under `tests/ui/artifacts/dep10/`.

The real filesystem exercised so far is NTFS. No FAT/exFAT/ReFS volume was
mounted to exercise an unsupported-filesystem response; that limitation
remains explicit. The 11/11 count is Windows proof. Windows-only assertions
do not establish named-stream behavior on non-Windows hosts.

The focused guest gate is:

```powershell
.\scripts\Invoke-VmGate.ps1 -Gate run-attachment-provenance-gate.ps1
```

It runs the provenance regressions in the guest, then imports a synthetic
`.txt` file through the real wizard, checks final metadata/path confinement,
opens it through the app command and an existing Windows document handler,
removes it and checks restart persistence, and verifies failed wizard-download
cleanup. Its screenshots require individual visual review. It does not install
a document handler or change file associations; if the guest cannot open the
document, the opening row remains failed/pending with the actual reason.

Solution builds, both fresh AOT publishes, the existing import gate and this
focused guest gate are owned by integration. No guest or final-package PASS
is claimed by the focused library tests or API lookup alone.

### WintodoTest on 2026-12-16

**4/5 passed.** The guest ran the provenance regressions, imported the
synthetic file with its Internet marker, removed it across restart and
cleaned up the failed import. After restart the harness now checks both
attachment commands against a populated detail pane. A search for a missing
command alone exits nonzero with WinApp 0.8.

Opening the text file still failed after both UI Automation invocation and
a foreground click. Both sets of screenshots show “Windows could not open
this attachment.” The guest reported Notepad installed and a saved `.txt`
user choice. Neither run observed a document window or handled a warning.
The cause remains open. Keep the Windows warning, file associations and
Internet marker intact while diagnosing the launch. All four screenshots
from each run were reviewed. The guest logs are
`run-attachment-provenance-gate-20261216-210923.log` and
`run-attachment-provenance-gate-20261216-212331.log`.

**17 December evidence review.** The screenshot shows the open-error text.
The missing-file message is different. Both opening and removal use
`TryResolveAttachmentPath`, and removal deleted this same file. That makes a
false return from [`LaunchFileAsync`](https://learn.microsoft.com/uwp/api/windows.system.launcher.launchfileasync)
the likeliest explanation. The saved results cannot distinguish a rejected
path from a declined launch. For the next diagnostic run, capture which
branch ran, whether Wintodo was in the foreground at the call, and whether
the call was on the UI thread. Keep paths and document contents out of the
trace. The existing 4/5 result stands.

### WintodoTest on 2026-12-26

The diagnostic run confirmed that Wintodo was in the foreground, on the
UI thread and had an available handler. `LaunchFileAsync` returned false.
Initializing `LauncherOptions` with the main window handle made the Windows
confirmation visible. The app still sets `TreatAsUntrusted` and preserves the
Internet marker and Windows file restrictions.

**4/5 passed.** The guest identified the new “Did you mean to switch apps?”
window, verified that Wintodo requested Notepad and captured the prompt.
WinApp 0.8 supplied the button name without a slug. The invocation failed
before the document opened. The test now selects the uniquely identified
button by name and type in that specific dialog. Recheck Notepad opening
and preservation of the Internet marker before closing this row.
The diagnostic and prompt runs are recorded in
`run-attachment-provenance-gate-20261225-232026.log`,
`run-attachment-provenance-gate-20261225-233547.log` and
`run-attachment-provenance-gate-20261225-234206.log` (UTC).

The full import wizard passed 25/25 in `WintodoTest`, including duplicate
prevention, expired sign-in and retry. All 13 captures were reviewed.
See `run-import-gate-20261226-000130.log`. The wizard uses synthetic data
and does not exercise opening the attachment in a separate app.
