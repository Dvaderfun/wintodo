# AGENTS.md

Instructions for AI coding agents (Codex, Claude Code, Copilot, Cursor, Gemini…).
Humans: start with [README.md](README.md).

## Choose the client first

This repo contains the shipping Windows solution and project homes for
[Linux](desktop/linux/README.md), [macOS](desktop/macos/README.md), and
[Android and iOS](mobile/README.md). The WinUI/XAML, .NET build, MSIX,
PasswordVault and WintodoTest instructions below govern Windows work;
new clients use their own native tooling, secure credential store and gates.
The prohibition on host desktop automation applies to **all** projects.
For a change visible across devices, follow the [shared contracts](contracts/README.md)
and test the affected implementations. The paid server belongs in a separate
private repo; see [ADR-028](docs/adr/ADR-028-client-repository-topology.md).

**Android test device:** Use the physical Pixel 10 Pro (P10 Pro) over wireless ADB.
Check `adb devices -l` and target its paired TLS serial explicitly. Use the
[isolated Pixel test package](mobile/tools/pixel-sync/README.md) for sync UI
tests so the signed-in DEV app and its data stay intact. Do not start or use
QEMU or an Android emulator (including headless or read-only AVDs) unless the
developer explicitly requests or approves it for that test session. If the
Pixel is unavailable, report the device check as pending. Ask and wait for
approval before using an emulator.

## Windows client

**Wintodo** — a native, packaged WinUI 3 task manager for Windows. v1 is a faithful
Microsoft To Do clone built on open standards (iCalendar `VTODO`, CalDAV) instead of
Microsoft Graph. Native AOT, x64 + ARM64, MSIX. M0–M8 and M13 (CalDAV sync)
have automated evidence; M9's idle matrix and some manual gates remain open. Onboarding with a one-way Microsoft
To Do import (ADR-016) is implemented; work/school sign-in awaits the owner's
manual gate. Wintodo ships in the Microsoft Store under Univera LLC; remaining
M10 evidence is tracked in [Current state](docs/PROGRESS.md#current-state).
M11 deep subtasks and M12 tags are outside this release.

## Read before changing code

1. [ARCHITECTURE.md](ARCHITECTURE.md) — projects, dependency rules, data flow. **Mandatory.**
2. [Current state](docs/PROGRESS.md#current-state) — what ships, what is blocked, and the next gate. Follow the plan for your task.
3. The spec for the area you touch — [docs/DESIGN.md](docs/DESIGN.md) before any XAML,
   [docs/DATA-MODEL.md](docs/DATA-MODEL.md) before model or storage code.
4. The guide for your task in [docs/guides/](docs/guides/) — index in [docs/README.md](docs/README.md).
5. Milestone work: that milestone's section in [PLAN.md](PLAN.md) §8 (deliverables + gate).
   UX work packages (`UX-xx`): [docs/UX-PLAN.md](docs/UX-PLAN.md) — claim one in its status table first.

## Commands

```powershell
dotnet build Wintodo.sln -p:Platform=x64 -warnaserror   # build everything, analyzers on
dotnet test  Wintodo.sln -p:Platform=x64                # Core + Data + Sync unit tests
.\BuildAndRun.ps1                                       # build + launch attached (run async)
.\BuildAndRun.ps1 --detach --json                       # launch, get PID for winapp ui
.\scripts\Invoke-VmGate.ps1 -Gate run-m8-gate.ps1       # a UI gate, in the test VM (needs a Debug x64 build)
.\scripts\Publish-Aot.ps1                               # Native AOT publish, x64 + ARM64
.\scripts\Measure-Perf.ps1 -Milestone <Mx>              # perf rows into docs/PERF.md
.\scripts\Clear-LocalArtifacts.ps1                      # preview expired local artifacts (-Apply to prune)
winapp find-ui "<control or pattern>"                   # real WinUI samples before writing XAML
```

Details: [docs/guides/build-and-run.md](docs/guides/build-and-run.md),
[docs/guides/testing.md](docs/guides/testing.md).

## Definition of done

- `dotnet build … -warnaserror` is clean and `dotnet test` passes.
- New logic has unit tests (Core/Data/Sync). UI changes pass the affected `tests/ui` gate.
- UI work went through `/winui-code-review` with nothing above informational.
- Docs the change touched are updated; a new decision has an ADR in `docs/adr/`.
- Record what shipped, gate results, deviations, and the next step in the relevant plan or PR.
  Update [Current state](docs/PROGRESS.md#current-state) only when shipped status, a blocker,
  or the next gate changes. Aim for 500–1,000 tokens; link to the work for evidence.

## Skills

Start with the publisher's skill for the task. Project copies live under
`.agents/skills/` and their Claude mirrors under `.claude/skills/`. Apple's
skills are supplied inside Xcode. Use the [catalog and update guide](docs/guides/ai-tooling.md#client-skill-sources-and-updates)
to find additional official workflows.

| Client work | Start here |
|---|---|
| Android tooling, docs, build artifacts or skill discovery | Google's [android-cli](.agents/skills/android-cli/SKILL.md) with an already installed CLI. If absent, use the online docs; host tool installation and UI automation require separate authorization. |
| Android system bars, keyboard insets or an obscured task composer | Google's [edge-to-edge](.agents/skills/edge-to-edge/SKILL.md) for Compose apps already targeting SDK 35+. A target SDK upgrade is a separate decision. |
| Existing Android Compose UI is slow | [jetpack-compose-performance](.agents/skills/jetpack-compose-performance/SKILL.md) (Google). |
| A Gradle KMP iOS framework build is slow | [kotlin-tooling-native-build-performance](.agents/skills/kotlin-tooling-native-build-performance/SKILL.md) (JetBrains). Keep timing reports local; an externally uploaded build scan needs explicit authorization. |
| Shared Kotlin or KMP project work | Use the [JetBrains catalog](https://kotlinlang.org/docs/kotlin-ai-skills.html) for the actual task and [mobile project guide](mobile/README.md) for our source boundaries. Use the checked-in build system. |
| SwiftUI / Xcode | On a Mac use [Apple's built-in Xcode skills](https://developer.apple.com/documentation/xcode/extending-and-customizing-agents); type `/` in Xcode's agent field to see what's installed. Outside Xcode, use Apple's docs and the target's project guide. |
| GTK task-row reuse or Linux qualification of Wintodo's .NET libraries | Project-specific [wintodo-gtk4](.agents/skills/wintodo-gtk4/SKILL.md). |
| Wintodo's cross-device task, conflict or attachment contract | Project-specific [wintodo-caldav-interop](.agents/skills/wintodo-caldav-interop/SKILL.md). |

WinUI skills are vendored at a pinned tag in `.agents/skills/` (mirrored to
`.claude/skills/`). Load the skill before the work, not after.

| Situation | Skill |
|---|---|
| Machine prep, missing prerequisite | `winui-setup` — **owner-invoked only** |
| Building, running, build errors, crashes, AOT runs | `winui-dev-workflow` |
| Any new XAML, control choice, theming question | `winui-design` |
| Before committing UI work or a milestone | `winui-code-review` |
| Writing or running a UI gate | `winui-ui-testing` |
| MSIX, signing, release CI, Store | `winui-packaging` |

Before writing XAML for a new surface: **one** batch of `winapp find-ui` queries for
every control you need, `--id` the best few, then write XAML from those samples. Check
API shapes with `winapp find-api … --project-dir src\Wintodo.App`. Do not interleave
searching with coding. More: [docs/guides/ai-tooling.md](docs/guides/ai-tooling.md).

## Hard rules — never violate

**Build and run**
- This is the owner's main machine. Never run UI automation, synthetic mouse/
  keyboard input, or UI-driven performance/contrast tests on the host desktop
  without explicit permission for that test session. Run UI gates in the
  `WintodoTest` VM: `.\scripts\Invoke-VmGate.ps1 -Gate run-<area>-gate.ps1`
  ([ADR-013](docs/adr/ADR-013-hyperv-test-vm.md)). If the VM can't run a gate,
  leave it pending and continue builds/unit tests. Never silently fall back to
  local. Never set `WINTODO_ALLOW_LOCAL_UI=1` on the host without that permission;
  `Invoke-VmGate.ps1` sets it only inside the guest.
- Never run the packaged `.exe` directly. Use `BuildAndRun.ps1` or `winapp run`.
- Never add `<WindowsPackageType>None</WindowsPackageType>`. Never delete `Package.appxmanifest`.
- Never target `AnyCPU`. x64 or ARM64 only.
- Never pass `--version` to `dotnet add package` — take the latest stable. Versions live
  only in `Directory.Packages.props`.
- `TreatWarningsAsErrors` is on. Fix warnings. Suppress only when the fix is impossible,
  as narrowly as possible, with a comment, and record why in the relevant plan or PR.

**Code**
- `{x:Bind}` only, with an explicit `Mode`. Zero `{Binding}`.
- Zero `IValueConverter` — `x:Bind` to static functions. Never `Converter={x:Null}`.
- `TextBox` two-way bindings **must** include `UpdateSourceTrigger=PropertyChanged`.
- Commands, not `Click`/`Tapped` handlers. `VisualStateManager` for visual state.
- No reflection: no `Activator.CreateInstance`, `Type.GetType`, assembly scanning, or
  reflection-based JSON (source-generated `JsonSerializerContext` only). Native AOT ships.
- `[ObservableProperty]` on **partial properties**, not the field-backed form.
- `DispatcherQueue` for UI marshalling. Never `Dispatcher`, `CoreDispatcher`, `Window.Current`.
- No `Windows.UI.Xaml.*`. The approved UWP-era APIs are `Windows.UI.Notifications`
  (scheduled toasts), `Windows.Security.Credentials` (`PasswordVault`), and only the
  `Windows.Services.Store` calls in the Windows Cloud billing adapter ([ADR-031](docs/adr/ADR-031-native-windows-cloud-billing.md)).
- Anything time-dependent takes `IClock`. No `DateTimeOffset.Now` outside the clock.
- Check every new dependency against the banned list in `PLAN.md` §3 and confirm it
  is AOT-clean.

**Design**
- No hardcoded colours, corner radii, font sizes, or font weights. Theme resources only.
- Every spacing value is a multiple of 4.
- Three theme dictionaries: `Light`, `Dark`, `HighContrast`. Never `x:Key="Default"`.
  High contrast uses only the 8 permitted `SystemColor*` brushes.
- `AutomationProperties.AutomationId` on every interactive element, named
  `Todo.<Area>.<Element>`. UI gates select by these — treat them as API.
- Every user-visible string in `Strings/en-US/Resources.resw`.
- v1 is a Microsoft To Do clone. Do not invent new navigation patterns.

**Data**
- Never store a credential in SQLite. `PasswordVault` only.
- Never concatenate user input into SQL. Parameterised commands only.
- Never destroy an iCalendar property you don't understand — round-trip it.
- Soft delete plus a `change_log` row. Never hard-delete on a user action.
- Schema changes are new forward migrations ([docs/guides/migrations.md](docs/guides/migrations.md)).

## Working style

- Use one checkout for `main` and `dev`. Switch branches with `git switch`;
  keep development work on `dev` until it is ready for `main`. If a task needs
  an isolated worktree, retire it after preserving its changes and local evidence.
- Keep `artifacts/` and `tests/ui/artifacts/` temporary and small: remove large
  scratch build trees when a task finishes, pin reusable local tools with `.keep`,
  and follow [docs/guides/local-artifact-retention.md](docs/guides/local-artifact-retention.md).
- Batch fixes: read all build errors, fix all, rebuild once.
- Do not change the plan or an accepted decision silently. Say so, write an ADR,
  get the owner's acknowledgement, then change it.
- Never report a gate as passed unless it fully passed. Name what failed or was skipped.
- Measure, don't assume. Perf claims need rows in `docs/PERF.md`.
- Commit per milestone at minimum, naming the milestone.
- Ask the owner before: enabling Developer Mode or Windows Sandbox (UAC), installing
  Visual Studio, changing an ADR, or anything outside this repo.

## Where things are

| Need to… | Go to |
|---|---|
| Change shell layout, panes, navigation | `src/Wintodo.App/Pages/ShellPage.xaml`, `Pages/ShellPage.*.cs`, `ViewModels/ShellViewModel*.cs`, DESIGN §2–§5 |
| Change the task list or a row | `Controls/TaskListView`, `Controls/TaskRow`, `ViewModels/TaskListViewModel*.cs` |
| Change the detail pane | `Controls/TaskDetailView`, `ViewModels/TaskDetailViewModel*.cs`, DESIGN §5 |
| Add or change a theme resource | `src/Wintodo.App/Themes/Colors.xaml`, DESIGN §9 |
| Add a user-visible string | `src/Wintodo.App/Strings/en-US/Resources.resw` |
| Change the schema | `src/Wintodo.Data/Migrations/`, [migrations guide](docs/guides/migrations.md) |
| Change store queries | `src/Wintodo.Data/SqliteTaskStore.<Area>.cs`, `Wintodo.Core/Queries/` |
| Change iCalendar import/export | `src/Wintodo.Core/Ical/`, `tests/fixtures/ical/`, DATA-MODEL §4 |
| Change recurrence | `src/Wintodo.Core/Recurrence/RecurrenceRule.cs`, [ADR-006](docs/adr/ADR-006-recurrence-on-completion.md) |
| Change CalDAV sync | `src/Wintodo.Sync/`, [ADR-002](docs/adr/ADR-002-caldav-webdav-sync.md) |
| Change onboarding or the Microsoft To Do import | `src/Wintodo.Import/`, `Data/SqliteTaskStore.Import.cs`, `ViewModels/ImportWizardViewModel.cs`, `Controls/ImportWizardView`/`WelcomeView`, [ADR-016](docs/adr/ADR-016-microsoft-todo-import.md), [IMPORT-PLAN](docs/IMPORT-PLAN.md) |
| Toasts, badge, jump list, startup | `src/Wintodo.App/Services/WindowsIntegrationService.cs`, `StartupTaskService.cs` |
| App startup and object graph | `src/Wintodo.App/App.xaml.cs` (`OnLaunched`) |
| Perf budgets / measurement | `PLAN.md` §7, [performance guide](docs/guides/performance.md), `docs/PERF.md` |
| Record a decision | [docs/adr/README.md](docs/adr/README.md) |
| Update a project skill | [Client skill sources and updates](docs/guides/ai-tooling.md#client-skill-sources-and-updates); for WinUI, `scripts/Update-AgentSkills.ps1` |
