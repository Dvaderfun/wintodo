# Local artifact retention

`artifacts/` and `tests/ui/artifacts/` are temporary local workspaces for
builds, verification runs, and checks. They should stay small (well under 1 GiB
at rest). Run cleanup regularly from the checkout root after local builds,
preview installs, and VM gates finish. The first command lists eligible paths
and logical sizes; review it before applying.

```powershell
.\scripts\Clear-LocalArtifacts.ps1
.\scripts\Clear-LocalArtifacts.ps1 -Apply
```

Pass `-AdHocDays <days>` (default `14`, or `0` when no temporary checks are in
progress) to tighten or relax expiry of unpinned ad-hoc scratch under
`artifacts/`.

| Output | Retention |
|---|---|
| DEV preview build scratch (`artifacts/dev-preview/work`) | `Build-DevPreview.ps1` removes its own compile tree on success. Cleanup expires leftover scratch (including failed builds) after **3 days** without writes. |
| Signed DEV installers (`artifacts/dev-preview/<ver>-<commit>`) | Keep the installed `Wintodo.Hybrid.Dev` version, the **3 newest** versions, and installers written in the last **7 days**. Cleanup expires only the matching `.msix`; `build.json`, structure/privacy reports, and public `.cer` stay. |
| Store qualification scratch (`artifacts/store-qualification/work-*`) | `Build-CloudStoreQualification.ps1` removes its work folder in `finally`. Cleanup expires any interrupted `work-*` folder after **3 days**; verified `<ver>-<commit>` flight folders stay until removed explicitly. |
| Local CI security runs (`artifacts/ci-security`) | `Invoke-CiSecretScan.ps1` and `Invoke-CiDependencyAudit.ps1` remove their private scratch directory automatically on PASS (retaining only failed runs for inspection). Cleanup keeps the **3 newest** unpinned runs and runs from the last **7 days**. |
| Android DEV builds & Cloud verification (`artifacts/cloud-dev`) | Keep the **3 newest** `android/production-*` builds and anything from the last **7 days**; expire leftover `registration-*.json` after **1 day** and unpinned `verification/` scratch after **7 days**. |
| CalDAV live fixture runs (`artifacts/android-caldav-live`) | **`venv/` is protected.** Keep the **3 newest** unpinned fixture runs (`univera-*`, `handoff-*`, `nextcloud-*`, `dev-cutover-*`) and anything from the last **7 days**; expire loose `*.log` files after **7 days**. |
| Pixel sync evidence & scratch (`artifacts/pixel-sync`) | Keep the **3 newest** timestamped runs (`YYYYMMDDTHHMMSSZ*`) and anything from the last **14 days**; expire `fixture-*`, `gate-apks-*`, `chooser-*`, and `*.log` after **7 days**. |
| Local mobile tools (`artifacts/mobile-local`) | **`sdk/` is protected** (used by `pixel-sync` for `adb.exe` and `aapt2.exe`). Other unpinned entries (such as old emulator AVDs or scratch logs) expire after **`-AdHocDays`** (**14 days**). |
| Ad-hoc scratch under `artifacts/` | Unpinned top-level scratch folders/files outside the managed directories above expire after **`-AdHocDays`** (**14 days**). Agents and manual checks should clean up large build trees immediately when done. |
| Standard UI gate runs, perf runs, and VM gate logs (`tests/ui/artifacts`) | Keep the **3 newest** unpinned runs per gate/area (both `run-*` and bare-GUID runs) and all entries written in the last **30 days**. Baseline inputs, seed databases (`seed*.db`), and `PERF-*.md` stay. |

To pin a specific run, preview, or reusable local tool directory, create an
empty `.keep` file inside the directory (or `<filename>.keep` beside a file).
Keep milestone results and release evidence in the project's designated
evidence locations — raw paths in old notes expire once superseded.

The cleanup command operates only on untracked output trees under the checkout
and the main checkout's `artifacts/dev-preview/`. It skips linked artifacts and
refuses to traverse reparse points or run against a tree with Git-tracked
files. It never touches installed apps, user data, credentials, `publish/`,
Store packages, or Hyper-V files. Reported sizes are logical file sizes.

## Hyper-V test VM

Keep `WintodoTest`'s `clean` checkpoint; every UI gate restores it. Automatic
checkpoints are disabled. If you take a manual rollback checkpoint, name it for
the change and remove it once the new `clean` checkpoint is verified and the
rollback is no longer needed. Review the checkpoint list during cleanup:

```powershell
Get-VMCheckpoint -VMName WintodoTest | Format-Table Name, CreationTime, ParentSnapshotName
```

`Invoke-VmGate.ps1` also restores `clean` after a successful gate once the
guest's log, artifacts and any performance report have been copied to the host.
The VM stays off between runs. On failure the working disk is retained until
the next gate's initial restore; use `-KeepRunning` when you need a live guest
for inspection. No additional checkpoint is created per run.

Use Hyper-V Manager to delete **only** an obsolete checkpoint, with the VM off
and no gate running. Hyper-V merges the underlying changes; wait for it to
finish before the next gate. Never delete `.vhdx` or `.avhdx` files directly,
and never choose **Delete Checkpoint Subtree** on a checkpoint with `clean`
beneath it. A merge can need temporary disk space and may leave the base disk
larger, so checkpoint size is not an estimate of space reclaimed.
