# Progress log

## Current state

_Maintained summary — update it whenever an entry below changes it. Everything
under "History" is append-only._

The [client project layout](adr/ADR-028-client-repository-topology.md) now includes
homes for GTK 4 Linux, SwiftUI macOS, and KMP Android/iOS, plus a
[shared compatibility case](../contracts/README.md). Windows remains the
shipping client. The [mobile organizer](../mobile/README.md) has on-demand task
capture, editable steps, grouped lists, search, My Day Suggestions and
delete/undo. Android can exchange supported task lists with Windows as
`.ics` files. Android opens on the [list chooser](../mobile/docs/android-home-and-my-day.png),
with the previous home in Settings. The chooser's Wintodo header opens a
[workspace menu](../mobile/docs/android-workspace-menu.png) with Add account,
Calendar files and [Settings](../mobile/docs/android-settings.png). Android can
sync chosen task calendars from an HTTPS CalDAV server. [Search](../mobile/docs/android-search.png)
keeps its field above the keyboard; [Calendar files](../mobile/docs/android-calendar-files.png)
offers separate import and export actions. Android Settings includes an offline
license catalog. Deletion recovery is offered at the point of deletion.
Both layouts keep the New group icon at
the far end of the New list bar.
On Android, a slow task swipe builds tactile resistance as the row moves,
ticks when the action is ready, and confirms the successful local change.
Capture, completion and manual reordering also use system touch feedback.
The [quick task editor](../mobile/docs/android-task-capture.png) stays at the
keyboard for successive tasks. My Day keeps Suggestions beside Add;
task rows have filled, segmented bounds, with notebook rules only in the
unused space below My Day and personal lists. Android uses coordinated list
palettes or Material You. Swipe right to add to My Day and see the row spring
back, or left to delete with Undo. Navigation uses directional
transitions and tasks support press-and-hold selection. [Android task details](../mobile/docs/android-task-detail.png)
open on the task and its checklist, with My Day, Remind me, Due date and Repeat
in reading order and [task timestamps](../mobile/docs/android-task-history.png)
under the note. Android can notify at a chosen time; checking off a repeat
advances the same task and its reminder by one occurrence. Both phone clients
can exchange these supported schedules in calendar files; iOS does not yet
deliver notifications. The SwiftUI host still needs its macOS build and simulator gate.
Windows and Android now distinguish private device lists from server calendars.
Windows downloads discovered task calendars; Android lets the user choose
which to download. Both require an explicit choice to publish a private list.
A matching name does not link two lists. Both clients can resume an
interrupted calendar creation when the server retains its proof. Windows also
keeps local tasks when switching accounts and skips unrelated calendar events.
See the [safe sync plan and release gates](plans/safe-sync.md).

Android can recover an open title or note when another device deletes the
task. Reconnecting a calendar recovers its tracked tasks and leaves
discarded phone-only drafts private. See the [Android review and repair
results](plans/2026-11-30-android-app-review.md#repair-results) and the
[Windows–Android handoff](../mobile/tools/caldav-gate/README.md).
iOS still uses file exchange.
Windows Settings and Android Add account offer **Custom CalDAV server** and
**Wintodo Cloud Sync**. Custom asks for the user's server credentials. With a
[publisher registration](guides/cloud-sync-pilot.md), Cloud opens browser sign-in
to Univera hosting. The private service checks existing access and starts an
eligible seven-day trial only on request. Builds without a registration explain
why Cloud sign-in is unavailable. Customer signup, native subscriptions and
live Microsoft, Google and Apple sign-in are not qualified for release.
Google and JetBrains [client agent skills](guides/ai-tooling.md#client-skill-sources-and-updates)
are pinned in the repo; Apple supplies skills in Xcode. The two custom checks
cover GTK/.NET portability and Wintodo's CalDAV behavior.

The working copy uses one checkout for `main` and `dev`. On 2026-11-22 the 12
secondary worktrees were retired; their local installers, test evidence and build
outputs were verified and preserved under the ignored `artifacts/worktree-recovery/`.
The integrated source includes the selected card appearance, task and attachment
integrity fixes, and workstation maintenance updates. PR #8's automatic My Day
membership, local-day rollover and schema 007 deadline index are also present.
Row completion and My Day edits update the list and open detail; all-day tasks
keep their calendar date in Planned and in accessible row labels. The Store
version below predates these changes.

On `dev`, the [Close button sits above the task title](#2026-11-26--separate-close-from-the-task-title-in-the-detail-pane-m4).
The private DEV installer below predates this layout.

My Day Suggestions (UX-19) is implemented under ADR-025.
The right-hand sidebar opens from the header beside the overflow menu and lists overdue
tasks under Earlier and future tasks under Later. Recently added appears immediately
above No Due Date. Add and complete actions preserve the source
list and use existing undo and recurrence paths.

**Private DEV installer:** Wintodo DEV **1.0.1.275** is the signed x64 Native
AOT build of `a52353ed`. It [fixes the Mica crash after restarting with an
explicit theme and restores completed checkmark contrast in Light mode](#2026-11-26--fix-the-dev-mica-theme-switch-crash-and-completed-row-colors-m8).
It keeps .273's fix to [switch list icons and their colors together
and update the sidebar in place when the window theme changes](#2026-11-26--update-list-icons-with-navigation-and-the-window-theme-m8).
It retains .270's scrolling correction: during a large vertical mouse-wheel jump it
[prepares the visible cards before painting](#2026-11-25--prepare-the-visible-cards-before-presenting-a-large-wheel-move-m8).
In the [installed-package tests](PERF.md#signed-dev-task-list-visibility-during-fast-wheel-scrolling-2026-11-25),
the same fast wheel sequence that blanked .265 reached task 989 on .270 with
no missing rows in either the repeat video or the independent title capture. Ordinary scrolling,
wheel distance in both directions and inline title editing also passed.
The [resource comparison](PERF.md#cpu-and-memory-cost-of-the-fast-wheel-correction-signed-dev-265-and-270)
measured higher app CPU during fast wheel jumps; no app CPU counter increase
was seen in the short foreground idle samples.
It includes .263's [scrollbar placement](#2026-11-25--move-the-task-scrollbar-outside-the-cards-m8)
and .261's [shortcut tooltip fix](#2026-11-25--hide-view-wide-keyboard-shortcuts-on-hover-m8).
It retains .258's Windows App SDK 2.7.0, the [Settings viewport correction](#2026-11-25--settings-scroll-viewport-m8)
and the fix for [loss of saved row edits from the open detail
pane](#2026-11-25--preserve-row-edits-when-saving-from-the-open-detail-pane-m8).
The window opens at its saved size, shows Glide while
the local view loads, then fades the artwork over the ready list for 240 ms.
Windows users with animation effects turned off get the immediate handoff.
See the [recorded launches](PERF.md#2026-11-25--what-the-installed-app-actually-paints-during-launch).
The [trial](adr/ADR-026-branded-startup-preview.md)
is limited to Debug and private DEV. The sync timer exists only with a connected
CalDAV account; minimizing stops the local-midnight display timer. See the
[startup investigation](plans/2026-11-24-startup-and-minimized-work.md).
The task details pane shows the selected title before enabling
the editor, keeps step drafts with their tasks and retains a wide pane after
restart. A focused note uses available space above the footer. See the
[task details checklist](guides/task-details-preview.md). The preview retains
DEV .241's My Day date spacing, focus and suggestion error handling, the original
contribution in [#11](https://github.com/Dvaderfun/wintodo/pull/11), and
the Repeat changes from #10.
The installer keeps the separate DEV identity and
[owner-tested appearance](design/hybrid-preview.md). See the
[Suggestions walkthrough and sample tasks](guides/my-day-suggestions-preview.md)
or the [installer guide](guides/design-dev-preview.md).

As of 2026-11-21:

The two local maintenance jobs have a shared [owner control menu](guides/workstation-maintenance.md)
for status, report history, manual inventory, check-only mode and pause/resume.
The November 21 SDK evaluation retained 2.5.1 at the time; the working copy
now targets 2.7.0.

Store-first under **Univera LLC** is selected in
[ADR-019](adr/ADR-019-store-first-source-available-release.md), superseding only
ADR-018's first distribution route. DEP-12 policy A retains documented launch
controls. Wintodo/current artwork subject to rights, public source after review,
a fresh production installation with data-preserving future updates, first
`v1.0.0` / `1.0.0.0`, and support@univera.app are selected. On `dev`, [ADR-027](adr/ADR-027-mpl-2-0-open-source-license.md) switches
first-party source code and documentation to [MPL-2.0](../LICENSE) with
official brand and visual assets reserved in [TRADEMARKS.md](../TRADEMARKS.md),
inbound = outbound contributions in [CONTRIBUTING.md](../CONTRIBUTING.md), and
all eight list backgrounds replaced with verified CC0 1.0 photographs
([PROVENANCE.md](../src/Wintodo.App/Assets/ListBackgrounds/PROVENANCE.md)),
pending recorded written consent from `@ramarahul` in
[#14](https://github.com/Dvaderfun/wintodo/issues/14) before merging to `main`. The
[reserved Store identity](plans/deployment-store-first-preparation.md#owner-supplied-identity-handoff)
and version `1.0.0.0` are in both unsigned packages. Each contains the nine
approved [Glide icon files](adr/ADR-021-store-package-icon-proposal.md).
Microsoft Store offers Wintodo publicly. The audited workstation reports
Store signature and installed version `1.0.1.0` with
[larger small-size Glide artwork](adr/ADR-024-glide-taskbar-sizing.md).
The [English Store gallery](releases/store/en-US/README.md) pairs complete
Windows captures with separate promos and a text-free checklist illustration.
The [first submission readback](plans/deployment-store-first-preparation.md#partner-center-draft--20-november-2026) records the completed draft sections and PEGI 3 / ESRB Everyone ratings. The [public launch](adr/ADR-022-public-free-store-launch.md) is free and discoverable without a tester group; publication is manual. The [privacy policy](releases/PRIVACY.md) is published. The owner accepted the eight backgrounds for staging; their redistribution rights remain unverified. Native dependency review, ref protection and customer update tests remain open.

| Milestone | Status | Open gate rows |
|---|---|---|
| M0–M5 | PASS | — (M3 passed with an owner-approved perf tolerance) |
| M6 iCalendar interop | AUTOMATED PASS | One-time hand import into Nextcloud Tasks or Thunderbird |
| M7 Reminders / Windows integration | AUTOMATED PASS | Reminder survives reboot; visible taskbar badge check |
| M8 Design / accessibility | AUTOMATED PASS | Narrator listening check |
| M9 Native AOT | DEFERRED (owner) | Full idle perf matrix pending; AOT startup crash fixed and M8 automation passed; ARM64 runtime perf not measured |
| M10 Packaging and release | IN PROGRESS | Store-signed `1.0.1.0` verified installed. Artwork rights, ref protection, native provenance and data-preserving x64/native ARM64 update checks remain open. |
| M11 Deep subtasks | not started | — |
| M12 Tags and saved filters | not started | — |
| M13 CalDAV sync | AUTOMATED PASS | Windows–Android task handoff passed on Radicale and Nextcloud; remaining Windows release scenarios (including Keep both) and conflict dialog via UI Automation |
| IMP Onboarding + Microsoft To Do import | AUTOMATED PASS; personal-account manual PASS | Work/school account |

- **Hosted CI:** [PR #5's final check](https://github.com/Dvaderfun/wintodo/actions/runs/44628952053)
  passed locked restore, build, all 707 unit tests and 206 script tests on SDK
  `10.0.404`. [Main run 44630077895](https://github.com/Dvaderfun/wintodo/actions/runs/44630077895)
  targets merge commit `98476b1`; its unsigned artifacts and the saved Store
  packages have separate [handoff records](plans/deployment-store-first-preparation.md#reviewed-main-packages--20-november-2026).
- **Last passing builds:** Debug and Release x64 passed with zero warnings/errors on
  2026-11-19. All four MTP suites passed 707/707, zero failed/skipped
  (Core 257, Data 133, Import 155, Sync 162); 206 script regressions passed on
  Python 3.13. [Unsigned Glide x64 and ARM64 MSIX](plans/deployment-readiness.md#2026-11-19--glide-packages-and-store-gallery)
  at `aa59ff4` use .NET 10.0.15 and ML 2.5.96; structure, identity, privacy
  and both zero-advisory NuGet audits passed. Store-signed packages and
  customer/runtime checks remain pending.
  Earlier DEP-04 x64/ARM64 AOT outputs used compiler/
  runtime 10.0.14; both layouts and their relative summary pass the privacy scan
  (649 files, zero findings). Final signed packages/install gates remain pending.
  GitHub run `42424857115` passed the first batch at `5604256` with 392/392
  tests. Second-batch GitHub run `42428523717` passed for `6342f82`, with
  455/455 and zero failures/skips verified from the four uploaded TRX files.
- **Maintenance review (November 25):** Windows App SDK 2.7.0 brings the working
  copy to 22/22 tracked stable targets on the selected .NET 10 LTS line.
  The SDK change and Settings improvements have not shipped. The earlier
  [2.5.1 fallback and failed 2.7.0 evaluation](plans/2026-11-21-dependency-servicing.md)
  retain their original results.
- **ML servicing and SQLite test isolation (2026-11-09):** the declared-compatible
  ML 2.5.96 update passes both isolated AOT/MSIX structure/privacy/audit targets,
  then current-helper Debug/Release builds and x64/ARM64 AOT publishing. Four app
  locks and seven notice-origin labels change; the other 16 locks and supplier
  bodies remain exact. A reproduced cross-test SQLite pool-clear race is corrected
  with unpooled helpers and owned-database cleanup; three regressions and final
  707/707 unit tests pass. The initial 703/704 failure is retained. Current-source
  final packages/SBOM, vendor build attestation, actual runtime/deployment,
  owner metadata, signing and publication remain pending.
- **Hosted report-path correction (2026-11-09):** first push CI at `8e562d8`
  failed one script test before build/unit stages. A real Windows short-path
  alias reproduced the lexical/canonical containment mismatch. The checker now
  uses directory identity while preserving raw-route link/traversal rejection.
  All 33 focused and 204 full Python 3.13 tests pass. Corrected hosted build/AOT
  verification follows; the failed run and skipped stages remain recorded.
- **Hosted build and unsigned pair (2026-11-09):** manual main CI
  [42537269138](https://github.com/Dvaderfun/wintodo/actions/runs/42537269138)
  passes build/security, 204 script tests, all 707 unit tests and both AOT/MSIX
  jobs against `c5610bb`. Downloaded x64/ARM64 input handoff and official qualified
  BOM schemas pass; source/target audits agree. This established hosted
  maintenance proof for that run, while protected tag/signing, owner identity/legal/asset
  values, full vendor/linked-code closure and final installed runtime remain
  pending. Exact hashes and limits are in
  [the hosted candidate record](plans/dep16-hosted-candidate-validation.md).
- **Production policy and release refs (2026-11-09):** direct MSIX first and
  DEP-12 A are selected; the existing launch decisions now have 26 executable
  host tests. The strict stable-tag/source/main/version checker has 31 real-Git
  regressions and is wired before tag CI restore with an explicit reviewed-main
  pin. Debug/Release builds, 704 unit tests, 202 script tests and independent
  review pass. No publisher, first version, signing, licence/assets, protection,
  guest/runtime or publication gate is selected or closed by this preparation.
  A declared-compatible current Windows ML servicing update is being evaluated
  separately; root dependencies remain unchanged in this commit.
- **Archive signatures and signing continuity (2026-11-09):** all 45 original
  archives in both fresh candidate BOM inventories pass NuGet signature/hash
  preservation checks under existing host trust/settings. Signed-payload
  continuity tooling passes 19 synthetic regressions and one historical ARM64
  pair; full signature/trust/provenance/deployment acceptance stays pending.
  The [owner decision packet](plans/deployment-owner-decisions.md) is ready;
  recommendations remain unapproved. Debug build is clean; all 678 unit and
  171 script tests pass. Vendor/advisory closure, current hosted/protected CI,
  production decisions/signing and final deployment remain pending. See
  [the deployment plan](plans/deployment-readiness.md).
- **Bound candidates and installed-smoke preparation (2026-11-09):** fresh
  clean `f1b9af5` x64/ARM64 AOT MSIX, exact audit/source/target graph bindings,
  qualified SBOM/schema/privacy, source/layout/notice preservation and the
  current unsigned handoff pass locally. Reproducible historical/fresh PDB
  observations pass with full closure INCOMPLETE. Debug build is clean;
  678/678 unit tests and 152/152 script regressions pass. Guest-only
  installed-smoke tooling is prepared with 12 mocked/static checks; actual
  guest/API/UI/visual and signed install/update/uninstall acceptance remain
  pending. Early mocked tests used process-only host opt-in contrary to policy;
  both assignments were removed and no actual UI command ran. Owner decisions,
  vendor/advisory closure, current hosted/protected execution, signing and final
  deployment remain pending. See [the deployment plan](plans/deployment-readiness.md).
- **Release evidence follow-up (2026-11-09):** audit/source/target graph
  bindings pass for actual x64/ARM64 locked AOT restores and the unsigned
  handoff now rejects unbound/mismatched reports. Final script discovery
  passes 124/124. Initial unit run had one disposed SQLite-handle failure;
  isolated test and full rerun pass (678/678), cause unproven. Private PDBs
  matched to earlier unsigned package executables add positive retained-code
  evidence; ONNX/DirectML vendor and WinApp runtime provenance stay pending.
  The final-deployment gate matrix identifies the missing signed install/update/
  uninstall path, separate customer baseline and native ARM64 target. Owner
  decisions, hosted/protected source, guest SDK setup, signing and final runtime
  acceptance remain pending. See [the deployment plan](plans/deployment-readiness.md).
- **Release preparation follow-up (2026-11-08):** three independent streams
  extend DEP-02 source/advisory evidence, add DEP-16 exact-MSIX structural
  inspection and prepare DEP-17 unpublished privacy/installation drafts.
  All 24 new package and 27 existing script regressions pass; unsigned CI is
  wired and Actionlint passes. Independent review findings are fixed. WinApp
  0.8.0 is a supported upgrade candidate with signing fixes; it has not been
  adopted or credited with resolving HarfBuzz/runtime provenance. Owner policy,
  identity/licence/signing, guest setup and final hosted/package acceptance stay
  pending. See [the deployment plan](plans/deployment-readiness.md).
- **Notice/SBOM/handoff parallel batch (2026-11-08):** nine whole supplier
  legal texts are integrated. Fresh clean `9106040` x64/ARM64 unsigned MSIX
  contain their exact 898,198-byte notice file and pass AOT, structure/privacy,
  source preservation and 311/307 layout-equivalence checks. Qualified BOMs
  hash-match all 105 vendor binary files and pass official CycloneDX schema and
  privacy; full linked-code/vendor/projection closure remains INCOMPLETE. The
  unsigned paired handoff passes with release authorization false. Debug build
  is clean, 678 MTP tests and 104 script tests pass; unsigned CI exports and
  privacy-checks the qualified BOM. Owner policy/identity/licensing/signing,
  native advisories/provenance, hosted CI/protection, guest SDK setup and final
  signed/deployment/live/native-ARM64 gates remain pending. See the
  [deployment plan](plans/deployment-readiness.md).
- **Clean-source release evidence (2026-11-08):** unsigned x64/ARM64 MSIX from
  clean `965d86b` pass exact structure/privacy and 311/307 shared-file layout
  equivalence. A reproduced containing-solution AOT restore failure is corrected
  by supported `--no-restore` packaging after each matching locked target
  restore/publish. Exact native/tool binary metadata and seven new regressions
  pass; all 58 script tests and the 678 unit tests pass. Shipped-notice omissions
  are confirmed against both packages, with nine inherited texts prepared for
  review/integration. Final hosted/owner/licensing/SBOM/signing/deployment gates
  remain pending; guest SDK and M9 dispositions are unchanged.
- **Deployment preparation (2026-11-08):** Three agents split DEP-01 fixture
  repair, DEP-02 patched-toolchain proof and preliminary DEP-13 privacy scans.
  Commit `2e149ca` preserves raw attachment checkout bytes and pins the patched
  SDK. Gitleaks 8.30.1 scans of reachable history, source archive and current
  source found zero matches; identifying image metadata checks were clear in
  inspected fields. DEP-01's fresh-checkout GitHub CI is complete.
  DEP-03 (`97e7107`), DEP-05 (`0d5dc94`) and DEP-11 (`015a6a8`) now pass their
  automated acceptance: guarded sync pull with step/chooser recovery, Graph
  origin/redirect checks and newer-schema rejection with localized startup
  guidance. Second-batch WintodoTest: schema 5/5, M13 11/11, import 20/20,
  M8 17/17. Third-batch DEP-06/08/09 automated acceptance now passes: redirect
  rejection, safe diagnostics and awaited import-session teardown. WintodoTest:
  M13 11/11, import 25/25, M8 17/17, Release JIT diagnostics 6/6; individual
  capture review and vendored WinUI review pass. Release formatter 9/9 passes;
  CI uploads safe suite counters and tests the exporter. IMP-25 is closed.
  Fourth-batch DEP-07 automated acceptance passes with 49 new streaming/budget/
  cleanup regressions. DEP-14 pre-signing paths/symbols/metadata checks pass;
  its final signed-package acceptance remains pending. WintodoTest import 25/25,
  Debug/AOT M13 11/11 each and all 23 final captures pass after fixing dialog IDs
  and launch-window ownership/cleanup; the initial 23/25 failure remains recorded.
  DEP-04's seven baseline failures are retained; ADR-017 is acknowledged and
  durable moves now pass automated acceptance. Current source-only Gitleaks scan: zero
  findings in 433 files. Fifth-batch DEP-10 adds privacy-minimal Internet-zone
  markers at download/final-copy boundaries and Windows Launcher untrusted
  warnings; 11 new regressions pass. DEP-15 adds pinned Actions, read-only PR
  checks, redacted scanner/audit/version evidence and weekly/manual trusted-main
  unsigned AOT candidates; 27 scanner/privacy regressions and local audits pass.
  Fresh x64/ARM64 AOT layouts again pass privacy across 649 files, zero findings.
  DEP-12's override inventory/proposal is complete; production policy remains
  owner-pending. WintodoTest's new provenance gate failed before executing tests:
  its clean checkpoint has SDK 10.0.401, below the required 10.0.403. Guest setup
  is owner-invoked; affected import/open/delete UI acceptance remains pending.
  GitHub protection/ruleset APIs return HTTP 403 for the current private-repo
  plan; remote enforcement and fresh CI remain pending. Native/tool advisory
  dispositions, attribution and final privacy/deployment gates remain pending. Details and local
  redacted evidence links are in [the deployment plan](plans/deployment-readiness.md).
- **Sixth deployment batch (2026-11-08):** DEP-15 now has 20 graph-specific
  dependency locks and fail-closed restore guards; 17 focused checks pass across
  ordinary/AOT x64/ARM64 restore forms. Final Debug/Release x64 builds are clean,
  all four MTP suites pass 578/578, and 27 scanner/privacy regressions pass.
  DEP-13 archive/ignore checks preserve all 19 fixtures/notices; all 17 raster
  assets pass bounded privacy review. Attribution and background-image rights
  remain pending. DEP-02 maps 103 payload DLLs to their origin and records a
  bundled WinApp HarfBuzz advisory plus native/CLI provenance gaps; applicability
  and disposition remain pending. NuGet audit is clean across nine projects.
  Latest passing remote CI predates recent fixes; protection/rulesets still
  return HTTP 403. No new AOT/UI/final-package or publication claim. See the
  [deployment plan](plans/deployment-readiness.md) for evidence and next decisions.
- **DEP-04 (2026-11-08):** ADR-017 is accepted. Migration 005 adds the durable
  move outbox and internal remote-deletion provenance. Single/bulk/undo moves
  retain UIDs and move parents with steps, with conditional destination/source
  recovery and guarded cross-list conflict choices. The independent matrix is
  71/71; the full solution is 678/678, zero failed/skipped. Core move serialization
  preserves authored fields and unknown relationships; both solution builds are
  clean. Schema compatibility and backup tests cover versions 1–5 and reject 6
  unchanged. Fresh x64/ARM64 AOT publishes pass and their layouts/summary pass
  privacy across 649 files, zero findings. The final NuGet audit covers nine
  projects with zero advisories; native-tool dispositions remain separate.
  Guest UI/live/provider and final-package acceptance remain pending
  because the existing VM SDK is outdated; no host fallback or setup occurred.
  Evidence and retained initial failures are in the
  [implementation plan](plans/dep04-synced-moves.md).
- **Known gaps:** Completion viewport drift is fixed separately from UX-14:
  strengthened list stability passes 3/3 twice, with 10 px drift on immediate
  and settled completion/uncompletion against the unchanged 54 px limit.
  UX-01 display culture and the M4 step-drag
  blocker are fixed; M4 passes all 9 phase-one checks and restart persistence.
- **Header alignment:** Fixed-category and user-list display title text now use tight line bounds
  (user-list title button stretched to 44 px on 2026-10-20 so descenders are not clipped);
  icon containers were already centered, but full font line metrics placed the
  visible Tasks letters 2 px lower than the glyph. Light/Dark pixel checks pass
  14/14; fixed-category headers within 1 px, unset dots optically lowered by
  an owner-selected 2 px. M8 17/17
  from the fixed-category change; list-icon regression 14/14, Debug/Release builds
  and 307/307 unit tests pass.
  Signed x64 MSIX version `1.0.0.3` now
  includes this fix; ARM64 and earlier test-signed copies predate it.
- **IMP polish (2026-10-20):** IMP-08…21 implemented in individual local commits.
  Debug x64 clean; 392/392 unit tests, zero failed/skipped. WintodoTest import
  20/20, M8 17/17, settings 9/9; IMP-22 fixture polish gate complete.
  Four-list read justified by VM latency fixture: 1434.7 → 455.4 ms; downloads
  remain serial because attachment concurrency is unmeasured. Work/school consent
  and admin URL verify stay owner-only. Dedicated close-during-Saving timing is
  unclaimed. IMP-25 exception-trace privacy and IMP-26 intermittent SQLite test
  initialization are separate open findings. IMP-23/24 remain untouched.
- **Local install package (2026-10-20):** Signed self-contained Native AOT x64
  `publish/msix/Wintodo-1.0.0.5-x64.msix` adds the header title descender fix
  to `1.0.0.4`, which included the import polish. Existing
  identity and signer retained; version raised from `1.0.0.4` for an update.
  Signature and native package inspection pass; 392/392 tests pass. Owner
  installation/runtime check pending; no host installation or automation run.
- **UI execution:** UI gates run in the `WintodoTest` Hyper-V VM via
  `scripts\Invoke-VmGate.ps1` (ADR-013). The earlier sweep's 14 passing runs remain
  recorded. Follow-up: m8 17/17, settings 9/9 twice, list-stability 3/3 twice
  after fixing intermittent viewport drift, undo 7/7, completion motion 7/7
  including reduced motion. Completion uses a same-build VM baseline, not a
  UX-07 regression comparison. VM perf remains unmeasured. Host UI automation stays disabled.
- **UX-02:** Complete: Tasks settings 9/9, composer 3/3, clean Debug/Release
  builds and 259/259 tests. Baseline harness targeting/focus failures corrected;
  existing smart-list/FTS performance checks pass without budget changes.
- **UX-03:** Notifications/Data/About complete: reminder toggle and snooze,
  database location/size, repository and offline licences. M7 preflight and M8 pass.
- **UX-04:** High-contrast navigation dots, search borders and header chrome
  fixed. Expanded M8 passes 17/17 across all four Windows contrast palettes.
- **UX-05:** Sync footer hidden until an account exists; connect, failed-connect,
  restart and disconnect checks pass in M13 (11/11). M8 passes 17/17.
- **UX-06:** Grouping, sort policy and subtitle parts extracted into Core;
  70 extraction cases, 10 reorder cases and 16 SQLite parity cases pass.
  Grouped task drag fixed; M3 10/10 plus restart order, M5 8/8 and M8 17/17.
  Package complete.
- **UX-07:** Stable grouped collections with keyed diffs; exact task selection,
  completion focus and middle-of-list viewport checks pass (3/3). M3/M5/M8 pass;
  FD before/after measurements recorded; no AOT runtime claim.
- **UX-08:** Complete: motion 7/7, stability 3/3, M8 17/17 and 241/241 tests pass.
  Matched completion placement mean/median do not regress; animation-off commands
  skip the hold and Windows settings restoration is verified. Completion hit target
  stays 32 × 32; selected-task moves preserve viewport/focus. M3 remains passing.
- **UX-09:** Complete: Extended selection, bulk actions, atomic writes, one
  delete undo entry and multi-task navigation drag. Multi-select 7/7, M3 10/10
  plus restart, M8 17/17, stability 3/3; Debug/Release builds and 257 tests pass.
- **UX-11:** Complete: My Day and Important accept single/multi-task drops,
  set rather than toggle, and retain original lists. M5 9/9 plus three restart
  checks, M8 17/17 and 259 tests pass; Debug/Release builds are clean.
- **UX-13:** Source split implemented: all 39 Pages/ViewModels C# files are
  below 600 lines (largest 516); 587 declarations verified unchanged, with export
  filename policy and quick-add fallback moved into ShellViewModel. Build/tests,
  M3/M4/M5/M7/M8/M13, multi-select, navigation and notification settings pass.
  Stability passes on repeat. Baseline harness failures corrected separately:
  M6 7/7, list icons 10/10, Tasks settings 9/9 and composer 3/3 now pass.
  Complete: motion 7/7 with strict fresh timing PASS, reduced motion and Windows
  setting restoration verified; corrected harnesses acknowledged under ADR-011.
- **UX-15:** Complete: unset user-list header icons show a 16 px theme-colour
  dot without an idle border; hover and keyboard focus reveal the emoji picker.
  Existing emoji, accessible name/IDs and 44 px target preserved. List-icon
  14/14 and M8 17/17 pass in WintodoTest; Light/Dark, detail/narrow and four
  contrast palettes visually reviewed. DESIGN and ADR-009 amendment approved.
- **Next:** UX-12 skipped by the owner on 2026-10-18; keep My Day's midnight
  reset for To Do parity. The owner authorized committing/pushing UX-14 on
  2026-10-18 with its failed stability gate documented. Sort 13/13, M5 9/9 +
  restart 3/3 and M8 17/17 pass; list stability remains 2/3, including a
  previous-header comparison. The separate viewport repair now passes 3/3 twice,
  including exact completion focus and Space uncompletion, without changing
  the one-row tolerance. Owner selected UX-18 next and skipped
  UX-16/17 for now; ADR-015 is accepted. UX-18 is complete:
  Text/WebLink mapping, share-only startup/window and external SQLite refresh
  build and unit tests pass; real x64 AOT broker gate passes 10/10. Final
  startup/integration regression passes M0 4/4, M7 preflight and x64 AOT M13
  11/11; ARM64 runtime remains unclaimed.
  UX-10 expanded undo gate passes 12/12, M3 + restart and M4 + restart pass;
  M13 passes 11/11 and M8 17/17; UX-10 is complete. M9 remains owner-deferred;
  Store signing and M10 clean-machine gates remain pending.

- **Historical development packages (October):** Viewport repair committed as `23881eb`; Debug/Release
  builds and 307/307 tests rechecked. UX-20 owner-run procedures and M10 acceptance
  are in [the release checklist](guides/release-checklist.md). Fresh unsigned
  x64/ARM64 MSIX and existing-certificate test-signed copies are in `publish/msix`;
  package inspection and SHA-256 hashes are in `inspection.json`. Host signature
  verification stops at the untrusted development certificate; no trust was added.
  The regular VM checkpoint has Developer Mode and certificate trust already,
  so a separate clean-install baseline remains necessary for the Store family.

- **Task-list scrolling:** Untitled active tasks keep the 12 DIP gap below
  the composer when scrolled. The VM spacing check passes. In the fixture with
  an existing Completed section, the separate completion scroll-position check
  failed before and after the fix.

- **Completion viewport repair:** Panel updates keep their scroll offset rather
  than competing with the view's anchor correction. Transition-free updates
  restore immediately; recycled anchors are realized before correction resumes.
  Stability 3/3 twice, M3 10/10 + restart and M8 17/17 pass in WintodoTest;
  all 307 tests pass. The strengthened gate also checks settled completion
  and uncompletion. WinUI code review and returned captures pass.

- **UX-10:** Row completion, including recurring occurrences, now records undo
  after its row update. The five-second snackbar and retained Ctrl+Z history
  pass for ordinary/recurring tasks; detail completion stays quiet. Expanded
  undo 12/12, M3 10/10 + restart, M4 9/9 + restart and M13 11/11 pass in
  WintodoTest on 2026-10-18. Recurring checkbox state refresh corrected;
  field restore retains later title/note edits and restores dates/alarms/history.
  M8 17/17 and contact-sheet visual review pass. M7 automated preflight and
  M0 4/4 pass on follow-up. UX-10 is complete; stability unclaimed.

---

## History

### 2026-12-01 — First CalDAV connection and Cloud trial (M13)

- Reproduced two Windows failures before the fix: discovery published a local
  list with the same display name as a remote one, and switching accounts
  marked a clean task deleted locally. Windows now retains account/calendar
  provenance, confirms local publication, and protects unknown or incompatible
  resources. Android can publish an existing local list or create a first
  calendar without sending other device lists.
- The [extended cross-client test](../mobile/tools/caldav-gate/README.md) passed
  on Radicale 3.9.2, Nextcloud 33.0.11, and the private DAV service backed by
  SQL Server 2022 CU27 and MongoDB 8.0.38. Windows received both original UIDs
  after Android interrupted calendar creation and reopened SQLite. Previously
  established offline, conflict, deletion and restart scenarios passed in the
  same runs. These are library handoffs on disposable servers.
- On the owner's Pixel 10 Pro (Android API 37, Wi-Fi ADB), all nine
  [phone checks](../mobile/tools/pixel-sync/README.md) passed. The phone
  published one selected list to Radicale 3.9.2, kept the other list private,
  retained task and step UIDs and received a peer completion. The native
  callback used a synthetic identity. The runner removed its temporary apps
  and port forwarding; the owner's installed Wintodo data was untouched.
  The final Android source passed 31 Android and 76 shared JVM/SQLite tests,
  including refusal to enumerate a different account's home. Unconfigured
  Debug, unsigned Release and Release vital lint passed. The phone check
  preceded that last managed-identity change; its BYO and callback paths
  were unchanged.
- The self-contained x64 Windows build completed with no warnings or errors.
  All 822 Core, Data, Sync and Import tests passed, none skipped. This covers
  a quick capture racing first sign-in, refusing another Cloud principal or
  home, recovering a missing device password, and keeping an unsupported
  recurring resource intact while an unrelated task continues to sync.
- In `WintodoTest`, all 17 CalDAV UI checks and all five newer-schema checks
  passed. Cancelling the upload kept both private lists off the server;
  confirming shared only the chosen one. Reopening a newer database and
  closing with Escape left its bytes unchanged. The initial attempts exposed
  two harness issues: the test had not scrolled to the device lists, and the
  reopened guest window lacked focus. The final combined run used the real
  controls, separate test databases, and no host desktop automation.
- [Cloud pilot contract](guides/cloud-sync-pilot.md): account registration is
  separate from trial activation, and a second device can reuse access.
  An independently compiled, configured Windows x64 Debug build also passed
  with no warnings. Its packaged registration matched the synthetic input;
  the normal public layout contained no registration. No provider was contacted.
  On a disposable Azure Linux VM, the private service passed its SQL Server
  2022 integration tests. Twelve simultaneous trial activations produced one
  empty Tasks calendar. A paid account's first device received the same initial
  calendar; subsequent connections kept its renamed calendar. SQL restart,
  recovery, isolation and reconnection also passed. Azure confirmed that the
  temporary resource group was deleted. No customer signup was deployed.
  Account fixtures and pilot builds are not evidence of a production identity
  provider, purchase, restore or refund. The Windows Store API exception is
  [proposed](adr/ADR-031-native-windows-cloud-billing.md).

### 2026-11-30 — Progressive Android swipe feedback

Deliberate task swipes produce soft pulses that increase in strength and
frequency with distance from the center. The cadence accounts for the phone's
native pulse duration. Holding still, reaching the end of the visible travel,
cancellation and the return animation do not generate pulses. The ready and
saved cues remain separate; a short, fast My Day flick still gives just the
saved cue. This uses the normal Android vibration permission and honors the
system's touch-feedback settings. Devices with a suitable actuator use
[Android's low-tick drag pattern](https://developer.android.com/develop/ui/views/haptics/custom-haptic-effects#resist).

All 39 Android interaction tests passed on API 36, including slow travel,
reversal, holding still and a fast flick. All 24 Android app unit tests passed;
lint reported zero errors and three existing tool-version notices. The Pixel
10 Pro reported a 12 ms low tick and received the tested APK in place.
In the real app on the emulator, a 60 dp drag below the delete threshold
left the task intact. Android recorded three touch pulses at increasing
scales (0.21, 0.34, 0.43). Repeating it with touch intensity off produced
only requests suppressed by the system.

### 2026-11-30 — Review pending parent deletions after a Windows upgrade

Schema 7 could record an offline parent deletion without recording what to do
with a still-live step. Windows now shows the conflict before sending a
deletion; the dialog explains the choices and defaults to one that preserves
the steps. An edit made while the choice is open invalidates that choice.
Five schema-7 upgrade cases passed, including a server-side deletion and
restoration of the reviewed checklist without an independently deleted step.
The x64 solution built without warnings and all 786 tests passed. The existing
Windows–Android handoff also passed against fresh Radicale 3.9.2 and
Nextcloud 33.0.11 servers; the legacy upgrade cases used synthetic databases.
Windows UI verification remains open. In WintodoTest the packaged launch
returned no process ID during M13 warm-up and again during the schema-9
guard gate with warm-up skipped. Neither verified app behavior; no host UI
automation was used.

### 2026-11-30 — Confirm Android swipe actions after release

A long swipe still signals when it is ready. On release, adding to My Day
or deleting a task now gives Android's distinct confirmation after the
local write succeeds, even if deletion has removed the row. A short My Day
flick gives only the confirmation. Cancellation, failed writes and a task
already in My Day do not confirm; deleting still offers **Undo**.

All 38 Android interaction tests passed on API 36, including assertions that
the stored change was visible before confirmation and that a stale delete
did not confirm. All 99 mobile unit tests passed.

### 2026-11-30 — Android task haptics

Task and checklist capture confirm a successful local save, including keyboard
submission. Completion, stars and My Day use Android's on/off haptics. A
multi-task completion gives one pulse for the batch. Manual reordering gives
one position tick. Each swipe direction signals its threshold once per drag;
an already-added My Day task and an abandoned short drag stay quiet. These use
system touch feedback and require no new permission.

All 37 interaction tests passed on Android API 36, and all 24 Android app
unit tests passed. Tests recorded the feedback type, count and timing, including a
failed write, a background refresh, direction changes and keyboard submission.
Debug APKs built and lint reported zero errors and three existing tool-version
warnings. An in-place wireless ADB update on the Pixel 10 Pro retained the
original installation; its APK hash matched the emulator build.

### 2026-11-30 — Preserve tasks and checklist edits across sync and reconnect

Android defers a parent deletion while a step needs a conflict decision.
Keeping the step can restore its parent under the original UID. Cancelling
or repeating sync does not choose for the user. Reselecting the same
account and calendar recovers tracked tasks without publishing a task or step
discarded with the disconnected list. Interrupted first uploads are
reconciled at the original resource URL before another write. An open title
or note survives a remote change or deletion. The Windows side now journals
the checklist members of a parent deletion; Undo restores only the steps
removed by that action.

Android group rename/removal, reminder validation, date picker week starts,
task row indicators and the Reverse order switch are also repaired.
The [review](plans/2026-11-30-android-app-review.md#repair-results)
and [handoff procedure](../mobile/tools/caldav-gate/README.md) describe the
original failures and the regression cases. Initial provider runs exposed
Radicale reordering properties and Nextcloud reporting a deletion for a
resource that a GET still returned. Final runs on Radicale 3.9.2 and
Nextcloud 33.0.11 passed the same offline, conflict, restore and interrupted
upload cases. The Windows x64 build had no warnings; 781 Windows and 99
mobile unit tests passed. All 32 Android interaction tests passed on API
36 before the final transport changes. Android lint had no errors and
three existing version notices. The final debug APK updated in place on
the Pixel 10 Pro over wireless ADB; the installed and built SHA-256 hashes
matched. Real-device timing under Doze stays open.

### 2026-11-30 — Android app review after the date-picker fix

All 25 existing Android instrumentation tests passed on the dedicated API 36
emulator. Two additional SQLite/simulated-peer cases reproduced failures in
CalDAV checklist conflict recovery and reconnecting a deleted local list.
A separate check of the resolved Material time-input state found that the
reminder editor can accept a previously valid time while showing invalid
minutes. The [review](plans/2026-11-30-android-app-review.md) records reproductions,
daily-use gaps and the outstanding performance checks. No app code changed.

### 2026-11-30 — Separate Android quick-add date actions

When a draft already had a due date, its picker placed **Remove date** and
**Cancel** in the same Material dialog button slot. **Remove date** now sits
beside the picker title. **Cancel** keeps the draft date and **OK** applies
the selection. An undated draft keeps the standard two-button picker.

Two Android emulator tests reproduced the overlapping tap targets on the
previous APK at 1× and 2× font scale. Both passed on the fix, including
tapping all three actions and reopening an undated draft. The debug build,
18 Android unit tests and lint passed; lint retained three tool-version warnings.

### 2026-11-30 — Android Calendar files, Search and Licenses

Calendar files leads with import and export. The file format and limits are
disclosed on demand, and a single available list skips the export chooser.
Search has one focused field, distinct initial and no-match guidance, and a
retry action that retains the query after a storage error. Settings now
opens the [offline license catalog](../mobile/third-party-licenses.md); the
older persistent Undo row was removed in favor of the deletion snackbar.

Headless Android checks covered a checklist hit opening its parent, clearing a
miss, retrying a failed search, and navigating from Settings into a bundled
license and back. The Android document-picker tests verified the selected
list's exported bytes after state recreation and a real import into a new list.
All twelve catalog entries had readable offline notices.
Light/dark, large text and RTL previews were checked. The debug app and test
APK built; 18 Android unit tests passed and lint had no errors (three existing
tool-version notices). The Pixel 10 Pro received an in-place update over
wireless ADB; its installed APK matched the build SHA-256. The CalDAV
transport is unchanged.

### 2026-11-30 — Android CalDAV accounts and Material Settings

The workspace chevron sits beside Wintodo. Settings groups preferences with
their current values; connected accounts, local calendar exchange and the
Material You option are separate actions. Android keeps offline edits and
per-resource ETags, only syncs selected server calendars and offers both
versions for review on conflict. The shared rules use Android HTTPS and an
Android Keystore-backed credential file. A network-constrained periodic job
is scheduled only for a connected account.

The [Radicale 3.9.2 gate](../mobile/tools/caldav-gate/README.md) reproduced
two interoperability bugs missed by the simulated peers: HTTP/1.0 connection
reuse after discovery, and Windows omitting a new completion from a sparsely
populated task. After the corrections the test passed offline capture and
reopen, parent and step identity, Windows completion and a competing edit
requiring an explicit decision. Android UI host checks cover Settings actions,
persistence and expanded workspace navigation; Settings renders cover light,
dark, large text and RTL. Nextcloud, iOS network sync, outbound moves of
connected tasks and real-device background timing remain open.

The x64 Windows solution built warning-free and all 766 tests passed. Mobile
passed 41 shared JVM, 5 Android shared-host and 18 app unit tests. Android
lint had no errors and three existing tool-version notices. Both APKs built.
Headless Android checks also verified that recreation clears the typed
password, accepting a server deletion requires an explicit choice, and
removing the last account cancels only Wintodo’s sync job. The debug app
updated in place over wireless ADB on the Pixel 10 Pro; the installed APK’s
SHA-256 matched the built APK. No personal CalDAV account was used.

### 2026-11-30 — Expand the Android workspace header

On the list chooser, the avatar, Wintodo name, and chevron form one labeled
button. Expand it to open Settings or Calendar files without losing the list
position. Add account explains that CalDAV sync is unavailable on Android.
Search remains a separate action. The new Calendar files destination uses
the same import/export controls as Settings.

The debug app and instrumentation APK built; all eleven app unit tests passed.
Three headless API 35 cases verified navigation, accessibility, Back, and
restoring the exact position of a long chooser. Six [workspace previews](../mobile/docs/android-workspace-menu.png)
passed, including dark, RTL, landscape and 200% text. Lint reported no errors
and three existing tool-version warnings. The Pixel 10 Pro update installed
over wireless ADB and its APK checksum matched the build.

### 2026-11-30 — Place New group at the end of the Android home bar

In both home layouts, New list stays at the start and the folder-plus sits
at the trailing edge. The icon uses the theme's primary color without a
filled background; its labeled 48 dp tap target is unchanged. The debug build
and lint passed (three existing version warnings), both headless group creation
cases passed, and the [chooser preview](../mobile/docs/android-home-and-my-day.png)
was refreshed. The installed Pixel 10 Pro APK checksum matched the build.

### 2026-11-30 — Android keyboard capture, task timestamps and list groups

The [task editor](../mobile/docs/android-task-capture.png) meets the keyboard
edge, focuses the title and accepts the keyboard Done action or the submit
arrow. Successful saves leave the editor open for another task. The row below
the title holds optional scheduling and note actions; a short screen or larger
type can show the calendar as a single accessible button. Capture uses the
current list or the smart view's defaults; moving a task remains in details.

Both home layouts have a folder-plus beside New list. An empty group is
visible immediately and its + creates a list directly inside it.
[Task details](../mobile/docs/android-task-history.png) show the stored creation
time and distinct update or completion times below the note. Imported creation
times are preserved. This uses the existing database fields.

Swiping right commits on release while the checkmark stays visible and the row
springs back. Swiping left deletes immediately; adjacent rows move into place
and Undo remains the only snackbar action. The navigation and capture
transitions also have more time to read and follow the system animation scale.

The debug, release and instrumentation APKs built. All 31 shared JVM, five
shared Android host and eleven Android app unit tests passed; shared iOS
simulator sources and tests compiled. Android lint reported no errors and
three existing tool-version warnings. All 22 Compose previews passed,
including the keyboard dock at 200% font size and in RTL. On headless API 35,
the gesture cases verified the committed action and intermediate positions
64 ms after release, and two capture cases verified consecutive saves, draft
retention and the panel's exact boundary with a supplied keyboard inset.
Two group cases created and revealed an empty group below 18 existing lists
and opened a new list inside it, once in each home layout.
The installed Pixel 10 Pro debug APK matched the local build by SHA-256 over
wireless ADB. Touch and keyboard interactions were exercised off-device.

### 2026-11-30 — Android list surfaces and one-swipe task actions

Task rows have a small gap; notebook lines appear only below the final item
in My Day and personal lists. List colors now supply the page, rows, title,
buttons and snackbar together. My Day uses a warm terracotta palette. The
independent Material You mode keeps the whole device palette and does not
change saved list colors. See the [list comparison](../mobile/docs/android-home-and-my-day.png).

Right swipes accept a shorter drag or a quick flick. An unfinished task that
already belongs to My Day gives feedback without writing the same pin again.
Its source row also shows My Day in the task metadata. A left swipe deletes
the task immediately; **Task deleted · Undo** is the only prompt. Undo
restores the original task and checklist, including from search results.

Four headless API 35 gesture cases passed: a 40 dp flick from the completion
control, manual and due-today membership, RTL, busy and selection handling,
and immediate deletion with Undo as the snackbar's only button.
All eleven Android app unit tests passed, including light/dark palette
contrast and Material You isolation. The debug, release and test APKs built;
lint reported zero errors and three existing toolchain version notices.
Eighteen offscreen previews passed, including the revised task spacing,
light and dark themes, large text and RTL layouts.
The debug update installed on Pixel 10 Pro over wireless ADB; its APK hash
matched the build. Gesture verification used the headless test host.

### 2026-11-30 — Android list colors, connected task rows and swipe actions

Both Android home layouts use the Windows smart-list colors. The list heading,
star and Add button follow the open list's accent. Real lists have the full
12-color picker; **Settings → List accents → Material You** uses the device
palette without rewriting list colors. The [gallery](../mobile/docs/android-home-and-my-day.png)
shows the same personal list under both settings. The v4→v5 mobile upgrade
recovers newly recognized desktop colors from retained calendar headers.

Task groups use filled Material segmented shapes and inset dividers. A right
swipe adds an unfinished task to My Day if it isn't already there; a left
swipe opens a confirmation naming the task. Confirming soft-deletes its
family. A snackbar offers Undo; Settings still restores the latest deletion
after the snackbar expires. Search results use the same rows and actions.

**Gates:** 29 shared JVM, five shared Android host and ten Android app unit
tests passed, including calendar color exchange, upgrading existing lists,
preference persistence and palette contrast. All 272 Windows Core tests passed.
The shared iOS simulator sources and tests compiled; SwiftUI execution needs
macOS. Eighteen offscreen Android previews passed, including RTL, large text,
and a direct comparison of list and wallpaper colors. Three headless API 35
Compose tests drove real touch input in LTR and RTL and inspected SQLite after
Cancel, Delete and Undo. They also verified the accessible actions and that
swipes cannot open or select a task while writes or multi-selection disable
the actions. Debug, release and the instrumentation APK built; lint reported
zero errors and three existing Gradle/AGP version notices. The debug update
installed over wireless ADB on Pixel 10 Pro and matched the built APK by SHA-256.
Gesture feel and spoken TalkBack feedback were not tested on the phone.

### 2026-11-29 — Android list chooser, My Day and themed launcher icon

The default home places the five smart views and Tasks before personal lists.
The Wintodo header opens Settings; **Home screen → Classic** restores the
previous layout. This is a local preference in the existing settings table.
My Day puts the date under its title and Suggestions beside Add. Dividers and
decorative lines distinguish the rows without adding focusable empty items.
The [launcher comparison](../mobile/docs/android-launcher-icon.png) shows the
smaller Glide mark and the transparent fold in the new monochrome layer.

**Gates:** Android debug and release APKs built; lint reported zero errors
and three existing toolchain notices. All 26 shared JVM, five shared Android
host and eight Android app tests passed, including reopening the database
after switching home layouts in both directions. The shared iOS libraries and
simulator tests compiled. Thirteen offscreen Compose previews covered both
home layouts, Settings, empty and populated lists, landscape, RTL, 200% text,
the composer and Undo with the My Day controls. The debug APK contains
distinct color and monochrome icon layers. A physical launcher, live keyboard
and TalkBack were not exercised.

### 2026-11-29 — Remind me and Repeat in Android task details

Reminders can be set without a deadline. Tapping a notification opens its
task; the app checks the current schedule before posting and re-arms the next
reminder after reboot or a clock change. Android uses an inexact alarm, so
delivery can be late. The reminder row offers notification settings when
blocked and a retry if Android cannot schedule the saved reminder.

Repeat offers daily, weekdays, weekly, monthly, yearly and custom intervals.
Completion retains the task UID and checklist, records the occurrence in local
history, and moves the due date and absolute reminder together. The mobile v4
migration preserves existing tasks and revisions. The [calendar fixture](../tests/fixtures/ical/mobile-recurring-reminder.ics)
covers a weekly task with one absolute display alarm, read by Windows and
reproduced after completion by mobile. Neither the alarm nor the repeat
requires a network connection.

**Gates:** Debug and release Android APKs built. Lint reported zero errors
and three existing toolchain version notices. All 25 shared JVM tests, five
shared Android host tests, eight Android app unit tests and two Windows
calendar contract tests passed. An isolated Android 15 Robolectric test using
the real SQLite store exercised alarm replacement, posting the current task
title, the notification tap target, clearing, boot recovery and suppression
after completion. Six offscreen Compose renders covered light, dark and 200%
text. The shared iOS device and simulator code compiled; SwiftUI execution,
physical notification timing, battery saver and TalkBack remain unverified.

### 2026-11-29 — Android task details follow To Do’s reading order

The owning list names the screen; the task headline, completion circle, star
and checklist come first. The title and note edit in place, while My Day and
date changes commit independently. Each write reads untouched fields in the
same SQLite transaction. Move, reorder and confirmed deletion are in the
overflow menu. The [visual comparison](../mobile/docs/android-task-detail.png)
shows the same task before and after, including dark theme.

**Gates:** Debug and release Android builds; lint (zero errors, three existing
toolchain version notices); 15 shared JVM tests, three shared Android host
tests and two Android navigation tests. The SQLite regressions cover independent
edits and replaying a step submission without duplicating it. The shared iOS
device and simulator libraries and simulator test library compiled on Windows;
the SwiftUI app was not run. Five offscreen Compose renders covered empty and
populated details in light and dark, plus 320 dp width at 200% text. Device
keyboard, gestures and TalkBack were not exercised.

### 2026-11-29 — Android Lists, navigation and task capture responsiveness

Lists now puts My Day, the other smart views and personal lists in a single
column, with New list always within reach. Opening a page takes a 180 ms
transition and Back takes 150 ms at the default animation scale (previously
a 700 ms crossfade both ways). A navigation action from a departing screen
can no longer open a duplicate or pop the next screen. Holding a task starts
selection; deselecting the last task returns to browsing with its draft intact.
Only the editor follows the keyboard, and opening it no longer re-filters the
task list. The [host benchmark](PERF.md#android-lists-cost-of-reading-badges-2026-11-29)
records both the cheaper count reads and their added snapshot construction cost.

**Gates:** Android debug and release APKs assembled; lint reported zero errors
and the three existing Gradle/AGP version notices. All 13 shared JVM, three
shared Android host and two navigation tests passed. Android device frame
timings, predictive gesture cancellation and keyboard motion remain unverified.

### 2026-11-29 — Mobile task capture, offline parity and the first calendar-file handoff

Replaced the permanent add strip with a FAB that expands into an editor in the
native Android and iOS screens. Both use official Material Symbols Rounded for
app commands and the Wintodo Glide launcher. Added one-level checklists, family
moves, soft delete/undo, bulk actions, list styling/groups/order, full-text search,
per-list sorting/completed display, My Day Suggestions and a week-start preference.
The [visual](../mobile/docs/android-task-capture.png) is from the Wintodo review guest.

The shared SQLite migrations preserve existing IDs and notes and backfill the
search index. The two native hosts have system file pickers for supported
standalone task calendars. The shared Windows case passed through two mobile
databases. In the Android guest, imported the Tasks.org fixture, renamed its
parent to “Plan the autumn trip” and exported it through Files. Windows Core
read that edit with both UIDs, the child link and the all-day date intact, and
its writer re-emitted the original vendor order.

**Gates:** Android assemble and lint passed (three existing Gradle/AGP version
notices); 13 JVM tests, 3 Android host tests and the Windows Core contract test
passed. Both Apple main KLIBs and the simulator test KLIB compiled; Swift syntax
and Xcode project resource references were checked on Windows. On the dedicated
Android guest the previous installation upgraded in place. Exercised capture
with the keyboard open, close/reopen, rotation, larger text, checklist edit,
search by step, move, delete/undo and system document import/export.
SwiftUI compilation, simulator execution and assistive technology qualification
remain open, as do recurrence, timed reminders, attachments and live CalDAV.
See the updated [parity audit](plans/2026-11-29-mobile-desktop-parity.md).

### 2026-11-29 — Audit mobile dependencies, icon sources and desktop parity

Compared the Android runtime and both Apple Kotlin compile graphs with publisher
metadata, and checked the mobile feature set against the Windows spec and gates.
The [dated audit](plans/2026-11-29-mobile-desktop-parity.md) records the two
build pins outside the latest upstream releases, older transitive libraries,
and the next task/step interoperability case. No dependency or app behavior changed.

### 2026-11-29 — Bring desktop task behavior and Settings to the mobile organizer (ADR-030)

Replaced the session-only board with [shared SQLite storage](adr/ADR-030-mobile-offline-store.md)
and two native UIs for Lists, My Day, Important, Planned, All, Completed,
task details and Settings. Date-only deadlines, manual pins, device-local
dismissal and captures from smart lists follow the Windows rules. The
[reference and stack review](../mobile/reference-and-stack.md) records what
the supplied beta's compiled layout XML showed, why Gradle remains the build
system, and which libraries are actually needed. Added the Klibs MCP endpoint
to the project configs.

- File-backed JVM tests cover restart, stable identity with duplicate titles,
  atomic edits, local-day rollover, local dismissal and refusal to replace a
  newer database. Shared query tests exercise membership and Planned boundaries.
- On the isolated offline API 36 emulator, created two personal lists, added
  tasks, starred one, set its note, pin and due date, and found it in Important,
  Planned and My Day. Enabled dark mode, hid finished tasks, and completed
  it. After force-stop and relaunch, the settings and detail fields survived;
  reopening it from Completed restored it to its original list.
- Android debug build and lint passed (only three Gradle/AGP version advisories).
  The shared Apple device/simulator KLIBs and simulator test sources compile
  on Windows; executing the native SQLite simulator test and building/running
  SwiftUI require macOS/Xcode. No CalDAV, VTODO round-trip or Windows/phone
  handoff is claimed.

### 2026-11-28 — Set up the Android and iOS Tasks preview (ADR-029)

Added an independent Gradle build in `mobile/`. Jetpack Compose uses
Material 3 Expressive and SwiftUI links the same Kotlin task board through
the checked-in Xcode project and scheme. The preview captures, stars,
completes and reopens tasks for the session. The first durable store and
CalDAV handoff remain open.

- Android debug assembly, lint and two shared unit tests passed on Windows.
  Lint reports only newer Gradle and AGP versions beyond the supported
  Kotlin matrix used here.
- The offline API 36 Android emulator passed capture above the software
  keyboard, accessible importance and completion controls, and reopening
  with importance preserved.
- The shared module compiled for iOS device and Apple Silicon simulator.
  The SwiftUI app build and simulator tests still need Xcode on macOS;
  `.github/workflows/mobile-ci.yml` defines both checks.
- Inspected the supplied To Do beta's welcome screen in the emulator and
  used public store screenshots for the signed-in task list. The reference
  APK and captures remain ignored by Git.

### 2026-11-28 — Switch first-party source licence to MPL-2.0 with separate brand policy (ADR-027)

Prepared the switch from the custom source-available licence to the OSI-approved
**Mozilla Public License 2.0 (`MPL-2.0`)** on `dev` to support open-source
growth and credibility alongside a planned paid **Wintodo Cloud Sync** freemium
service:

- Replaced `LICENSE.md` with verbatim official `MPL-2.0` text in `LICENSE` for
  clean GitHub/SPDX detection.
- Added `TRADEMARKS.md` reserving the **Wintodo** name, **Glide** icons/logos,
  Store identity, and promotional visuals (`All Rights Reserved`).
- Replaced all eight unverified list background JPEGs in
  `src/Wintodo.App/Assets/ListBackgrounds/` (`Coast`, `Field`, `Forest`,
  `Graphite`, `Indigo`, `Mist`, `Petals`, `Sunrise`) with verified **CC0 1.0
  Universal** photographs from Wikimedia Commons, normalized to metadata-free
  `2560x1600 (16:10)` JPEGs (JFIF `0xFFE0` only, zero EXIF/IPTC/XMP), and recorded
  exact source links, credits, and SHA-256 hashes in
  `src/Wintodo.App/Assets/ListBackgrounds/PROVENANCE.md`.
- Added `CONTRIBUTING.md` establishing inbound = outbound `MPL-2.0` terms with
  no CLA.
- Opened [GitHub issue #14](https://github.com/Dvaderfun/wintodo/issues/14)
  requesting written `MPL-2.0` relicensing confirmation from `@ramarahul`
  (`Chintalapati Venkata Rama Rahul`, commits `6a67c4a`, `bfe05eb`, `9fb7711`,
  `a301e1c` via #8 and #11).
- Recorded `ADR-027` superseding the source-licence selections in `ADR-019` §3
  and the source licence / unverified background retention in `ADR-023`
  (preserving Univera LLC Store publishing and brand reservation), and updated
  `README.md`, `PLAN.md`, `docs/README.md`, `docs/adr/README.md`,
  `docs/guides/packaging.md`, `docs/guides/release-checklist.md`, and
  `docs/plans/wintodo-source-available-license-draft.md`.

**Open gate before merging to `main` / public announcement:** record written
consent from `@ramarahul` on [#14](https://github.com/Dvaderfun/wintodo/issues/14).

### 2026-11-26 — Separate Close from the task title in the detail pane (M4)

Close now sits alone at the top right in both the loading preview and the editor.
The completion circle, title and importance star share the row below. Hovering
over the × says “Close task details”; the trash button stays in the footer.

The x64 Debug build had no warnings; all 763 unit tests passed without skips.
The WintodoTest detail gate measured Close above all three task controls and
reopened the same task by its original ID. The screenshot and WinUI review
confirmed the separation. All ten first-phase checks passed on both runs.
The full M4 gate remains pending: the first restart verified the saved task
but could not send Escape to a background window. The restart check now
focuses Close before sending Escape and verifies dismissal before recording a
pass. The rerun timed out waiting for the app to exit before it reached that
check; the note typed immediately before closing was present in the test
database. Logs: `run-m4-gate-20261126-204907.log` and
`run-m4-gate-20261126-205614.log`.

### 2026-11-26 — Fix the DEV Mica theme-switch crash and completed-row colors (M8)

Signed .273 reproduced the reported crash on the first switch to Dark after a
restart with a saved Light preference on dark Windows. Event 1000 and the
installed WinUI module offset matched the host's `0xC000027B` fail-fast. A
full guest dump from the synthetic fixture identified `E_INVALIDARG` for the
null `target` argument in the projected base implementation of
`OnDefaultSystemBackdropConfigurationChanged`. WinUI had already updated the
configuration given to the private Mica controller. The preview now handles
that notification without calling the base method; the startup ordering and
the Store backdrop are unchanged.

The same fixture captured a dark-theme cyan fill (`#99EBFF`) behind a light
checkmark before the first switch. The shell now retains a brush per theme
and updates its color when the list changes, so realized rows and their checks
resolve against the same window theme. Debug x64 built without warnings;
all 763 unit tests passed.

On the self-contained Debug build, the same saved-Light restart and first
switch to Dark passed, followed by repeated changes from Completed and a
rapid keyboard sequence. In the guest, the Light row fill was `#003E92` on
both launch and return to Light; the measured checkmark contrast was 6.70:1
in Light and 5.02:1 in Dark. All five sampled Completed headers had green
icons. Evidence: `category-colors/1a9d3f62b9fd4c468f4fc0949a482b63`.

The signed x64 Native AOT installer **1.0.1.275** (`a52353ed`) passed the
signature, package and privacy checks. A clean WintodoTest guest verified the
installed files against the MSIX, then passed the same 1,000-task restart,
eight theme switches and rapid keyboard changes that follow the restart.
Cold and switched Light rows both measured 6.70:1 check contrast, up from
1.26:1 on .273. Dark rows measured 5.02:1. The six smart/default icons and
custom list dot matched both sidebar palettes, all five sampled Completed
headers were green, and the custom list's header dot was orange after
leaving Completed. See `tests/ui/artifacts/category-colors/bb51fc5ec3f8431ba98d950c9c5f6583`;
the signed .273 reproduction is `category-colors/d02fb70f3ede4382aee522250b5c7fd9`.

The self-contained Debug M8 accessibility gate passed 17/17
(`m8/run-20261126-165800`). The selected and unselected sidebar icons were
legible in all four Windows contrast themes; the guest palette was restored.

The signed startup capture `startup-placement/35504fb06a8a403e92c5df151541d579`
showed a dark logo and dark list from a saved Dark preference on light Windows.
That launch and its sampled handoff passed, but the full run failed: the HWND
observer missed the hidden-to-visible boundary in the separate interrupted-import
run. Recovery finished and its task appeared; no crash was observed.
The unchanged repeat (`startup-placement/a2376393023e432fb5d25217d70cb5b9`)
again passed normal, maximized and saved-Dark launches, but missed the same
boundary in recovery. Neither full startup run nor its overall pixel checker
is counted as passed.

### 2026-11-26 — Update list icons with navigation and the window theme (M8)

The header now changes its glyph and tint before reading tasks. Fixed-category
icons follow the window's Light/Dark palette, including when Windows uses the
opposite theme. In High Contrast the sidebar inherits the navigation item's
selection and hover foregrounds. User-list dots and header accents refresh in
place. The signed .270 crash dump identified an unhandled `E_INVALIDARG` during
`ActualThemeChanged`; that callback no longer tears down the navigation items.

Added a VM regression that cycles the theme eight times, checks the six category
icons and a custom list dot against the palette, then samples All → Completed
with 1,000 completed tasks. On signed .270 with the app set to Dark, the My
Day screenshot contained the exact Light yellow (`#716000`) and no pixels
matching its Dark counterpart (`#E8D56A`): `category-colors/3d2fffa01520444f85e0bbfef120a331`.
The x64 solution build had zero warnings and all 763 unit tests passed.
The self-contained Debug build passed all eight guest switches and all 14
palette checks. All five sampled Completed frames were green
(`category-colors/aca7832e9b444c8299c5ea755205200b`).

The signed x64 Native AOT DEV installer **1.0.1.273** (`38d554bc`) passed
signature, structure and privacy checks. A fresh WintodoTest guest verified its
installed executable and compiled XAML against the MSIX. The same eight
switches and 14 palette checks passed there. The first sampled Completed
header was green (48 ms between samples); all five Completed samples were
green. Screenshots and results: `tests/ui/artifacts/category-colors/8da1434db9ba46a297b5669875a3dfaa`.
The existing M8 accessibility gate also passed 17/17 on Debug; its sidebar
captures show readable selected and unselected glyphs in Aquatic, Desert, Dusk
and Night sky (`tests/ui/artifacts/m8/run-20261126-155623`).

### 2026-11-25 — Measure the resource cost of the signed fast-wheel correction (M8)

Compared .265 and .270 on fresh WintodoTest restores with 1,000 tasks and no
screen recording. Three fast-wheel gestures per build all reached task 989;
median process CPU time rose from 2.359 s to 3.078 s. The ordinary-wheel ranges
overlapped and neither build registered CPU time in the 10 s foreground idle
samples. [CPU ranges, memory counters and raw run IDs](PERF.md#cpu-and-memory-cost-of-the-fast-wheel-correction-signed-dev-265-and-270).

### 2026-11-25 — Verify the fast-wheel correction in signed DEV 1.0.1.270 (M8)

The x64 solution build passed with zero warnings, and all 763 unit tests passed
with no skips. The signed x64 Native AOT DEV package from `650849df` passed
signature, structure and privacy checks (336 payload files). Installer SHA-256:
`9865397bb3081090d5914fd26d902ed7fa52beae66659528713947b3607fb372`.

WintodoTest ran the installed build against 1,000 numbered tasks. The independent
fast-wheel title capture, ordinary-wheel video and short-distance reversal checks
passed. The first full fast-wheel video had no missing titles but a 304 ms capture
gap; it did not meet the 100 ms coverage requirement. On a fresh VM restore,
the repeat video passed with no missing rows in 110 samples through settling
and a 96 ms maximum gap. The tracked short-distance test also passed. F2 focused the right task,
Escape discarded its draft, and both Enter and leaving the editor saved it. See
the [measurements and recordings](PERF.md#signed-dev-task-list-visibility-during-fast-wheel-scrolling-2026-11-25).

### 2026-11-25 — Prepare the visible cards before presenting a large wheel move (M8)

WintodoTest reproduced the blank cards on the signed .265 package. Increasing
the virtualizing panel's cache, disabling scroll inertia, and using a flat
collection with native wheel input all still lost rows in the 1,000-task test.
The wheel reaches the inner scroll viewer's template root even when the pointer
is between realized cards. The list now accumulates large vertical detents on
that surface, moves the native viewer without animation, and lets WinUI lay out
the new rows before presenting the frame. Each ordinary standalone step, the
scrollbar, nested scroll areas and touch still use their native input paths.
The grouping, task row and virtualizing panel are unchanged.

The matched Debug experiment passed: first fully visible task 1 → 989, zero
sampled missing rows and a maximum sample gap of 64 ms
(`tests/ui/artifacts/rapid-scroll/b2ea9d90f2354982804de8b209e33a19`).

### 2026-11-25 — Reproduce fast wheel blanking on the installed DEV packages (M8)

After repairing VM sign-in, the signed, self-contained x64 DEV packages ran
without installing another runtime. With 1,000 tasks and ordinary wheel pulses,
no sampled frame on .263 or .265 lacked a row, but both recordings exceeded
the 100 ms sampling-gap limit. At eight notches per pulse both versions lost the
cards during motion. On .265 the scrollbar remained visible across five blank
samples spanning 157 ms (maximum sampling gap 60 ms). F2/Escape, Enter and
focus-loss saves by task UID passed on .265. Disabling scrolling placeholders
and deferring the editor did not by themselves fix the fast-wheel case.
See [measurements and capture locations](PERF.md#signed-dev-task-list-visibility-during-fast-wheel-scrolling-2026-11-25).

The self-contained x64 Debug layout also passed the detail/row edit gate in
`tests/ui/artifacts/detail-row-edits/run-20261125-202334`: F2 edits, flag and
My Day survived saving Tomorrow from the open detail pane. The ordinary guest
Debug framework is still absent; supply the self-contained layout with
`-AppOutput` and skip the VM runner's warmup. A first cold launch exceeded the
old ten-second shell wait; the gate now waits for the actual page for up to two minutes.

### 2026-11-25 — Prepare task titles during fast scrolling (M8)

The custom task card has no placeholder visual. With scrolling placeholders
enabled, [WinUI 2.7 defers assigning container content](https://github.com/microsoft/microsoft-ui-xaml/blob/1b5b1a0ccc05ce5c8b5931dc303666975b57f498/src/dxaml/xcp/dxaml/lib/ListViewBase_Partial_ContainerPhase.cpp#L186-L211).
`TasksList` now asks for the actual content as each container is prepared;
virtualization, reuse and cache size are unchanged. `TaskRow` creates its
title editor on demand and checks that deferred focus still belongs to the
same edit when a row is reused. A lost-focus event from a discarded editor
cannot commit a later draft.

The rapid-scroll gate records the title column of 1,000 numbered tasks
during wheel bursts; the inline-edit gate also covers keyboard focus,
cancel/reopen, Enter and moving focus to the composer.

The x64 Debug solution built with zero warnings or errors, all 763 tests
passed (none skipped), and the x64 Native AOT publish succeeded. WinUI review
checked deferred binding, recycled editor focus, and the existing row commands
and automation IDs; no open findings. The VM runner restored `WintodoTest`
but PowerShell Direct did not open a session in 300 s. Neither the original
versus updated scroll recording nor the inline-edit gate ran. Visual and
scroll smoothness results remain pending.

Signed DEV `1.0.1.265` (`be50c6e7`) passed signature, structure and privacy
checks. Both compiled controls (`TaskListView.xbf` and `TaskRow.xbf`) match
the package resource index byte for byte and differ from `.263`. The package
retains the DEV identity and signer for an in-place update. Installer:
`artifacts/dev-preview/1.0.1.265-be50c6e7/Wintodo-DEV-1.0.1.265-x64.msix`.

**VM follow-up:** The guest sign-in screen confirmed the `tester` password had
expired. After rotation, cold boot signed in automatically and a restore of
the new `clean` checkpoint accepted the normal saved credential with an
unlocked desktop. The retry copied the payload and ran the gate scripts in
the guest. Both ordinary Debug scroll launches and the inline-edit launch
stopped at package registration: the guest lacks a compatible x64/neutral
`Microsoft.WindowsAppRuntime.2` version `2.7.0.0` or later (`0x80073CF3`).
No visual result was obtained. This was the framework-dependent Debug layout;
the signed self-contained DEV installer was not exercised in this attempt.

### 2026-11-25 — Move the task scrollbar outside the cards (M8)

WinUI overlays its vertical scrollbar on the list. A saved task-list capture
had the card and the viewport ending at the same pixel, leaving the scrollbar
on the card beside the star. The list now uses the pane's existing 24-DIP
right inset for its scrollbar. Cards, group headers and the composer keep
their width and alignment whether the scrollbar is hidden or expanded.
Suggestions starts after that space when open; the detail sizer stays separate.

The x64 Debug solution built with zero warnings or errors; all 763 unit tests
passed with no skips. WinUI source review found no issues. The layout gate
now measures the gutter, expanded scrollbar and card alignment both at 960 DIPs
and with detail open at 1180 DIPs. It did not run: PowerShell Direct rejected
the saved guest credential and the VM runner timed out before deployment.
Live visual verification remains pending.

Signed private DEV `1.0.1.263` (`4ee6f533`) passed signature, structure and
privacy checks. The resource index contains the rebuilt task list and shell
XAML. Installer: `artifacts/dev-preview/1.0.1.263-4ee6f533/`.

### 2026-11-25 — Hide view-wide keyboard shortcuts on hover (M8)

Hovering over a task could show `Ctrl+N`, the first shortcut on the task list.
The shell, task list and import wizard now hide WinUI's automatic shortcut
tooltips. The shortcuts still run, and icon buttons keep their descriptive tips.
The composer gate checks row and button hover, the Task options tooltip, and
that `Ctrl+N` moves keyboard focus from a task to the composer.

The x64 Debug solution built with zero warnings or errors. All 763 unit tests
passed with no skips. WinUI source review found no issues. The composer gate
did not run: PowerShell Direct could not connect to WintodoTest within 300 s.
Live hover and keyboard verification on this build remain pending.

Private DEV `1.0.1.261` (`f84cd54c`) passed signature, structure and privacy
checks. Its resource index contains the three rebuilt XAML files byte for byte;
the previous .258 package does not contain these versions. The installer is in
`artifacts/dev-preview/1.0.1.261-f84cd54c/`.

### 2026-11-25 — Preserve row edits when saving from the open detail pane (M8)

The Settings/SDK validation exposed a data-loss bug in the detail editor.
It now changes only the fields the user edited, in a transaction against the
latest row. It publishes the committed result to the task list. Debounced
title, note and repeat edits share a write without taking ownership of
unmodified fields. Applying Tomorrow, clearing and undoing a date, setting a
reminder, or removing an attachment no longer rewrites unrelated fields or
collections. No schema change.

The x64 Debug solution built with warnings as errors (zero warnings/errors).
All 763 unit cases passed with zero skips, including seven new SQLite tests.
The focused UI gate checks the same task UID in SQLite before and after the
Tomorrow action. The first attempt to rerun the Settings and CalDAV harness
checks stopped before deployment because PowerShell Direct did not become
available within five minutes.

The reviewed x64 Debug build then passed the focused regression in WintodoTest:
the same SQLite row kept its new title, priority 1 and My Day date after
Tomorrow set its due date. Settings passed 13/13, including the reminder
picker, headings, save-failure recovery and scroll viewport. Design and
accessibility passed 17/17. Evidence under `tests/ui/artifacts/`:
`detail-row-edits/run-20261125-021959`, `m8/run-20261125-022013` and
`settings/run-20261125-022213`.

The same guest passed 13/14 CalDAV checks, including all sync operations and
the 1160-DIP layout. At 640 DIPs, the screenshot showed the buttons stacked
and aligned, but only the first 26 pixels of Disconnect were above the window
edge. The test had stopped scrolling at the first visible slice. It now waits
for both full button heights and saves the actual rectangles at each scroll
position. Original capture: `tests/ui/artifacts/m13/run-20261125-022327/`.
The M13-only rerun with this correction stopped before deployment: PowerShell
Direct did not connect within 300 seconds. The full-button check at 640 DIPs
remains unverified; no host automation was used.

Signed private x64 DEV `1.0.1.258` uses the same identity and signer as .257.
Its signature was valid and all 336 package entries passed structure and privacy
inspection. Package SHA-256:
`b4a2dae170c84f3442b34e9eda5ffc17986895ed50e28f3116896f6aed83a587`.
The installer and checks are under `artifacts/dev-preview/1.0.1.258-1f56f770/`.

### 2026-11-25 — Settings scroll viewport (M8)

In the saved Settings capture a card cut off 48 DIPs above the bottom of the
window, even in the middle of the list. That space was padding on the
`ScrollViewer` itself. Settings now uses the full viewport; a 12-DIP inset
inside the scrolling content follows only the last card. The existing right
gutter is unchanged. The unsigned package hashes in the earlier SDK entry
predate this viewport correction. The corrected self-contained x64 Debug
solution built without warnings or errors; all 756 unit tests passed with
no skips. Source review found no issue with the viewport change.

The corrected guest build rendered cards through the final content row in
both the defaults and appearance-error captures (0 DIPs of fixed blank space,
previously 48). At the physical end of the list it left exactly 12 DIPs below
the last About card. The same run passed the corrected heading and
appearance-save/recovery checks. Its full Settings suite was 6/13: a stale
composer element prevented fixture tasks from being created and the viewport
test rejected a pane capture whose dimensions differed from the UIA bounds.
The measurements above are from the returned pixels, independently of that
test. Evidence: `tests/ui/artifacts/settings/run-20261125-015934/`.
The same-scale comparison is at
`artifacts/settings-sdk27/settings-bottom-spacing-before-after.png`.

A follow-up guest run passed the automated viewport check and all the new
Settings behavior checks. Settings was 12/13: the reminder case looked for
its task before the row appeared in the UI tree. M13 was 12/14; its two new
width checks exited from WinApp before evaluating geometry. M8 was 13/17.
All four M8 failures depended on finding a task by its new title. Replaying
the guest database's SQLite WAL showed that commit 18 saved the star and
commit 20 saved the renamed title. Commit 21 (Tomorrow in the still-open detail
pane) restored both the original title and the old priority. The detail editor
had written a stale task snapshot over the current row. Results:
`tests/ui/artifacts/settings/run-20261125-020449/`,
`tests/ui/artifacts/m13/run-20261125-020619/` and
`tests/ui/artifacts/m8/run-20261125-020645/`.

Signed private x64 DEV `1.0.1.257` (`71bf90e0`) has the same identity and
signer as .255 and a valid signature. Its 336 package entries passed structure
and privacy checks with zero findings. The packaged Settings XBF matches the
compiled viewport fix, and the changed Settings strings were read from the
actual PRI. Package SHA-256:
`1e49762b559e9ac76e0847b5664d7a77e6b7e0b9a0bae784c7a0b8484153bc03`.
The installer and verification are under `artifacts/dev-preview/1.0.1.257-71bf90e0/`.

### 2026-11-25 — Settings accessibility, save feedback and Windows App SDK 2.7.0

Settings exposes its page and section headings through Windows UI Automation.
Appearance changes apply immediately; if a write fails, an inline message
explains that it may revert on restart. A successful resave clears the message
when no preferences remain unsaved. Connected CalDAV account details wrap,
and the two actions stack when the Settings column is narrow.

The four app locks, supplier notices and Settings licence list now use Windows
App SDK 2.7.0. The [package scanner](guides/packaging.md#release-artifact-privacy-dep-14)
recognizes the exact generic vendor-account marker in 32 reviewed upstream DLLs
across the two architectures. The x64 Debug and Release builds passed with zero
warnings and errors; the four unit suites passed 756/756 with no skips, and
all 245 Python regressions passed. The [fresh unsigned x64 and ARM64 MSIX](plans/2026-11-21-dependency-servicing.md#november-25-development-upgrade)
passed structure and privacy checks, both resolved graphs had zero advisories,
and the packaged English Settings strings and supplier notices matched source.

The first WintodoTest run on the self-contained 2.7.0 Debug layout passed the
ten existing Settings cases. The two new tests failed in the harness: Windows
PowerShell returned the managed heading `Level1` rather than the raw UIA ID,
and a picker popup retained keyboard focus after the injected write failed.
The capture shows the localized Appearance warning. The tests now check the
managed heading levels and exercise both failure and recovery through a
switch on the same appearance-save path. Two subsequent clean-checkpoint
attempts timed out before any gate started; a separate PowerShell Direct
probe rejected the saved guest credential. The corrected heading/save tests,
the CalDAV 640/1160-DIP layout assertions and the full M8 accessibility run
remain pending. No host UI fallback or guest-account change was made. Initial
results and capture: `tests/ui/artifacts/settings/run-20261125-013620/`.

### 2026-11-25 — Fade the startup logo into the ready list (M9)

DEV .253 removed the whole logo surface in the same UI turn that exposed
the list. DEV .255 fades it over the ready, interactive shell for 240 ms.
The normal path does not await the animation. Turning off Windows animation
effects skips it; minimizing or closing stops an active fade. The newer-schema
warning continues to open directly. No new timer or fixed logo hold.

The x64 build passed with zero warnings or errors and all 756 unit tests passed.
The signed Native AOT preview passed the structure, signature and privacy checks.
In WintodoTest the newer-schema gate passed 5/5, and the signed startup gate
passed placement, New Task, theme and recovery checks. A paired screen recording
showed both partially faded artwork and emerging task controls with animations
on, and a direct cut with animations off. A first run missed a window observer
sample on a maximized launch; the unmodified repeat passed. See the
[pixel measurements and recording IDs](PERF.md#2026-11-25--what-the-installed-app-actually-paints-during-launch).

### 2026-11-25 — Branded startup verified on the signed DEV installer (M9/M13)

Recordings on .249 and .251 exposed a plain native window before the first
XAML frame. The preview decodes the package artwork while SQLite opens,
applies the saved bounds and theme, and exposes the committed frame while
recovery and list initialization proceed. A ready shell can still open when
Windows suppresses frame notifications. A separate .252 recording caught a
bright flash between a dark logo and dark controls; .253 configures Mica with
the saved app theme before attaching it. No splash timer or fixed delay.

The final x64 solution and non-preview Release app built with no warnings;
all 756 unit tests passed. The signed x64 Native AOT package passed signature,
structure and privacy checks. WintodoTest passed the installed placement and
activation gate: Welcome, normal and maximized restores, New Task focus and
entry, and explicit theme persistence. The desktop pixel check passed for
the dark handoff and for a real 16,384-file interrupted-import recovery. The
guest confirmed and restored the actual Desert High Contrast palette. The
newer-schema gate passed 5/5, including the warning and read-only close
(`run-schema-guard-gate-20261124-230730.log`). The Debug CalDAV gate passed
12/12, including account and minimize transitions (`run-m13-gate-20261124-230248.log`).
See [the timings and capture IDs](PERF.md#2026-11-25--what-the-installed-app-actually-paints-during-launch).
The Store release and deferred M9 budgets are unchanged.

### 2026-11-25 — Restored window placement and account-aware sync (M9/M13)

Startup opens SQLite alongside XAML construction, reads window placement
and theme in one snapshot, and applies them before first show. Normal bounds
and maximized state are now saved together before the window is destroyed.
The selected list loads from local data while the app initializes sync;
an interrupted import still finishes recovery before the user can change data.
Packaged jump-list commands read the desktop command line.

A disconnected app no longer creates the 15-minute sync timer. Connecting
creates it; disconnecting releases it. A connected app can sync while
minimized. The separate midnight display timer stops on minimize and checks
the date on restore, even if Windows does not give the window keyboard focus.

The final x64 solution build had zero warnings and errors; all 756 tests
passed with no skips. On the same source the VM passed the newer-schema
guard 5/5, navigation startup 4/4, and CalDAV 12/12, including actual
timer transitions. The full My Day gate passed, including midnight refresh
on both foreground and unfocused restore (`my-day-retained-20261124-222454.log`).
Earlier test attempts incorrectly required physical input after a background
restore or a separator before a lone My Day indicator; the final test checks
that row directly and keeps the unfocused scenario separate from editing.
Signed DEV **1.0.1.249** passed signature, structure
and privacy checks (335 files). The [signed placement measurements](PERF.md#2026-11-25--first-visible-placement-and-task-row-after-the-startup-fix)
show normal and maximized first-show geometry and correct Restore Down;
time to the first observable row varied across VM runs. The final installed
package also restored Completed on normal launch, selected Tasks and focused
the composer on New Task, committed a task through UI Automation and retained
the saved Dark theme (`run-startup-targets-gate-20261124-222622.log`). The
test verifies in-app focus; the scheduled VM runner does not establish physical
keyboard handoff from the taskbar. The Store package
and deferred M9 matrix are unchanged.

### 2026-11-24 — Startup placement and minimized work investigation

On signed DEV `.245`, the main window showed its default size before the
saved normal bounds and task row. The saved-normal observation passed; three
seeded maximized launches and a separate 35-second observation failed to
maximize. In the signed Native AOT executable the restore path has no call
to maximize and the close path saves `false`. A disconnected, minimized
30-second sample recorded no measurable process CPU or I/O. See the
[VM measurements](PERF.md#2026-11-24--startup-and-minimized-idle-on-signed-dev)
and [proposed fixes](plans/2026-11-24-startup-and-minimized-work.md).
Diagnostic only; no app or release change. The full M9 matrix remains deferred.

### 2026-11-24 — Task details preview (DEV 1.0.1.245)

The pane now acknowledges a clean selection from the row, then enables the
editor only for the selected task. A failed outgoing save keeps its draft;
a failed incoming read offers Retry. Each task keeps its own unsubmitted
step while the app is open. The note expands while writing and the divider
defers photo decoding until resizing settles. The wide-pane setting now uses
the same upper limit during restore as during a drag.

The x64 build passed with zero warnings and all 752 unit tests passed. The
M4 and My Day gates passed in WintodoTest, including failed-save recovery and
retrying an incoming task read without showing another task's content. The
signed x64 Native AOT DEV MSIX at `486482f5` passed package structure and
privacy checks. See the [owner's test checklist](guides/task-details-preview.md).

The signed `.241` → `.245` VM update retained the task, note and onboarding
state and passed the recurrence and High Contrast checks. Separate step drafts,
step submission, due/reminder shortcuts and the pinned footer passed. The
focused note grew from 88 to 490 DIPs. Individually paced arrow presses widened
the pane to 759 DIPs between controls; after a full restart at the same window
size, that distance returned within 3 DIPs. An earlier single burst of keys
only reached 367 DIPs and could not exercise the old 720-DIP restore limit.
The [signed build comparison](PERF.md#2026-11-24--task-detail-candidate-versus-signed-dev-baseline)
found faster reopens and slower switches immediately after editing a note.
The wide mouse-drag checks passed with and without a background photo. In
narrow overlay mode the probes did not establish usable drag travel: no
movement at 960/880 DIPs and a guest focus refusal at 1,080. That interaction
remains open for hands-on testing.

### 2026-11-24 — Task detail responsiveness investigation

The [signed DEV .241 VM diagnostic](PERF.md#2026-11-24--task-detail-opening-and-resizing-on-signed-dev)
separates opening from switching, verifies note ownership, and reproduces an
unsubmitted step draft carrying to the next task. The first physical-click
attempt yielded no timing samples; the reported measurements use native row
selection. [Proposed changes and validation](plans/2026-11-24-task-detail-responsiveness.md)
are for review. No app code, design decision or release changed.

### 2026-11-24 — Final Suggestions review (UX-19)

Completing a suggestion can commit even if the detail read that follows fails.
The sidebar now reports the saved change in that case; retry guidance is
reserved for a failed write. Explicit dismissal restores focus to the lightbulb,
while opening a task from the main list leaves focus on that task.

The x64 build passed with zero warnings. A unit run during compilation passed
748/749: the My Day query took 5.036 ms against its 5 ms budget. After the
build finished, all 749 passed and the same query measured 3.078 ms.
[Hosted CI](https://github.com/Dvaderfun/wintodo/actions/runs/45477805694)
also passed all 749 tests. The VM layout gate confirmed that explicit
dismissal and opening a task give focus to the appropriate control. My Day's
first VM run lost an automation peer in the existing row-completion check.
The unchanged gate passed from a clean checkpoint, including confirmation of
a saved recurring completion after a failed read and Undo restoring the prior
date and history. The x64 DEV .241 MSIX passed signature, structure and payload
privacy checks. See [PR #13](https://github.com/Dvaderfun/wintodo/pull/13)
for the signed installer update check.

### 2026-11-24 — My Day date spacing (UX-19)

In DEV .236 the date line box ended immediately against the Add a task border.
The My Day subtitle now reserves the 16 DIPs specified for the header; its margin
collapses with the subtitle on other lists. The x64 build passed with zero warnings.
All 749 unit tests passed. WintodoTest measured 16 DIPs from the date line box
to the rendered border with Suggestions open and closed at both 640 and 960
DIPs; the same measurement on .236 was zero. The existing narrow-date, empty
state, scrolling and Add-button checks also passed. Updating the signed DEV
installer from .236 to .238 in WintodoTest preserved the test task's UID and note.

### 2026-11-24 — UX-19 owner review corrections

The My Day header gives the full date its own row and reserves gaps only for
visible controls. The empty prompt can grow around its existing 40% anchor.
The Suggestions viewport reaches the bottom edge and leaves a separate gutter
for its scrollbar. Add and Complete now carry the displayed occurrence into the
transaction. Completed syncs and source-list deletion refresh the open sidebar;
switching from detail keeps an unsaved draft visible if its write fails.
The x64 build passed without warnings; all 749 unit tests passed. See the
[functional and visual walkthrough](guides/my-day-suggestions-preview.md).

WintodoTest's My Day gate rejected an outdated recurring row, advanced the
fresh occurrence exactly once and retained a failed note draft for retry.
The CalDAV gate passed 12/12, including task addition and completion on a
second client while Suggestions stayed open. All eight signed upgrade checks
passed from DEV .235 to .236, including preservation of task identity and notes.
The 640-DIP visual gate measured the same date pixels as at 960 DIPs, both
empty-state lines fully visible, an 8-DIP Sort/menu gap outside My Day, and
no gap under the viewport. The expanded scrollbar cleared the Add hitbox by
10 DIPs; a click on its right edge added the intended task. The freshly
installed .236 also passed Add/Complete and keyboard focus in Desert contrast.

### 2026-11-24 — My Day suggestion sections

- Renamed the overdue and future headings to Earlier and Later. Added Recently
  added for eligible tasks created today or up to three local calendar days ago.
- The x64 build passed with zero warnings and all 746 tests passed. The My Day
  UI gate could not start because the Hyper-V `Get-VMCheckpoint` cmdlet was unavailable.

### 2026-11-24 — UX-19 Suggestions sidebar

- Moved Suggestions into a right-hand sidebar with a close button and Escape
  support. Opening task details replaces the sidebar.
- Aligned the sidebar to the top and right edges of the My Day surface and
  kept the header actions beside the sidebar.
- Shared My Day's theme background and used empty completion circles with the
  selected list accent.
- Colored overdue dates in Suggestions with the same critical brush as task rows.
- Made the My Day header lightbulb icon-only, with a tooltip and accessible name.
- Included other unfinished tasks without a due date in a No Due Date section.
- Kept task-list shortcuts from acting on a selection while focus is in the
  sidebar and discarded pending actions when their sidebar session closes.
- The x64 warnings-as-errors build and all 745 unit tests passed. The updated
  My Day UI gate could not start because `Get-VMCheckpoint` was unavailable.

### 2026-11-23 — UX-19 My Day Suggestions

- Added the native lightbulb and labeled header trigger, ordered sections,
  and one-click add and complete actions.
- Added tests for local-date ordering, carry-over, excluded tasks, and stale
  suggestion writes. All 745 x64 tests passed.
- Extended the My Day UI gate with suggestion ordering, add, complete, and
  source-list verification. The VM gate could not start because the host
  session lacks the Hyper-V PowerShell module (`Get-VMCheckpoint`).

One entry per milestone or change. Append, never rewrite history.

Template:

```
## M<n> — <name>          <YYYY-MM-DD>

**Gate:** PASS / FAIL (which criteria)

**Shipped**
- ...

**Deviations from PLAN.md**
- <what> — <why> — <ADR if the deviation is permanent>

**Known issues carried forward**
- ...
```

---


## M0 — Setup and scaffold          2026-07-30

**Gate:** PASS — `BuildAndRun.ps1` built and launched the packaged x64 app
without an app exception; the M0 UI smoke suite passed 4/4; and
`dotnet build Wintodo.sln -p:Platform=x64 -warnaserror` completed with zero
warnings and zero errors across all five projects.

**Shipped**
- Initialized CodeGraph and Git with the `main` branch.
- Installed and enabled `winui@microsoft-winui` 0.3.0.
- Verified .NET SDK 10.0.302, WinApp CLI 0.5.0, current WinUI templates, and
  Developer Mode.
- Scaffolded the packaged WinUI app, Core and Data libraries, and both xUnit
  test projects with the required one-way project references.
- Added central SDK, package, analyzer, architecture, formatting, and ignore
  configuration.
- Added localized app identity resources and an empty, rule-compliant template
  window.
- Added the attached build/run workflow and repeatable M0 UI smoke test.
- Completed the WinUI code review with no actionable findings.

**Deviations from PLAN.md**
- `BuildAndRun.ps1` searches parent directories for an existing
  `Directory.Build.props` — the bundled script otherwise created a temporary
  project-level props file that shadowed the repository-wide target framework.

**Known issues carried forward**
- None.

## M1 — Domain model and SQLite store          2026-07-30

**Gate:** PASS — 41/41 tests passed; merged line coverage is 81.64% for
`Wintodo.Core` and 96.82% for `Wintodo.Data`; every 10,000-task smart-list
query completed in 0.961 ms or less against a 5 ms budget; migration
initialization and reopen both held `schema_version` at 1; and Release x64 and
ARM64 builds completed with zero trim/AOT analyzer warnings.

**Shipped**
- Added the complete domain model, query shapes, injected clock, store contract,
  coalesced change notifications, and RFC 5545 recurrence parser/serializer.
- Implemented daily, weekly, monthly, and yearly recurrence advancement,
  including finite rules, date filters, leap years, and DST-aware wall time.
- Added the embedded SQLite v1 migration with WAL, partial indexes, FTS5,
  synchronization metadata, unknown iCalendar preservation, and change logging.
- Implemented serialized writes, bounded concurrent reads, list/group/task/step
  operations, soft deletion, movement and ordering, smart lists, FTS search,
  alarms, recurring completion history, vacuum, and store statistics.
- Added deterministic recurrence tests and SQLite integration tests for schema
  idempotency, CRUD, collection round-trips, change notifications, soft delete,
  FTS, smart lists, alarms, recurrence completion, connection cleanup, coverage,
  and the 10,000-task performance budget.
- Completed the WinUI code review with no actionable findings.

**Deviations from PLAN.md**
- Added `ix_tasks_completed` and `ix_tasks_created`, and extended
  `ix_tasks_myday` with `sort_order`, because the original index set could not
  reliably meet the explicit 5 ms smart-list gate. `docs/DATA-MODEL.md` now
  records the shipped schema.
- Added an explicit `SQLitePCLRaw.bundle_e_sqlite3` reference so the store uses
  SQLite 3.53.4 instead of the vulnerable transitive 3.40.1 native bundle
  initially selected by `Microsoft.Data.Sqlite`.

**Known issues carried forward**
- None.

## M2 — Shell: window, title bar, Mica, navigation          2026-07-30

**Gate:** PASS — the packaged x64 app built and launched with zero warnings
or errors; the shell UI suite passed 10/10 from 1180 down to the 640 minimum;
Light, Dark, and High Contrast updated live in one process with visible focus
and the original OS appearance restored; and all 42 Core/Data tests passed.
Static review found no hardcoded colors, corner radii, or font sizes, and the
High Contrast dictionary references only permitted `SystemColor*` brushes.

**Shipped**
- Replaced the scaffold page with a Mica-backed extended title bar and
  responsive title search, plus the three-column shell and deferred detail
  surface.
- Added smart-list navigation, generated user-list entries with stable
  AutomationIds, localized footer and Settings controls, and persisted the
  last selected list.
- Added DPI-aware default/minimum sizing and persisted/restored window
  position, normal size, and maximized state through the SQLite settings
  table.
- Added Light, Dark, and High Contrast theme dictionaries and resource-backed
  shell brushes.
- Added repeatable resize, navigation, search-flyout, keyboard, AutomationId,
  live theme, High Contrast, and focus gates with visual artifacts.
- Completed the WinUI code review; its generated user-list AutomationId
  finding was fixed before commit.

**Deviations from PLAN.md**
- The responsive search is a `UserControl` over the extended title-bar row
  instead of `TitleBar.Content` because that content is measured at its own
  fixed width and cannot observe the window breakpoints. It remains centered,
  interactive, and entirely VisualStateManager-driven.

**Known issues carried forward**
- None.

## M3 — Lists and the task list          2026-07-30

**Gate:** PASS with owner-approved performance tolerance — a clean M3 UI run
passed 10/10, the exact `5,3,4` active order and two completed tasks survived a
packaged restart, 44/44 Core/Data tests passed, and Release x64 and ARM64 builds
completed with zero warnings. The 10,000-task probe measured 107.18-119.64 fps
with zero callback allocations and zero or one frame above 25 ms.

**Shipped**
- Added inline list and group creation, rename, delete confirmation, drag
  ordering/grouping, list color themes, and persisted list display options.
- Added the virtualized task list, pinned composer, task rows, collapsible
  completed section, completion/importance controls, drag ordering, task
  movement, keyboard commands, and five-second delete undo.
- Added repository-local packaged launch arguments, deterministic M3 and
  performance fixtures, restart-state assertions, and repeatable UI gates.
- Deferred task-list hydration until after the first rendered shell frame and
  kept Release framework-dependent until the planned M9 Native AOT switch.
- Completed the WinUI code review; literal transparent fills and a post-
  `WhenAll` blocking access were corrected.

**Deviations from PLAN.md**
- The owner accepted the M3 performance gate with a 203.37 MB working set at
  30 seconds, no 10-minute sample, and up to one isolated scroll hitch because
  continuing to tune the harness was disproportionate for this milestone.
- Completion retains the 250 ms state-change delay and row transition but omits
  the spring scale effect because applying `Scale` through the custom checkbox
  visual states caused a native WinUI fail-fast during pointer activation.

**Known issues carried forward**
- Remeasure startup, 30-second/10-minute memory, and scrolling at M4. The first
  M3 performance row records the accepted baseline rather than a budget pass.
- Coordinate-driven task drag automation can occasionally miss the insertion
  target; an earlier clean run and the restart database assertion verified the
  persisted order.

## M4 — Task detail pane          2026-07-31

**Gate:** PASS — the M4 UI suite passed 7/7 and the packaged restart
round-trip passed; the detail view remained uninstantiated until first open;
every field, step, alarm, attachment, and recurrence setting survived SQLite
restart; completing the biweekly Tuesday task advanced its due date exactly 14
days and added `completion_history`; 45/45 Core/Data tests passed; and Release
x64 and ARM64 builds completed with zero warnings.

**Shipped**
- Added the responsive, `x:Load`-deferred task detail pane with debounced title
  and note editing, completion, importance, My Day, due date, reminder,
  recurrence, footer, delete, Escape close, and Enter-to-add-step behavior.
- Added child-task steps with add, edit, complete, delete, drag reorder, stable
  AutomationIds, and direct persisted ordering for the future project-tree
  model.
- Added quick and custom date/time controls plus daily, weekday, weekly,
  monthly, yearly, and custom every-N/by-weekday recurrence editing.
- Added local attachments with generated collision-safe names, a cumulative
  25 MB cap, constrained LocalState paths, open/remove commands, and the
  Windows App SDK desktop picker.
- Added deterministic M4 persistence, recurrence-completion, deferred-load,
  restart, keyboard, attachment, and responsive UI gates with visual artifacts.
- Fixed startup navigation restoration so the XAML-default My Day selection
  cannot overwrite persisted state before initialization completes.
- Reworked the performance scroll driver to use sustained wheel input from one
  process; the final 10,000-task sample passed at 119.86 fps with zero dropped
  frames and zero callback allocations.
- Completed the WinUI code review; legacy picker usage, raw exception text,
  attachment path confinement, size-overflow handling, and startup navigation
  initialization were corrected before commit.

**Deviations from PLAN.md**
- Custom `CalendarDatePicker` and `TimePicker` controls use attached flyouts
  launched from the action rows because `MenuFlyout` cannot host arbitrary
  picker controls; the quick choices remain `MenuFlyout` commands.

**Known issues carried forward**
- The framework-dependent M4 performance row still misses the §7 startup and
  loaded-working-set budgets, including the warm-start and loaded-memory
  hard-fail lines. The ten-minute trend is flat/decreasing rather than a leak,
  and no budget relaxation was accepted. Startup hydration, framework shared
  pages, and the Native AOT result must be profiled and resolved by M9.

## M5 — Smart lists, search, sort, group          2026-07-31

**Gate:** PASS — the deterministic M5 UI suite passed 6/6 in one live process
and both per-list sort assertions passed after packaged restart; advancing an
injected clock across local midnight and reactivating the still-running app
emptied My Day; Planned rendered yesterday under a critical-colour Overdue
header; the 10,000-task FTS search measured 1.971 ms worst warm query against
the 60 ms budget; all 47 Core/Data tests passed; and Debug x64 plus Release x64
and ARM64 builds completed with zero warnings.

**Shipped**
- Completed the five smart-list surfaces and added culture-aware Planned
  buckets with sticky group headers for Overdue, Today, Tomorrow, This week,
  Later, and No date.
- Wired the responsive title search to FTS5 with a 120 ms debounce, stale-query
  cancellation, per-list result groups, inline match highlighting, compact and
  wide search synchronization, and Escape restoration of the selected view.
- Added one-shot local-midnight refresh scheduling plus an activation check so
  My Day and relative due labels refresh without restarting the app.
- Finished sort labels and ascending/descending behavior for smart lists,
  retained persisted per-user-list sort choices, and disabled manual drag
  ordering while a non-manual sort is active.
- Migrated the task list to a grouped `CollectionViewSource`, preserved
  virtualization, added the completed count to its accessible header, and
  rendered overdue metadata with `SystemFillColorCriticalBrush`.
- Added the deterministic clock/database launch hooks, the 10,000-task FTS
  performance test, and repeatable M5 live/restart UI gates with visual
  artifacts.
- Completed the WinUI code review with no actionable findings.

**Deviations from PLAN.md**
- The midnight gate advances a file-backed injected `IClock` and exercises the
  required activation check instead of waiting for the one-shot timer in real
  time. Production still schedules exactly one timer for the next local
  midnight and reschedules it after each tick or activation.
- Search displays at most the store contract's top 1,000 ranked matches while
  still querying the complete FTS5 index; this keeps the live grouped view
  bounded and virtualized.

**Known issues carried forward**
- The framework-dependent startup and loaded-working-set misses recorded in M4
  remain open for profiling and the Native AOT gate in M9. M5 introduced no
  additional known issues.

## M6 — iCalendar interop (`.ics` import/export)          2026-07-31

**Gate:** AUTOMATED PASS; MANUAL INTEROP PENDING — all four fixture families
round-trip with equal VTODO/VALARM property sets while ignoring only `DTSTAMP`
and property order; unknown physical property lines, folding, and terminators
round-trip byte-for-byte; 70/70 Core/Data tests and the 7/7 M6 UI suite passed;
malformed input showed a line-specific dialog without a crash or partial
write; and Debug x64 plus Release x64 and ARM64 builds completed with zero
warnings. The required one-time hand import into a current Nextcloud Tasks or
Thunderbird installation has not been run in this environment, so M6 is not
reported as fully complete.

**Shipped**
- Added the purpose-built RFC 5545 `IcalReader` and `IcalWriter` with strict
  UTF-8, 75-octet folding, physical-line unfolding, TEXT and RFC 6868
  escaping, quoted parameters, DATE/DATE-TIME/TZID handling, RFC duration
  alarms, recurrence passthrough, local attachment URIs, and documented custom
  properties.
- Preserved unmodelled VTODO and VALARM properties verbatim in
  `tasks.ical_unknown`, together with internal presence and DTSTART timezone
  metadata needed to retain the original property set without freezing edited
  values.
- Added transactional SQLite preview/import, UID conflict replacement,
  deleted-task revival, collection replacement, child-before-parent support,
  cycle/cross-list hierarchy rejection, coalesced notifications, and complete
  per-list export queries including steps, alarms, tags, and attachments.
- Added localized Settings data commands, current desktop open/save pickers,
  task/list/conflict preview, line-specific import errors, per-list `.ics`
  export, all-list ZIP export, atomic destination replacement, progress/status
  feedback, responsive layout, and stable M6 AutomationIds.
- Added a sanitized Nextcloud, Tasks.org, Thunderbird, and Apple Reminders
  fixture corpus with source provenance, exact unknown-line assertions,
  canonical property-set comparisons, malformed data, storage rollback, and
  deterministic picker-driven UI coverage.
- Completed the WinUI code review; stale transfer feedback, UI types in the
  view model, generic generated-dialog IDs, temp-file cleanup failures,
  attachment path confinement, non-finite ordering, RFC duration edge cases,
  and hierarchy integrity findings were fixed before this entry.

**Deviations from PLAN.md**
- The checked-in client corpus is sanitized and minimized from public exports
  and documented client conventions rather than copied directly from personal
  live-client accounts. `tests/fixtures/ical/README.md` records provenance and
  explicitly does not treat those fixtures as the manual interop gate.

**Known issues carried forward**
- A human must import a Wintodo-exported list into current Nextcloud Tasks or
  Thunderbird and verify dates, priority, steps, and recurrence before M6 can
  be marked fully complete.
- The framework-dependent startup and loaded-working-set misses recorded in M4
  remain open for profiling and the Native AOT gate in M9.

## M7 — Reminders and Windows integration          2026-07-31

**Gate:** SKIPPED — not attempted. The owner deferred this milestone because
reminder delivery and the broader Windows integration set are not required for
the current MVP.

**Shipped**
- No M7 functionality was implemented in this milestone slot.

**Deviations from PLAN.md**
- M8 began before M7. This is an explicit sequencing decision, not a claim that
M7 passed; M7 remains available for implementation after the MVP priorities.

**Known issues carried forward**
- Reminder toasts, toast actions, rescheduling, taskbar badges, jump lists,
launch at login, and the share target remain unavailable until M7 is resumed.

## M8 — Design polish and accessibility          2026-07-31

**Gate:** AUTOMATED PASS; MANUAL NARRATOR LISTENING CHECK PENDING — the single
disposable-database `winapp ui` batch passed 14/14, including the zero-error
authored-control accessibility audit, keyboard-only create/complete/delete and
undo flow, every smart-list empty state, adaptive Settings layout, keyboard
map, list themes, and an OS High Contrast transition with state restoration.
The reviewed High Contrast screenshot hides raster backgrounds and uses system
colours for authored controls. Debug x64 and Release x64/ARM64 builds completed
with zero warnings. Core passed 40/40 and Data passed 30/30 in isolated runs.
An audible Narrator session was not run in this environment, so M8 is not
reported as fully complete.

**Shipped**
- Applied the DESIGN spacing, typography, resource-brush, hit-target, adaptive
  layout, Light/Dark/HighContrast, and reduced-motion rules across the shell,
  task rows, task detail, composer, dialogs, and Settings surface.
- Added Normal/Compact density and System/Light/Dark appearance settings, plus
  eight per-list raster themes decoded at the displayed physical-pixel width;
  appearance and background choices persist in SQLite.
- Added list-switch, row, importance, and completion motion; complete empty
  states; inline task rename; selection/task/list keyboard commands; and a
  localized, scrollable shortcuts dialog reachable from the keyboard and menu.
- Added explicit row accessibility sentences, live UI Automation Name updates,
  completion notifications through `AutomationPeer.RaiseNotificationEvent`,
  stable AutomationIds, 32x32 row actions, and deterministic High Contrast
  colour/background refresh behavior.
- Added `tests/ui/run-m8-gate.ps1` and its one-pass M8 scenario. Final artifacts
  are under `tests/ui/artifacts/m8/run-20260731-212054` (ignored by Git).

**Deviations from PLAN.md**
- M7-dependent notification and default-reminder settings remain absent because
  M7 was explicitly deferred for the current MVP.
- The screen-reader workflow is covered by keyboard-only UI Automation,
  accessible names, property-change events, and notification events, but the
  required human Narrator listening check still must be completed.

**Known issues carried forward**
- A human must run Narrator and confirm the create, complete, and delete flow is
  understandable without a mouse before M8 can be marked fully complete.
- The existing 5 ms smart-list microbenchmark is timing-sensitive: one loaded
  full-suite run measured My Day at 7.559 ms, while the isolated rerun passed.
- M7 remains deferred, and the framework-dependent startup/working-set misses
  remain assigned to the Native AOT performance gate in M9.

## Post-M8 — Smart-list task creation and composer rework          2026-08-01

**Gate:** PARTIAL — M8 gate passed 14/14 and the M5 gate passed 6/6 with the
change in place. The M3 suite passed 9/10 and the M4 gate passed 4/7; both
failures reproduce identically on the unmodified `a864b98` build (the M3
drag-reorder assertion and the M4 file-picker trio), so neither is a regression
from this work. Manual `winapp ui` verification covered My Day, Important,
Planned, All, Completed, the list picker, and a first-run database.

**Shipped**
- The add-task composer now works on every smart list, not only user lists. The
  task is created in a real user list — the composer's target-list picker
  chooses which, defaulting to the first list and remembering an explicit choice
  for the session — and the current smart list prefills the attribute that makes
  the task belong there: My Day sets `MyDayDate`, Important sets
  `Priority = High`, Planned preselects a due date of today. Completed hides the
  composer.
- A first-run database is seeded with one list named `Tasks`, and deleting the
  last remaining list recreates it, so the smart-list composer always has a
  target.
- Reworked the composer to a single 48 px row (DESIGN §3.2 updated). Chips moved
  inline to the right, show icon-only until a value is set, and are preceded by
  the list picker; a divider separates them from `Add`. The leading `+` glyph
  cross-fades to the task-row completion ring while composing.
- Fixed the composer text baseline. `VerticalContentAlignment` is inert on a
  `TextBox` — the template top-aligns text and only binds `Padding` — so the box
  now uses `MinHeight="0"` with symmetric `Padding="4"` and
  `VerticalAlignment="Center"`. The focused border/background overrides make the
  field read as part of the card instead of a nested control.
- Removed the `ListViewHeaderItem` divider rule, which drew a stray line above
  the first task row in ungrouped lists and under every Planned/Completed group
  header. The task list now uses its own header container template.

**Deviations from PLAN.md**
- DESIGN §3.2 previously specified an 88 px two-row focused composer. The
  single-row layout replaces it after a direct comparison with Microsoft To Do;
  §3.2 and the motion table were rewritten to match what ships.

**Known issues carried forward**
- Everything carried into M8 remains open (Narrator listening check, M7, and the
  Native AOT startup/working-set gate).
- The WinUI `TextBox` clear button is template-scoped (`DeleteButtonStyle` is an
  `x:Name` inside the control template) and cannot be suppressed per instance,
  so the composer keeps the standard `×` affordance while text is present.

## Post-M8 — Detail pane sizing and clipped icon buttons          2026-08-01

**Gate:** M8 gate passed 14/14 after the change (the responsive, High Contrast,
and accessibility scenarios are the ones this work could break). Other gates
were skipped at the owner's request for this session.

**Shipped**
- The detail pane is user-resizable. A 12 px `ContentSizer` from
  `CommunityToolkit.WinUI.Controls.Sizers` sits on its left edge (pointer drag or
  keyboard arrows), the width is clamped to 320–720 and further capped per
  responsive state, and the value persists in `appearance.detail_pane_width`
  behind a 500 ms debounce.
- Fixed the detail pane collapsing to roughly 200 px in the wide layout. The
  `Wide` state set `DetailHost.Width="Auto"` inside an `Auto` column, so the pane
  shrank to its content. Width is now one two-way `x:Bind` on `DetailHost` and no
  responsive state sets it.
- Fixed a whole class of clipped icons: a 32 × 32 `Button` with
  `SubtleButtonStyle` keeps the theme's 11 px horizontal padding, leaving a 10 px
  content box that slices a 20 px glyph. `Padding="0"` added to the new-group
  button (the reported clip), the list `⋯` menu button (rendering as a single
  dot in every screenshot so far), the compact title-bar search button, the
  detail importance star, and the seven custom-recurrence weekday toggles.
  DESIGN §0 now carries this as rule 9.
- Aligned the nav pane footer with the nav items (`Margin="4,0,4,4"`); it was
  4 px wider on each side, which pushed the new-group button past the pane clip.
- The detail title `TextBox` is now transparent and borderless in every state,
  matching the composer, so it no longer reads as a nested white box crowding the
  star and close buttons.

**Deviations from PLAN.md**
- New dependency: `CommunityToolkit.WinUI.Controls.Sizers` 8.2.251219. PLAN §3
  permits individual `CommunityToolkit.WinUI.Controls.*` packages at 8.2+; the
  alternative was a hand-rolled pointer-manipulation splitter with no keyboard
  or cursor support.

**Known issues carried forward**
- Everything from the previous entry stands, including the Narrator listening
  check, M7, and the Native AOT startup/working-set gate.

## Post-M8 — Detail pane chrome and icon columns          2026-08-01

**Gate:** Not run this round at the owner's request. Debug x64 builds with zero
warnings and the surfaces were verified manually with `winapp ui`.

**Shipped**
- Removed the list pane's 1 px right border. It drew a full-height rule
  immediately left of the detail card, so the pane read as a container inside a
  container. DESIGN §2 already forbade a rule there; the code disagreed.
  `ShellDividerBrush` is now unused but stays defined in all three theme
  dictionaries.
- Widened every detail-pane icon column from 16 to 20. `FontIcon`/`SymbolIcon`
  render at 20 px, so the My Day, reminder, due-date, repeat, attachment, and
  footer glyphs were sliced on both sides. DESIGN §0 rule 9 records this.
- Made the "Next step" field transparent and borderless like the detail title, so
  the card has no nested filled boxes other than the multi-line note field.

## Post-M8 — Row cards, pane limits, option states, delete confirmation          2026-08-01

**Gate:** Not run at the owner's request. Debug x64 builds with zero warnings;
every change was verified manually with `winapp ui` and pixel crops.

**Shipped**
- Task rows are rounded again and match the composer. `ListViewItemPresenter`
  draws its background, border, and selection fill square no matter what the
  item's `CornerRadius` says, and overriding `ListViewItemCornerRadius` at app
  level does not reach it either (verified with a 12 px probe). The row card is
  now a custom `ListViewItem` `ControlTemplate` — card `Border` + state overlay +
  `ContentPresenter`, with `CommonStates`, `DisabledStates`, and `DragStates`.
  The selection accent bar moved 4 px inward so it no longer straddles the
  rounded edge.
- The detail pane's drag limit is now `min(content width - 320, 960)`, recomputed
  on `ContentGrid` size changes, replacing the fixed 400/520/720 per-state caps.
  It grows with the window and always leaves 320 px of task list.
- Detail option rows are 4 px apart and colour-coded: glyph and label are
  `TextFillColorSecondaryBrush` when unset and `ListAccentBrush` when set, driven
  by a `VisualStateGroup` per row so the brushes survive a theme change. Added
  `HasDue`, `HasReminder`, and `HasRepeat` to the detail view model for the
  triggers.
- Deleting a task now confirms first, from all three entry points (row context
  menu, `Delete` key, detail footer). `TaskListViewModel.DeleteTaskAsync` and the
  detail delete command raise a request; `ShellViewModel` holds the pending
  target and `ShellPage` shows `Todo.Dialog.DeleteTask`. The undo snackbar still
  follows the confirmed delete. Both delete dialogs now default to **Cancel**.

**Deviations from PLAN.md**
- Second custom `ControlTemplate` for a standard control (DESIGN §0 rule 7). A
  `Style` cannot round `ListViewItemPresenter`; the alternative was leaving rows
  visibly inconsistent with the composer.
- The detail pane's `MaxWidth` is set from code-behind on size changes rather
  than by a visual state, because the limit depends on available width rather
  than on which state is active.

**Known issues carried forward**
- Everything from the previous entries stands: the Narrator listening check, M7,
  and the Native AOT startup/working-set gate.

## Post-M8 — Importance star checked appearance          2026-08-01

**Gate:** Not run at the owner's request. Debug x64 built with zero warnings,
and the active row star was verified in a targeted runtime screenshot.

**Shipped**
- Removed the stock blue checked-state fill from the row and detail importance
  buttons. An important task now shows only the filled `FavoriteStarFill` glyph
  in `ListAccentBrush`; pointer-over and pressed states retain subtle feedback.

**Deviations from PLAN.md**
- None. The change brings the implementation back in line with DESIGN §3.5.

**Known issues carried forward**
- Everything from the previous entries stands: the Narrator listening check, M7,
  and the Native AOT startup/working-set gate.

## Post-M8 — Completed-section visual polish          2026-08-01

**Gate:** Not run at the owner's request. A focused Debug x64 build and manual
collapsed/expanded screenshot review were used for validation only.

**Shipped**
- Reworked the completed disclosure into a compact, content-width 40 px card
  with balanced horizontal padding, neutral checked/hover/pressed states, and
  vertically aligned label and count.
- Corrected the collapsed disclosure glyph from `ChevronLeft` (`E76B`) to
  `ChevronRight` (`E76C`) and reduced it to the platform control-content size.
- Completed rows now mute and strike only their text content, leaving the
  completion and importance controls crisp and independently interactive.

**Deviations from PLAN.md**
- None. This is post-M8 visual polish within the approved Microsoft To Do parity
  surface.

**Known issues carried forward**
- Everything from the previous entries stands: the Narrator listening check, M7,
  and the Native AOT startup/working-set gate.

## Post-M8 — Opaque detail-pane overlay          2026-08-01

**Gate:** Not run at the owner's request. A focused Debug x64 build was used
for compile validation only.

**Shipped**
- Replaced the translucent detail-pane layer fill with
  `SolidBackgroundFillColorTertiaryBrush` in Light and Dark. This is the opaque
  Fluent surface matching the layer's composited colour, so compact and overlay
  layouts no longer show task-list content through the detail pane.
- Kept the High Contrast pane background on `SystemColorWindowColorBrush`.

**Deviations from PLAN.md**
- None. The existing overlay layout remains unchanged; only its persistent
  surface is now opaque.

**Known issues carried forward**
- Everything from the previous entries stands: the Narrator listening check, M7,
  and the Native AOT startup/working-set gate.

## Post-M8 — Opaque detail-pane transitions          2026-08-01

**Gate:** Not run at the owner's request. A focused Debug x64 build and a
targeted open-pane screenshot were used for validation only.

**Shipped**
- Kept the detail pane's bordered background at full opacity whenever the pane
  is visible. Open and close visual states now animate only an inner content
  layer, so the task list cannot bleed through during either transition.
- Preserved the 32 px content translation and the existing 200 ms open / 150 ms
  close durations.

**Deviations from PLAN.md**
- None. This corrects the motion implementation to preserve the specified
  opaque persistent surface.

**Known issues carried forward**
- Everything from the previous entries stands: the Narrator listening check, M7,
  and the Native AOT startup/working-set gate.

## Post-M8 — Task-row detail toggle          2026-08-01

**Gate:** Not run at the owner's request. A focused Debug x64 build and
targeted row-click checks were used for validation only.

**Shipped**
- Task rows now toggle their active state on every row click. Clicking an
  inactive row selects it and opens detail; clicking that row again deselects
  it and closes detail.
- Selecting another row transfers the single active state directly, despite the
  toggle-capable `ListView` selection mode.
- Closing detail through another route also clears the active row so the next
  row click opens it consistently.

**Deviations from PLAN.md**
- None. This makes the implemented pointer interaction match the selected-row
  and detail-pane state model.

**Known issues carried forward**
- Everything from the previous entries stands: the Narrator listening check, M7,
  and the Native AOT startup/working-set gate.

## M7 resumed — Reminders and Windows integration          2026-08-01

**Gate:** AUTOMATED PASS; REBOOT AND VISIBLE BADGE CHECKS PENDING — Debug and
Release x64 built with zero warnings. Core passed 40/40 and Data passed 36/36.
The isolated M7 gate seeded disposable databases, launched with `winapp run`,
verified the Settings surface, persisted reminder schedule identity, and
validated the overdue-plus-today badge input. With the app closed, real
two-minute Windows toasts fired; UI Automation chose **Complete** and **Snooze**
in separate runs, the broker-launched processes exited without showing a
window, and both resulting database states passed verification. A visible
taskbar badge and reminder survival across a reboot have not been observed, so
M7 is not reported as fully complete.

**Shipped**
- Added OS-scheduled reminder toasts with open, Complete, and Snooze actions;
  snooze supports 10 minutes, 1 hour, and tomorrow at 09:00. Scheduling is
  reconciled on launch, activation/resume, and store changes, including missed
  reminders and recurring-task advancement.
- Added packaged app-notification activation and COM manifest declarations so
  toast actions can update SQLite when the app is not already running.
- Added overdue-plus-today taskbar badge updates, a jump list with New task and
  the three most recent lists, an off-by-default launch-at-login setting, and a
  text share target that creates a task.
- Added task-aware pending-reminder and due-count store queries, focused data
  tests, and `tests/ui/run-m7-gate.ps1` with reproducible artifacts. The latest
  Settings and Snooze artifacts are under
  `tests/ui/artifacts/m7/run-20260801-194155`; the verified Complete run is
  under `tests/ui/artifacts/m7/run-20260801-193814`.

**Deviations from PLAN.md**
- Scheduled toasts use the alarm UID as `Tag` and the task UID as `Group`,
  rather than using the task UID for both. This preserves independent identity
  for multiple alarms while retaining task-wide cancellation.
- Scheduling uses the legacy `Windows.UI.Notifications` API because Windows App
  SDK app notifications still provide payload construction and activation but
  no scheduling API. The Windows integration service contains that deliberate
  UWP-era exception.
- Share-target activation necessarily uses
  `Windows.ApplicationModel.Activation.ShareTargetActivatedEventArgs`; it is
  the platform activation contract rather than a XAML namespace leak.
- Debug builds add a guarded `m7-gate.db` path to toast action arguments so a
  broker-launched gate process reopens the disposable database. The code is
  excluded from Release builds and cannot redirect production activation.

**Known issues carried forward**
- The visible taskbar badge and reboot reminder-persistence checks remain
  outstanding. The M8 Narrator listening check and M9 Native AOT
  startup/working-set gate also remain open.

## Post-M8 — Completed-section pointer crash          2026-08-01

**Gate:** FOCUSED PASS — Debug x64 built with zero warnings. Twelve consecutive
pointer expand/collapse cycles kept the packaged process alive, and the visible
row count returned 1 collapsed, 2 expanded, 1 collapsed again. Milestone gate
scripts were not re-run this session.

**Root cause.** The fail-fast was never a collection-mutation problem. The
completed-group header `ToggleButton` overrode its `ToggleButtonForeground*`
and `ToggleButtonBackground*` state keys with `<StaticResource ResourceKey=…/>`
alias entries. A header container is recycled on every re-expansion, and the
`ThemeResource` update pass cannot dereference an alias: it resolves to
`Unknown` and XAML raises `COMException 0x800F1001`, "Invalid attribute value
Unknown for property Foreground", which surfaces as the `0xC000027B` stowed
exception. The app had no `UnhandledException` handler, so the managed message
was never visible — only the native fail-fast stack. Two expansions were needed
to reproduce; a single expand/collapse always survived.

**Shipped**
- The group-header `ToggleButton` state overrides are concrete `SolidColorBrush`
  elements with `Color="{ThemeResource …}"`, matching the pattern already used
  in `TaskRow.xaml` and `TaskDetailView.xaml` — the two override sites that
  never crashed.
- `App` now traces unhandled exceptions as `WINTODO_UNHANDLED_EXCEPTION=…` and,
  in Debug, enables binding tracing with a `WINTODO_BINDING_FAILED=…` trace.
  The handler does not mark the error handled, so fail-fast behavior is
  unchanged.
- The earlier incremental-group-mutation workaround was reverted: it targeted
  the wrong cause and crashed identically. `ToggleCompletedAsync` calls
  `RebuildVisibleItems()` directly again, and the
  `CompletedExpansionChangeRequested` event, its deferred `DispatcherQueue`
  callback, and `ApplyCompletedExpansion` are gone.
- The M3 Completed regression keeps the real pointer click instead of
  `TogglePattern`, covering the input route that produced the fail-fast.

**Deviations from PLAN.md**
- None. The grouped `ListView`, sticky headers, built-in transitions, and the
  completed-section visual and persistence behavior remain unchanged.

**Known issues carried forward**
- The existing M3 harness still assumes expanded navigation and retains its
  coordinate-sensitive drag assertion.
- Milestone gates were not re-run after this fix, so the M3/M5/M8 suites remain
  unverified against the current tree.
- The visible taskbar badge and reboot reminder-persistence checks, the M8
  Narrator listening check, and the M9 Native AOT startup/working-set gate
  remain open.

## Post-M8 — Default "Tasks" list                      2026-08-02

**Gate:** PARTIAL — Debug x64 solution build with zero warnings, and the
`Wintodo.Data.Tests` suite passes at 39/39 (three new default-list tests).
Milestone UI gate scripts were not re-run this session; the local development
database was wiped so the next gate run starts on the new schema.

**Why.** Adding a task from a smart list targeted whichever list happened to
sort first, so a throwaway gate list ("M3 Gate") captured new tasks. The
requested model — tasks that belong to no list — is not expressible: `VTODO`
only exists inside a collection, so a listless task could never sync over
CalDAV. Microsoft To Do solves this the same way we now do, with a real default
list named "Tasks".

**Shipped**
- `lists.is_default` plus `ux_lists_default`, a unique partial index keyed on
  `COALESCE(account_id, 0)`, so each account has exactly one default list. The
  schema was edited in place rather than migrated; the app is pre-release and no
  installed database needs preserving.
- `ITaskStore.EnsureDefaultListAsync` creates or returns the default list and is
  idempotent. `GetListsAsync` orders `is_default DESC, sort_order, id`.
  `DeleteListAsync` throws for the default list, so import and future sync paths
  cannot remove it either.
- The composer resolves its target as session override, then default list, then
  first list. Choosing another list from the composer flyout now applies to that
  one task only and resets afterwards, matching Microsoft To Do.
- The default list renders as a pinned navigation entry below Completed and
  above the list separator, outside "Lists". It cannot be deleted, dragged, or
  used as a list-reorder drop target; it still accepts task drops and can be
  renamed, which maps cleanly to a CalDAV collection `DISPLAYNAME`.
- Share-target activation and the jump-list "new task" verb use the default list
  instead of the first list, and the recreate-a-list-after-deleting-the-last-one
  workaround in `ShellViewModel` is gone.

**Deviations from PLAN.md**
- PLAN.md described lists without a default; the default-list concept is new.
  `tasks.list_id` stays `NOT NULL` exactly as planned.

**Known issues carried forward**
- Milestone gates remain unverified against the current tree, and their
  navigation snapshots now contain the extra pinned item.
- The visible taskbar badge and reboot reminder-persistence checks, the M8
  Narrator listening check, and the M9 Native AOT startup/working-set gate
  remain open.

## Post-M8 — Flat navigation pane                      2026-08-02

**Gate:** FOCUSED PASS — Debug x64 built with zero warnings and deployed. On a
wiped database the pane renders My Day / Important / Planned / All / Completed,
then the pinned "Tasks" row, then the divider, then each user list as its own
top-level row. Creating "Groceries" placed it at the top level, and the My Day
composer still targeted "Tasks" with that second list present. Milestone gate
scripts were not re-run.

**Shipped**
- The "Lists" parent `NavigationViewItem` is gone. `PopulateUserListNavigationItems`
  now appends list and group items straight into `ShellNavigation.MenuItems`
  after a named `ListsSeparator`, which is what `docs/DESIGN.md` §5 always
  described.
- The default list renders with the `Home` glyph and no colour dot, matching the
  way Microsoft To Do presents its own "Tasks" entry.
- Dragging a list out of a group used the "Lists" header as its drop target.
  That path is replaced by dropping the list onto any ungrouped list — which
  already adopts the target's group — plus a "Remove from group" context item on
  grouped lists.
- The five gate scripts that invoked `Todo.Nav.UserLists` to expand the pane no
  longer do; every list is visible without expanding.
- The default list is no longer renameable. `CanDeleteSelectedList` became
  `CanEditSelectedList` and now gates the header title button, the rename and
  delete menu items, and F2; the pinned pane entry has no context menu at all.
  `BeginRenameList`, `CanCommitRenameList`, and `SelectListAndBeginRenameAsync`
  refuse it as well. `ITaskStore.RenameListAsync` deliberately still allows it,
  because a CalDAV server may rename the collection remotely.
- The detail-pane completion toggle and the step-row toggle no longer paint the
  default accent-filled `ToggleButton` box when checked. Both now carry the same
  transparent `ToggleButtonBackgroundChecked*` overrides the importance toggle
  already used, leaving just the filled circle and check.
- The list-title editor matches the title it replaces: same 28 px SemiBold ramp
  and accent foreground, so the name no longer shrinks to body text mid-rename.
  The title button now hides while `IsRenamingList` is set — both shared column 0
  and drew on top of each other before. `TitleEditBox` is a `TextBox` subclass
  that neutralises the built-in clear button in `OnApplyTemplate`; the control
  exposes no property for it, and at title size the glyph landed mid-header.
  Clicking outside the editor now leaves it — committing the new name, or
  reverting when the field was cleared — matching the inline task title editor.
  Enter and Escape are unchanged.
- The Important pane glyph is the outlined `FavoriteStar` (`E734`). The filled
  star stays reserved for a task row whose importance is set.
- "New group" uses a drawn list-card-with-plus mark instead of `NewFolder`;
  Segoe Fluent has no add-group glyph, and the folder and circled-plus
  alternatives both read wrong.
- Creating a list or group no longer pushes the whole pane down. NavigationView
  caps its menu `ScrollViewer` with a `MaxHeight` derived from the pane footer;
  showing the inline name box shrinks that cap, and the cap outlives the box. A
  stretched element clamped by `MaxHeight` centers in its slot, so the menu
  drifted down by half the difference. `PinMenuItemsToPaneTop` clears the cap and
  pins the ScrollViewer to the top once the inline editor closes.
- Task titles are vertically centered again. The `Active` and `Completed` visual
  states set `MetadataText.Visibility` and `CompletionText.Visibility`
  directly, and a visual-state setter outranks the `x:Bind` local value — so an
  active task with no metadata still reserved an empty 24 px caption line and
  pushed its title above center. Both setters are gone; the two captions now
  bind to `SecondLineVisibility` and `CompletionLineVisibility`, which check the
  completion state and the string together.

**Deviations from PLAN.md**
- None. PLAN.md and `docs/DESIGN.md` are updated to describe the flat pane and
  the pinned default list.

**Known issues carried forward**
- Per-list task counts in the pane are still not implemented.
- Milestone gates remain unverified against the current tree.
- The visible taskbar badge and reboot reminder-persistence checks, the M8
  Narrator listening check, and the M9 Native AOT startup/working-set gate
  remain open.

## M9 — Performance gate: Native AOT          2026-08-04

**Gate:** OPEN on one row. x64 and ARM64 Native AOT both publish with zero
trim/AOT warnings, the x64 AOT build passes the complete M8 UI/accessibility
script (14/14), and every gated §7 number passes as re-baselined by ADR-008.
The +10-minute idle sample — the leak gate — has still never been measured on
any build, so M9 does not close. ARM64 runtime performance is untestable on this
x64 host and is not claimed.

Against the originally locked budgets this gate read FAIL: every AOT startup row
and both required working-set rows missed by 1.7×–5.2×. A startup stage trace
attributed 76–78% of startup to reaching the first rendered frame, dominated by
first-use XAML runtime and window construction, which app code cannot move. The
owner reviewed the gap and chose an explicit re-baseline over further
optimisation against numbers that were locked before any WinUI 3 code existed.
`docs/adr/ADR-008-perf-budget-rebaseline.md` records the evidence, the revised
budgets, the reference machine, and three follow-ups.

**Shipped**
- Release now enables Native AOT, trimming, self-contained .NET, and
  self-contained Windows App SDK deployment. `scripts/Publish-Aot.ps1`
  publishes a runnable package layout, reports executable/layout sizes, and
  guards recursive output replacement. The x64 executable is 12.19 MB and the
  full layout is 188.13 MB.
- Native AOT exposed WinRT collection-marshalling failures that the managed
  build hid. Task groups, shortcut rows, steps, attachments, and option lists
  now expose exact `List<object>`-backed sources; mutable detail collections
  publish fresh snapshots so compiled `x:Bind` receives change notification.
  Group header metadata is kept separately and resolved by static x:Bind
  functions without reflection or converters.
- The M8 gate now matches the post-M8 row-toggle and delete-confirmation flows,
  uses an automation-visible detail control as its pane marker, and confirms
  deletion through authored AutomationIds. The shortcuts accelerator ignores
  the documented WinUI "another ContentDialog is open" HRESULT instead of
  terminating an AOT process. The shortcuts dialog is deferred with `x:Load`.
- Startup tracing now records first frame, first interactive frame, and elapsed
  stages. Windows integration overlaps shell hydration, placement loads in
  parallel with the shell, selected-navigation state joins the initial store
  reads, and the settings-only StartupTask state finishes after the list is
  interactive.
- `scripts/Measure-Perf.ps1` now supports FD/AOT builds and 0/5,000/20,000-task
  datasets, first-frame/interactive timing, working/private memory at +2s,
  +30s, and +10min, budget evaluation, query/search benchmarks, per-build
  scrolling probes, structured JSON output, and full-run `docs/PERF.md` rows.
  The seed fixture accepts a true empty DB and resolves list foreign keys by
  UID so the default Tasks list cannot skew the dataset.

**Shipped after the re-baseline decision**
- `docs/adr/ADR-008-perf-budget-rebaseline.md`. The startup gate is split into a
  total ceiling — which is dominated by framework cost and only catches gross
  regressions — plus a gated app-owned segment measured from the first rendered
  frame to the first interactive frame, which is where a real regression shows.
  Working-set gates move from the +2 s sample to the settled +30 s sample,
  because +2 s lands before the first list virtualisation pass and before the GC
  heap settles. The +10-minute rule now compares against +30 s rather than
  against launch, so it measures a leak instead of measuring startup. The
  framework-dependent build stops being a gate; it is a development-loop build
  from M9 onward and stays in `docs/PERF.md` for comparison. No budget that
  passed was touched, and no §7 rule was relaxed.
- `PLAN.md` §7 rewritten to the ADR-008 numbers, ADR-008 summarised in §2, and
  the M9 gate wording updated to point at it.
- `scripts/Measure-Perf.ps1` evaluates the ADR-008 budgets and emits
  `ColdAppWorkMs` / `WarmAppWorkMs` into `docs/PERF.md`, the summary JSON, and
  the console table.
- `scripts/Publish-Aot.ps1` puts the Visual Studio Installer directory on PATH
  before publishing. ILCompiler locates the MSVC linker by shelling out to
  `vswhere.exe` and taking stdout verbatim; with `vswhere` off PATH the shell's
  "not recognized" text landed in the linker command line and the ARM64 publish
  died with MSB3073 / exit 123.

**Measured result**
- Matrix artifact: `tests/ui/artifacts/perf/20260803-232609/summary.json`.
  All three AOT rows pass every gated ADR-008 number:

  | Row | Cold (≤ 3,000 ms) | Warm (≤ 2,300 ms) | WS @30 s | Budget |
  |---|---:|---:|---:|---:|
  | 0 / 1 list | 2,509 ms | 1,486 ms | 142.70 MB | ≤ 165 MB |
  | 5,000 / 20 | 1,809 ms | 1,306 ms | 175.88 MB | ≤ 200 MB |
  | 20,000 / 20 | 2,224 ms | 1,993 ms | 180.47 MB | ≤ 205 MB |

- App-owned startup work: 585.6 ms cold against 700 ms, 423.4 ms warm against
  550 ms. Both from the focused profile runs, not from a matrix row — the
  harness began emitting those columns after the matrix was measured.
- Data access passed at 1.893 ms maximum query and 2.309 ms search. AOT scroll
  passed at 119.37 fps, zero dropped frames, and zero callback allocations.
- x64 AOT M8 artifact:
  `tests/ui/artifacts/m9/m8-aot-exact-20260803-233642` (14 passed, 0 failed).
- ARM64 Native AOT publishes clean under `-warnaserror`: 12.61 MB executable,
  186.97 MB layout. x64 is 12.19 MB and 188.13 MB. Both are under the 260 MB
  installed-size budget.

**Deviations from PLAN.md**
- The §7 startup and working-set budgets were re-baselined by ADR-008 with owner
  approval. This is a real relaxation of those rows and is recorded as one.
- The +10-minute idle samples are still unmeasured. A run was started and
  stopped partway on 2026-08-04 at the owner's request, who chose to treat it as
  optional later work. It is deferred, not waived: M9 does not close until it is
  measured, and it is the only gate still without data.
- ARM64 performance is unmeasured and unmeasurable on this machine, which is an
  x64 host. Only ARM64 publishing is verified.
- UI-facing collections that cross the AOT WinRT projection use replaceable
  `IList<object>` snapshots instead of `ObservableCollection<T>`. This is
  required because the projected controls rejected the typed/custom vectors at
  runtime; the M8 AOT suite covers the resulting behavior.

**Known issues carried forward**
- M9 remains open on the +10-minute idle sample. Re-run with
  `pwsh -File scripts/Measure-Perf.ps1 -Milestone M9 -Builds AOT -SkipBuild`
  (~35 minutes, mostly idle); it also fills the two app-work columns.
- ADR-008 follow-ups for M10: isolate the true framework floor with a bare
  Native AOT WinUI window; fix cold-start measurement, which currently runs cold
  and warm back-to-back so "cold" shares a warm file cache (visible in the M9
  data as framework-dependent warm measuring slower than cold at both 5,000 and
  20,000 tasks); and decide the self-contained versus framework-dependent
  Windows App SDK trade deliberately.
- ARM64 runtime verification needs ARM64 hardware.
- The visible taskbar badge and reboot reminder-persistence checks, plus the M8
  Narrator listening check, remain open from earlier milestones.

## M13 — CalDAV sync          2026-08-04

**Gate:** AUTOMATED PASS; LIVE INTEROP OPEN. The production implementation is
present and the deterministic protocol, persistence, packaged UI, restart, and
Native AOT checks pass. Radicale and Docker/Nextcloud are not installed on this
machine, so the PLAN.md requirement to exercise both live servers has not run
and M13 is not reported closed.

**Shipped**
- Added the `Wintodo.Sync` project. `CalDavClient` performs principal and
  calendar-home discovery, enumerates VTODO collections, uses
  `sync-collection` REPORT tokens, falls back to ctag plus a full Depth-1
  PROPFIND when a token is invalid, and sends conditional task PUT/DELETE
  requests with ETags. Collection creation, rename, and deletion use
  MKCALENDAR, PROPPATCH, and DELETE.
- Added `CalDavSyncService` with pull-before-push cycles, per-account
  serialization, offline queueing, timer/manual/resume entry points, and
  explicit keep-mine/keep-theirs/keep-both conflict resolution. Server-provided
  URLs are restricted to the configured origin before Basic credentials are
  attached; non-loopback HTTP, URL credentials/fragments, DTD-bearing XML, and
  oversized XML/calendar responses are rejected.
- Extended `SqliteTaskStore` over the M1 sync columns and `change_log`: account
  and discovery state, per-list metadata/toggles, remote task snapshots,
  transactional pull application, race-aware change acknowledgements, remote
  versions, and conflict copies. Pulls do not generate outbound changes,
  disabled lists do not push, and discovery preserves pending local list
  deletes. No credential is written to SQLite.
- Added the app credential adapter over `Windows.Security.Credentials.PasswordVault`.
  Settings now provides server/user/password connection, account state, manual
  sync, disconnect, and per-list toggles. The navigation footer shows sync
  state. Sync runs every 15 minutes, immediately after restart, and after app
  resume. Conflicts use a deferred localized ContentDialog with three choices.
- Added automation IDs for every new interactive control and kept all authored
  UI strings in `Strings/en-US/Resources.resw`. Raw server exception text is
  traced but not exposed as unlocalized UI.

**Verification**
- `dotnet test Wintodo.sln -p:Platform=x64 -warnaserror --no-restore`: 88
  passed (Core 40, Data 39, Sync 9). Sync coverage includes discovery,
  VTODO-only collection enumeration, token deltas and invalid-token fallback,
  conditional writes, a stateful two-client create/edit/complete/delete
  convergence cycle, concurrent-edit detection and resolution, offline queue
  retention, write-acknowledgement races, pending list deletion, keep-both, and
  unknown iCalendar property preservation.
- `BuildAndRun.ps1 -SkipRun`: x64 Debug build passed with zero warnings and zero
  errors.
- `tests/ui/run-m13-gate.ps1`: 9/9 passed against the loopback CalDAV harness,
  including account discovery, per-list toggle, manual sync, real PasswordVault
  persistence, process restart with immediate resume sync, automation IDs, and
  disconnect. Artifact:
  `tests/ui/artifacts/m13/run-20260804-013505`.
- `scripts/Publish-Aot.ps1`: x64 and ARM64 Native AOT both published cleanly.
  x64 is 16.41 MB executable / 210.17 MB layout; ARM64 is 16.98 MB / 215.14 MB.
  Summary: `publish/aot-m13/summary.json`.
- `/winui-code-review` checks found no legacy Binding, missing explicit x:Bind
  modes, converter/reflection/legacy-dispatcher usage, or missing IDs on the new
  surface. The connected Settings screenshot was reviewed for clipping and
  overlap.

**Deviations from PLAN.md**
- The owner explicitly directed M13 implementation while M9 still has one open
  measurement row and M10-M12 have not shipped. This work therefore advances
  out of milestone order; the status of those milestones is unchanged.
- The deterministic loopback CalDAV harness supplements but does not replace
  the required live-server row. `radicale` is absent, the Python module is not
  installed, and Docker is absent. Installing either would modify the machine
  outside this repository and requires owner approval under AGENTS.md.

**Known issues carried forward**
- Run the convergence and unknown-property corpus against live Radicale and
  Nextcloud, and exercise the conflict ContentDialog through UI Automation.
  Those are the remaining M13 gate rows.
- Baikal and Fastmail remain optional interop targets if endpoints become
  available.

## Post-M13 — Custom emoji list icons          2026-08-04

**Gate:** PASS — 100/100 Core/Data/Sync tests passed; the focused list-icon UI
gate passed 6/6 across a packaged restart; the analyzer-backed Debug x64 build
completed with zero warnings; and x64 plus ARM64 Native AOT published cleanly.

**Shipped**
- Added optional custom emoji icons for non-default user lists. `Change icon`
  opens a localized, keyboard-focusable editor; invalid text stays open with an
  inline error; and `Remove icon` restores the existing theme-colour dot.
- Added shared extended-grapheme validation for joined, skin-tone, flag, and
  keycap emoji sequences. The fixed default Tasks list rejects icon changes at
  both the UI and store boundaries and continues to render Home.
- Added forward schema migration 002 with a pre-upgrade SQLite backup, nullable
  `lists.icon_emoji` persistence, ViewModel propagation, stable 20 px nav icon
  layout, and Segoe UI Emoji rendering.
- Added `X-WINTODO-LIST-ICON` whole-list `.ics` import/export support. The list
  colour remains independent and continues to tint the task surface.
- Added ADR-009 and updated the plan, visual design, and data-model contracts to
  make user-selected list emoji the sole exception to the product-icon emoji
  prohibition.

**Verification**
- `dotnet test Wintodo.sln -p:Platform=x64 -warnaserror --no-restore`: 100 passed
  (Core 50, Data 41, Sync 9).
- `BuildAndRun.ps1 -SkipRun`: Debug x64 passed with zero warnings and errors.
- `tests/ui/run-list-icon-gate.ps1`: 6/6 passed for create, edit, rendered icon,
  invalid-input feedback, packaged restart persistence, and removal. Visual QA
  found no clipping, overlap, or alignment issue. Artifacts:
  `tests/ui/artifacts/list-icon/run-20260804-091103`.
- `scripts/Publish-Aot.ps1 -OutputDirectory publish/aot-list-icon`: x64 is
  16.49 MB executable / 210.82 MB layout; ARM64 is 17.07 MB / 215.78 MB. Both
  completed without trim/AOT warnings; summary is
  `publish/aot-list-icon/summary.json`.
- `/winui-code-review` checks found no new legacy Binding, converter,
  code-behind Click/Tapped handler, raw colour/radius/type value, missing
  explicit x:Bind mode, or missing AutomationId on the new interactive surface.

**Deviations from PLAN.md**
- The owner explicitly added emoji list icons to the parity target. ADR-009
  records that direction and narrows the earlier design-wide emoji ban because
  it contradicted the requested Microsoft To Do behavior.
- CalDAV collection metadata currently writes display names only. Emoji icons,
  like list colours and backgrounds, remain local to this client; manual `.ics`
  export/import preserves them through the open extension property.

**Known issues carried forward**
- M13 live Radicale/Nextcloud interop, the conflict dialog UI row, M9's open
  10-minute idle sample, the visible taskbar badge/reboot reminder checks, the
  M8 Narrator listening check, and ARM64 runtime verification remain unchanged.

## Post-M13 — Title emoji picker and navigation counts          2026-08-04

**Gate:** PASS — 101/101 Core/Data/Sync tests passed; the focused list-icon UI
gate passed 10/10 across a packaged restart; the analyzer-backed Debug x64
build completed with zero warnings; and x64 plus ARM64 Native AOT published
cleanly.

**Shipped**
- Added a Microsoft To Do-style emoji button directly beside editable user-list
  titles. Its localized flyout exposes 36 preset emoji in a stable six-column
  grid, keeps rename mode active while open, updates the header and navigation
  icon together, and includes a clear action. The existing custom-emoji dialog
  remains available for emoji outside the preset catalog.
- Added a derived incomplete-task count for every persisted list. Counts include
  active root tasks only, exclude child steps, completed tasks, and soft-deleted
  tasks, and appear in zero-hidden badges for both user lists and the fixed
  default Tasks list.
- Refreshes navigation counts after create, complete, uncomplete, delete, move,
  import, sync, and restart paths. Stale overlapping refreshes are discarded.
- Added localized picker names/tooltips, count-aware navigation accessibility
  names, stable automation IDs, focused data coverage, and packaged UI coverage.
- Updated PLAN.md, the visual and data-model contracts, and ADR-009 for the
  title-adjacent picker and query-derived count semantics.

**Verification**
- `dotnet test Wintodo.sln -p:Platform=x64 -warnaserror --no-restore`: 101 passed
  (Core 50, Data 42, Sync 9).
- `BuildAndRun.ps1 -SkipRun`: Debug x64 passed with zero warnings and errors.
- `tests/ui/run-list-icon-gate.ps1`: 10/10 passed, including the default Tasks
  badge, user-list two/zero/one transitions, title picker selection, header/nav
  propagation, custom validation, restart persistence, and removal. Visual QA
  found no clipping or overlap. Artifacts:
  `tests/ui/artifacts/list-icon/run-20260804-094855`.
- `scripts/Publish-Aot.ps1 -OutputDirectory publish/aot-title-icon-counts`: x64
  is 16.56 MB executable / 211.24 MB layout; ARM64 is 17.14 MB / 216.20 MB.
  Both completed without trim/AOT warnings; summary is
  `publish/aot-title-icon-counts/summary.json`.
- Static review found no new legacy Binding, converter, reflection,
  code-behind Click/Tapped handler, UWP XAML namespace, missing explicit x:Bind
  mode, or missing AutomationId on the new interactive surface.

**Deviations from PLAN.md**
- None beyond the already accepted owner-directed emoji parity extension in
  ADR-009. The picker and counts follow the existing Microsoft To Do navigation
  and inline-title patterns.

**Known issues carried forward**
- M13 live Radicale/Nextcloud interop, the conflict dialog UI row, M9's open
  10-minute idle sample, the visible taskbar badge/reboot reminder checks, the
  M8 Narrator listening check, and ARM64 runtime verification remain unchanged.

## Post-M13 — Startup navigation pane repair          2026-08-04

**Gate:** PASS — the production-data startup reproduction renders the expanded
pane correctly; the shell responsive gate passed 10/10; the list-icon restart
gate passed 10/10; and the analyzer-backed Debug x64 build completed with zero
warnings.

**Shipped**
- Replaced competing manual `PaneDisplayMode`/`IsPaneOpen` visual-state setters
  with NavigationView's built-in `Auto` mode at the existing 640/900 DIP
  thresholds. This prevents a restored list selection from leaving compact
  item templates inside the 300 DIP expanded-pane reservation during startup.
- Retained the existing visual states for shell padding, detail placement,
  footer commands, and the minimal-mode toggle button.
- Extended the persisted emoji-list restart gate to require a visible,
  nonzero-sized navigation label, not merely a discoverable list item.

**Verification**
- `BuildAndRun.ps1 -SkipRun`: Debug x64 passed with zero warnings and errors.
- `tests/ui/m2-shell.ps1`: 10/10 passed at wide, 656 DIP compact, and 640 DIP
  minimum widths. Screenshots in `tests/ui/artifacts/m2` show correct content
  bounds and pane behavior.
- `tests/ui/run-list-icon-gate.ps1`: 10/10 passed across restart with the new
  visible-label assertion. Artifacts:
  `tests/ui/artifacts/list-icon/run-20260804-102531`.
- Direct production-data startup capture confirms the original failure no
  longer reproduces: `tests/ui/artifacts/m2/09-real-startup-auto-pane.png`.

**Deviations from PLAN.md**
- None. The repair uses NavigationView's supported adaptive display mode and
  preserves the approved navigation structure and breakpoints.

## Post-M13 — Fixed-category header icons          2026-08-04

**Gate:** PASS — the analyzer-backed Debug x64 build completed with zero
warnings, and the responsive shell UI gate passed 10/10.

**Shipped**
- Added the matching Fluent navigation glyph beside the page title for My Day,
  Important, Planned, All, Completed, and the pinned default Tasks list.
- Reused the existing 44 DIP header icon slot so fixed glyphs and editable-list
  emoji align identically. Search and Settings remain text-only, and the task
  count stays directly adjacent to the title.
- Kept fixed glyphs decorative in the accessibility tree; the localized list
  title remains the single accessible page heading.
- Updated the header design contract with fixed-category icon behavior.

**Verification**
- `BuildAndRun.ps1 -SkipRun`: Debug x64 passed with zero warnings and errors.
- `tests/ui/m2-shell.ps1`: 10/10 passed at wide, compact, and minimum widths.
- Visual QA confirmed Home, Brightness, and FavoriteStar headers plus the
  unchanged custom-emoji header/count layout. Artifacts:
  `tests/ui/artifacts/m2/15-fixed-header-my-day.png` through
  `tests/ui/artifacts/m2/18-custom-header-preserved.png`.

**Deviations from PLAN.md**
- None. The change makes the centre-pane header follow the fixed navigation
  categories already specified by the Microsoft To Do parity design.

## Post-M13 — Fixed-category counts and appearance          2026-08-04

**Gate:** PASS — the full x64 test suite, analyzer-backed Debug build, clean
restart persistence check, and responsive shell UI gate all passed.

**Shipped**
- Removed task counts from every page header and removed the My Day header
  glyph. Navigation now shows zero-hidden counts for My Day, Important,
  Planned, All, Completed, Tasks, and user lists.
- Replaced the All list glyph with an infinity symbol in both navigation and
  the page header.
- Enabled the existing background picker for fixed categories and persisted
  each selection in settings.
- Tinted fixed-category navigation and header glyphs with their semantic or
  selected background colour. Added an Appearance toggle to return these
  glyphs to the neutral foreground.
- Added a single aggregate smart-count query, refresh propagation, localized
  count-aware accessibility names, automation IDs, and focused data coverage.

**Verification**
- Focused smart-list and persisted-list count tests: 2/2 passed.
- `dotnet test Wintodo.sln -p:Platform=x64 -warnaserror --no-restore`: 102 passed
  (Core 50, Data 43, Sync 9).
- `BuildAndRun.ps1 -SkipRun`: Debug x64 passed with zero warnings and errors.
- Clean packaged restart preserved the enabled icon-tint preference and restored
  fixed-category counts and glyph colours.
- `tests/ui/m2-shell.ps1`: 10/10 passed at wide, compact, and minimum widths.
- Direct UI Automation verified My Day without a header glyph/count, zero-hidden
  fixed-category badges, the All infinity glyph, background-driven tinting, and
  the fixed-category tint preference. Screenshots:
  `tests/ui/artifacts/m2/21-fixed-category-header-tint.png` through
  `tests/ui/artifacts/m2/26-restart-my-day.png`.
- `git diff --check`: passed.

**Deviations from PLAN.md**
- None. This extends the existing list-theme and navigation-count behavior to
  the fixed categories requested by the owner.

## Post-M13 — Unified navigation count badges          2026-08-04

**Gate:** PASS — the analyzer-backed Debug build, full x64 test suite, list-icon
interaction gate, and responsive shell gate all passed.

**Shipped**
- Replaced the smart-category default circular badges and the persisted-list
  custom badge implementation with one shared neutral rectangular `InfoBadge`
  style for every navigation count.
- Reverted All to the original Fluent List glyph after visual review so its
  weight, bounds, and rendering match the other fixed-category icons.
- Applied one 8-DIP fixed-category end-inset token so smart, default, and user-list
  count badges share the same right-edge alignment.
- Updated the navigation design contract to require one count-badge treatment.

**Verification**
- `BuildAndRun.ps1 -SkipRun`: Debug x64 passed with zero warnings and errors.
- `dotnet test Wintodo.sln -p:Platform=x64 -warnaserror --no-restore`: 102 passed
  (Core 50, Data 43, Sync 9).
- `tests/ui/run-list-icon-gate.ps1`: 10/10 passed, including default/user-list
  count transitions and their preserved automation IDs.
- `tests/ui/m2-shell.ps1`: 10/10 passed at wide, compact, and minimum widths.
- Visual QA confirmed one aligned expanded-pane count column, no compact-pane
  badge/icon overlap, and matching Fluent List glyphs in navigation and header.
  Screenshots: `tests/ui/artifacts/m2/31-aligned-badges-final.png` and
  `tests/ui/artifacts/m2/32-all-list-glyph.png`.

**Deviations from PLAN.md**
- None. This corrects visual inconsistency in the existing count presentation.

## Post-M13 — Detail editor Enter-key isolation          2026-08-04

**Gate:** FOCUSED PASS — the analyzer-backed Debug x64 build completed with zero
warnings, all 102 Core/Data/Sync tests passed, and the new Enter regression plus
the following title/note/importance/My Day flow passed in the packaged app.

**Shipped**
- Scoped the task-list Enter accelerator away from focused text editors so
  list-level Enter handling cannot claim input from the detail editors.
- Suppressed `NavigationView.SelectionChanged` while navigation items are
  rebuilt, preserving the selected list and open detail pane during count
  refreshes.
- Limited count refreshes to completion, importance, due-date, and My Day field
  changes. Title, note, reminder, recurrence, attachment, and step edits no
  longer rebuild navigation because they cannot affect a navigation count.
- Extended the M4 UI gate to verify Enter preserves both the open detail pane
  and unsaved title/note text, while the existing next-step flow still verifies
  Enter adds a step without dismissing the pane.

**Deviations from PLAN.md**
- None. This is a focused keyboard interaction repair for the existing M4
  detail-pane contract.

**Verification**
- `BuildAndRun.ps1 -SkipRun`: Debug x64 passed with zero warnings and errors.
- `BuildAndRun.ps1 ... /p:Configuration=Release -SkipRun`: Release x64 passed
  with zero warnings and errors.
- `dotnet test Wintodo.sln -p:Platform=x64 -warnaserror --no-restore`: 102
  passed (Core 50, Data 43, Sync 9).
- `tests/ui/run-m4-gate.ps1`: the new Enter regression, detail editing/actions,
  recurrence, and all next-step additions passed. The broader historical gate
  remains red on unrelated drag-reorder and file-picker automation; the open
  picker then contaminated the final accessibility and Escape checks. Artifacts:
  `tests/ui/artifacts/m4/run-20260804-131305`.

## Post-M13 — Pane footer list and group composer          2026-08-06

**Gate:** NOT RUN — UI gates were deliberately skipped for this change at the
requester's instruction. The analyzer-backed Debug x64 build completed with zero
warnings and every flow below was verified by hand in the packaged app.

**Shipped**
- Replaced the stacked name box with an in-place composer: choosing New list or
  New group turns the footer's action row into a 40px card carrying a leading
  icon and a chrome-free text box, so the pane keeps one action row in every
  state instead of growing a detached field above the buttons.
- Hid the action buttons through a wrapper element while a composer is open. The
  responsive visual states already own each button's own `Visibility`, and two
  owners on one property fight.
- Added commit-or-revert on losing focus, matching the inline list rename.
  Leaving the window is excluded: focus lands on nothing inside the app there, so
  a half-typed name survives an alt-tab.
- Returned focus to the originating button once a composer closes. Without a
  landing spot focus flew to the next tab stop, where the key-up half of the
  committing Enter press opened Settings.
- Swapped the hand-drawn group mark for the `NewFolder` Segoe Fluent glyph, and
  the New list mark from a 20px `SymbolIcon` to a 16px `FontIcon`, so both footer
  icons share one weight and follow the button foreground in every visual state.
- Dropped `TextControlThemeMinHeight` to zero for the composer boxes. A text box
  lays its single line out at the top of whatever height it gets, so the theme's
  32px floor left the text and placeholder riding about 3px above the centre of
  the row.

**Deviations from PLAN.md**
- None. This is presentation and keyboard-focus work on the existing navigation
  pane contract.

**Known gap**
- Groups can still only be created. `ITaskStore.DeleteGroupAsync` exists but
  nothing in the UI calls it, and there is no rename either, so a group made by
  mistake cannot be removed.

**Verification**
- `BuildAndRun.ps1 -SkipRun`: Debug x64 passed with zero warnings and errors.
- By hand in the packaged app: create by Enter, revert by Escape, commit by
  clicking away, group creation, the composer surviving window deactivation, and
  focus returning to the button afterwards. Alignment was measured from window
  captures rather than judged by eye — the caret centre moved from 3px above the
  card centre to within half a pixel of it.

## Post-M13 — AI-friendly repo docs and toolchain 0.7          2026-10-10

**Gate:** PASS for this change. `dotnet build Wintodo.sln` Debug and Release x64
with `-warnaserror` completed with zero warnings; `dotnet test` passed 102/102
(Core 50, Data 43, Sync 9); `BuildAndRun.ps1` built and launched the packaged
app through WinApp CLI 0.7.1 project mode against a scratch database, and the M0
smoke suite passed 4/4 against it; and `scripts/Publish-Aot.ps1 -Platforms x64`
published Native AOT with zero warnings (16.68 MB binary, 212.20 MB publish
folder). Feature UI gates (M4–M8, M13) were not re-run:
the only app-code change is a behaviour-preserving extraction in
`WindowsIntegrationService`.

**Shipped** ([ADR-010](adr/ADR-010-ai-friendly-repo-docs.md))
- `AGENTS.md` rewritten as a short, agent-neutral entry point (read order,
  commands, definition of done, hard rules, where-things-are); `CLAUDE.md`
  imports it. Mandatory per-session reading drops from about 110 KB to
  `AGENTS.md` + `ARCHITECTURE.md` + this summary.
- New `ARCHITECTURE.md` describing the code as built, with a known-divergences
  table against `PLAN.md` §3/§5/§6.
- `docs/README.md` index; `docs/adr/README.md` index and template; ADR-001…007
  moved verbatim out of `PLAN.md` §2; `docs/guides/` with build-and-run,
  testing, migrations, performance and ai-tooling guides.
- `PLAN.md` keeps scope, §7 budgets and milestones; §0, §2, §4, §5 and the §10
  XAML risk now point to the new docs. Section numbers unchanged.
- This file gained the "Current state" summary above; the stale "no milestones"
  placeholder was removed.
- win-dev-skills v0.7.1 vendored into `.agents/skills/` and mirrored into
  `.claude/skills/` by the new `scripts/Update-AgentSkills.ps1`.
- WinApp CLI upgraded 0.5.0 → 0.7.1 on the owner's machine (owner approved).
  `Microsoft.Windows.SDK.BuildTools.WinApp` 0.5.0 → 0.7.1.
- The copied `analyzer/` DLL and its `Directory.Build.props` wiring were
  replaced by the `Microsoft.Windows.SDK.BuildTools.WinUIAnalyzer` 0.7.1 NuGet
  package, so plain `dotnet build`, `winapp run`, the IDE and CI all run it.
- `BuildAndRun.ps1` is now a thin wrapper over project-mode `winapp run`
  (upstream 0.7 removed the old wrapper). Old `-SkipRun` / `-UseMSBuild` flags
  are gone; use `dotnet build` or `--no-launch`.
- `.mcp.json` registers the Microsoft Learn MCP server.
- `.github/workflows/ci.yml`: x64 build with warnings as errors plus the three
  xunit projects on `windows-latest`.
- Removed an empty stray `Microsoft.PowerShell.Core/` folder from the repo root.

**Deviations from PLAN.md**
- **WUI1001 suppressed** — the newer analyzer flags
  `ToastNotificationManager.CreateToastNotifier()` and recommends
  `AppNotificationManager`, which has no scheduling API. Scheduled reminder
  toasts are the deliberate M7 design (`PLAN.md` M7, `AGENTS.md` allows
  `Windows.UI.Notifications`). Both call sites now go through one
  `CreateScheduledToastNotifier()` helper with a scoped `#pragma` and comment.
  Remove the suppression if the Windows App SDK ships a scheduling API.
- The repo-wide rule "suspect the last-edited `.xaml` on a silent build failure"
  was retired: the underlying XAML-compiler bug is fixed in Windows App SDK
  2.1.3 and later.

**Known issues carried forward**
- ~~CI has not run on GitHub yet.~~ First run (commit `7fec1b6`, run 38045772106)
  passed: build with warnings as errors and 102/102 tests on `windows-latest`.
- Unchanged: M6 hand import, M7 reboot/badge checks, M8 Narrator check, M9
  +10 min sample and ARM64 runtime, M13 live-server rows.

## Post-M13 — Stack and library upgrades          2026-10-10

**Gate:** PASS. Debug and Release x64 builds with `-warnaserror`: zero warnings.
`dotnet test` 102/102 on xunit v3 / Microsoft Testing Platform, with TRX and
coverage reports produced. `scripts/Publish-Aot.ps1 -Platforms x64`: Native AOT,
zero warnings, 16.69 MB binary, 220.18 MB publish folder (was 212.20 MB; the
Windows App SDK 2.5 runtime is larger; budget is ≤ 260 MB). M8 UI gate 14/14 on
the Debug x64 build. Other UI gates and `Measure-Perf.ps1` were not re-run.

**Shipped**
- .NET SDK 10.0.302 → 10.0.401 (runtime 10.0.12), installed on the owner's
  machine and pinned in `global.json`. .NET 11 is RC and STS, so the app stays on
  the .NET 10 LTS line.
- `Microsoft.WindowsAppSDK` 2.3.1 → 2.5.1 (bug fixes behind runtime-compatibility
  switches; no breaking changes in the 2.4 / 2.5 release notes).
- `Microsoft.Windows.SDK.BuildTools` 10.0.28000.2526 → .2705;
  `Microsoft.Data.Sqlite` 10.0.10 → 10.0.12.
- Tests moved from xunit 2.9.3 (final v2 release) to `xunit.v3` 4.0.2 on
  Microsoft Testing Platform. `global.json` opts `dotnet test` into MTP; test
  projects are `OutputType=Exe`. `Microsoft.NET.Test.Sdk`,
  `xunit.runner.visualstudio` and `coverlet.collector` (VSTest-only) are replaced
  by `Microsoft.Testing.Extensions.CodeCoverage` 18.12.0 and
  `Microsoft.Testing.Extensions.TrxReport` 2.5.1. CI now runs
  `dotnet test --solution … --report-trx --coverage`.
- xunit v3's analyzer rule xUnit1051 (pass `TestContext.Current.CancellationToken`)
  is fixed at all 307 call sites, not suppressed; 37 of them use a named
  `cancellationToken:` argument because optional parameters precede it.
- Already current, unchanged: `CommunityToolkit.Mvvm` 8.4.2,
  `CommunityToolkit.WinUI.Controls.*` 8.2.251219 (8.3 is preview only),
  `SQLitePCLRaw.bundle_e_sqlite3` 3.0.5, WinApp CLI / build tools / analyzer 0.7.1.

**Deviations from PLAN.md**
- None. PLAN §3 already allowed "2.3.1+ stable"; the stack table now records the
  current versions and the test runner.

**Known issues carried forward**
- The .NET SDK installer asked for a reboot; builds and tests already run on
  10.0.401.
- Unchanged: M6 hand import, M7 reboot/badge checks, M8 Narrator check, M9
  +10 min sample and ARM64 runtime, M13 live-server rows.

## 2026-10-10 — M9 harness repair, AOT crash fix, idle gate blocked

**Gate: BLOCKED, not closed.** The exact requested command,
`./scripts/Measure-Perf.ps1 -Milestone M9 -Builds AOT`, published x64 cleanly,
then stopped before any runtime matrix sample: the old VSTest filter selected
zero tests under Microsoft Testing Platform. Artifact:
`tests/ui/artifacts/perf/20261010-104850/data-access.log`.

The harness now uses MTP project/filter arguments and live output, appends
rather than overwrites previous PERF rows, and returns failure after preserving
a complete measured matrix when a budget fails. Verified the actual 5,000-task
seed, parsed query/search output, monotonic-growth and +10 MB rejection checks,
and repeat appends against an ignored copy of PERF.md. No budget changed.

The idle precondition could not be met: repeated host CPU observations were
76–100%, with Zed, ingest tests, rustc, Windows Search and other workloads
active. The owner was asked to pause workloads; no idle-ready reply arrived.
No +2 s, +30 s, +10 min or scroll sample was taken, no new matrix row was
fabricated, and no leak conclusion is possible. All three datasets remain
pending; rerun the full command on an otherwise idle host. ARM64 runtime perf
is **not measured** on this x64 machine.

The published x64 AOT M8 attempt failed 13/14 checks after a startup crash
(`tests/ui/artifacts/m9-aot/run-20261010-105453`). Attached `winapp run
--debug-output` diagnosed `Argument 'source' is not a supported vector` at
`ItemsRepeater.ItemsSource` for `TaskListViewModel.ListIconChoices`. Changed
that source to the existing `IList<object>` vector pattern and made its item
class partial for CsWinRT. No XAML or user choices changed. Clean AOT republish:
16.69 MB executable, 220.17 MB layout (under the 260 MB size ceiling).
The AOT M8 rerun passed **14/14 automated checks**:
`tests/ui/artifacts/m9-aot/run-20261010-110036/results.json`.

Validation: requested x64 warnings-as-errors build clean; unit tests **102/102**
(Core 50, Data 43, Sync 9). Debug M8 automation also passed 14/14 before the
fix; final Debug gate is recorded with the M10 entry. Reviewed both suites'
six screenshots: settings capture shows the shell, and the background capture
does not visually prove the chosen raster. These visual coverage gaps and the
manual Narrator check remain open; 14/14 automation is not full visual signoff.
`winui-code-review` of the targeted collection change found no issue above
informational. Existing uncommitted settings edits were preserved and excluded
from this milestone commit.

## 2026-10-10 — M10 unsigned packaging groundwork

**Scope: groundwork shipped; release gate OPEN.** Started after M9 was recorded
as blocked on the required idle window, as authorized by the owner.

Reviewed `Package.appxmanifest`: only `runFullTrust`, no
`broadFileSystemAccess`. Toast COM and optional startup extensions retained.
Name `5826186B-4750-4C22-BC50-B5DD1EED9CA5`, publisher `CN=AppPublisher`, app
name and version unchanged. Final name/publisher remain the owner's decision.

CI now accepts `v*` tag pushes and has a separate x64/ARM64 release matrix,
after build/test succeeds. It verifies target MSVC tools, AOT-publishes through
`Publish-Aot.ps1`, builds unsigned MSIX using the centrally pinned restored
WinApp CLI, and uploads architecture-specific packages and size summaries.
No signing credentials, certificate trust, app installation or GitHub Release
publication in CI. Tag workflow execution is **not measured/not run** locally;
no tag was created. Validated YAML trigger/condition/matrix and PowerShell
syntax, and ran the real local publish/package commands for both architectures.

CLI 0.7.1 packaging without explicit AOT properties hit CsWinRT IL2081 trim
errors. Explicit `PublishAot=true`, `SelfContained=true`, `PublishTrimmed=true`,
`PublishReadyToRun=false` and warnings-as-errors packaged cleanly; those are
recorded in CI and `docs/guides/packaging.md`, with no warning suppression.
Both package payloads were inspected: matching PE architecture, no managed CLR
header, PRI present, unchanged placeholder identity, only `runFullTrust`, no
signature. Unsigned x64 MSIX **54.07 MB**, ARM64 **52.56 MB**. AOT layouts:
x64 **220.17 MB**, ARM64 **225.69 MB**, both below the 260 MB size ceiling;
ARM64 runtime performance is **not measured**.

Generated an ignored local test certificate matching the placeholder publisher
and signed a separate x64 package copy successfully (**54.09 MB**). Certificate
was not installed/trusted; no install/uninstall gate attempted. Production
signing, final Store assets, clean-VM install/launch and uninstall cleanup are
**pending**, not passed. No accepted ADR or budget was changed.

Final requested checks: `dotnet build Wintodo.sln -p:Platform=x64 -warnaserror`
passed with zero warnings/errors; `dotnet test Wintodo.sln -p:Platform=x64`
passed **102/102**, zero skipped; `tests/ui/run-m8-gate.ps1` passed **14/14
automated checks** (`tests/ui/artifacts/m8/run-20261010-110304/results.json`).
All six final screenshots reviewed; the existing settings/background visual
coverage gaps recorded in M9 persist, so no full visual gate claimed.
`winui-code-review` of the targeted fix found no issue above informational.
Existing settings/CodeGraph working-tree changes excluded from both commits.

## 2026-10-10 — M8 follow-up: composer stays usable with detail open

Opening the inline detail pane left only 112 px for the task title in the
expanded composer. Added composer-width visual states: below 880 DIPs, the
inline list/date/reminder/repeat chips move to one localized Task options
button with native submenus, while the title and Add remain on the same
48 px row. Inline chips return at wider widths; value labels are capped at
72 DIPs. Drafts and option selections survive resizing. Existing commands,
quick choices and Clear actions are reused; no dependency or model change.
SizeChanged only selects a VisualState; visual properties stay in XAML.
Updated DESIGN §3.2 and the testing guide. The M9 performance task remains
owner-deferred and was not resumed.

Validation: x64 warnings-as-errors build clean; 102/102 unit tests, zero skips;
x64 Native AOT publish clean. The new `run-composer-layout-gate.ps1` passed
3/3 checks in Debug (`artifacts/composer/run-20261010-112948`) and AOT
(`artifacts/composer/run-20261010-113025`): usable input with detail open,
compact menu reachability and scheduled task creation, narrow/wide resize
with draft preservation. All eight focused screenshots reviewed: no clipping
or overlapping composer controls at the tested widths. Initial focused runs
found test setup issues (detail already closed after commit, focus remaining
in a collapsed composer, popup foreground targeting, startup window timing);
the harness now captures the main HWND, waits for startup and changes focus
before reopening the composer. Those failed artifacts are retained.

Full M8 first attempt failed 9/14 checks, beginning with keyboard row
activation (`artifacts/m8/run-20261010-112733`). Repeated with one explicit
WINAPP_UI_WORKFLOW_ID after the other run completed, without changing app
code: **14/14 automated checks passed** (`artifacts/m8/run-20261010-113116`).
This supports desktop-input contention as the cause but does not prove it.
Manual Narrator listening and the existing settings/background screenshot
coverage gaps remain open; no complete manual gate is claimed.
`winui-code-review` of the composer change found no issue above informational:
explicit x:Bind modes, PropertyChanged text binding, localized accessible
names, theme resources, command actions, 4 px spacing and no reflection.
Existing uncommitted settings/CodeGraph edits were preserved. The new composer
strings are added alongside the owner's existing Resources.resw edits.

## 2026-10-10 — M8 follow-up: clear stale My Day startup selection

Reproduced the owner's double-highlight report after restoring Completed:
UI Automation reported **My Day IsSelected=True and Completed IsSelected=True**,
with **HasKeyboardFocus=False** on both, even after moving the pointer away.
It was a stale selection flag, not keyboard focus or an ordinary hover.
My Day had `IsSelected="True"` locally in XAML; startup then assigned the saved
item through `NavigationView.SelectedItem`. Removed the local flag so
`ShellPage.InitializeAsync` owns initial selection. The existing fresh-database
fallback to My Day remains unchanged. No control/template/dependency changes.

Added `run-navigation-startup-gate.ps1`: fresh My Day selection, changing to
Completed, restoring Completed across process restart, and hover/leave all
assert exactly one selected fixed category. **4/4 passed**, with selection and
focus properties saved alongside screenshots under
`tests/ui/artifacts/navigation/run-20261010-114120`. All four screenshots
reviewed: the extra My Day highlight is gone. Initial harness attempts used
the editable-title selector for smart lists and encountered foreground/focus
safeguards; corrected to the static page title and captured main HWND. Their
failed artifacts remain available. Product fix stayed one XAML-line removal.

Validation: x64 warnings-as-errors build clean; **102/102** unit tests with
zero skipped; M8 **14/14 automated checks** passed at
`tests/ui/artifacts/m8/run-20261010-114153`. All six M8 screenshots reviewed;
existing settings/background capture coverage and manual Narrator listening
remain open. `winui-code-review` found no issue above informational in the
one-line change. Docs describe startup selection ownership. Existing composer
and owner settings/CodeGraph changes preserved; no commit or push performed.
M9 performance remains owner-deferred.

## 2026-10-10 — M8/M13 polish batch reviewed for commit

Owner authorized committing and pushing all pending work, including the
composer responsive layout, single startup navigation selection, CalDAV
Configure dialog/settings action sizing, and CodeGraph ignore-all policy.
Generated databases, certificates, builds and test artifacts stay ignored.

Final review corrected the pending CalDAV dialog to use a RelayCommand for
Configure, explicit two-way credential bindings (PropertyChanged on TextBox),
view-model busy state, password clearing on dismissal, and a guaranteed async
deferral completion. Native dialog buttons receive stable AutomationIds via
the popup tree. Removed raw FontSize from the touched settings action icons.
The connection command and PasswordVault storage remain unchanged.

Updated M13 UI coverage for Configure, cancel/reopen draft preservation,
password clearing, failed connection/retry and optional `-Aot` runs. The first
attempt failed 7/11 because native dialog button IDs were not assigned from
the popup tree (`artifacts/m13/run-20261010-114700`); the error-path check in
that older harness could also mask a prior CLI failure. Corrected the ID
lookup and enabled native-command failure propagation within each check.
Rerun **11/11 passed** in Debug (`artifacts/m13/run-20261010-115017`) and AOT
(`artifacts/m13/run-20261010-115221`). All ten M13 screenshots reviewed, including
credential and error states. No visual clipping in the tested dialog states.

Final validation: requested x64 warnings-as-errors build clean, **102/102** unit
tests with no skips, x64 AOT publish clean, M8 **14/14 automated checks**
(`artifacts/m8/run-20261010-115059`, all six screenshots reviewed). Prior focused
composer **3/3 Debug + 3/3 AOT** and navigation startup **4/4** results remain
recorded above. `winui-code-review` found no issue above informational in the
final diff. Manual Narrator, live-server convergence, ARM64 runtime perf and
M10 release gates remain open; M9 perf is explicitly owner-deferred.

## 2026-10-10 — UX-01 — Dates and times in the UI language

Implemented language-matched formatting: `App_FormattingCulture` in the
MRT-resolved en-US resources sets `DisplayCulture.Current` before view models
and Windows integration are created, including background/toast activation.
Missing or invalid tags fall back to `CurrentUICulture`. All 39 user-visible
`CurrentCulture` uses now read this culture; the sole remaining use is the
commented regional week-start calculation reserved for UX-02. Invariant parsing,
storage and notification payload serialisation are unchanged. Current toast
text already comes from resources and has no date formatter; the jump-list
formatting now uses display culture too. DESIGN §11 records the rule.

Extracted pure Created/list-due/detail-due helpers and culture resolution into
Core Presentation, keeping translated strings in App. Added 17 regression
cases covering Ukrainian/German regional formats, relative-date boundaries,
weekday/month labels, translated tags and missing/invalid fallback. Debug and
Release x64 warnings-as-errors builds passed with zero warnings; all 119 unit
tests passed (Core 67, Data 43, Sync 9; zero skipped). `winui-code-review` of
the changed code found no issue above informational; UX-01's explicit display
culture policy takes precedence over the skill's generic CurrentCulture advice.
No XAML, model, storage or dependency changes.

M4's new English Created assertion passed on a uk-UA regional/UI-culture host.
Updated M4 date/recurrence expectations to en-US and repaired calendar lookup
(result cap could hide day numbers behind uid matches) and file-picker lookup
(the picker can be hosted by the app rather than PickerHost). Assertions were
preserved. Initial run: 4/9; first retry: 8/9; final retry: 8/9. The remaining
step drag failed to reorder the rows in each run; experimental coordinates were
removed, with before/after UIA evidence retained in artifacts. Per the UI skill's
two-retry limit, no further full runs were attempted. Restart phase was not
reached. Latest evidence: `tests/ui/artifacts/m4/run-20261010-122129`; screenshot
review confirms English Created, reminder and recurrence labels. The unrelated
step-drag issue is in UX-PLAN's parking lot; UX-01 stays in progress until the
full required M4 gate passes.

M8 passed 14/14 automated checks in
`tests/ui/artifacts/m8/run-20261010-121746`. All six PNGs were reviewed: relevant
app layout/text states showed no new clipping; the settings image captured a
transition and an external desktop overlay partly covered the dialog captures,
so those existing capture limitations are retained. High-contrast issues already
scheduled as UX-04 remain. Windows Sandbox is disabled on this machine, so gates
ran locally with scratch databases. No Windows regional/language setting was
changed. Native AOT runtime, ARM64 and German desktop UI were not rerun; German
formatting is covered by the new unit tests. M9 remains owner-deferred.

## 2026-10-10 — UX-01 — M4 blocker resolved and package completed

Owner authorized investigating/fixing the remaining M4 step drag, closing UX-01
and committing the combined work. The focused probe reproduced the unchanged
UI and database order using M4's original gesture. Temporary event traces proved
that container-level `CanDrag=true` started a standalone element drag: the
ListView's native reorder path received no DragEnter/DragOver and completion
returned None. Removing the per-container drag/drop overrides let the ListView
own the operation; traces then showed accepted Move and SQLite persisted the new
sort order. A plain `List<object>` still left visible rows stale. The final fix
uses `ObservableCollection<object>` for Steps, adds/removes in place, and leaves
container AutomationIds/names intact. Loading another task replaces its source
as before. Temporary traces and trial changes were removed. DESIGN §5 records
this native ListView ownership requirement; no new interaction pattern or ADR.

The full M4 gate passed on the first final run: 9/9 phase-one checks plus the
restart round-trip, including completed-step order/status, title/note, due date,
biweekly recurrence, reminder, My Day, attachment persistence/removal and pane
closure. Evidence: `tests/ui/artifacts/m4/run-20261010-124453`. Both screenshots
reviewed: completed Second step stays first before and after restart; English
Created, due and recurrence labels remain legible without new clipping.
The original drag coordinates and behavior assertions were preserved.

Final Debug and Release x64 warnings-as-errors builds: zero warnings/errors.
All 119 unit tests passed with zero skipped (Core 67, Data 43, Sync 9), including
17 new UX-01 culture/date cases and the existing M4 store persistence test.
M8 rerun: 14/14 automated checks passed in
`tests/ui/artifacts/m8/run-20261010-124559`. All six PNGs reviewed: dialog and
high-contrast layout remain legible; the existing Settings capture still shows
the transition state, and UX-04's already-known contrast issues remain scheduled.
`winui-code-review` found no issue above informational in the final changed code.
Only the documented regional FirstDayOfWeek use of CurrentCulture remains;
invariant parsing/serialization, credentials and database schema are unchanged.
No XAML edits, dependencies, Windows feature enablement or perf claims.

The previous UX-01 partial-gate history is retained above. Its parking-lot
blocker is removed and UX-01 is done. Next package: UX-02 Tasks settings.
M9 performance, ARM64 runtime and owner-run manual gates remain deferred/open.


## UX-02 — Settings infrastructure + Tasks          2026-10-10

**Gate:** PARTIAL — Debug x64 warnings-as-errors build clean. Dedicated Settings
gate PASS 9/9 (`tests/ui/artifacts/settings/run-20261010-142634`), including
all-five restart persistence, immediate Delete/Undo, confirmation/cancel,
row/detail starring, configured reminder time, Planned grouping, calendar week
start and zero-error authored-control accessibility audit (27 controls).
All ten Settings PNGs reviewed: new cards, focus, reminder/calendar and dialog
states are legible. Existing top-of-scroll partial Appearance row and tooltip
captures are scroll/capture states, not new layout defects.

**Shipped**
- Shared Core `TaskPreferences`: typed defaults/validation, notifications,
  ordered setting saves and visible persistence errors.
- Tasks SettingsCards for confirm before delete (true), default reminder time
  (09:00), regional/explicit week start, add new to top and move starred to top
  (both false); values live in the existing settings table.
- Task delete retains Undo with confirmation off. Reminder picker and
  tomorrow/next-week shortcuts consume the configured time. Planned and both
  calendar pickers consume week start.
- Atomic store ordering options: root tasks in manual lists, both directions;
  no setting reads inside the store. Row/detail updates reposition immediately.
- Eleven new unit cases (Core 7, Data 4). Isolated full unit run passed 130/130,
  zero skipped. Other runs hit variable existing 5-ms performance assertions,
  and one hit an existing SQLite pool-disposal race; timings recorded in PERF.
- DESIGN §8/§12, architecture and test index updated; no new dependency,
  migration, credential change or ADR.
- Crash investigation found a composer startup/detail-resize COM exception:
  VSM tried to target unloaded `InlineOptions`. Added a narrow guard for the
  deferred setter targets. Attached debug evidence:
  `debug-25796-20261010-172423.log` (winapp dump directory).

**Deviations and open verification**
- Supporting composer crash fix is included because it blocked reminder/restart
  verification. No navigation or design decision changed.
- Composer regression gate remains PARTIAL 1/3: compact options disappear after
  adding a task, then draft/resize checks cannot proceed. Latest evidence:
  `tests/ui/artifacts/composer/run-20261010-143746`. Experimental harness changes
  were reverted; package remains in progress and finding is in UX-PLAN parking lot.
- Changed-code `winui-code-review`: no remaining binding, localization, MVVM,
  SQL or AOT-pattern findings; completion is held by the named UI regression.
- Final unit rerun: 129/130, zero skipped; only My Day timing failed at
  5.041 ms against 5 ms. The earlier isolated 130/130 pass is retained as evidence,
  not substituted for the final result. Native AOT, ARM64 runtime and owner-only
  manual gates were not run.


## UX-03 — Settings: Notifications, Data, About          2026-10-10

**Gate:** PASS — Debug x64 warnings-as-errors build, zero warnings/errors;
137/137 unit tests (Core 79, Data 49, Sync 9), zero skipped. Dedicated notification
settings gate 6/6, M7 automated preflight PASS, M8 14/14.

**Shipped**
- Notifications contains reminder enablement (default true), default snooze
  (10 minutes / 1 hour / tomorrow) and the existing launch-at-login control.
  One Core `NotificationPreferences` instance is shared by Settings and Windows
  integration, loaded before scheduling on regular and background activations.
- Disabling removes scheduled toasts without deleting stored alarms. Re-enabling
  reschedules them. Snooze changes rebuild pending payloads with the selected
  `defaultInput`. Scheduling is queued off the UI callback and serialized by
  the existing refresh gate; setting/scheduling failures show an InfoBar.
- Data shows the resolved database path and file size through `StoreStats`;
  Show in Explorer uses a command with separately passed arguments.
- About retains version, adds the repository link, a package/licence expander
  and a command opening bundled `Assets/ThirdPartyNotices.txt`. No network is
  needed to read notices. Licences come from installed package metadata and
  bundled terms; build/test tools are identified as such.
- Seven new test cases cover notification defaults, parsing, persistence and
  database stats. M7 runner now uses the repository's current MTP test flags.
- DESIGN §12, architecture and testing index updated. No schema migration,
  dependency, credential change or accepted-decision change.

**Evidence and review**
- `tests/ui/artifacts/notification-settings/run-20261010-151409`: six passing
  checks; actual scheduled-toast XML proves removal/restoration and all snooze
  defaults, including restart. Accessibility audit: 33 controls, zero errors.
- `tests/ui/artifacts/m7/run-20261010-151102`: UI + schedule-tag/badge preflight.
- `tests/ui/artifacts/m8/run-20261010-151445`: 14/14, all six PNGs reviewed.
  Existing high-contrast colours remain UX-04 work; Settings screenshot captures
  a navigation transition, so dedicated screenshots provide section evidence.
- Dedicated images reviewed, including actual licence list visibility. The
  list extends below the viewport in its scrolling page; Data/About controls
  and list text are legible. Earlier header-only expander implementation was
  replaced with the working ItemsSource/ItemTemplate pattern.
- `winui-code-review`: no findings above informational in changed code.

**Deviations / carried forward**
- Owner explicitly approved proceeding despite UX-02's open broader gates;
  its composer regression remains tracked and is not reported as passed.
- WinApp UIA toggle/scroll invocation stalled on this machine; the dedicated
  gate uses clicks and wheel input with value, visibility and schedule assertions.
  The final gate passes without skipping those assertions.
- Full licence texts open from a bundled file, keeping the in-page list compact.
- M7 reboot and toast-action owner checks, Native AOT runtime and ARM64 runtime
  were not run. No performance claim or budget change.

## UX-04 — High-contrast fixes          2026-10-10

**Gate:** PASS — Debug and Release x64 builds with `-warnaserror`, zero warnings
and errors; 137/137 unit tests, zero skipped; expanded M8 17/17.

**Shipped**
- Custom-list dots use WindowText when unselected and HighlightText when
  selected in High Contrast. A callback on each navigation item's IsSelected
  dependency property updates the brush immediately, including rebuilt items.
  Light/Dark retain the selected list palette; emoji icons are unchanged.
- Wide and compact search boxes use a theme-resource border: zero thickness
  in Light/Dark, 1 px WindowText in High Contrast.
- Header icon/title buttons have zero resting border thickness in High
  Contrast. Native focus visuals and contrast adjustments remain enabled.
- M8 now switches all four shipped Windows contrast schemes using their
  localised names, verifies the applied system colours, captures custom lists
  selected/unselected and both header focus states, and restores and verifies
  original flags, scheme and system colours in cleanup. Empty accessibility
  trees and failed captures are errors.
- DESIGN §§1.1, 9.5 and 11 and the testing guide document the changes.

**Evidence and review**
- `tests/ui/artifacts/m8/run-20261010-153423`: 17/17. All 16 contrast images
  reviewed: dots and search borders visible in Aquatic, Desert, Dusk and
  Night sky; header controls borderless at rest with clear focus outlines.
- Authored-control accessibility audits pass with zero missing AutomationIds,
  including selected/unselected contrast states. Existing minimum-hit-target
  checks also pass.
- `winui-code-review`: no findings above informational in changed code;
  selection callback APIs checked against the restored app project. No new
  dependencies, runtime bindings, reflection or user-facing strings.

**Deviations / carried forward**
- Earlier expanded gate attempts failed while the test harness was being
  corrected: SetSysColors alone did not refresh WinUI, a shipped Dusk file
  has an unrelated malformed MenuText value, and legacy scheme names differ
  from current theme-file names. The final run uses actual theme switches and
  validates Window, WindowText, Highlight and HighlightText without skips.
- Native AOT/ARM64 runtime and performance gates were not run for this UI
  patch. UX-02 composer/performance checks and earlier owner-run rows remain
  open; no performance claim or accepted-decision change.

## UX-05 — Hide sync status until configured          2026-10-10

**Gate:** PASS — Debug and Release x64 builds with `-warnaserror`, zero warnings
and errors; 137/137 unit tests, zero skipped; M13 11/11; M8 17/17.

**Shipped**
- The sync footer's Visibility uses an explicit OneWay x:Bind to the existing
  IsSyncConnected account-presence property through ShellPage.BoolToVisibility.
  It collapses before configuration and after disconnect, appears after
  connecting and restores on restart. Settings → Sync remains available.
- M13 asserts footer absence on a fresh database and after a failed connection,
  visibility and Up to date after connecting, restoration on restart and
  absence of both the footer item and its text after disconnect.
- DESIGN §12 and the testing guide document the visibility lifecycle.

**Evidence and review**
- `tests/ui/artifacts/m13/run-20261010-154756`: 11/11, loopback CalDAV;
  disconnected/connected/disconnected-again screenshots reviewed.
- `tests/ui/artifacts/m8/run-20261010-154852`: 17/17; accessibility audits at
  zero missing AutomationIds, all four contrast palettes and original
  appearance restoration pass. Selected-list screenshots reviewed in every
  contrast palette; Settings stays visible with the sync footer collapsed.
- `winui-code-review`: no findings above informational. No new view-model
  state, commands, dependencies, strings, converters or reflection. Existing
  AutomationIds and connected/syncing/error status rendering remain intact.

**Deviations / carried forward**
- Native AOT/ARM64 runtime, live Radicale/Nextcloud convergence and performance
  gates were not run for this visibility patch. UX-02 composer/performance
  checks and earlier owner-run rows remain open. No accepted-decision change.

## UX-06 — Core list presentation extraction          2026-10-10

**Gate:** PARTIAL — Debug and Release x64 builds with `-warnaserror`, zero
warnings/errors; 224/224 tests (Core 149, Data 66, Sync 9), zero skipped;
M5 6/6 plus restart 2/2; M8 17/17. M3 9/10: task drag reorder fails on the
unchanged baseline too. UX-06 remains in progress pending that gate or an
explicit owner exception; no failed row is recorded as passed.

**Implemented**
- Core `TaskGrouping.Build` returns ordered group descriptors and task UIDs
  from already ordered query results. Search list order, active-before-completed
  order, Planned bucket order, completed count/expansion and empty groups match
  the prior implementation. Local date and week boundaries take IClock and the
  resolved week-start preference.
- Core `TaskSorting` owns sort terms and pure comparisons. Data translates
  those closed enum terms into the same SQL ORDER BY expressions, preserving
  SQLite ordering and indexes. Undefined priority/null due terms keep their
  original reverse semantics; completed defaults newest first; persisted id
  ties reverse, while in-place manual insertion keeps equal-order input order.
  SQLite ASCII-only NOCASE and stored date-only ordering have explicit tests.
- Core `TaskMetadataLine.Build` returns unformatted list/due/repeat/My Day parts
  and due-state flags. App keeps resource formatting, accessible names, command
  wiring, cached row objects, selection and completed expansion. TaskListViewModel
  shrank from 1,845 to 1,685 lines (160 fewer).
- 70 Core cases cover bucket/week/local-midnight boundaries, grouping and
  empty/collapsed cases, every sort mode/direction/tie, and current metadata
  order/contexts. Sixteen Data cases compare Core sorting to actual SQLite
  query results. No schema or dependency changes.
- Architecture and testing guide updated. A repeatable M3 runner creates a
  scratch database with confirmation off to exercise its immediate-delete loop.
  M3 assertions remain intact; startup, row-body drag coordinates, focus and
  state waits improve the test's input sequencing.

**Evidence and review**
- Baseline unit suite 137/137; valid baseline M5 under
  `tests/ui/artifacts/m5/run-20261010-155338` passed 6/6 + restart 2/2.
- Post-extraction M5 under `tests/ui/artifacts/m5/run-20261010-155819` passed
  6/6 + restart 2/2; search and Planned screenshots reviewed.
- M8 under `tests/ui/artifacts/m8/run-20261010-160504`: 17/17 with unchanged
  assertions, zero missing AutomationIds and original appearance restored.
  List metadata screenshot reviewed.
- M3 under `tests/ui/artifacts/ux06-m3/run-20261010-160203`: 9/10; only
  reorder fails. Baseline under `tests/ui/artifacts/ux06-baseline-m3/
  run-20261010-155906` also fails reorder (plus older input-sequencing failures).
  Historical post-M8 entry already documented the same reorder failure.
- `winui-code-review`: nothing above informational in extraction code. No new
  XAML, runtime bindings, reflection, UI types in Core or user-visible strings.

**Deviations / carried forward**
- Task sorting was in Data's query builder rather than the App. Core now owns
  the policy; Data retains SQL execution. Localization stays entirely in App,
  so Core returns metadata kinds/dates rather than accepting a culture.
- DESIGN §3.3 reminder/steps/note/attachment subtitle parts were absent before
  this package. Preserve the shipped subset; missing parts are in Parking lot.
- M3 row drag overrides were removed experimentally, without resolving reorder;
  experiment reverted. An initial pair of overlapping M5 baseline runs had
  invalid input interference and were discarded; the serial runs above are
  the evidence. Existing M3 UIA/input and Release settings crashes remain outside
  this behavior-preserving extraction.
- No Native AOT/ARM64 runtime or performance claims. UX-02 composer/performance
  checks and earlier owner-run rows remain open. Unrelated CLAUDE.md edit left
  untouched.

## UX-06 — M3 drag blocker resolved and package completed          2026-10-10

**Gate:** PASS — Debug and Release x64 warnings-as-errors builds, zero warnings
and errors; 234/234 unit tests (Core 159, Data 66, Sync 9), zero skipped;
M3 10/10 plus new restart-order check; M5 6/6 plus restart 2/2; M8 17/17.

**Shipped**
- Fixed grouped task drag reorder. WinUI documents that built-in
  CanReorderItems cannot reorder grouped sources. Custom row containers now
  provide task payloads; the ListView accepts active-row insertion boundaries
  and delegates ordering/persistence to the view model after the drop finishes.
  Completed rows, non-manual lists and external payloads are rejected.
- Added the DESIGN insertion indicator using a theme brush and visual states.
  Added Core TaskReordering boundary logic with 10 cases covering both directions,
  end positions, same-row drops and adjacent no-ops. Existing keyboard ordering
  remains on its prior path; collection stability remains UX-07.
- Fixed M3's drag coordinates: integer conversion prevents Ukrainian decimal
  commas from producing invalid x,y pairs, and native drag failures now throw.
  Clear selection before list F2, which correctly edits a selected task otherwise.
  Original reorder and rename behavior assertions remain intact.
- Added m3-restart.ps1 to prove task 5 stays before task 3 after stopping and
  relaunching the same scratch database. Updated DESIGN and testing guide.

**Evidence and review**
- Initial baseline M3: 8/10 (reorder and selected-task F2 setup). A focused probe
  then showed no drag events for the malformed gesture. Integer coordinates
  and explicit container payloads produced DragStarting, accepted Move, Drop,
  and updated row order. Temporary file traces were removed before final builds.
- Final M3: tests/ui/artifacts/m3/run-20261010-162336; all three screenshots
  reviewed, including restarted order and intact Completed section.
- Final M5: tests/ui/artifacts/m5/run-20261010-162628; all three screenshots
  reviewed. The tracked runner still uses obsolete VSTest flags; an untracked
  copy adapted only its test invocation to --project/--filter-class and x64.
- First M8: tests/ui/artifacts/m8/run-20261010-162430, 16/17; one screenshot
  command failed for the shortcuts dialog bottom. Unchanged rerun:
  tests/ui/artifacts/m8/run-20261010-162703, 17/17. All 21 PNGs reviewed via
  contact sheet with dialog detail reviewed at full size; no new row clipping
  or contrast regressions. The Settings image retains its existing transition
  capture limitation and is not visual proof of Settings content.
- winui-code-review: nothing above informational in the final diff; event
  adapters own pointer geometry/payloads, the view model owns ordering, and
  Core remains free of UI types. No dependencies, schema or new strings.

**Deviations / carried forward**
- The pre-existing grouped drag defect needed a product fix to close UX-06's
  mandatory M3 gate. This restores the specified interaction; no new design
  decision or ADR. The extraction itself retains existing presentation policy.
- Local gates used scratch databases because Windows Sandbox is disabled.
  No Native AOT/ARM64 runtime or performance claims. UX-02 composer/performance,
  M9 owner deferral and manual gate rows remain open. UX-07 is now unblocked.

## UX-07 — In-place task list updates          2026-10-10

**Gate:** PASS — Debug and Release x64 warnings-as-errors builds, zero warnings
and errors; 241/241 unit tests (Core 165, Data 67, Sync 9), zero skipped;
stability 3/3; M3 10/10 plus restart; M5 6/6 plus restart 2/2; M8 17/17.

**Shipped**
- Core SequenceDiff computes insert/remove/minimal retained-key moves via a
  longest increasing subsequence. Six tests exercise 600 generated pairs,
  minimal single-item moves in 10,000 rows, unchanged input and linear append
  of 10,000 initial rows. App applies operations to cached row objects and
  stable group collections; VisibleItems/TaskGroups no longer Clear/refill.
- Observable group metadata and TaskGroupHeader preserve counts, titles,
  accessible names and expansion without resetting CollectionViewSource.
  Hidden headers are collapsed; completed selection expands its group.
- TaskGroupCollection explicitly implements IObservableVector so optimized
  Release accepts grouped sources. Native move notifications are removal then
  insertion after each real mutation. AllowUnsafeBlocks is required only for
  CsWinRT-generated vtables; no handwritten unsafe code, reflection, dependency
  or schema change. Existing IList<object> boundary is retained.
- View coordinates collection mutation with selection/focus preservation and
  bounded viewport restoration, cancelling on new keyboard/pointer input.
  Capture precedes completion state/height changes. Restore first returns the
  saved offset, then corrects the realized unchanged anchor after layout settles.
  Failure paths release synchronization. List switches reset their viewport;
  same-query refreshes preserve it. Alt+Up/Down preview handling avoids native
  ListView navigation consuming the reorder gesture.
- Stability gate seeds 200 tasks, verifies selection near task 100, checks
  Ctrl+I and Alt+Down, completes with Space, verifies scroll within one row,
  queries UIA FocusedElement for the exact completed task ID, then uses Space
  again to prove selection still targets that same task.
- Architecture, DESIGN, testing/performance guides and PERF rows updated.

**Evidence and review**
- Final stability: tests/ui/artifacts/list-stability/run-20261010-174852,
  3/3; anchor delta 10 physical pixels versus a 54-pixel row tolerance;
  completion-focus.json matches the completed task 099. All four screenshots
  reviewed. Earlier failed trials and intermediate passes do not constitute
  final evidence; temporary file diagnostics were removed.
- M3: tests/ui/artifacts/m3/run-20261010-174456, 10/10 plus restart; three
  screenshots reviewed. M5: tests/ui/artifacts/m5/run-20261010-174600, 8/8;
  three screenshots reviewed. Its untracked runner copy adapts the existing
  obsolete VSTest invocation to MTP; behavior assertions are unchanged.
- M8: tests/ui/artifacts/m8/run-20261010-174636, 17/17; all 21 PNGs reviewed
  via contact sheet. No new clipping or contrast regression. Existing Settings
  transition screenshot limitation remains; it is not content visual proof.
- PERF baseline: tests/ui/artifacts/perf/20261010-163503. After:
  tests/ui/artifacts/perf/20261010-172322. 10k scroll 99.584 -> 99.559 fps,
  zero drops/callback allocations in both; queries 1.346 -> 1.071 ms;
  search 1.977 -> 2.550 ms. FD startup is slower and is recorded without a
  speedup claim. AOT runtime and +10 minute memory remain M9 owner-deferred.
- Debug UIA interaction baseline/after: 387.712/419.613 -> 454.109/466.064 ms
  list round trips; checkbox completion 899.328 -> 830.239 ms. CLI overhead
  included. No isolated render latency claim.
- One full-suite attempt hit an existing SQLite disposed pooled-handle failure;
  unnecessary global pool clearing was removed from the new seed fixture.
  Subsequent full suites passed 241/241.
- winui-code-review: nothing above informational in final changed code. Correct
  WinRT notification sequencing and completion failure cleanup were addressed
  before the final gates. No new user-facing strings or navigation pattern.

**Deviations / carried forward**
- The briefly requested list-focus exception is unnecessary: FocusedElement
  proved that the original exact completed-row focus requirement is met even
  when the normal CLI search cannot find its virtualized container. No plan
  exception or ADR was made.
- Native vectors lack Move; App translates Core's move to remove/insert while
  retaining the cached task object. Completion motion remains UX-08.
- Local scratch databases were used because Windows Sandbox is disabled.
  UX-02 composer/performance rows and owner-run manual gates remain open.

## UX-08 — Completion and row motion          2026-10-10

**Gate:** PARTIAL — Debug and Release x64 warnings-as-errors builds clean; 241/241 unit tests
(Core 165, Data 67, Sync 9), zero skipped; stability 3/3; M3 10/10 plus restart;
M8 17/17. Completion performance acceptance FAIL; reduced-motion Windows test
SKIPPED pending owner authorization for a temporary OS setting change. UX-08
remains in progress; no open row is reported as passed.

**Shipped**
- Completion/check fades use explicit visual-state transitions (100/200 ms),
  with immediate strikethrough; the circle spring keeps damping 0.6 / 40 ms.
  Star bounce follows visual-state changes. Row recycling resets scale,
  opacity and glyph state without replaying completion for a different task.
- Completion/uncompletion restores built-in row add/delete/reorder transitions
  specifically at the grouped move, retaining UX-07 selection/viewport capture.
  The existing 250 ms completion hold is skipped when animations are disabled;
  the list now observes UISettings.AnimationsEnabledChanged while open and also
  skips delayed viewport restoration when effects are off.
- Undo snackbar slides up 24 px and fades over 200 ms, stays loaded for its
  200 ms exit after the existing five-second lifetime, then unloads. Explicit
  storyboards and composition motion honor the Windows animation setting;
  setting changes marshal through DispatcherQueue, with loaded/unloaded cleanup.
- Dedicated motion gate seeds 200 tasks / 20 lists, checks timing/placement,
  uncompletion, importance and snackbar auto-dismissal, and writes screenshots
  and an MP4/frame bundle. Its optional -TestReducedMotion requires owner
  permission, toggles client-area animation only temporarily, restores in finally,
  and measures placement via UIA in one process to expose a retained 250 ms delay.

**Evidence and review**
- Motion functional checks 3/3 in
  tests/ui/artifacts/completion-motion/run-20261010-184420/results.json.
  Screenshot sequence reviewed: [active](../tests/ui/artifacts/completion-motion/run-20261010-184420/01-active.png),
  [completed](../tests/ui/artifacts/completion-motion/run-20261010-184420/02-completed.png),
  [placement](../tests/ui/artifacts/completion-motion/run-20261010-184420/03-completion-placement.png),
  [important](../tests/ui/artifacts/completion-motion/run-20261010-184420/04-important.png),
  [undo](../tests/ui/artifacts/completion-motion/run-20261010-184420/05-undo.png).
  The [MP4](../tests/ui/artifacts/completion-motion/run-20261010-184420/completion.mp4)
  is delivered/playable (360 frames), but WGC held stale images during motion;
  screenshot sequence is the accepted evidence format, not that video's timing.
  A screen-capture trial failed to start; earlier recorder stderr handling was fixed.
- M3: tests/ui/artifacts/m3/run-20261010-184608, 10/10 plus restart.
  Initial stability/M8: list-stability/run-20261010-184006 (3/3, 10 px anchor
  shift), m8/run-20261010-184056 (17/17), under tests/ui/artifacts. Screenshot
  contact sheets reviewed for layout, focus and all four contrast palettes.
- /winui-code-review: no remaining Error/Warning findings after fixing recycled
  spring replay and stopping in-flight explicit motion on an OS setting change.
  App-scoped find-api verified API shapes; WinUIAnalyzer ran with zero warnings.
  No new dependencies, reflection, strings, schema, theme tokens or AutomationId
  changes. AOT runtime validation remains under the existing M9 owner deferral.

**Open rows / deviations**
- PERF.md retains failed historical comparisons (905 ms vs 830 ms isolated).
  Fresh matched medians 1074.956 ms after vs 1071.996 ms before (+2.960 ms)
  still do not satisfy strict no-regression acceptance; no tolerance was invented.
- Reduced-motion functional verification awaits permission to change a Windows
  setting outside the repo, as AGENTS.md requires. The gate is implemented but
  its optional path has not run; Windows Animation effects were left unchanged.
- Local scratch databases used because Windows Sandbox is unavailable.
  UX-02 composer/performance rows and earlier owner-run manual gates remain open.

**Final verification**
- Final stability run: tests/ui/artifacts/list-stability/run-20261010-185209,
  3/3, zero viewport-anchor shift, exact focused completed task 101; screenshots
  reviewed. Final M8: tests/ui/artifacts/m8/run-20261010-185248, 17/17;
  all screenshot states reviewed. Debug/Release x64 both zero warnings/errors.
- The committed recorder readiness handshake now waits for recording-started
  output; this last harness-only fix is syntax-checked, not a newly passed motion
  gate. The existing functional screenshot evidence remains from run-184420.

## UX-08 — Completion motion closure          2026-10-10

**Fixes and proof**
- Owner authorized the temporary Windows Animation effects toggle and restoration
  by instructing completion of both remaining checks. First run exposed a real
  stale cached setting: completed state arrived immediately but the grouped move
  retained its 250 ms hold. TaskListView now supplies a live setting function to
  the completion command. The three-sample reduced-motion proof checks actual
  row placement and reads back the original Windows setting after restoration.
- Replaced the historical CLI/header-only acceptance proxy with 15 prewarmed,
  single-process UIA samples through actual completed row placement. Baseline
  d6038f2: median 338.447 ms, mean 339.532 ms. First fixed comparison: median
  336.355 ms, mean 335.017 ms. A full motion gate passes 7/7 at run-20261010-190628;
  earlier failed CLI results remain diagnostics in PERF.md. Strict mean/median
  comparisons remain, with no motion-duration or budget tolerance change.
- Regression runs exposed native move transitions pulling a selected completed
  task's viewport toward its virtualized container (96/172 px anchor shifts).
  Preserve UX-07's transition suppression when selection is preserved; visible
  unselected checkbox moves animate, with circle/text feedback on both paths.
  Final stability run-20261010-191627 passes 3/3 with a 10 px anchor shift and
  exact focus on completed task 099. Failed experimental scroll-restoration
  changes and temporary trace code were removed; no extra restoration machinery
  ships. This tradeoff is documented in DESIGN §7.
- M8 exposed the completion spring shrinking its interactive checkbox below
  32x32. Apply the spring only to the decorative 20 px circle; checkbox dimensions
  remain fixed. No new visual element, token, dependency, string or AutomationId.
- WinUI code review: no remaining Error/Warning findings; app-scoped API lookup,
  AOT analyzers and WinUIAnalyzer run. Source changes preserve command/MVVM
  boundaries; the live setting function keeps Windows settings in the view.
  AOT runtime and earlier owner-run manual gates remain deferred as before.

**Gate: PASS — closure**
- Debug/Release x64 warnings-as-errors builds: zero warnings/errors. Unit tests
  241/241, zero skipped. Final M8 run-20261010-191924: 17/17; contrast screenshots
  reviewed. Stability run-20261010-191627: 3/3, exact focus, 10 px anchor shift;
  reviewed. Existing M3 10/10 plus restart remains the task-loop regression proof.
- Final motion run-20261010-192117: 7/7. Placement median 331.759 ms and mean
  335.079 ms both below the matched baseline 338.447 / 339.532 ms. Animation-off
  placements 63.434, 88.270, 67.703 ms, with no 250 ms hold; original=1/restored=1.
  Original Windows setting verified after testing. No budget relaxation, motion
  duration change or AOT performance claim. Previous failed runs remain recorded.
- Reviewed [active](../tests/ui/artifacts/completion-motion/run-20261010-192117/01-active.png),
  [completed](../tests/ui/artifacts/completion-motion/run-20261010-192117/02-completed.png),
  [placement](../tests/ui/artifacts/completion-motion/run-20261010-192117/03-completion-placement.png),
  [star](../tests/ui/artifacts/completion-motion/run-20261010-192117/04-important.png),
  [undo](../tests/ui/artifacts/completion-motion/run-20261010-192117/05-undo.png) and
  [reduced motion](../tests/ui/artifacts/completion-motion/run-20261010-192117/06-reduced-motion.png).
  [Completion video](../tests/ui/artifacts/completion-motion/run-20261010-192117/completion.mp4)
  and frame bundle are delivered (360 samples, 68 changing images).
- UX-08 is complete. UX-09 is next; UX-02 and earlier manual/AOT deferrals are
  unchanged. Local testing used scratch databases because Sandbox is unavailable.

## UX-09 — Real multi-select and bulk actions          2026-10-10

**Gate: PASS**
- Debug and Release x64 warnings-as-errors builds: zero warnings/errors.
  Unit tests 257/257, zero skipped; 15 new Data batch cases plus one UI fixture.
- Multi-select run-20261010-200259: 7/7. Ctrl-select three, detail hides,
  native SelectionPattern reports three items and CanSelectMultiple; bulk
  importance/My Day/due date, completion/uncompletion, Shift-click five and
  context move, Shift-arrow two/delete/one undo, Ctrl+A/Esc, two-task nav drag.
- M3 run-20261010-195821: 10/10 plus restart order persistence.
  M8 run-20261010-195916: 17/17, accessibility zero errors and all four contrast
  palettes. Stability run-20261010-200208: 3/3, exact focus, 10 px anchor shift.
- WinUI code review: no remaining Error/Warning findings. Selection and shortcut
  screenshots reviewed; project-scoped APIs, WinUIAnalyzer and AOT analyzers run.
  Native AOT runtime and Narrator listening gates remain owner-deferred.

**Shipped**
- Extended native selection with a read-only selected-task snapshot/count,
  native selection announcements, group-scoped Ctrl+A, Shift-arrow ranges, Esc.
  Detail opens only for one task; asynchronous detail loads cannot reopen it
  after selection changes. Stable diffs restore all surviving selected tasks
  without reloading unchanged detail or moving its viewport.
- Count-aware context actions for completion, importance, My Day, due date,
  move and delete. Pick a date uses a localized CalendarDatePicker flyout.
  Keyboard bulk commands preserve text-input behavior; shortcuts dialog extended.
- ApplyTaskBatchAsync performs field-level changes in one writer transaction,
  with one change-log row per changed UID and one committed notification.
  Duplicate UIDs are deduplicated; failures roll back; recurrence/alarms and
  unrelated metadata/collections are preserved. No dependency or schema change.
- Bulk delete snapshots the tasks for confirmation and produces one undo entry
  restoring the whole selection. Multi-task drag snapshots selection before the
  row press changes it; single-task manual reorder retains its existing path.
- Architecture, data model, DESIGN and testing guide updated.

**Validation notes / deviations**
- Initial stability run exposed a 96 px completion scroll regression; retaining
  unchanged detail and selection fixed it (final shift 10 px). Failed evidence
  is retained. No accepted design or architecture decision changed.
- WinApp CLI click releases held modifier keys. The gate injects Ctrl/Shift
  and mouse together; virtual-key codes avoid the active regional layout's
  letter-key lookup. Nav selectors are refreshed after task-count rebuilds.
- One full-suite run hit an intermittent SQLite disposed handle during an
  existing fixture's initialization; fresh full suite passes 257/257. Pool
  cleanup isolation is tracked in UX-PLAN's Parking lot for separate work.
- UX-02 composer/performance and earlier manual/AOT deferrals remain open.

## UX-11 — Drop tasks on My Day and Important          2026-10-10

**Gate: PASS**
- Debug/Release x64 warnings-as-errors builds: zero warnings/errors.
  Core 165, Data 85, Sync 9: 259/259 tests, zero skipped. Two new batch cases
  prove repeated drops retain membership/importance, original lists and
  unrelated tasks without extra changes or notifications.
- Expanded M5 run-20261010-200852: 9/9 plus 3/3 restart checks. Single and
  repeated drops work for both targets; a two-task selection gains both
  properties, stays in Beta, and survives restart. Interactive-control audit
  remains clean. Existing search, clock rollover and sort checks pass.
- M8 run-20261010-201030: 17/17, accessibility zero errors and four contrast
  palettes. WinUI code review: no remaining Error/Warning findings.

**Shipped**
- My Day/Important accept only task drags; localized platform drag captions
  describe the target action and clear on leaving. Drop handlers hold an async
  deferral while reading the UID payload and applying the action.
- TaskListViewModel reuses ApplyTaskBatchAsync to set MyDayDate from IClock
  or mark importance, honoring starred-to-top preferences. Repeating a drop
  keeps the property set. Existing multi-task payloads are supported atomically.
- M5 coverage extended for drops, original-list retention and restart.
  Updated its stale VSTest invocation to the repository's MTP command.
  DESIGN, architecture and testing guide document the shipped behavior.

**Validation notes / deviations**
- First M5 run loaded the old phase-one suite before the bulk check was added;
  new restart expectations then failed. Complete final rerun passes all checks.
- Reviewed post-drop and restart screenshots. Screen/record capture omitted
  the Windows drag overlay, so those captures are not visual caption proof;
  caption properties were checked against the restored project API and review.
- No new dependency, migration, control, AutomationId or accepted decision.
  Earlier owner-run Narrator/AOT and UX-02 composer/performance gates remain open.

## UX-13 — Split oversized code-behind and view models          2026-10-10

**Gate: PARTIAL — source refactor implemented; full UI acceptance open**
- Before/after Debug x64 warnings-as-errors builds and 259/259 unit tests pass,
  zero skipped. Release x64 build: zero warnings/errors. No XAML, resource,
  dependency, schema, binding name or AutomationId changes.
- All 39 C# files under Pages/ViewModels are below 600 lines; largest is
  ShellPage.Navigation.cs at 516. Roslyn comparison verifies 587 declarations
  unchanged, with no lost/duplicate members. Three forwarding call sites change
  only to delegate filename policy and quick-add fallback to ShellViewModel.
- Original UI scripts were run unchanged: M3 10/10 plus restart; M4 9/9 plus
  restart; M5 9/9 plus three restart checks; M7 automated preflight; M8 17/17;
  M13 11/11; multi-select 7/7; navigation startup 4/4; notification settings 5/5.
  Stability first failed (96 px anchor shift), then passed 3/3 on an unchanged
  repeat (39 px shift); baseline also passes 3/3. Results are retained under
  tests/ui/artifacts/ux13-gates.
- M6 fails 2/7 on baseline and refactor: original script requires SplitButton
  for the current picker Open button. A temporary diagnostic changing only that
  type match to accept Button passes all 7 import/export/error checks. Original
  gate unchanged and still open.
- List-icon 9/10 (zero-count/new-task row), Tasks settings 8/9 (reminder time
  after restart), and composer 2/3 (resize back to inline options) fail identically
  in the pre-refactor checkout. Tracked in UX-PLAN Parking lot, outside this
  move-only package. No acceptance exception or unrelated fix was introduced.
- Motion visuals pass: completion/uncompletion, star and undo. Timing comparison
  fails: baseline median/mean 333.895/335.080 ms; refactor 338.667/339.298 ms.
  Reduced motion skipped; no Windows animation-setting change or performance
  claim. This is not a full motion-gate PASS.
- Manual simplify and WinUI review: no remaining Error/Warning findings in the
  structural changes; imports narrowed, no extra abstractions, existing command,
  theme, accessibility and AOT behavior retained. Reviewed M4 restart and M8
  shortcuts screenshots. Native AOT runtime and owner-run manual rows not rerun.

**Shipped**
- ShellPage area partials: Navigation, Dialogs, Accelerators, Theme, Transfers
  and Lifecycle. The main code-behind contains composition and view wiring.
- ShellViewModel area partials: Navigation, Dialogs, Appearance and Transfers,
  retaining existing Settings/Sync. Export filename normalization/disambiguation
  and quick-add fallback choice moved from page to view model unchanged.
- TaskListViewModel partials: Loading, Lists, Composer, Tasks and Presentation,
  retaining Selection. TaskDetailViewModel partials: Tasks, Dates, Recurrence,
  Attachments and Persistence. Shared state and initialization remain in base
  files to preserve field initialization order and generated property behavior.
- ARCHITECTURE and AGENTS navigation pointers updated. Temporary Roslyn tooling
  and diagnostic copies stay under ignored test artifacts, not in the app.

**Deviations / remaining work**
- UX-13 stays in progress: its strict "all UI gates pass unchanged" acceptance
  is not satisfied. Baseline failures and motion validation remain explicit;
  the refactor does not silently weaken gates or change accepted decisions.

## UX-02 — Close Tasks settings validation          2026-10-11

**Gate: PASS** — Debug and Release x64 warnings-as-errors builds clean;
259/259 unit tests, zero skipped. Tasks settings 9/9, composer layout 3/3,
list icons 10/10 and M6 import/export 7/7 pass. Existing M3/M4/M5/M7/M8/M13,
multi-select, stability, navigation and notification-settings results from the
UX-13 run remain current: no product code changed in this follow-up.

**Shipped**
- Corrected baseline UI harness failures without changing app behavior:
  M6 accepts the picker Open Button or SplitButton with AutomationId 1;
  the composer gate closes detail explicitly before requiring inline options;
  the list-icon gate selects real task rows, completes through TogglePattern,
  and focuses the collapsed composer before adding the next task.
- Tasks settings selects hour 10 through the time flyout's SelectionItemPattern
  and invokes Accept in its own PopupHost window. Unscoped keyboard/focus calls
  could leave the time unchanged and prevent the restart test from running.
- Verified restart restores all five settings and the detail reminder defaults
  to 10:00. Reviewed restored settings and wide composer screenshots.
- Focused existing performance tests pass: My Day 0.897, Important 0.807,
  Planned 0.896, All 0.873, Completed 0.964 ms against 5 ms; FTS 1.655 ms
  against 60 ms. Measurements recorded in PERF.md; budgets unchanged.
- PowerShell syntax checks and manual simplify/WinUI review clean; no app,
  XAML, resources, dependencies, schema or AutomationId changes.

**Deviations / remaining work**
- Owner requested closure after the baseline-harness follow-up was proposed.
  Corrections are a separate follow-up to the move-only UX-13 refactor; all
  user-visible assertions remain. Original failed evidence stays in History
  and ignored artifacts. UX-13 motion validation remains open separately.
- Native AOT runtime, ARM64 and owner-run manual gates were not rerun.

## UX-13 — Resolve baseline UI harness failures          2026-10-11

**Gate: PARTIAL** — all four formerly failing functional suites pass after the
separate harness corrections recorded under UX-02: M6 7/7, list icons 10/10,
Tasks settings 9/9 and composer 3/3. Debug/Release builds and 259/259 tests pass.
The 39 source files remain below 600 lines (maximum 516); no product code changed.
Prior passing M3/M4/M5/M7/M8/M13, multi-select, stability, navigation and
notification-settings proof remains applicable to identical app source.

**Motion evidence**
- Fresh pre-refactor/candidate pair: baseline median/mean 333.837/336.241 ms,
  candidate 331.487/337.272 ms. FAIL on mean (+1.031 ms).
- Second fresh pair: baseline 330.490/336.310 ms, candidate 331.586/331.446 ms.
  FAIL on median (+1.096 ms). Both failed runs retained; threshold unchanged.
- Existing gate with the accepted UX-07 d6038f2 baseline: candidate
  331.071/329.839 ms versus 338.447/339.532 ms, timing PASS. Completion and
  uncompletion placement, importance and undo visuals pass in all three runs.
- Reduced motion SKIPPED pending explicit owner permission requested this turn.
  No Windows setting changed. No full motion-gate or perf acceptance claimed.
- Detailed rows and evidence paths are in PERF.md. Structural manual simplify
  and WinUI review remain clean; PowerShell parser and diff checks pass.

**Remaining work**
- Run reduced-motion check with permission and verify system setting restoration.
- Resolve strict fresh-comparison acceptance before marking UX-13 done. Also
  explicitly settle its literal "all UI gates pass unchanged" criterion: the
  owner requested these separate baseline-harness fixes, but corrected scripts
  are not unchanged scripts. No acceptance criterion silently rewritten.
- UX-02 is closed. UX-10 undo is the next feature; its optional completion
  snackbar requires a DESIGN note and owner acknowledgement before implementation.

## UX-13 — Fresh completion timing validation          2026-10-11

**Gate: PARTIAL** — strict fresh timing comparison PASS, all five motion checks
run with animation effects enabled PASS, Debug warnings-as-errors build clean,
259/259 unit tests PASS with zero skipped. Reduced motion SKIPPED pending explicit
owner permission; the runner's printed PASS includes this skip and does not
establish full package acceptance. No app or test harness source changed.

**Evidence**
- Sequential pre-refactor `ca140a8` / current `f3da981` Debug x64 runs, matching
  200-task / 20-list fixtures, 15 prewarmed UIA placement samples and one excluded
  warm-up: baseline median/mean 333.070/335.488 ms, candidate 332.412/331.688 ms.
  Both candidate values are below baseline; the strict threshold is unchanged.
- Completion/uncompletion placement, importance feedback, and undo snackbar
  entrance/automatic dismissal pass. Screenshots, recording and results are in
  `tests/ui/artifacts/ux13-quiet-after/`; the matching baseline is in
  `tests/ui/artifacts/ux13-quiet-before/timings.json`.
- The preceding candidate run failed at 339.097/348.061 ms versus baseline
  333.237/335.275 ms. Unit tests ran concurrently with part of that candidate
  measurement. That failure is retained under `ux13-final-before/` and
  `ux13-final-after/`; the subsequent comparison ran without concurrent builds
  or tests. Earlier failed comparisons remain in the history and PERF.md.
- Existing functional and structural/review proof remains applicable to unchanged
  product source. No new Native AOT or statistical speedup claim.

**Remaining work**
- Run the reduced-motion gate after permission for temporarily disabling Windows
  Animation effects; verify and record restoration of the original setting.
- Obtain acknowledgement that UX-13's "all UI gates pass unchanged" means
  unchanged product behavior, accepting the separately corrected harnesses in
  `40a1a34`: [ADR-011](adr/ADR-011-ux13-validation-harnesses.md). This clarification
  is proposed only; the package remains in progress.
- UX-10 has not been claimed or implemented while UX-13 closure remains pending.

## UX-13 — Close motion validation          2026-10-11

**Gate: PASS** — motion 7/7, zero skipped. Candidate completion median/mean
332.018/332.204 ms remain below the fresh pre-refactor baseline 333.070/335.488 ms.
Animation-off placement samples 67.143, 92.222, 64.366 ms all omit the 250 ms hold.
Windows Animation effects restored and read back as original=1, restored=1.

**Shipped**
- Owner acknowledged ADR-011 and authorized the temporary Windows setting change
  with "Yes" on 2026-10-11. Accepted the separate harness corrections in `40a1a34`
  while preserving functional assertions and strict timing thresholds.
- Source split, all functional gates, 259/259 tests, Debug/Release builds and
  clean structural/WinUI review proof remain current for unchanged product source.
- Evidence: `tests/ui/artifacts/ux13-approved-motion/` contains results, timing,
  restoration JSON, screenshots and recording. No AOT runtime claim.

**Deviations**
- Literal unchanged-script criterion clarified by accepted ADR-011. Earlier
  failures remain recorded. UX-13 is complete; UX-10 is next.

## UX-10 — Shared destructive-action undo          2026-10-11

**Gate: PARTIAL** — implemented actions pass dedicated undo 7/7, multi-select
7/7, M3 10/10 + restart, M4 9/9 + restart, M13 11/11, M8 17/17. Debug/Release
x64 warnings-as-errors builds clean; 270/270 unit tests pass, zero skipped.
Optional single-row completion snackbar awaits the owner's DESIGN §7 answer;
it has not been implemented or silently excluded from package acceptance.

**Shipped**
- Shared Core UndoService, bounded to 20 session entries. Snackbar expiry hides
  feedback while Ctrl+Z retains history across navigation. Reverts are serialized;
  failure retains the entry for retry. Text editors retain native Ctrl+Z.
- Task/list/step deletion, moves, bulk actions and due/reminder/repeat clears
  record field-specific undo snapshots. Pending detail edits flush before undo;
  newer titles/notes, unknown iCalendar properties and remote versions survive.
- Atomic store restores log changes and notify once. Recurring bulk completion
  restores dates, shifted reminders and occurrence count; ordinary completion
  restore retains later dates/reminders. Remote store changes invalidate entries.
- Migration 003 records tasks actually removed by list deletion. List restore
  retains earlier deletions, restores steps and lists together, and recreates a
  pushed CalDAV collection before uploading its tasks. ADR-012 records the design.
- Stable list IDs replace stale instance comparisons after navigation refresh.
- Unit additions: stack limit/order/retry/concurrency/invalidation, list restore
  membership/idempotence, field isolation/rollback, recurrence/alarms, remote
  notification provenance, version-two migration preservation/backup and CalDAV
  MKCALENDAR-before-PUT behavior.
- WinUI review: no findings above informational. No new dependency, reflection,
  renamed AutomationId or product XAML added; Pages/ViewModels remain below 600 lines.

**Validation and deviations**
- Evidence: `tests/ui/artifacts/undo/run-20261010-231852/`,
  `multiselect/run-20261010-233217/`, `m3/run-20261010-232001/`,
  `m4/run-20261010-233439/`, `m13/run-20261010-232137/`,
  `m8/run-20261010-233730/`. Each includes its gate results/screenshots.
- M4 baseline harness needed explicit enumeration of Windows PowerShell JSON
  window arrays and typed picker searches; no attachment behavior changed.
  Earlier attempts failed 6/9 because a mis-targeted picker remained open.
- M8 twice failed 14/17 because SPI retained customised colours; the harness now
  applies/verifies colours from shipped Windows theme files and restores/verifies
  originals in finally. The corrected suite passes 17/17. No theme rules changed.
- One 269/270 unit run hit the pre-existing SQLite pool-disposal race in unrelated
  iCalendar setup; subsequent full run passes 270/270. Earlier failures retained.
- No Native AOT/runtime performance or live-server convergence claim.

**Remaining**
- Owner answer to optional "Completed · Undo" proposal in DESIGN §7. Include and
  validate it if accepted; record its explicit omission if declined. UX-10 stays
  in progress until this scope decision is resolved.

Final dedicated undo rerun also passes 7/7 with no title-save settling delay:
`tests/ui/artifacts/undo/run-20261010-233937/`. Immediate title edits are preserved
through undo; all previously listed required gates remain passing.

## Tooling — Protect the owner's working desktop          2026-10-11

**Gate: PASS (guard verification)** — all 36 UI/performance scripts reject execution
at their first statement without `WINTODO_ALLOW_LOCAL_UI=1`. Verified with
PowerShell 7; 35 UI scripts also verified with Windows PowerShell 5.1 (the existing
performance script uses PowerShell 7 syntax). No fixture setup, app launch, UI
input or system-setting change ran during verification. Parser/diff checks pass.

**Shipped**
- Owner reported cursor/focus disruption from local visual gates. Recorded the
  main-machine policy in AGENTS.md and the testing guide: prefer an isolated VM
  or Sandbox; leave UI gates pending if isolation is unavailable; never silently
  fall back to host automation or set the opt-in without session permission.
- Guarded all 35 UI entry scripts (including direct suites and UIA measurement
  helpers) plus `scripts/Measure-Perf.ps1`. Loopback CalDAV server excluded because
  it does not drive desktop input. Builds and unit tests remain available.
- Testing guide explains process-only opt-in/restoration, guest PID/HWND routing,
  direct UIA/native helper execution inside the guest, fixture/artifact transfer,
  and guest process cleanup. It explicitly states legacy gates are local-only.

**Remaining**
- Sandbox snapshot reports no running/input-ready target; WindowsSandbox.exe is
  absent on this machine. No Windows feature was enabled. Enablement requires
  owner action/permission (UAC and potentially restart).
- Migrate/validate gates for an isolated desktop, or run the current suite inside
  a dedicated Windows VM. Adding `--on sandbox` only to launch is insufficient
  because direct UIA/input, paths, server helpers and cleanup still use the host.
- Prior UI gate results remain recorded; no isolated gate PASS is claimed.

## Tooling — Hyper-V test VM for UI gates          2026-10-14

**Gate: PASS (m0 smoke in the VM, 4/4)**. `.\scripts\Invoke-VmGate.ps1 -Gate
run-m0-gate.ps1` restored `clean`, copied the Debug x64 build and tests, ran the
gate in the guest's signed-in desktop session and returned exit code 0. Checks:
process responding, main window visible and titled, interactive controls have
AutomationIds, screenshot captured. Results and screenshot were copied back to
`tests/ui/artifacts/` (log `tests/ui/artifacts/vm/run-m0-gate-20261013-234132.log`).
A deliberately failing earlier run returned exit code 1 through the same path.
Nothing ran on the host desktop; `WINTODO_ALLOW_LOCAL_UI` is unset on the host
at process, user and machine level. Build `-warnaserror` clean; 270/270 tests pass.

**Shipped** ([ADR-013](adr/ADR-013-hyperv-test-vm.md))
- `scripts/New-TestVm.ps1` creates `WintodoTest`: Gen 2, 4 vCPUs, 8 GB static,
  80 GB dynamic VHDX, Default Switch, Secure Boot, vTPM, standard checkpoints.
  Runs unelevated for Hyper-V Administrators.
- `scripts/Install-TestVmWindows.ps1` installs Windows 11 Pro (build 26300)
  unattended:
  - an answer file on a temporary virtual DVD;
  - the boot prompt answered through the VM's `Msvm_Keyboard`;
  - a generated password, DPAPI-saved to
    `%LOCALAPPDATA%\Wintodo\WintodoTest.credential.xml`;
  - host locale `uk-UA` and FLE time zone in the guest.
- `scripts/Initialize-TestVm.ps1` prepares the guest over PowerShell Direct and
  takes the `clean` checkpoint:
  - autologon via LSA secret;
  - no lock screen or timeouts, and no update restarts;
  - 1920 × 1080 display and Developer Mode;
  - PowerShell 7.6.7, Windows App Runtime 2.5.1.0 and WinApp CLI 0.7.1, the
    latter two pinned from `Directory.Packages.props`;
  - the M10 test certificate in TrustedPeople.
- `scripts/Invoke-VmGate.ps1` runs gates in the VM. It uses a one-shot interactive
  scheduled task for the desktop session, a single-run mutex and artifact copy-back,
  and turns the VM off afterwards. `scripts/Set-TestVmCredential.ps1` re-saves the
  credential. `scripts/TestVm.Common.ps1` holds the shared helpers, including
  `Save-TestVmScreen` (guest screen via Hyper-V WMI).
- `tests/ui/run-m0-gate.ps1`: new runner for `m0-smoke.ps1` (which only takes a
  PID). It waits up to 60 s for `Todo.List.AddTaskBox` before the smoke checks.
- Host Hyper-V enhanced session mode turned off (owner-approved; no other VMs).
- AGENTS.md hard rule, testing guide ("Running gates in the test VM") and ADR index
  updated.

**Deviations**
- The owner asked to install Windows themselves; on 2026-10-14 they asked the
  agent to do it, so the install became unattended (`Install-TestVmWindows.ps1`).
- The payload omits `Wintodo.build.appxrecipe` and `AppX\`. The recipe lists
  absolute host paths (`obj\`, NuGet cache), so `winapp run <folder>` failed in the
  guest with "The build did not produce 275 file(s)". Without the recipe, winapp
  builds the layout from the folder.
- The first VM m0 run failed 2/4 (window not yet visible, screenshot failed). The
  first launch in a fresh guest is cold, and `m0-smoke.ps1` checks immediately.
  The runner now waits for the main window; `m0-smoke.ps1` itself is unchanged.
  Its AutomationId check passed vacuously in that run, before any window existed.

**Known issues carried forward**
- Gates that seed databases with `dotnet test` are still pending in the VM: m3,
  m5, m7, undo, multiselect, list-stability, completion-motion/measure and
  notification-settings. They need the .NET SDK and sources in `clean`. `-Aot`
  variants and `Measure-Perf.ps1` aren't wired up yet.
- Other gates are unvalidated in the VM (m8, m13, settings, list-icon,
  navigation-startup, composer-layout, m6). They may need the same window-ready
  wait on a cold first launch.
- The guest isn't activated (generic Pro install key); an activation watermark
  may appear in screenshots.

## Tooling — All automated gates wired into the test VM          2026-10-14

**Gate: PARTIAL**. Swept in `WintodoTest` via `Invoke-VmGate.ps1`; logs are in
`tests/ui/artifacts/vm/`.

| Result | Gates |
|---|---|
| PASS | m0 4/4 · m3 · m4 9/9 + restart · m5 9/9 + restart · m6 · m7 preflight · m13 · m13 `-Aot` · composer-layout · composer-layout `-Aot` · navigation-startup · notification-settings · list-icon · multiselect |
| FAIL | m8 16/17 · settings 8/9 · list-stability 2/3 |
| Not run | undo (sweep stopped by owner request) · completion-measure/motion · `Measure-Perf.ps1` |

The three failures are open; none is diagnosed as an app defect yet:
- **m8:** "Original High Contrast state is restored" fails in the fresh guest.
  It probably comes from restoring an empty default-scheme name; unconfirmed.
  The check now reports which flags, scheme or colours differ. Rerun m8 to read it.
- **settings:** "Add new and star … move tasks to top" failed because a
  `winapp ui inspect --depth 16` call failed with no output. Not yet rerun, so
  it's unknown whether this is flaky.
- **list-stability:** Space completion moved the scroll anchor 178 px (limit one
  row, 50 px). The VM runs at 100% scaling and 1920 × 1080. It needs a rerun to
  separate flakiness (PROGRESS already notes "passes on repeat") from a real
  layout bug.

**Shipped**
- `clean` now has .NET SDK 10.0.401 (official installer, SHA-512 checked against
  release metadata) and a NuGet cache warmed for `tests\Wintodo.Data.Tests`.
  `Initialize-TestVm.ps1 -Force` restores the old `clean` first.
- `Invoke-VmGate.ps1` changes:
  - It copies all tracked and untracked-not-ignored sources plus the host-built
    outputs, through the shared `New-TestVmPayload`/`Copy-TestVmPayload` helpers.
  - It builds `tests\Wintodo.Data.Tests` in the guest when the gate calls
    `dotnet test`.
  - `-Aot` copies `publish\aot\win-x64`. `-Gate Measure-Perf.ps1` copies the
    Release FD build and AOT output, adds `-SkipBuild` and copies a changed
    `docs/PERF.md` back. `-Include` adds extra files, such as a baseline.
  - A warm-up launch runs before UI gates, then `Reset-AppxPackage`; `-NoWarmup`
    skips it. A fresh guest's first launch takes 11–12 s, longer than the suites'
    window waits (m5 failed on it). Measure-Perf never warms up.
  - It recovers the gate lock if a previous run was killed.
- `m4-detail.ps1`: the file dialog's Open control (id 1) is a SplitButton on host
  build 28020 but a Button on guest build 26300. The test accepts both.
- `m8-design-accessibility.ps1`: the restoration failure detail names what differs.
- Host: `Publish-Aot.ps1 -Platforms x64` and the FD Release build refreshed.
  Build is clean; no C# changes since the 270/270 unit test run.

**Remaining**
- Rerun m8, settings and list-stability; diagnose any that fail again.
- Run the undo and completion-measure/motion gates (motion compares against a
  same-environment baseline, so it isn't a UX-07 regression comparison) and a
  `Measure-Perf.ps1` VM baseline labelled `-VM`.
- m7 toast Complete/Snooze and reboot persistence remain manual.

## Tooling — VM follow-up gates and viewport restoration          2026-10-17

**Gate:** PASS for the required automated follow-up; optional VM perf not run.
Host Debug x64 build: zero warnings/errors; Core/Data/Sync tests 270/270,
zero failures/skips. All UI execution stayed in WintodoTest (Windows 26300,
1920 × 1080, 100% scale); no host app launch, automation or UI opt-in.

| Gate | Results this session |
|---|---|
| M8 | Initial 16/17 (1 failure); corrected harness 17/17; final app 17/17 (0 failures on both corrected runs) |
| Settings | Unchanged 9/9 twice (0 failures on both runs) |
| List stability | Before fix: 3/3, then 2/3 (1 failure); after fix: 3/3 twice (0 failures) |
| Undo | Initial 5/7 (2 failures); intermediate harness 0/7 (7 failures); corrected harness 7/7 (0 failures) |
| Completion measure | 15/15 placement samples captured; exit 0 |
| Completion motion | 7/7 (0 failures/skips), including reduced motion and setting restoration |
| M9-VM perf matrix | Not run (optional) |

**Shipped**
- M8 failure reproduced exactly: flags and all colours restored, but SPI scheme
  changed from empty to `High Contrast Black`. Both a null pointer and an explicit
  empty string retain Windows' cached name; clearing the preference, broadcasting
  settings change and refreshing per-user parameters do not clear that cache.
  Restore the saved registry preference for the empty-scheme case. Only an
  originally empty, inactive scheme checks the preference instead of the cached
  name; named/active schemes, flags and every system colour remain exact checks.
  Original/restored values are saved in `contrast-restoration.json`.
- Settings' earlier empty-output `inspect --depth 16` failure did not recur in
  two unchanged clean-checkpoint runs. Classified as transient CLI/UIA failure;
  no app change or retry that hides failures.
- Stability reproduced a real intermittent app layout defect: 93 px drift after
  a 10 px passing run, versus the 50 px limit (previous sweep: 178 px).
  Grouped virtualization can revise offsets after ChangeView's first correction.
  Viewport restoration now rechecks/corrects the realized anchor, at most four
  times, stopping within 1 DIP and cancelling on newer updates or user input.
  Two clean-checkpoint runs passed with 10 px drift each; exact completion focus
  and Space restoration also passed. This is WinUI layout code, not Core logic;
  the existing real-VM gate supplies regression coverage instead of a mock unit test.
- Undo's initial bulk check failed CLI focus confirmation on the ListView; its
  list-deletion check missed the expiring snackbar. Keyboard undo now focuses
  the list menu button, multi-selection focuses a selected row, and list deletion
  uses Ctrl+Z. An intermediate row-search approach failed on the empty target
  list and cascaded to 0/7; that approach was removed. Final run passes 7/7.
- Same final Debug build and VM environment: baseline completion median/mean
  429.568/424.515 ms; motion run 359.499/366.242 ms (15 samples each, one warm-up
  excluded). Original strict thresholds unchanged. Reduced-motion placements:
  68.851, 90.426, 71.320 ms; animation setting 1 restored/verified as 1.
  Motion 7/7 is a harness/behaviour check, not a UX-07 regression comparison,
  statistical speedup claim or AOT/perf-matrix result. Timings recorded in PERF.md.
- Used `-KeepRunning` and Hyper-V `Save-TestVmScreen` for guest diagnostics;
  reviewed returned screenshots. WinUI code review: no findings above informational.
  No ADR or accepted UX decision changed.

**Evidence**
- Logs: `tests/ui/artifacts/vm/` (run names dated 20261017).
- M8: `m8/run-20261017-194839` (failure), `m8/run-20261017-200331` (fixed).
  Final app recheck: `m8/run-20261017-205004`, 17/17.
- Settings: `settings/run-20261017-195402`, `settings/run-20261017-200810`.
- Stability: `list-stability/run-20261017-195848`, `run-20261017-201236`
  (93 px failure), `run-20261017-201833`, `run-20261017-202347` (fixed).
- Undo: `undo/run-20261017-204501` (final); earlier failed logs retained.
- Completion: `completion-measure/vm-20261017/timings.json`,
  `completion-motion/run-20261017-203731` (results, timings, video and screenshots).

**Remaining**
- Optional `Measure-Perf.ps1 -Milestone M9-VM` baseline not run.
- M7 toast actions/reboot, Narrator, live CalDAV and release/manual rows remain open.

## Planning — Skip configurable My Day reset          2026-10-18

**Gate:** Not run; planning-only change.

- Owner declined UX-12 to preserve Microsoft To Do parity: My Day continues
  resetting at midnight, without a configurable reset time.
- UX-PLAN status and Current state updated. UX-14 is the next proposal; its
  DESIGN acknowledgement is still required before implementation. The optional
  UX-10 completion snackbar has not been approved or declined by this decision.
- No app code or existing gate result changed.

## UX-14 — Design acknowledgement and claim          2026-10-18

**Gate:** Not run; acknowledgement recorded before implementation.

- Owner approved a compact Sort button at default, a Sorted by … chip with
  direction/reset otherwise, and reset to each list's actual default.
- Updated DESIGN §3.1 and recorded ADR-014; claimed UX-14 in UX-PLAN.
- Existing sort AutomationIds, choices and persistence are required to survive.
- UX-12 remains skipped, UX-10 completion snackbar undecided, M9 deferred.

## UX-14 — Conditional sort indicator          2026-10-18

**Gate:** UX-14 behavior PASS; required list-stability gate FAIL. Owner scope
decision pending before final implementation commit/push.

**Shipped in the working tree**
- Compact localized Sort dropdown at default; Sorted by … chip with direction
  and command-driven reset otherwise. Existing sort/menu AutomationIds retained.
- TaskSorting owns actual list-kind defaults and compares effective sort terms.
  Completed retains its fixed completion-date ordering and ignores mode choices.
- Reset saves both mode/direction through existing user-list persistence; smart
  sorts retain their previous navigation/session lifetime. Search/Settings hide
  the indicator. Async saves retain the initiating query/list across navigation.
- Added 16 Core default/effective-sort cases and two Data persistence/order cases.
- Preserved and included the owner's UX-12 skip planning edits in approval commit
  `185cb95`. DESIGN and ADR-014 acknowledgement were written before implementation.

**Validation**
- Final Debug x64 build with `-warnaserror`: 0 warnings, 0 errors. Unit tests:
  Core 185, Data 93, Sync 10; 288 PASS, 0 FAIL, 0 SKIP.
- WintodoTest sort gate `run-20261017-220208`: initial 10/10, saved-sort restart
  2/2, reset restart 1/1; total 13 PASS, 0 FAIL, 0 SKIP. Includes five smart
  lists, Tasks, user lists, task order, navigation/search, keyboard reset,
  Light/Dark, detail-open and minimum-width layout with overlay detail closed.
- M5 `run-20261017-220825`: phase one 9/9, restart 3/3; 12 PASS, 0 FAIL, 0 SKIP.
- M8 `run-20261017-215419`: 17 PASS, 0 FAIL, 0 SKIP; chip/keyboard reset audited
  in Aquatic, Desert, Dusk and Night sky; original Windows contrast state restored.
- List stability with final UX-14: two runs each 2 PASS, 1 FAIL, 0 SKIP;
  completion anchor drift +65 px against a 54 px limit. Exact completion-focus
  and uncompletion assertions after the drift check were not reached.
- Controlled comparison using only the previous header XAML (`0e17d5a`) with the
  same completion code/fixture: 2 PASS, 1 FAIL, 0 SKIP; +93 px anchor drift.
  UX-14 XAML restored and final build clean afterward.
- A two-second observation experiment on final UX-14 also failed: 2 PASS,
  1 FAIL, 0 SKIP; -350 px anchor drift. Timing experiment reverted; no viewport
  implementation or tolerance change remains in this package.
- All launches/input/captures ran exclusively through Invoke-VmGate in
  WintodoTest. Guest logs/artifacts copied back; credentials never printed.

**Harness corrections and review**
- Initial sort attempts: 0/8, 0/10, 0/10, 9/10 and 9/10 (each 0 skips;
  three restart checks not reached per attempt). Corrected nested-content name
  assertion, expected-absence checks, PowerShell Sort alias collision, search
  editor targeting via Ctrl+F, and visible-header check when detail overlays.
- Initial M5: phase one 9/9; restart runner failed before its three assertions.
  Added a bounded 15-second app-readiness wait; corrected full rerun passes.
- Vendored winui-code-review completed: no outstanding Error/Warning in UX-14
  changes. Localized accessible dropdown/reset names, explicit x:Bind modes,
  commands, theme resources, 32px reset target, no dependencies/schema changes,
  AOT-safe Core policy and persistence verified. Reviewed VM screenshots in
  Light/Dark, narrow layout and contrast. Existing viewport failure tracked above.
- M9 remains deferred; no AOT runtime/performance validation claimed. UX-10's
  optional completion snackbar remains undecided; My Day still resets at midnight.

## UX-14 — Commit/push disposition          2026-10-18

**Gate:** Sort 13/13, M5 12/12 and M8 17/17 PASS; list stability remains FAIL
(2/3). This disposition does not mark the failed or unreached assertions passed.

- Owner explicitly chose commit/push with the failed stability gate documented.
  UX-14 ships within its accepted sort-indicator scope; viewport repair stays
  separate. The preceding implementation entry records the validation evidence
  and the scope decision that was pending at the end of that session.
- Pre-commit verification: fresh Debug x64 `-warnaserror` build passed with
  0 warnings/errors; all 288 unit tests passed with 0 failures/skips. Reviewed
  the final UX-14 diff under vendored winui-code-review: no outstanding
  Error/Warning. VM gates were not rerun during this commit/push handoff;
  their exact prior results remain recorded above.
- Existing UX-12 skip edits are preserved. UX-10's optional completion snackbar,
  M9 deferral and owner-controlled release decisions remain unchanged.
- Recommended next: diagnose completion anchor drift, fix the responsible layer
  and pass all three list-stability checks in WintodoTest with the existing
  54 px limit, including exact completion focus and Space uncompletion.

## UX-15 — Quieter placeholder when a list has no icon          2026-10-18

**Gate:** PASS — Debug x64 build clean, 288/288 unit tests, list-icon 14/14,
M8 17/17. Completion viewport drift remains separately open; stability was
not rerun or marked passed by this package.

**Shipped**
- Owner approval recorded before implementation in claim commit `df3aaa1`:
  UX-PLAN acceptance, DESIGN §3.1 and an appended ADR-009 amendment preserve
  the original decision while recording the approved header change.
- The existing 44 px semantic Button shows a 16 px colour dot without an idle
  border when no emoji is assigned. VisualStateManager reveals the Fluent Emoji
  affordance on hover or keyboard/programmatic focus, with native focus chrome.
  A selected emoji stays visible; presets, custom emoji and clear commands reuse
  their existing paths. No new product strings, dependencies or schema changes.
- Placeholder colour updates immediately after list-colour changes and uses
  the app's actual Light/Dark palette; High Contrast uses system window text.
  Existing accessible name and AutomationIds are retained.

**Validation**
- Final `dotnet build Wintodo.sln -p:Platform=x64 -warnaserror`: 0 warnings/errors.
  `dotnet test Wintodo.sln -p:Platform=x64`: Core 185, Data 93, Sync 10;
  288 passed, 0 failed, 0 skipped. No new domain logic requires unit cases.
- Expanded list-icon VM gate `run-20261018-151837`: 14 passed, 0 failed/skipped.
  Covers real Shift+Tab focus and Enter activation, hover, icon selection/custom
  validation, clearing, saved emoji and cleared-icon restart persistence,
  colour changes, Light/Dark and detail-open/minimum-width layout. Screenshots
  confirm the new dot, hover affordance and focus states without clipping.
- M8 VM gate `run-20261018-152234`: 17 passed, 0 failed/skipped. Added idle/hover
  captures and keyboard picker activation in Aquatic, Desert, Dusk and Night sky.
  Header states visually reviewed; saved contrast flags, colours and registry
  preference restored using the existing documented SPI-cache exception.
- Initial icon run `run-20261018-151155`: 13 automated checks passed, but visual
  review found the placeholder retained a stale colour and system-theme brush.
  Corrected only the placeholder refresh/palette lookup, rebuilt and reran the
  complete gate with the extra cleared-icon restart check before acceptance.
- Vendored winui-code-review completed with no outstanding Error/Warning in
  UX-15: explicit x:Bind modes, localized accessible name, preserved commands,
  semantic button/tab stop, native focus, theme brushes and AOT-safe APIs.

**Scope and remaining work**
- Existing wider accent resolution can retain stale colours/use the system
  palette during app-only theme switches. Recorded separately in UX-PLAN's
  parking lot; this package fixes the new placeholder only.
- Release/AOT, performance and manual owner gates were not rerun. M9 stays
  deferred; UX-10's optional completion snackbar is still undecided.
- All UI input and capture ran in WintodoTest through Invoke-VmGate, with no
  host desktop automation. Next work remains the completion viewport repair.

## UX-10 — Owner-requested completion review          2026-10-18

**Gate:** PARTIAL — Debug x64 warnings-as-errors build clean; 288 unit tests
passed, 0 failed/skipped. Fresh undo VM gate 6/7; full UX-10 not approved.

- Owner requested "Check it and approve if done right." Reviewed row/bulk/detail
  completion, shared undo history, field restoration, recurrence/alarm restoration
  and current tests under vendored winui-code-review.
- Optional list-row "Completed · Undo" is not implemented: ToggleTaskCompletionAsync
  does not capture/record undo. DESIGN §7 is still a proposal comment. Bulk
  completion records field undo; detail completion stays quiet. No optional
  behavior was approved as shipped, or silently skipped.
- First VM run `run-20261018-155559`: 6/7, 0 skips. Expected absence of Bulk task
  01 used search, whose nonzero exit was treated as test failure. Replaced it
  with explicit wait-for --gone, preserving the stack-order assertion.
- Second run `run-20261018-160116`: 5/7, 0 skips. Older history check and deleted
  step check missed the five-second snackbar between CLI calls. Older history
  now uses Ctrl+Z, appropriate after expiry. Removed redundant wait before
  visible-button invoke; other checks still exercise the actual snackbar.
- Final rerun: 6/7, 0 skips; log `vm/run-undo-gate-20261018-160625.log`.
  Retained history, newer title, reminder/repeat clears, step restore, move and
  list restore pass. The combined bulk check misses UndoButton after intermediate
  row-value reads consume its lifetime; later assertions in that check are not
  reported passed. No product or five-second duration change. Stopped after the
  two permitted fix/rerun cycles; remaining harness timing requires focused work.
- Existing Core/Data tests prove bounded history/retry/serialization/invalidation,
  recurring occurrence/alarm/count restore and newer-field preservation. These
  do not replace the incomplete UI gate. No AOT or stability validation claimed.
- All input and captures ran inside WintodoTest; no host UI automation.

## UX-18 — Share-target proposal and UX-16/17 disposition          2026-10-18

**Gate:** PROPOSAL ONLY — no share implementation or integration pass claimed.

- Owner chose UX-18 and skipped UX-16/17 for now. Status table and package
  dispositions updated; completion viewport drift remains open separately.
- Prepared ADR-015 and indexed it as proposed. Existing M7 shares accept Text
  only, initialize the full shell/integration/sync graph, then create a task and
  open it. No current real-share gate proves URL or broker/AOT handling.
- Proposed extension: Text/WebLink to local default Tasks, preserve URLs in notes,
  minimal native share window, one committed save, return to source application,
  localized failures, immediate cleanup and narrow already-open-shell refresh.
- Checked exact referenced DataPackageView/ShareOperation/AppInstance APIs via
  winapp find-api and current Microsoft Learn activation/manifest/lifecycle docs.
  UWP CoreWindow lifecycle wording is not proof for WinUI HWND activation; real
  broker and x64 AOT share tests are required. M10 identity/signing stays separate.
- Asked for acknowledgement of the concrete ADR before code, as UX-PLAN Phase D
  explicitly requires. UX-18 stays awaiting owner; no product files were changed.

## UX-10 — Row-completion undo finished and verified          2026-10-18

- Preserved the handoff edits and finished list-row completion undo. Captures
  completion state before writing; the five-second snackbar starts after the
  row update, so an immediate undo cannot race the delayed completed-row move.
  Detail completion stays quiet; Ctrl+Z retains history after snackbar expiry.
- Recurring occurrence completion now explicitly refreshes the native checkbox
  even when its bool stays false. Undo restores due/start, shifted alarms and
  completion history while preserving newer title/note edits.
- Expanded undo VM gate: 12/12, no skips (`undo/run-20261018-164742`;
  `vm/run-undo-gate-20261018-164543.log`). Ordinary/recurring row completion
  each pass snackbar and keyboard-after-expiry checks; detail quiet passes.
  Initial expanded run was 10/12 with the recurring native-toggle defect;
  the product fix and rerun passed. Bulk checks retain the handoff Ctrl+Z fix.
- M3 10/10 plus restart (`m3/run-20261018-164016`); M4 9/9 plus restart
  (`m4/run-20261018-170055`); M13 11/11 (`m13/run-20261018-170317`);
  M8 17/17 (`m8/run-20261018-170420`). VM-only input and capture. Contact
  sheets reviewed for undo/M3 and all 29 M8 captures, including four contrast
  palettes. No visual regression found. Narrator/manual rows stay pending.
- Debug x64 warnings-as-errors build clean. Full units pass 307/307 during
  combined UX-10/18 work; recurrence regression strengthened. One intervening
  existing InvalidListMutation test failure did not reproduce in its focused
  or full rerun. Vendored winui-code-review: no issues above informational.
- No viewport stability or performance claim; the existing 54 px tolerance and
  separate completion drift issue remain unchanged. Separate UX-10 commit.

## UX-10/18 — Activation regression follow-up          2026-10-18

- Combined VM regression batch passed M4 9/9 plus restart, M13 11/11, M8
  17/17 and M0 4/4; M7 initially missed Launch at login. The fresh standalone
  M7 rerun passed UI, scheduled-tag and badge preflight (`m7/run-20261018-171549`,
  `vm/run-m7-gate-20261018-171403.log`). No product or tolerance change for M7.
  Captures reviewed through the integration contact sheet; manual toast/reboot
  rows remain pending. Added missing-control diagnostics for future M7 failures.
- UX-10 completion commit: 6cce524. UX-18 remains in progress. Real Windows
  Share discovers Wintodo, but the cold x64 AOT target is initially treated as
  a normal launch; source never receives ShareCompleted. Focused diagnostics
  (`vm/run-share-gate-20261018-171124.log`) prove normal-shell startup rather
  than share-only startup. Mapping/unit/manifest passes do not replace broker
  evidence. Testing the direct platform activation query used by Microsoft's
  official WinUI ShareTarget sample; no ADR reapproval or host UI fallback.

## UX-18 — Windows Text/WebLink share target complete          2026-10-18

- Implemented accepted ADR-015. Selecting Wintodo in Windows Share saves one
  root task in local default Tasks. Core maps first nonempty text line/title,
  preserves Unicode/note lines, source WebLink title and exact URL note lines;
  HTTP(S) URLs stay local, without fetch/launch/date inference or truncation.
  No dependency, migration, credential or package identity change.
- Share activation precedes notifications, MainWindow, reminder and CalDAV
  construction. Minimal native progress/error window keeps ShareOperation on
  the UI dispatcher. One save attempt; ReportCompleted follows commit. Store
  disposal and process exit verified. Empty/provider/database failures display
  localized Close-only errors and save no task. Committed-report failure has
  separate wording and never retries a write.
- Real AOT exposed two activation defects hidden by helper tests: WinUI startup
  consumes the platform payload, and the AOT IInspectable does not match the
  concrete ShareTargetActivatedEventArgs type check. Program now captures
  AppLifecycle activation before Application.Start; App explicitly queries
  IShareTargetActivatedEventArgs via CsWinRT As. No single-instance redesign.
- Main window observes external commits on return via the writer connection's
  SQLite data_version; routine local activations avoid reloads. Stable row
  selection and open title/note editor survive. Inline title drafts are retained.
  Data unit proof distinguishes local versus other-connection commits.
- Real source fixture uses native DataTransferManager HWND interop and a
  button-driven Windows Share UI. All activation/input/capture stayed in
  WintodoTest. Published x64 gate 10/10, no skips:
  `share/run-20261018-180938`, log `vm/run-share-gate-20261018-180754.log`.
  Text, WebLink, text URL, combined/repeated open-main shares, empty and failed
  provider, unavailable database, unsupported discovery and restart all pass.
  Exact title/note/default-list/task count verified after each scenario; every
  successful operation gets one task, source ShareCompleted and target exit.
- Corrected harness defects: host C++ runtime dependency (static fixture build),
  hidden source startup, wrong 1x1 shell helper HWND, picker-ready waits, real
  source button, duplicate-title wait (search/count two rows), PowerShell IntPtr,
  error Close click. The OS picker sometimes stalls before target selection;
  the harness allows one reopen before any activation/save, and preserves failed
  run evidence. No committed write retry or duration/budget relaxation.
- Final Debug x64 warnings-as-errors build: 0 warnings/errors. Full units:
  Core 202 + Data 95 + Sync 10 = 307/307, no failures/skips. x64 and ARM64
  Native AOT publish clean; generated manifests retain identity/permissions and
  advertise Text/WebLink. x64 real-share runtime proven; ARM64 runtime unclaimed.
- Final startup regression log `vm/run-share-regression-gate-20261018-181444.log`:
  M0 4/4, M7 automated UI/schedule/badge preflight, x64 AOT M13 11/11.
  Earlier affected M3/M4/M8 pass with UX-10 evidence. Manual toast/reboot,
  Narrator, M10 signing/Store and deferred perf rows stay open.
- Vendored winui-code-review completed: no issues above informational. Compiled
  bindings have explicit modes, partial observable properties/commands, theme
  resources, localized strings and IDs; no reflection/new dependency. Final
  error/main-return and integration captures reviewed through contact sheets.
  No clipping/overlap found; no share Dark/HighContrast runtime claim.
- UX-10 remains separately committed as 6cce524. Completion viewport drift
  remains separate, with the existing 54 px tolerance unchanged. No perf claim.

## UX-14 follow-up — Completion viewport restoration          2026-10-18

**Gate:** PASS — strengthened stability 3/3 twice, M3 10/10 plus restart
order, M8 17/17; Debug and Release x64 warnings-as-errors builds clean;
Core 202 + Data 95 + Sync 10 = 307/307, no failures/skips.

**Cause and shipped fix**
- The panel's item-preserving scroll updates competed with the view's delayed
  ChangeView corrections. Diagnostic tracing showed requested corrections
  followed by offsets moving in the opposite direction. During uncompletion,
  a recycled anchor made the old loop exit before restoration; a trace later
  placed that anchor about 998 px above its expected position.
- ItemsStackPanel now uses KeepScrollOffset so the existing view owns the
  anchor correction. Updates with no item transitions skip the 500 ms wait;
  an unrealized surviving anchor is scrolled into realization before correction
  resumes. Existing four-attempt bound and cancellation on new input remain.
- The gate retains its original 900 ms observation, 54 px tolerance, exact
  completed-row focus and Space restoration checks. It additionally checks
  settled completion and uncompletion positions and captures both. It focuses
  the existing menu button before wheel input to establish the foreground app.
- Final clean-checkpoint runs each pass 3/3: immediate completion, settled
  completion and settled uncompletion all have 10 px anchor drift. Selected
  completed task 099 retains its exact AutomationId as keyboard focus.
- Vendored winui-design/API checks and winui-code-review completed with no
  issues above informational. Stability, M3 and all M8 captures reviewed;
  no new clipping/overlap found. DESIGN and UX-PLAN record the resolved issue.

**Evidence and limits**
- Final stability: list-stability/run-20261018-190759 and run-20261018-191318
  (scroll-anchor.json, settled-scroll-anchor.json, uncompleted-scroll-anchor.json,
  completion-focus.json, results.json and six screenshots per run).
- M3: m3/run-20261018-191744; restart-results.json verifies persisted task order.
- M8: m8/run-20261018-192046; 17/17 and original contrast state restoration
  verified by the existing accepted harness.
- Unchanged baseline passed 3/3 this session; historical 65/93/350 px failures
  remain in History. An instrumented run also passed. A three-launch diagnostic
  batch passed its first run; the other two stopped before product assertions
  on the CLI foreground-window guard. Those failures remain in
  vm/run-viewport-investigation-20261018-185834.log; the temporary batch and
  product tracing were removed. No original assertion or tolerance was relaxed.
- All launches, synthetic input and captures stayed inside WintodoTest through
  Invoke-VmGate. No host UI automation, new dependency, ADR change or performance
  claim. Release build is verified; fresh Native AOT runtime and ARM64 execution
  were not part of this focused repair. M9 and owner-run manual gates remain open.

## UX-20 / M10 — Manual gate and release preparation          2026-10-18

**Gate:** PREPARATION PASS; owner-run UX-20 and M10 deployment gates PENDING.
Debug/Release x64 warnings-as-errors builds clean; unit tests 307/307 with no
failures/skips. Native AOT publish and unsigned MSIX packaging succeed for x64
and ARM64. Local test signing succeeds; full trust verification does not pass.

**Shipped**
- Committed the already-verified completion viewport repair as `23881eb` after
  reviewing the six-file diff, restored-project ItemsStackPanel API, existing VM
  stability/M3/M8 evidence and returned screenshot. No review findings above
  informational. Existing UI evidence remains the preceding entry; no new UI
  gate or ARM64 runtime execution is claimed in this preparation session.
- Added `docs/guides/release-checklist.md`: M6 external import, M7 reboot reminder
  and visible badge, M8 Narrator, real Radicale/Nextcloud convergence, offline
  edits, conflicts and unknown-property retention. Each row remains pending
  owner observation. The checklist explains how to retain guest state through
  reboot without restoring the standard gate checkpoint.
- Prepared fresh unsigned and test-signed x64/ARM64 packages in the ignored
  `publish/msix` directory, using the existing test PFX/public certificate.
  Packaged manifest inspection confirms the existing identity/version,
  `runFullTrust` only, toast/COM/startup/share extensions, and Text/WebLink.
  Native app, WinUI runtime, Windows App Runtime and SQLite binaries match each
  package's architecture and have no CLR directory. Required assets/PRI exist.
- `publish/msix/inspection.json` records SHA-256 hashes, source commit, package
  sizes and signature metadata. Unsigned x64: 57,071,649 bytes; ARM64:
  55,456,420 bytes. Test-signed x64: 57,082,950 bytes; ARM64: 55,467,733 bytes.
  Signing certificate matches the existing `CN=AppPublisher` public certificate.
- SignTool verification exits 1 for both test-signed packages because the
  self-signed development certificate is not trusted on the host. Logs are
  retained as `*.verify.log`; signature presence and signer matching do not
  replace a passed trust/deployment gate. No host certificate trust was added.

**Open decisions and limits**
- Final app name, exact identity/publisher and distribution route were requested
  from the owner; current placeholders remain. Production signing, release
  assets/listing, signing/release CI and Store submission remain pending those
  choices. Existing CI still uploads unsigned artifacts only.
- M10's clean-install premise requires a separate guest baseline: the normal
  `clean` checkpoint already has Developer Mode and test certificate trust.
  The checklist records this and the install/uninstall acceptance; no VM
  provisioning, certificate trust, installation or owner desktop automation
  was performed. Guest changes outside the repo require owner authorization.
- No ADR or accepted product decision changed. M9 remains owner-deferred.

## Header alignment — Center fixed-category title lettering  2026-10-18

**Gate:** PASS — header alignment 10/10, M8 17/17 in WintodoTest;
Debug/Release x64 warnings-as-errors builds clean, 307/307 tests pass without
failures/skips. WinUI code review has no findings above informational.

**Cause and fix**
- The fixed icon and title already share the center of a 44 px horizontal row.
  TextBlock's full font line metrics nevertheless put visible Tasks lettering
  2 px below the icon's ink center (115 vs 117 in the baseline capture).
- Set `TextLineBounds="Tight"` only on `SmartListTitle` so the visible letters
  center beside the fixed icon. Existing glyph size, 44 px slot, spacing, theme
  resources and AutomationIds remain intact. No arbitrary offset or new control.
  My Day/search use this title too; editable user-list titles are unchanged.
- Grounded the change with the vendored design skill, TextBlock Gallery sample,
  and restored-project TextLineBounds/API checks. DESIGN and the testing guide
  now describe the alignment and focused regression gate.

**Proof and limits**
- Header run `header-alignment/run-20261018-203731`: Tasks, Important, Planned,
  All and Completed in Light/Dark pass 10/10. Tasks differs by -0.5 px in Light
  and -1 px in Dark; every measured header is within 1 px. Returned captures and
  the `headers.png` contact sheet reviewed with no clipping/overlap.
- The first diagnostic could not locate the decorative icon in CLI control-view
  search. A raw UIA probe also found no FontIcon peer and was stopped. A later
  diagnostic captured a labeled multi-window composite, which could not map to
  UIA coordinates. Final measurement crops the known XAML icon slot relative to
  the adjacent title and uses an actual screen-region capture; it requires visible
  ink and retains measurements/screenshots. Original diagnostic failures remain
  in ignored artifacts; no product gate is claimed from them.
- The final pixel gate initially checked a 2 px ceiling; saved measurements were
  re-evaluated against the committed stricter 1 px limit, all 10 passing. The
  diagnostic-only bypass was removed. M8 `m8/run-20261018-204001` passes 17/17,
  including all four contrast palettes and accepted state restoration.
- All input, captures and UI execution stayed inside WintodoTest. No host UI
  automation or ADR change. Earlier MSIX packages are unchanged; fresh AOT/MSIX
  runtime execution and ARM64 were not part of this layout repair.

## M10 follow-up — Signed x64 header-alignment update         2026-10-18

**Gate:** PACKAGE PASS — self-contained x64 Native AOT MSIX builds with warnings
as errors, signature verified as Valid on the host. New package runtime/install
gate not executed in this session; preceding header/M8 evidence remains.

- Built the current header-alignment source into `publish/msix/Wintodo-x64.msix`
  and signed that exact filename with the existing development PFX, as requested.
- Incremented manifest version to `1.0.0.1` so it can update the prior `1.0.0.0`
  installation with the same identity/publisher. No identity or certificate change.
- Inspected packaged version, x64 PE architecture, absence of a CLR directory,
  signature presence and signer `CN=AppPublisher`. Get-AuthenticodeSignature
  returns Valid / "Signature verified." No certificate trust was added by the agent.
- Artifact: 57,082,493 bytes; SHA-256
  `072143AA0DF06AFB4AA6C7416E4E363AFA53976A18BCD436503208AFE36A3224`.
  Metadata is saved to `publish/msix/Wintodo-x64.details.json`; earlier
  `inspection.json` remains historical and describes the previous packages.
- ARM64 and the separately named test-signed packages were not rebuilt. No app
  installation, launch or host UI automation was performed. M10 production
  signing/clean-install gates and M9 remain open.

## Header alignment follow-up — Newly created user lists      2026-10-19

**Gate:** Header alignment PASS 14/14 in WintodoTest; Debug/Release x64 builds
clean, 307/307 tests pass. Signed Native AOT x64 MSIX package creation succeeds;
Get-AuthenticodeSignature returns Valid. List-icon regression PASS 14/14.

- Owner's new-list screenshot showed the same optical offset in the separate
  user-list display TextBlock. The previous correction only covered fixed
  categories. Applied `TextLineBounds="Tight"` to that display TextBlock too,
  retaining the icon picker target, bindings, title-edit command and editor.
- Expanded `run-header-alignment-gate.ps1` with freshly created lowercase
  `adwawd` and descender-bearing `Project gy` lists in Light/Dark. The new-list
  dot/title centers differ by 0.5 px and 0 px respectively in both themes.
  Fixed-category checks continue to pass; all 14 measurements meet the 1 px limit.
  Evidence: `header-alignment/run-20261018-205709`, measurements and screenshots.
  Light/Dark new-list captures visually reviewed without clipping/overlap.
- WinUI code review of the additional XAML change has no findings above
  informational. No new API, dependency, theme brush or ADR change.
- Incremented package version to `1.0.0.2`, retaining identity and the existing
  developer certificate. Rebuilt/signed the requested
  `publish/msix/Wintodo-x64.msix`: 57,082,508 bytes; SHA-256
  `BFB9A85D4FADF17734D7217D4A7F0D5C73072599C44300EA1FD045DA27D6C0EE`.
  `Wintodo-x64.details.json` records current metadata. Earlier ARM64 and
  separately named test-signed packages remain unchanged.
- All synthetic input and captures stayed in WintodoTest. No host app launch,
  install or certificate trust change. New MSIX runtime/install gate remains
  unclaimed; M9 and M10 production/clean-install rows stay open.
- Existing list-icon gate `list-icon/run-20261018-210145` passes 14/14, including
  title editing, emoji picker, persisted icon/count, placeholder hover/focus,
  Light/Dark and narrow/detail-open cases. No original assertion was relaxed.

## Placeholder dot — Owner-selected optical lowering         2026-10-19

**Gate:** PASS — header 14/14 in WintodoTest, Debug warnings-as-errors build
clean, 307/307 tests pass; Release Native AOT signed MSIX builds successfully
with warnings as errors and verifies Valid. No new MSIX runtime claim.

- Owner still perceived the dot as high while confirming emoji placement was
  good. Lowered only `ListIconPlaceholder` by 2 px using a 4 px top margin in
  its centered slot. The emoji, hover affordance and title retain their positions;
  16 px dot size and 44 px picker target remain unchanged.
- This is an explicit optical preference beyond geometric ink centering.
  Updated DESIGN and the focused pixel gate: fixed glyphs retain the 1 px
  center check; the dot now targets a 2 px lower ink center, with 1 px tolerance.
  This changes the assertion to the owner's requested position, rather than
  claiming the previous centered-dot criterion still passes.
- `header-alignment/run-20261018-210942` passes 14/14. Dot centers are 2.5 px
  below lowercase `adwawd` and 2 px below `Project gy` in Light and Dark.
  Returned dark new-list capture reviewed. WinUI diff review finds no issues
  above informational; emoji XAML is untouched. Prior list-icon gate 14/14
  remains preceding evidence and was not rerun for this dot-only change.
- Rebuilt exact requested filename `publish/msix/Wintodo-x64.msix` as version
  `1.0.0.3`, signed with the same developer certificate. Size 57,082,571 bytes;
  SHA-256 `A3499B9F92FA9D1DA440C6D746485F2F4C8888C8E81A84850EFECB3468A46CD7`.
  Current metadata is in `Wintodo-x64.details.json`. No host install, launch,
  input automation, certificate change or ARM64 rebuild. M9/M10 open rows remain.

## IMP — Onboarding and Microsoft To Do import          2026-10-19

**Gate:** AUTOMATED PASS — import gate 11/11 in WintodoTest
(`import/run-20261019-140532`, strict UIA invoke, no retries or keyboard
fallback); M8 17/17 (`m8/run-20261019-140802`) and Tasks settings 9/9
(`settings/run-20261018-221730`) after the shell/Settings changes. Debug and
Release x64 warnings-as-errors builds clean; Native AOT x64 publish clean with
no trim/AOT warnings (binary 20.11 MB). Unit tests 364/364 (Core 211, Data 95,
Sync 10, Import 48), zero failed/skipped. WinUI code review: no findings above
informational after the fixes below. **Open:** IMP-00 Entra app registration
and the owner's manual gate with real personal and work accounts.

**Shipped** (ADR-016, IMPORT-PLAN IMP-01…IMP-07)
- `Wintodo.Import`: read-only Graph client (paging, `$expand` with automatic
  fallback, 429/503 retry honouring `Retry-After`), reader, mapper, recurrence/
  date/HTML converters, recorded fixture `tests/fixtures/mstodo/basic`.
- Core `ImportSnapshot`/`IImportStore`/`ImportIdentity`; migration
  `004_import_links.sql`; store preview (rolled-back transaction), apply,
  `RemoveImportRunAsync`, dedupe by link → fingerprint → list name.
- App: `OAuth2Manager` sign-in with a loopback redirect (token kept in memory
  only), import wizard, first-run Welcome surface, Settings → Data card,
  launch flags `--show-onboarding` and Debug-only `--import-fixture <dir>`.
- Debug-only `--trace-file <path>` writes the app's trace lines for UI gates;
  the import gate uses it.

**Fixed while closing the gate**
- Reopening the wizard in one session failed: the second "Import from To Do"
  press threw inside the command (WinRT swallowed it; UIA reported "no invoke
  pattern" and the button stayed drawn as pressed). The x:Load-discarded
  `ImportWizardView` still observed the shared view model's collections, and
  `Reset()` cleared them. The view now stops its bindings and drops its
  repeaters' `ItemsSource` on `Unloaded`. A trace from `--trace-file` showed
  the command running without the wizard opening. The earlier note calling
  this harness-only was wrong; the gate's retry helper and keyboard fallback
  were removed, not kept as workarounds.
- Code review: the loopback listener no longer stops on a malformed, stalled
  (10 s) or state-mismatched request, so a local process cannot end sign-in
  early; HTTP timeouts are reported as offline instead of as a cancel;
  `GraphTodoClient` takes `IClock` for `Retry-After` dates (new unit test).
  The snapshot was already moved off the UI thread earlier in this package.
- `dotnet sln add` had added `Any CPU`/`x86` solution platforms and mapped
  every project to `Any CPU`; the solution now only adds the two new projects
  with x64/ARM64 mappings, like the rest.

**Deviations from IMPORT-PLAN**
- Redirect: loopback `http://localhost` listener chosen over a protocol
  redirect (decision 4); no manifest change.
- Welcome cards use a `SettingsCard` with an action button; a clickable card
  exposed no Invoke pattern.
- §7.3 idempotency suite lives in `Wintodo.Import.Tests/ImportStoreTests.cs`
  (it needs the fixture reader), not in `Wintodo.Data.Tests`.
- §7.4 "offline error" is not a UI gate row; offline/timeout mapping is
  covered by code review and unit tests of the client only.
- Other as-built details (counts, step change detection, possible duplicates)
  are in IMPORT-PLAN §10.

**Known issues carried forward**
- Not verified against live Graph: emoji-prefixed list names, `$expand` on
  list tasks, raw attachment `$value`, and the `OAuth2Manager` token exchange.
  All need the Entra client id in `MicrosoftTodoRegistration.ClientId` and the
  owner's manual gate.
- No ARM64 runtime or AOT runtime gate claimed for the import surfaces.

## IMP-00 — Entra app registration          2026-10-19

**Gate:** registration verified through Microsoft Graph; Debug/Release x64
warnings-as-errors builds clean, 364/364 unit tests. No UI gate rerun: the
client id is read only by the real connector, which the fixture-driven import
gate does not use. Live sign-in remains the owner's manual gate.

- On the owner's request and with their sign-in to the owner's Entra
  directory, created app "Wintodo" via the Azure CLI and Graph: client id
  `038f1bee-9c89-4f6c-9061-15210945a03e` (public by design), audience
  `AzureADandPersonalMicrosoftAccount`, v2 access tokens, public-client
  redirect `http://localhost`, delegated Graph `Tasks.Read` + `User.Read`
  (both user-consentable). No secret or certificate. Not publisher-verified,
  so consent shows "unverified"; some work tenants may need admin consent.
- `MicrosoftTodoRegistration.ClientId` now holds the client id.

## IMP — Empty-account message during live testing          2026-10-19

**Gate:** import 11/11 in WintodoTest (`import/run-20261019-143901`, now also
asserting the new warning stays hidden); Debug x64 warnings-as-errors clean;
364/364 unit tests.

- First live sign-in (personal account) succeeded against Microsoft, but the
  account returned no To Do lists, so the Choose step showed no cards and a
  disabled **Continue** with no explanation. It now shows a **No lists found**
  warning (`Todo.Import.NoLists`). The read logs list/task counts only
  (`WINTODO_IMPORT_READ`), never names, for `--trace-file` diagnosis.
- Cause of the empty result is not yet known: the owner is checking whether
  that account holds the To Do data. The manual gate stays open.

## IMP — Read lists through Graph delta          2026-10-19

**Gate:** import 11/11 in WintodoTest (`import/run-20261019-145038`, fixture
now served as two delta pages with a removed entry); Debug x64
warnings-as-errors clean; 365/365 unit tests (new delta paging test).

- Owner's manual gate: sign-in succeeded, but `GET me/todo/lists` returned
  `"value": []` for the personal account (also in Graph Explorer, v1.0 and
  beta, with more permissions). `$filter=startswith(displayName,'U')` returned
  only one of three matching lists. `GET me/todo/lists/delta` returned the
  lists. `GraphTodoClient.GetListsAsync` now reads delta pages to the
  `@odata.deltaLink` and skips `@removed` entries. Requesting
  `Tasks.ReadWrite` would not help and stays out (read-only, ADR-016).
- Community reports also mention missing tasks in the plain list-tasks call;
  not seen yet. The next owner run compares `WINTODO_IMPORT_READ` task counts
  with To Do before switching tasks to delta too.

## IMP — `Tasks.ReadWrite` for the list delta call (ADR-016 amendment 1)   2026-10-19

**Gate:** import 11/11 in WintodoTest (`import/run-20261019-145829`); Debug
x64 warnings-as-errors clean; 366/366 unit tests (new: the client sends GET
requests only, across a full fixture read and an attachment download).

- Owner's rerun after the delta change failed with "access denied": Microsoft
  documents `Tasks.ReadWrite` as the only delegated permission for
  `todoTaskList: delta`. The previous entry's "`Tasks.ReadWrite` would not
  help" was wrong for delta; it held only for the plain list call.
- Owner chose to always request `Tasks.ReadWrite` + `User.Read` (amendment 1
  to ADR-016, recorded with the alternatives). The Entra app's permissions
  were changed to match through Graph with the owner's directory sign-in;
  az was switched back to the owner's default account afterwards.
- The Connect step's info bar is now "Read-only import" and explains that
  Microsoft's sign-in asks for edit permission. IMPORT-PLAN, ARCHITECTURE and
  the client id comment updated.

## IMP — Personal-account owner gate, partial          2026-10-19

**Gate:** MANUAL PARTIAL PASS — owner-run against the owner's personal
Microsoft account: sign-in, consent, all lists shown with emoji and import
completion pass. IMP's full manual gate remains open.

- Owner compared per-list open-task counts on six lists with Microsoft To Do
  and found them equal. The plain list-tasks call therefore supplies complete
  open-task data for this account; completed-task completeness and field
  fidelity are not yet verified. No task delta change is justified by this
  result.
- Still pending: steps, HTML notes/links, due dates, reminder times,
  recurrence, importance and completed tasks; a live attachment (raw `$value`
  versus `contentBytes` fallback); whether `$expand` on list tasks succeeded
  or fell back. Inspect `WINTODO_IMPORT_READ` and any
  `WINTODO_IMPORT_EXCEPTION` lines from an owner run with `--trace-file`.
- Re-import through Settings → Data must report nothing new and create no
  duplicates. A work/school-account gate is also pending; `Tasks.ReadWrite`
  consent may need administrator approval.
- My Day, list colours/backgrounds, groups and manual order remain
  non-migratable by design (ADR-016). IMPORT-PLAN §8/§10 now distinguishes
  verified personal sign-in from the remaining checks. No ADR change.
- Preceding automated evidence remains: import 11/11, M8 17/17, settings 9/9
  in WintodoTest; 366/366 unit tests; Debug/Release and Native AOT x64 clean.
  These are prior results, not new runs in this documentation update. No host
  UI automation, commit or push performed.

## IMP — Diagnostics for the remaining live gate          2026-10-19

**Gate:** AUTOMATED PASS — import 11/11 in WintodoTest
(`import/run-20261019-174314`); Debug/Release x64 warnings-as-errors builds
clean; 368/368 unit tests, zero failed/skipped (Core 211, Data 95, Sync 10,
Import 52). Focused Graph client tests 11/11. Native AOT x64 publish clean
with no trim/AOT warnings. WinUI code review of the changed C# finds no
issues above informational. The owner's remaining manual rows stay open.

- The existing owner trace at `C:\temp\imp-trace.log` records
  `WINTODO_IMPORT_READ lists=16 tasks=894` after earlier access-denied
  attempts. It cannot identify whether expand or attachment fallback was
  used, so neither live path is claimed as verified.
- Added `WINTODO_IMPORT_READ expand=success/fallback` with task, completed,
  step and link counts per list, and `attachment=raw/contentBytes` with byte
  counts. Fallback HTTP statuses are traced separately. No names, account
  ids, task ids, request URLs, credentials or attachment contents are logged
  by the new diagnostics. Graph reads, fallback conditions and mapping are
  unchanged; no dependency or ADR change.
- Added two regression cases for the existing raw-attachment HTTP 400/404
  fallback, asserting decoded bytes and the raw → metadata request sequence.
  The existing GET-only test remains passing.
- VM trace confirms `expand=success` with fixture counts (including steps,
  links and a completed task), `attachment=raw bytes=24`, and no
  `WINTODO_IMPORT_EXCEPTION`. All eight returned captures reviewed with no
  clipping or overlap. These are fixture results, not live Graph proof.
- IMPORT-PLAN §10 includes the owner launch command, field comparisons,
  attachment check, re-import and work/school-account checklist. Preserve
  `C:\temp\imp-test.db` for the live re-import and keep local overwrite off.
- M8 17/17 and settings 9/9 remain preceding evidence; no XAML or shell
  changes in this follow-up. No host app launch or UI automation, Azure
  account change, AOT runtime test, ARM64 run, commit or push performed.
  PROGRESS history and this update are append-only as requested.

## IMP — Personal-account owner gate: fidelity and re-import          2026-10-19

**Gate:** MANUAL PASS (personal account) — owner-run against the owner's
personal Microsoft account with `--trace-file`; trace and scratch database
checked read-only afterwards. Work/school account still pending; one open
finding below.

- `$expand` on list tasks works live: 16/16 lists traced `expand=success`,
  no fallback. Attachments download through raw `$value`: 24/24 traced
  `attachment=raw` (14 KB–7.2 MB); `contentBytes` fallback not needed.
- Re-import from Settings → Data into the same database: the second run
  created only 3 tasks and 1 step, all added in To Do after the first run.
  Database: 16 lists, 897 tasks, 296 steps (equals the traced step total),
  24 attachments; every row linked once, no duplicate lists or attachments,
  nothing soft-deleted.
- Field fidelity: owner spot-checked imported tasks against To Do and
  reported the content correct. Not itemised per field.
- **Finding (open):** the first Import click in this session failed twice
  with HTTP 401 `AuthenticationException` on the attachment download, after
  a successful read. Signing in again fixed it. The access token is taken
  once at sign-in and never refreshed, so a long pause on the review step
  likely outlived it; inferred from the trace, not reproduced. The wizard
  then shows `Import_ErrorAccess` ("…may need an administrator's approval"),
  which is misleading for an expired sign-in, and Retry reuses the expired
  token.
- Personal account details and list names were removed from the earlier
  uncommitted IMP entries at the owner's request. No code change, build or
  test run in this entry.

## IMP — Expired sign-in asks to sign in again          2026-10-19

**Gate:** AUTOMATED PASS — import 12/12 in WintodoTest
(`import/run-20261019-201052`, one new row); Debug x64 warnings-as-errors
build clean; 370/370 unit tests (Import 54). `/winui-code-review`: nothing
above informational. Release build, AOT publish and the M8/settings gates
were not re-run (no XAML or shell change).

- Fixes the live finding above. Any Graph 401 is now
  `GraphAuthorizationException.IsSignInExpired`. During import the wizard
  drops the stale reader, returns to the Connect step and shows
  `Import_ErrorSignInExpired`; signing in again re-reads To Do and keeps the
  list choices and options for this wizard session. A 403 still shows
  `Import_ErrorAccess`. A 401 never falls back to `contentBytes` with the
  same token (unit test).
- Debug-only `--import-fixture-expire-once`: the first fixture session's raw
  attachment requests return Graph's expired-token 401. The new gate row
  deselects a list, imports, gets the expired message, signs in again, finds
  the list still deselected and completes the import (3 tasks, 1 new list).
- Deliberately no silent token refresh: the token stays in memory for one
  sign-in (ADR-016). ARCHITECTURE, IMPORT-PLAN §8/§10 and the testing guide
  updated.

## Repo hygiene — personal data removed          2026-10-19

**Gate:** n/a (documentation and one code comment). Full scan of tracked
files for emails, directory/object ids, personal handles, host paths,
secrets, tokens and keys; nothing remains except the public Entra client id
and the repository URL.

- At the owner's request, edited earlier entries in place (an exception to
  append-only history): IMP-00 and the amendment-1 entry no longer name the
  directory account, directory id or app object id; PLAN, ADR-011/012/013
  say "the owner" instead of a personal handle; the client-id comment no
  longer names the directory.
- Not changed here: these values remain in git history, and every commit's
  author address is a personal email. Removing them needs a history rewrite
  and force push, which is the owner's decision.

## Repo hygiene — git history rewritten          2026-10-19

**Gate:** history scan clean — every commit, file version and commit message
checked for emails, directory/object ids, names, handles, host paths, secrets
and image metadata. Final tree unchanged by the rewrite (same tree hash);
87 commits, subjects and dates preserved.

- At the owner's request, rewrote all of `main` (fast-export filter) and
  force-pushed: the redactions of the entry above now apply to every
  historical version, and all commits use the owner's GitHub noreply
  identity instead of a personal name and email. This repository's git
  config now sets that identity. Commit hashes changed; other clones must
  be re-cloned.
- The local `tests/ui/artifacts/ux13-baseline` worktree was moved to the
  rewritten copy of its commit. The previous entry's "remain in git history"
  note is superseded.

## IMP-08 — Correct the sign-in browser response          2026-10-19

**Gate:** PASS — Debug x64 build: zero warnings/errors; 374/374 tests, zero
failed/skipped; WintodoTest import gate 12/12, zero failed/skipped. Returned
screenshots visually reviewed. Vendored winui-code-review: no findings above
informational; the browser page is HTML and no XAML changed.

**Shipped:** Error redirects use a separate localised failure message. The pure
response builder HTML-encodes title and messages, supports dark mode and loads
no external resources. Four Import test cases cover success/failure and encoding.

**Deviations:** None. Live Microsoft sign-in remains owner-only.

## IMP-09 — Download only new attachments, streamed          2026-10-19

**Gate:** PASS — Debug x64 zero warnings/errors; 378/378 tests, zero skips.
WintodoTest import 12/12, zero failed/skipped; second-run trace has zero raw
attachment downloads. Returned captures reviewed; winui-code-review has no new
findings above informational. An earlier full test run failed the existing
Import_CannotMoveAParentAwayFromExistingChildren in SQLite initialization with
ObjectDisposedException; the complete rerun passed.

**Shipped:** Preview exposes an in-memory pending id set. Downloads filter by
that set and stream raw or base64 JSON content to staging, reporting bytes.
Data and Import tests cover re-runs, deleted tasks and incremental transfers.

**Deviations:** The BCL streaming JSON reader decodes contentBytes directly;
all object JSON remains source-generated. Existing exception traces need a
separate privacy repair, recorded as IMP-25 without expanding this package.

## IMP-10 — Resume Review after expired sign-in          2026-10-20

**Gate:** PASS — Debug x64 zero warnings/errors; 381/381 tests, zero
failed/skipped; VM import 12/12 including no second read in the expiry row and
zero re-run attachment downloads. Returned Done capture reviewed.
winui-code-review: no new findings above informational.

**Shipped:** Keep export, choices and pending ids on 401. A fresh sign-in checks
/me only; same account resumes Review with the continue message, a different
account rereads. Three Import identity tests cover same/different/missing ids.

**Deviations:** None; tokens remain in memory for a single sign-in. The
pre-existing exception-trace finding remains in the separate IMP-25 row.

## IMP-11 — Keep Welcome when the iCalendar picker is cancelled          2026-10-20

**Gate:** PASS — Debug x64 zero warnings/errors; 381/381 unit tests for the
package build. VM import 14/14, zero failed/skipped, including cancelled picker.
Returned Welcome/flow captures reviewed; winui-code-review no new findings above
informational. First gate: 12/14; cancelled-picker window lookup and the separate
remove-dialog text assertion failed. The picker row now waits and uses ID 2.

**Shipped:** Open the picker over Welcome; complete onboarding only after an
.ics import applies. Picker and preview cancellation preserve Welcome.

**Deviations:** Preserve the async command type used by generated x:Bind code.

## IMP-12 — Confirm removal of this import          2026-10-20

**Gate:** PASS — Debug x64 zero warnings/errors; 381/381 package tests; VM
import 14/14, zero failed/skipped. Remove dialog capture reviewed. Vendored
winui-code-review: no new findings above informational.

**Shipped:** Always confirm created task/list/step counts, regardless of task
confirmation preferences. Cancel is default; explain that existing tasks and
updates remain and removal cannot be undone. Existing action ID preserved;
Todo.Import.RemoveConfirm and .Primary added. Cancel preserves the run.

**Deviations:** Dialog coordination stays in the wizard view rather than the
shell dialog partial, so x:Load lifetime owns its callback subscription.
First combined gate failed 2/14 rows (picker lookup and PowerShell apostrophe
quoting in removal text); corrected rerun passes all rows.

## IMP-13 — Report values kept but not converted          2026-10-20

**Gate:** PASS — Debug x64 zero warnings/errors; 383/383 unit tests, zero skips;
VM import 14/14 including visible preserved-repeat and acknowledged counts.
Returned Review/Done captures reviewed; winui-code-review no new findings above
informational. Intermittent Data initialization failures in existing tests are
tracked separately as IMP-26; complete reruns pass.

**Shipped:** Snapshot/outcome counts for repeats preserved as text, empty titles
renamed (including steps), and acknowledged reminders. Only nonzero counts show
in Review/Done. Core and Import tests cover counting and mapper/store propagation.

**Deviations:** Counts describe the selected snapshot, including unchanged
items, so the preservation explanation remains visible on re-import.

## IMP-14 — Wizard frame and keyboard orientation          2026-10-20

**Gate:** PASS — Debug x64 zero warnings/errors; 392/392 unit tests, zero
failed/skipped. WintodoTest import 18/18 and M8 17/17; returned import and
contrast captures reviewed. Vendored winui-code-review: no unresolved findings
above informational for this package.

**Shipped:** Four-step polite caption, Level2 headings, fixed footer,
programmatic primary-target focus, Enter primary action and Escape Back/Cancel.
Shell Escape routes to the visible wizard; open ContentDialogs retain default
keyboard handling. All original AutomationIds stay.

**Deviations:** Shell accelerator routing was needed for Escape precedence.
Earlier expanded import runs: 15/18 (Review Escape, Settings history, throttle
Cancel) and 16/18 (Review Escape, Settings history); corrected run 18/18.

## IMP-15 — Explain list choices and attachment cost          2026-10-20

**Gate:** PASS — Debug x64 zero warnings/errors; 392/392 tests, zero skips;
VM import 18/18 and M8 17/17. Choice/selection captures reviewed;
winui-code-review no unresolved findings above informational.

**Shipped:** Open/completed counts, three-state Select all with deterministic
all/none command, live list/task totals, prior-import and name-merge hints,
flagged-email explanation, selected attachment count/size, no-selection caption.
Import tests verify hint data; gate verifies all/none/totals/disabled Continue.

**Deviations:** Choice state is in a partial file to keep view models below 600
lines. Header-only resource ids prevent localisation overwriting bound descriptions.

## IMP-16 — Group review and expose duplicates          2026-10-20

**Gate:** PASS — Debug x64 zero warnings/errors; 392/392 tests, zero skips;
VM import 18/18, M8 17/17; performance fixture 1/1. Preview of 1,000 tasks
measured 893.4 ms serial baseline (later production comparison 530.4/335.6 ms)
in PERF.md. Review captures reviewed; alignment/empty-group findings fixed.
winui-code-review no unresolved findings above informational.

**Shipped:** Will add/update/left-alone groups, attachment sizes, up to 50
in-memory duplicate titles and opt-in, per-list expander, cancellable preview.
Tests cover opt-in, title cap and cancelled preview with no source rows.

**Deviations:** A test-only four-list candidate was measured alongside preview
before IMP-20; production parallelism is deferred to its own package.

## IMP-17 — Clear completion and My Day hand-off          2026-10-20

**Gate:** PASS — Debug x64 zero warnings/errors; 392/392 tests; VM import 18/18
and M8 17/17, zero failed/skipped. Done/expiry captures reviewed;
winui-code-review no unresolved findings above informational.

**Shipped:** Success/up-to-date InfoBar, grouped counts, Copy details containing
account/date/version/counts, and ordinary Open My Day navigation with its hint.
Actions use two footer rows so they fit narrow panes. Finish focus verified.

**Deviations:** Clipboard and package version belong to the view; model raises
text/navigation requests. No task/list names are included in copied details.

## IMP-18 — Actionable errors and visible Microsoft retries          2026-10-20

**Gate:** AUTOMATED PASS — Debug x64 zero warnings/errors; 392/392 tests;
VM import 18/18 and M8 17/17. Retry callback/tenant-claim tests pass;
expiry action and 429 message gate pass. Error/throttle captures reviewed;
winui-code-review no unresolved findings above informational.

**Shipped:** Titled InfoBar with retry/sign-in action, visible capped retry delay,
fixture 429 seam, tenant-specific administrator link only for a work-tenant claim.
Same-account resume notice is informational rather than a red error.

**Deviations / owner:** Admin-consent URL stays **verify** until owner work/school
sign-in/consent gate. No live Microsoft sign-in was attempted. Existing exception
trace repair remains the separate IMP-25 finding.

## IMP-19 — Show every imported account          2026-10-20

**Gate:** PASS — Debug x64 zero warnings/errors; 392/392 tests; VM import 18/18,
M8 17/17 and settings 9/9, zero failed/skipped. Settings captures reviewed;
winui-code-review no unresolved findings above informational.

**Shipped:** Settings Data and Connect list every imported account with a local
import date. New Todo.Settings.Data.MicrosoftTodoAccounts ID retained as API.
Two-account store test verifies complete history. Header-only localisation keeps
the bound description intact alongside the existing explanatory text.

**Deviations:** Corrected an earlier status-edit mistake that marked this row
done before implementation; current status and this commit reflect actual work.

## IMP-20 — Measured bounded list reads          2026-10-20

**Gate:** PASS — Debug x64 zero warnings/errors; 392/392 tests, VM import 18/18,
M8 17/17, settings 9/9. VM performance runs 1/1 each; PERF.md records candidate
before production change and production one/four-worker comparison.

**Shipped:** Four list workers, source-order output, completed-list progress and
shared retry wait. Shared-client throttle test ensures another request waits.
Production read 1434.7 → 455.4 ms; total read/preview/save 2929.2 → 2264.2 ms.

**Deviations:** Downloads stay serial: the 1,000-task fixture has no attachments,
so measurements do not justify adding download concurrency. No live-account
performance claim. The owner may supply that measurement later.

## IMP-21 — Recover interrupted import files          2026-10-20

**Gate:** PASS — Debug x64 zero warnings/errors; 392/392 tests including Data
recovery preservation/orphan cleanup, zero skips. VM import 18/18, M8 17/17,
settings 9/9. winui-code-review no unresolved findings above informational.

**Shipped:** Off-thread startup sweep of abandoned staging and UUID task folders
with no attachment rows. Keep referenced files. Busy close confirms, cancels
reading/download, and waits for Saving before closing.

**Choice / deviations:** Keep the current copy-inside-transaction implementation
and make §5 match it, avoiding a new post-commit rename failure path. Normal
profile sweeps only; scratch DBs share its attachment root and must not delete
files belonging to another DB. The close-confirm Saving timing is implemented
but has no dedicated VM kill/close timing row; it remains unclaimed.

## IMP-22 — Final polish gate, review and documentation          2026-10-20

**Gate:** PASS — final Debug x64 zero warnings/errors; 392/392 unit tests,
zero failed/skipped. WintodoTest final import 20/20, M8 17/17, settings 9/9.
Both latency-fixture measurement runs 1/1. Returned import (including two-account),
Settings and four contrast-palette captures reviewed. Vendored winui-code-review
no unresolved findings above informational for implemented changes.

**Shipped:** Gate checks pending-only attachment downloads, expiry resume with
one read, removal confirmation, Welcome picker cancellation, primary focus,
Escape, Select all/live totals, recovery action, throttle message, two accounts
and My Day hand-off. DESIGN §10.2/§12, IMPORT-PLAN §10/§11 and Current state updated.
All IMP-08…22 have separate local commits. No push.

**Gate history:** Import runs 12/12 (three), 12/14 then 14/14 (two), 15/18,
16/18, then 18/18 (two) and final 20/20. Failed rows were cancelled Welcome
picker lookup, removal text quote truncation, Review Escape, Settings account
history and throttle Cancel. Corrected harness/window lookup, localisation,
popup keyboard routing and UI alignment; no row skipped or tolerance relaxed.
M8 17/17; settings 9/9; perf 1/1 twice. Logs/captures under tests/ui/artifacts.

**Deviations / remaining:** IMP-20 downloads stay serial (unmeasured);
IMP-21 uses existing copy-before-commit with normal-profile recovery, skipping
shared-root scratch DBs. Close/Saving timing has no dedicated VM gate and is
unclaimed. IMP-18 admin-consent URL remains **verify**, owner work/school gate.
IMP-23/24 untouched. New findings IMP-25 exception-trace privacy and IMP-26
intermittent SQLite initialization remain open; earlier Data failures are named
in package entries, final complete suite passes. No AOT runtime publish claim.

## Local import-polish MSIX 1.0.0.4          2026-10-20

**Gate:** PASS — Release x64 Native AOT project packaging with warnings as errors;
392/392 unit tests, zero failed/skipped. Authenticode Valid and SignTool /pa /v
verify: one file, zero warnings/errors. Package inspected for identity/version,
native x64 executable, WinUI/WindowsAppRuntime/SQLite, resources and extensions.

**Delivered:** publish/msix/Wintodo-1.0.0.4-x64.msix (58,253,662 bytes), built
from import-polish e65b605 plus the version-only manifest change. Existing test
certificate and package identity retained. SHA-256:
96AE306FBD07E66B2FABF709A866BDF01663005C3783C6510FE9F1A3A89A5716.
Metadata: publish/msix/Wintodo-1.0.0.4-x64.details.json.

**Deviations / remaining:** x64 only, matching the owner's machine. No host
installation, trust change, launch or UI automation; owner installs and checks.
No production timestamp/signing or M10 clean-install/runtime gate claimed.

## Header title descender clipping          2026-10-20

**Gate:** PASS — header alignment 16/16, M8 17/17, list-icon 14/14 in
WintodoTest; Debug x64 warnings-as-errors build clean; 392/392 unit tests.
WinUI code review: nothing above informational.

**Cause and fix**
- Owner screenshot: user-list title `Покращити гру` lost the bottoms of `р`/`у`.
  `TextLineBounds="Tight"` ends the title's text box at the baseline, and the
  vertically centred `UserListTitleButton` sized itself to that 22 px box; its
  content presenter clipped everything below the baseline.
- `UserListTitleButton` now stretches to the 44 px icon row. The text stays
  centred, so ink alignment is unchanged; the hover/focus plate is 44 px tall,
  matching the icon button. Fixed-category titles were not clipped (no button).

**Gate change:** `run-header-alignment-gate.ps1` adds a Cyrillic descender list,
aligns user-list titles on the cap-to-baseline band (baseline from `adwawd`),
and fails if descender titles draw less than 5 px below it. Before the fix it
failed 4/16 (1 px descent); after, every descender title draws 6 px, deltas
2.0–2.5 px. The earlier 2026-10-19 `Project gy` pass had missed the clipping.
Artifacts: `header-alignment/run-20261019-223424` (fail run `…-222943`),
`m8/run-20261019-223832`, `list-icon/run-20261019-224850`.

**Package:** signed self-contained Native AOT x64
`publish/msix/Wintodo-1.0.0.5-x64.msix` (58,253,915 bytes; SHA-256
D766052B75FF6F8208C2174D4187EF314ADB7B3DE5DEC9674D8CF773D3025F36) includes the
fix; version raised from `1.0.0.4`, identity and test signer unchanged.
Authenticode Valid; SignTool `/pa /v` zero warnings/errors; native x64
binaries, assets, extensions and capabilities inspected.

**Deviations / remaining:** Built from the uncommitted working tree on top of
`8c5a066`. Owner installation/runtime check pending; no host installation or
UI automation. ARM64 not rebuilt.

### 2026-11-08 — Deployment readiness and GitHub release plan

- Added `docs/plans/deployment-readiness.md`, covering the read-only audit's
  data-integrity/API findings, credential and personal-data safeguards,
  patched AOT toolchain, CI reproducibility, packaging/versioning/signing,
  release documentation, clean deployment gates and authorized publication.
- Defined DEP-01 through DEP-20 with dependencies, pending ownership/status,
  acceptance criteria and an evidence register. Owner decisions and the
  existing M9 deferral remain explicit; no runtime gate was marked passed.
- Linked the plan from `docs/README.md`; new planning documents belong under
  `docs/plans/`.
- Validation: all 20 work packages have matching tracking rows; relative links
  resolve; targeted private-path/key/token patterns are absent; diff whitespace
  checks pass. Builds, unit tests and UI gates were not run for this
  documentation-only change. Application code, CI and signing remain unchanged.

### 2026-11-08 — M10 / DEP-01, DEP-02 and preliminary DEP-13 parallel batch

- **Shipped:** Commit `2e149ca` adds a narrow `.gitattributes` rule for raw
  Microsoft To Do `.bin` attachment fixtures and raises `global.json`'s stable
  .NET 10 SDK minimum from 10.0.401 to 10.0.403. Production code, fixture bytes,
  assertions, package identity and signing configuration were not changed.
- **DEP-01 — LOCAL PASS; GitHub CI PENDING:** Fresh Windows checkout with
  `core.autocrlf=true` reproduced both planned byte-preservation failures:
  71/73 import tests passed and the fixture expanded from 24 to 26 bytes.
  With the attribute, the 24-byte working-tree blob equals the repository blob.
  Clean `dotnet build Wintodo.sln -p:Platform=x64 -warnaserror` and all four MTP
  suites passed 392/392 with zero failures/skips, TRX and coverage collected.
  Candidate tree `b68275dacebc6683ac36810f47a01122792715cd` exactly matches the
  committed configuration fixes. Evidence: `artifacts/dep01/evidence.json`.
- **DEP-02 — LOCAL AOT/NuGet PASS; runner/native review PENDING:** Official
  metadata confirms 10.0.14 fixes GHSA-p3jp-9v83-76w9. Fresh x64/ARM64 AOT
  publishes with warnings-as-errors resolved patched compiler/runtime packs.
  PE architecture and absent-CLR checks pass. Direct/transitive NuGet scans
  report zero vulnerable packages across nine solution projects and separate
  target app graphs. Evidence: `artifacts/dep02-toolchain/result.json`.
- **DEP-13 — PRELIMINARY SCANS PASS; policy/final review PENDING:** Official-
  checksum-verified Gitleaks 8.30.1 found zero matches in reachable history,
  committed source archive and current tree including the new plan. Reviewed
  401 tracked files, 106 reachable commits, 1,239 blobs, synthetic email
  markers and identifying metadata fields of eight JPEGs, eight PNGs and one
  ICO. Evidence: `artifacts/dep13/privacy-audit.json`; raw data stays ignored.
- **Remaining / deviations:** No push or new GitHub CI run, UI automation,
  MSIX packaging, signing, installation, trust or runtime verification was
  performed. Comprehensive native/tool advisory coverage, chosen runner proof,
  public attribution/licence, source archive tooling policy, screenshot
  visual/OCR review and final release gates remain pending. DEP-01/02/13 are
  not marked complete. Owner decisions and M9 deferral are preserved. Existing
  plan/index/progress edits remain in the working tree; only the two validated
  configuration fixes were committed.

### 2026-11-08 — M10 / DEP-01 CI closure and DEP-03, DEP-05, DEP-11 batch

- **DEP-01 COMPLETE:** committed/pushed tracking as `5604256`; GitHub CI run
  `42424857115` passed clean build and all four suites, 392/392, zero skipped,
  verified from downloaded TRX. This released the three dependent work packages.
- **DEP-03 COMPLETE (`97e7107`):** pull checks current dirty/pending state,
  Sequence, membership, tombstones and remote version inside the writer
  transaction. Newer local state becomes an explicit conflict; counts reflect
  actual writes and unresolved deltas retain the old token for restart. All
  three chooser outcomes preserve/discard flat steps as selected; normal store
  callers retain default behavior. Baseline races failed 12/12; Sync passes
  33/33, including restart and second-client simulations. Initial integration
  exposed three Undo failures from clearing automatic transaction enlistment;
  the conditional explicit-transaction fix restores Undo 6/6 and full Data.
- **DEP-05 COMPLETE (`0d5dc94`):** Graph resolves URLs then checks scheme,
  normalized host, effective port, userinfo and fragment before authentication.
  App uses the redirect-disabled production factory. Seven baseline bypass
  cases failed; destination tests 31/31 and Import 104/104 pass. Real loopback
  301/302/303/307/308 redirects never reach the second origin with a request.
  GET-only, timeout, retry/cancellation and attachment fallback are preserved.
- **DEP-11 COMPLETE (`015a6a8`):** rejects future schemas before journal changes
  or writes and releases failed initialization handles. All nine new cases
  pass, including huge versions, unchanged rejected files/rows, supported 1–4
  upgrades and restored backups; existing migration/list tests 10/10 pass.
  Localized startup/share guidance is wired; startup closes without writing
  placement. Schema VM gate passes 5/5 with unchanged bytes after both close
  actions and reopening. Warning screenshot passed visual review.
- **Integrated gates PASS:** Debug/Release x64 builds zero warnings/errors;
  455/455 MTP tests, zero skips (212 Core, 106 Data, 104 Import, 33 Sync).
  WintodoTest M13 11/11, import 20/20, M8 17/17; all captures reviewed, including
  four contrast palettes. Vendored WinUI code review: no finding above
  informational. Current source Gitleaks 8.30.1: zero findings in 410 files.
- **Evidence:** `artifacts/dep03/evidence.json`, `artifacts/dep05/evidence.json`,
  `artifacts/dep11-schema/evidence.json` and
  `artifacts/deployment-batch02/evidence.json`; raw logs/TRX/coverage remain
  ignored/private. Capture runs: schema `run-eb127d4c11884531a4c7566cc8a51453`,
  M13 `run-20261107-234155`, import `run-20261107-234615`, M8 `run-20261107-235630`.
- **CI PASS:** implementation/evidence pushed as `6342f82`; GitHub run
  `42428523717` passed compilation and all four suites, 455/455, zero skipped,
  verified from downloaded TRX. Implementation code remains in the three
  separately reviewable DEP commits above.
- **Remaining:** no new AOT/MSIX, signed final
  deployment, live-server or actual conflict-dialog UI gate is claimed. DEP-04,
  DEP-06 and the other pending work remain open. No schema migration, accepted
  ADR change, host UI automation, provisioning or certificate trust change;
  owner decisions and M9 performance deferral are preserved.

## M10 — Deployment readiness, third parallel batch          2026-11-08

- **Shipped:** DEP-06 rejects every CalDAV redirect before reading its body;
  the production handler no longer replays requests. DEP-08 replaces app/provider
  failure output with safe type/status codes, keeps localized recovery guidance,
  disables native raw binding tracing and exports only validated CI counters.
  DEP-09 releases authenticated import connections and awaits teardown on final
  cancel, navigation, reset and shutdown. Committed saves finish before close;
  old callbacks cannot restore dismissed state. IMP-25 is complete.
- **Regression proof:** 41 redirect cases (37 baseline security failures),
  nine Core privacy cases, two sync-output baseline failures and 11 import
  lifetime cases. Final MTP 518/518, zero failed/skipped (221/106/115/76).
  Debug/Release x64 builds: zero warnings/errors. Release formatter 9/9; safe
  exporter markers/counters plus five invalid-report cases pass.
- **Guest gates:** M13 11/11, import 25/25, M8 17/17 and Release JIT
  diagnostics 6/6. The first import run failed 24/25 because WinApp refused the
  harness's missing Alt+F4 system-key opt-in; the guest-only script fix passed a
  full rerun. All 49 final captures were reviewed individually. Vendored WinUI
  review: no finding above informational. Existing reconnect-hint and capture
  coverage limits are retained in the review records.
- **Evidence:** `artifacts/dep06/evidence.json`, `artifacts/dep08/evidence.json`,
  `artifacts/dep09/evidence.json`, `artifacts/dep-batch3/evidence.json` and
  its `visual-*.json` records. Source-only Gitleaks: zero findings in 422 files.
  Raw logs/TRX/coverage remain ignored/private. Final source identity is in the
  integrated record; the batch is committed locally and fresh GitHub CI is pending.
- **Remaining:** DEP-07 streaming byte budgets/deadlines, DEP-04 durable move
  design and the remaining toolchain/CI/privacy/identity/signing work. Release
  checks here use JIT layouts; no new AOT/MSIX or final deployment is claimed.
  No host UI automation, certificate trust, machine provisioning, schema
  migration, accepted ADR change or release publication. M9 stays owner-deferred.

### 2026-11-08 — M10 / DEP-07, DEP-14 and DEP-04 proposal parallel batch

- **Status:** DEP-07 automated acceptance PASS. DEP-14 pre-signing checks PASS;
  final signed-package acceptance PENDING. DEP-04 baseline FAIL 7/7 and ADR-017
  PROPOSED; owner acknowledgement/implementation PENDING for the next batch.
- **Shipped:** bounded headers-first Graph/CalDAV reads, actual/declared/decoded
  byte budgets, request/body/parser deadlines and partial staging cleanup. Limits
  are in `docs/guides/network-limits.md`; no dependency, SQL or schema changed.
  Release source mapping, native basename-only CodeView, private symbols and
  relative summaries fix identifying build paths. The privacy scanner uses only
  Python's standard library and has 18 passing regressions.
- **Validation:** final Debug/Release x64 warnings-as-errors builds PASS with
  zero warnings/errors. MTP PASS 567/567, zero failed/skipped (Core 227, Data 106,
  Import 144, Sync 90), including 49 new cases. Fresh x64/ARM64 AOT publishes PASS;
  integrated layout/summary privacy PASS, 649 files and zero findings. Isolated
  native-overlay unsigned x64 MSIX/summary privacy PASS, 322 files. That package
  is payload-seam evidence, not the final integrated signed release candidate.
  WintodoTest import 25/25, Debug M13 11/11 and x64 AOT M13 11/11 PASS. All 23
  final captures were viewed individually. Changed-code WinUI review has nothing
  above informational. Source-only Gitleaks PASS with zero findings in 433 files.
- **Initial gate failure:** import FAIL 23/25. The rendered removal dialog's
  one-shot popup search missed button IDs; a partial ContentDialog override now
  assigns local IDs in OnApplyTemplate, preserving styles/default Cancel. Another
  launch failed readiness before any Graph operation; the trace reached interactive,
  and failure capture used a stale HWND. The harness now validates current HWND/PID
  ownership and prevents failed-launch overwrite; four mocked lifecycle cases PASS.
  Copying initial artifacts failed on an open scratch DB; recovered results JSON
  was unreadable, so console FAIL is retained. The original acquisition trigger
  is unproven. The full clean rerun, structured results and captures PASS.
- **Notes:** existing reconnect completion hint remains informational. The AOT
  title-bar placeholder matches the October baseline; final icons/branding remain
  DEP-17. Final import/removal through live sign-in and installed-MSIX behavior
  remain DEP-19; native ARM64 runtime was not tested. No new M8 or performance
  claim is made. M9 remains owner-deferred.
- **Decision/evidence:** `docs/adr/ADR-017-recoverable-synced-task-moves.md` and
  `docs/plans/dep04-synced-moves.md` contain the reviewed durable move proposal;
  failing baseline tests stay in ignored scratch. Final local source identity,
  overlay/candidate hashes, safe counters and capture review records are linked
  from `artifacts/dep-batch4/evidence.json` and the deployment plan. Raw logs,
  symbols, coverage, test data and captures remain private/ignored.
- **Next:** DEP-04 after acknowledgement; DEP-10 provenance and DEP-15 CI
  hardening can proceed independently. Fresh GitHub CI, native/tool advisory
  coverage, attribution/archive decisions, final identity/signing/deployment and
  publication remain pending.

### 2026-11-08 — M10 DEP-10/15 implementation and DEP-12 inventory

- **Shipped:** Graph downloads/final copies receive privacy-minimal Internet
  zone metadata, with ordinary IO/permission failures using existing cleanup.
  Attachment opens retain Windows Launcher and request `TreatAsUntrusted`.
  CI pins independently verified Actions, disables persisted checkout
  credentials, adds reviewed dependency updates and redacted scanner/audit/
  version gates, and prepares weekly/manual trusted-main unsigned AOT
  candidates with exact-artifact privacy checks and explicit retention.
  DEP-12's concrete override matrix/proposal is ready; behavior is unchanged.
- **Host validation — PASS:** Debug/Release x64 warnings-as-errors builds;
  all four MTP suites 578/578, zero failed/skipped; 11 new provenance and 27
  scanner/privacy regressions; safe-TRX marker/invalid-input checks; Actionlint
  and PowerShell parsing; local history/source secret scans and solution/app
  direct/transitive audits, zero findings/advisories. Fresh x64/ARM64 AOT
  publishes and both layouts/summary privacy scan pass, 649 files, zero findings.
  WinUI review of changed attachment command has no issue above informational.
- **VM preflight — FAIL; UI tests not run:** WintodoTest's clean checkpoint
  contains SDK 10.0.401; the repo requests 10.0.403. Full read-only diagnostic
  confirms SDK resolution failure. No guest SDK install, weaker pin or host UI
  fallback. Focused provenance/import/open/delete/restart and screenshot
  acceptance remain pending after owner-invoked setup. Earlier gate PASS
  results do not certify this source.
- **Limits/deviations:** initial concurrent audit report contention was repaired
  with per-run private directories. GitHub branch protection/rulesets return
  the current private-plan HTTP 403; no remote settings changed. Fresh remote
  CI, transitive lockfiles, native/tool advisory review, unsupported-filesystem
  runtime checks, owner override/ADR-017 decisions, final identity/signing/
  installed-package gates, ARM64 runtime and publication remain pending.
- **Evidence:** source/candidate hashes, safe counters, toolchain graph and
  pending/failure dispositions are in `artifacts/dep-batch5/evidence.json` and
  [the deployment plan](plans/deployment-readiness.md). Raw logs/test/scanner
  reports, scratch data and symbols remain private/ignored. Work is committed
  locally as an M10 preparation unit; no push or release publication.

### 2026-11-08 — M10 sixth deployment batch: locked dependencies and native/source review

- **Gate:** final Debug/Release x64 builds PASS, zero warnings/errors; MTP
  578/578, zero failed/skipped (Core 227, Data 106, Import 155, Sync 90).
  Scanner/privacy regressions 27/27 and nine-project NuGet audit PASS.
- **Shipped groundwork:** 20 reviewed NuGet lockfiles, target-specific restore
  selection, explicit HTTPS package source, default locked restore and guards
  against missing locks/forced updates. Seventeen focused checks PASS; ordinary
  and AOT x64/ARM64 graphs retain their lock hashes. CI and testing docs agree.
- **Privacy:** 23 ignore checks PASS; reviewed baseline archive preserves all
  19 fixture files and required notices exactly. All 17 raster assets pass
  bounded visual/metadata review; OCR unavailable and future screenshots pending.
  Source archive excludes only the local CodeGraph scaffold. Attribution and
  background-image redistribution proof remain pending.
- **Native/tool review:** 103/103 payload DLLs match restored package content;
  SQLite 3.53.4 matches upstream identity/patch records. WinApp HarfBuzz advisory
  applicability, CLI embedded-runtime provenance and exact native vendor mappings
  remain pending. Bounded packaging-source review found no direct subsetter call;
  no release advisory-free claim or machine update is made.
- **Limits:** latest remote PASS predates recent changes; protection/ruleset
  APIs still return HTTP 403. ADR-017, production override policy, guest SDK
  setup, identity/signing/licensing and final deployment remain owner-pending.
  No fresh AOT publish, UI gate, signed package, remote write or publication.
- **Evidence:** docs/plans/deployment-readiness.md and linked native/source
  reports; redacted integration record artifacts/dep-batch6/evidence.json.

### 2026-11-08 — M10 DEP-04: recoverable synced moves under acknowledged ADR-017

- **Gate:** Debug/Release x64 warnings-as-errors builds PASS; MTP 678/678,
  zero failed/skipped (Core 231, Data 130, Import 155, Sync 162). Independent
  SQLite/CalDAV matrix 71/71, focused Data 23/23, Core writer 4/4 and script
  regressions 27/27 PASS. Final nine-project NuGet audit: zero advisories.
- **Shipped:** migration 005 with grouped move outbox and internal deletion
  provenance; conditional create-confirm-remove recovery, source binding proof,
  revision/change-boundary guards, atomic family completion, parent/step moves,
  repeated moves/undo and safe chooser compensation. Newly authored fields and
  unknown iCalendar/category parameters survive move serialization.
- **Native:** fresh x64/ARM64 AOT publishes PASS; both layouts and summary
  privacy scan PASS across 649 files, zero findings. Exact hashes/source overlays
  are in artifacts/dep04-integration/evidence.json. Final signed packages pending.
- **Preserved failures:** baseline 16/19 failed; move iterations 38/51, 50/51,
  57/62; initial integration 673/677. Root-only cached conflict takeover was
  replaced with fresh verification and a no-mutation offline control. Old pull
  move tests assert durable deferral while retaining local/revision/token checks.
  Ordinary remote-deletion KeepBoth retains original step UIDs and collections.
- **Pending:** affected schema/M13/move/undo/interop UI and visual checks need
  WintodoTest SDK setup (10.0.401 installed, 10.0.403 required). Guest unchanged;
  no host fallback. Live providers, final installed packages, native advisories,
  DEP-12 policy and branding/signing/licensing remain pending. No remote push,
  settings change, certificate trust, machine provisioning or publication.
- **Docs:** accepted ADR-017, architecture/data model, implementation plan,
  deployment tracking and schema-6 seed/gate references updated.

## M10 — Parallel package inspection and release-documentation preparation — 2026-11-08

- **Gate:** Debug/Release x64 warnings-as-errors builds PASS, zero warnings/errors;
  MTP 678/678 with zero failed/skipped. All 51 script tests PASS, including
  24 new package regressions. Actionlint and the synthetic CI argument/report
  invocation PASS. All 40 local links in new preparation documents resolve.
- **Shipped:** reusable exact-MSIX structural/privacy inspection, optional
  source identity/version and reviewed payload expectations, sanitized hashes
  and reports; unsigned-candidate CI integration; source-backed unpublished
  privacy/installation/update/recovery drafts. The DEP-02 follow-up extends
  pinned command/binding evidence and identifies WinApp 0.8.0 signing fixes.
- **Review:** independent review verified fixes for output aliases that could
  overwrite candidates, four malformed-manifest false passes and stale PASS
  reports on failed reruns. A legacy x64 MSIX remains unchanged, passes
  structure and correctly fails its two known privacy findings.
- **Pending:** owner advisory/override/distribution/identity/licence/signing
  decisions, WinApp upgrade/runtime provenance, actual hosted CI, complete
  payload/SBOM/schema/signature/runtime acceptance and final signed guest/native
  ARM64 deployment. Existing guest SDK setup and live sign-in/server gates stay
  open. No product/dependency/lockfile/ADR change, push, setup, UI/AOT run,
  certificate trust, signing, installation or publication occurred.
- **Evidence:** artifacts/dep-next/evidence.json records baseline, local commit,
  changed-file hashes and safe counters; raw build/test logs remain ignored.

### 2026-11-08 — M10 clean-source candidates, exact tools and shipped notices

- **Gate:** Debug x64 warnings-as-errors build PASS; all four MTP suites
  678/678 PASS, zero failed/skipped. All 58 script tests, Actionlint, exporter
  parsing and local document-link checks PASS. Seven new regressions verify
  exact tool versions/hashes, selection and sanitized failure output.
- **Candidates:** clean `965d86b` x64/ARM64 AOT publishes and unsigned SDK-native
  MSIX PASS; exact structure/privacy and final app NuGet audits PASS. All
  495 archived source files/20 locks remain unchanged. All 311/307 common
  layout/package files match. Candidate hashes and limits are recorded in
  [the clean-source validation](plans/dep16-local-candidate-validation.md).
- **Fixed:** WinApp's default packaging restore reproduced `WTDLOCK001` by
  requesting unsupported AOT graphs for solution test projects. Supported
  `--no-restore` succeeds after the matching target locked restore/publish;
  CI and the guide retain that order and preserve lock guards. Original
  failure evidence remains private.
- **Tool/notices preparation:** CI exporter adds exact available binary versions
  and SHA-256, distinguishing installed tools from evaluated project selections
  and actual invocation. The notice review maps 103 DLLs/two vendor helpers and
  prepares nine exact deduplicated inherited legal texts missing from the
  unchanged packaged notice. Their 856,256-byte proposal passes privacy checks.
  Retained-code scope, notice integration and legal approval remain pending.
- **Limits:** remote CI predates current source; DEP-12/distribution/identity/
  first-party licence/signing and image-rights choices remain pending. Guest
  SDK setup, native advisory/invocation provenance, full SBOM, final signed
  package/live/native-ARM64 deployment gates remain open; M9 stays deferred.
  No push, remote settings, machine setup, UI automation, certificate trust,
  signing, installation or publication occurred.
- **Evidence:** artifacts/dep-next-integration/evidence.json and the separate
  candidate/tool/notices directories record sanitized counters/source hashes.
  Shared deployment tracking and document index are updated. This batch is
  committed locally as an M10 preparation unit.

### 2026-11-08 — M10 DEP-17: integrate inherited supplier notices

Nine missing whole supplier legal texts are retained in
`src/Wintodo.App/Assets/ThirdPartyNotices.txt`, preserving its original
38,748-byte prefix and the exact original NuGet source bodies. The final source
file is 898,198 bytes, SHA-256
`ba042235866020798b50fcc24483abaea5a61c827340ca8db943a6819cac98fa`.

- Source integrity: 9/9 original NuGet archive matches and 9/9 intact body
  inclusions PASS. Source privacy PASS, zero findings.
- Debug x64 warnings-as-errors solution build PASS, zero warnings/errors;
  all four MTP suites PASS 678/678, zero failed/skipped.
- Narrow `-text -whitespace` supplier-file attributes preserve inherited legal
  line endings/trailing whitespace without suppressing compiler/analyzer errors.
- Fresh package inclusion, final legal/SBOM closure, first-party/image rights,
  owner identity/signing/policy choices and deployment remain PENDING. The older
  clean `965d86b` packages retain their original notice bytes.
- No app logic, dependency, machine setup, remote setting, certificate trust,
  UI automation, signing, installation or publication changed.

Evidence: [notice integration](plans/dep17-notice-integration.md),
private `artifacts/dep-notice-integration/`, and the
[deployment plan](plans/deployment-readiness.md).

### 2026-11-08 — M10 DEP-16/17/18: exact-package SBOM and unsigned handoff

The owner requested parallel preparation. Three bounded streams integrated
inherited supplier notices, added exact-MSIX dependency evidence and verified a
hash-pinned unsigned signing-input handoff. The first stream also rebuilt both
notice-containing packages from clean `9106040` in an isolated source archive.

- x64/ARM64 locked AOT publish and SDK-native packaging PASS, zero unresolved
  compiler/WinUI/trim/AOT warnings. All 500 archived files and 20 locks remain
  unchanged. Actual notices are identical in both packages: 898,198 bytes,
  SHA-256 `ba042235866020798b50fcc24483abaea5a61c827340ca8db943a6819cac98fa`.
- Exact structure/privacy and 311/307 layout-common comparisons PASS; package
  privacy covers 322/318 files with zero findings. App-only NuGet audits have
  zero vulnerable packages/advisories; tool exports retain their availability
  and ancestor-root attribution limitations rather than asserting execution.
- Exact-package CycloneDX 1.6 export, official schema and BOM privacy PASS on
  both targets. All 105 vendor binary files match original NuGet bytes;
  complete linked-code/vendor/projection closure stays INCOMPLETE. Signed raw
  archive hashes and normalized restore hashes remain distinct, with qualified
  local-cache metadata binding rather than signature authentication. Unverified
  restored inputs are separate metadata evidence. Twenty-two regressions pass.
- Unsigned paired handoff PASS; 24 regressions verify tampering, malformed or
  missing gates, entry/report/source mismatches, combined CI privacy, aliases,
  stale results and signed-input rejection. Actual fresh-pair report privacy
  passes; release authorization stays false and ten final gates stay pending.
- Integration PASS: Debug x64 solution build zero warnings/errors, four MTP
  suites 678/678 with zero failed/skipped, 104 Python script tests, Actionlint,
  whitespace and local link checks. Scoped vendored WinUI review found nothing
  above informational; no new XAML, C# UI logic or UI behavior was introduced.
- CI exports the qualified BOM and its privacy report only in the existing
  read-only unsigned matrix. No signing environment, privilege, remote setting,
  guest setup, host UI, certificate trust, installation, signing, draft release
  or publication was added. First-party/image rights, owner policy/identity/
  version/signing, complete legal/SBOM/provenance/native advisory disposition,
  hosted CI/protection and final signed/deployment/live/ARM64 runtime remain
  PENDING; M9 remains owner-deferred.

Details: [notice packages](plans/dep17-notice-package-validation.md),
[SBOM evidence](plans/dep16-sbom-evidence.md),
[unsigned handoff](plans/dep18-candidate-handoff.md), and
[deployment plan](plans/deployment-readiness.md). Private evidence is under
`artifacts/dep-notice-candidates/`, `artifacts/dep-sbom/` and
`artifacts/dep18-handoff/`; raw logs/assets/cache metadata are not release assets.

### 2026-11-09 — M10 DEP-02/15/16/18/19: audit binding and final gate preparation

Three owner-authorized parallel streams implemented exact dependency-audit
graph binding, investigated native/retained-code provenance and mapped final
deployment requirements to existing assertions and missing installed-package
coverage. Codex integrated the toolchain/workflow changes and shared evidence.

- Bound app audits and tool exports agree on observed source, architecture and
  exact parsed assets SHA-256 for both actual locked AOT target restores. Both
  NuGet app audits have zero vulnerable packages/advisories. Handoff rejects
  legacy unbound and mismatched reports; unsigned matrix supplies the target
  and privacy-checks audit evidence. No candidate was rebuilt; these observations
  use HEAD `8d54cc1` plus reviewed script changes, not build attestation.
- Debug x64 warnings-as-errors build PASS, zero warnings/errors. Final Python
  discovery PASS 124/124; Actionlint, local links/whitespace and target-evidence
  privacy checks PASS. Initial MTP run FAIL 677/678: disposed SQLite handle
  during DefaultList fixture initialization. Affected test PASS alone and full
  rerun PASS 678/678, zero failed/skipped. Initial logs remain private; cause is
  unproven and no runtime fix or weakened test was introduced.
- Matched private PDBs to exact earlier `9106040` x64/ARM64 packaged EXEs and
  observed retained SQLite/Toolkit/WinRT/projection/runtime symbols. Primary
  advisory refresh and ONNX/DirectML hash/version comparisons are recorded.
  Full closure stays INCOMPLETE; vendor/native/WinApp runtime evidence and
  owner HarfBuzz disposition remain pending.
- DEP-19 requirement inventory PASS; all final signed runtime gates PENDING.
  Existing development VM runners register layouts and cannot prove signed
  install/update/uninstall. A separate customer baseline and native ARM64 target
  are required. Read-only VM metadata was inspected; guest SDK preflight,
  manual/live checks and owner-deferred M9 retain their prior status.
- Read-only GitHub latest CI still targets `da945199`. Hosted/protected source,
  owner policy/identity/version/licensing/signing, fresh bound candidate pair,
  final deployment and publication remain pending. No remote write, guest start/
  setup, host UI, installation, trust change, signing or publication occurred.

Details: [audit binding](plans/dep18-audit-graph-binding.md),
[native follow-up](plans/dep02-native-closure-followup.md),
[deployment gate matrix](plans/dep19-deployment-gate-matrix.md) and
[deployment plan](plans/deployment-readiness.md). Private evidence is in
`artifacts/dep-audit-binding-integration/`, `artifacts/dep-audit-binding/`,
`artifacts/dep-native-closure-followup/` and `artifacts/dep19-gate-inventory/`.

### 2026-11-09 — M10 DEP-02/16/18/19: bound candidates and installed smoke preparation

- Fresh x64/ARM64 unsigned AOT MSIX from clean `f1b9af5` pass exact structure,
  privacy, bound audit/tool graph, qualified SBOM/schema and current handoff
  checks; release authorization remains false. All 511 archived files and 20
  locks are preserved; layout and source notice bytes match both packages.
- New reproducible MSIX/private-PDB exporter passes 16 focused regressions and
  both historical/fresh architecture pairs. Positive observations do not attest
  input versions, removal, complete vendor closure or compiler execution.
- New guest-only installed-package smoke runner passes 12 mocked/static checks.
  Actual guest/API/automation/visual, install/update/uninstall and native ARM64
  runtime gates remain pending. Two early test-only process-scoped host opt-in
  assignments violated policy; removed before final integration. No actual UI
  command ran, and corrected tests never set that opt-in.
- Integration PASS: Debug x64 zero warnings/errors; all four MTP suites 678/678,
  zero failed/skipped; script discovery 152/152. Added tooling reviewed with no
  remaining issue above informational; no app XAML/C# changed. Public evidence
  privacy, documentation links and whitespace checks are in the evidence record.
- Read-only GitHub still shows CI/main at `da945199` and private-plan protection
  unavailable. Owner policy/identity/version/licensing/signing, vendor/advisory/
  full closure, hosted/protected source and final signed deployment remain
  pending. M9 remains owner-deferred. No guest setup/start, actual host UI,
  installation, trust, signing, remote write or publication occurred.

Details: [bound packages](plans/dep16-bound-candidate-validation.md),
[retained-code evidence](plans/dep16-retained-code-evidence.md),
[installed smoke](plans/dep19-installed-package-smoke.md). Private evidence:
`artifacts/dep-bound-candidates/`, `artifacts/dep-retained-code-export/`,
`artifacts/dep-installed-smoke/` and `artifacts/dep-next-integration/`.

### 2026-11-09 — M10 deployment preparation: signatures, continuity and owner packet

- DEP-02/16: 45/45 original NuGet archives verify with repository signatures,
  no diagnostic codes, exact candidate-inventory SHA-256 binding and preserved
  archives/BOMs. Host trust/settings qualify this result; embedded vendor builds,
  advisory disposition and complete native/licence closure remain pending.
- DEP-18: new signed-payload continuity checker and 19 regressions pass. The
  historical ARM64 signing pair preserves 316 original entries; the misleading
  x64 filename pair is rejected without modification. Actual production signing,
  trust/timestamp, source provenance and runtime/deployment gates stay pending.
- Seven grouped owner decisions are ready in
  [deployment-owner-decisions.md](plans/deployment-owner-decisions.md). Options
  remain unapproved. Packaging guidance and deployment tracking are updated.
- Integration from `0b7272f` plus the reviewed tooling/doc overlay: Debug x64
  warnings-as-errors build clean; 678/678 unit tests, zero failed/skipped;
  171/171 script tests. Tooling review and public-doc privacy/link/whitespace
  checks pass. No app UI/C# or dependency selection changed.
- Evidence: ignored `artifacts/dep-native-next-actions/`,
  `artifacts/dep-signed-continuity/`, `artifacts/dep-next-release-integration/`.
  Hosted CI remains at `da945199`; owner choices, vendor evidence, protected
  signing and exact signed install/update/uninstall/native ARM64 remain pending.
  No guest, host UI, installation, trust, signing, remote write or publication
  occurred. M9 remains owner-deferred.

### 2026-11-09 — M10 DEP-12/16/18: selected launch policy and strict release refs

Direct MSIX first and retain/document DEP-12 A are recorded in ADR-018. The
production launch helper preserves parsing, lazy storage precedence, onboarding
and clock decisions; 26 host tests compile the same production source. Platform
activation/Debug guards and broker share behavior are preserved. Remaining
Windows/guest/Release/AOT/final-package acceptance stays pending.

The source/ref/version checker passes 31 real-Git regressions. Tag CI now requires
the explicit reviewed-main pin, full source history and exact LF manifest bytes
before target restore. Stable tags must match the committed four-part manifest;
tags do not rewrite it. Reports keep release authorization false. No remote
variable/protection, publisher/first-version/signer selection or release occurs.

Integration from `db6c448` plus the reviewed policy/ref changes: Debug/Release
x64 builds clean; 704/704 unit tests, zero failed/skipped; 202/202 script tests;
Actionlint, links/whitespace and independent review pass. Evidence:
`artifacts/dep12-policy/`, `artifacts/dep-release-ref-policy/`,
`artifacts/dep-production-next-integration/`. Root dependency/lock/notice payloads
are unchanged in this commit; separate ML servicing evaluation remains active.
Owner fields, hosted/protection, vendor/legal closure, guest/runtime, signing,
final deployment and publication remain pending. M9 remains owner-deferred.

### 2026-11-09 — M10 DEP-02/15/16: supported ML and fixture pool isolation

ML 2.5.96 is selected directly within SDK 2.5.1's declared range. The isolated
`db6c448` overlay passes 678 unit tests, both AOT/MSIX structure/privacy/audit
checks and four locked restores. Root integration after `703757b` passes current
helper Debug/Release builds and both AOT publishes. Four app locks and seven
notice-origin labels change; all 16 other locks and inherited supplier bytes
remain exact. Final identity/version/source packages/SBOM/runtime remain pending.

The first updated-source unit run failed one TaskBatch Delete helper query with
a disposed SQLite handle (703/704). Class-only 17/17 passed. A source-supported
public-API stress probe reproduced eight pooled query failures and zero in the
unpooled control; actual fixture A cleanup deterministically closed unrelated
B's idle handle. Five global clears now target owned pools and 14 helpers use
unpooled escaped connections. Three regressions, Data 133/133 and the final
707/707 unit run pass, zero failed/skipped. Original failure/probe logs remain
private; original interleaving and production timer applicability are unproven.
Production pooling/provider and whole-suite parallelism are preserved.

All 202 script tests, review, Actionlint and public-doc/link/whitespace checks
pass. Evidence: artifacts/dep-vendor-resolution/, artifacts/dep-ml-upgrade-evaluation/,
artifacts/dep-sqlite-pool-investigation/, artifacts/dep-production-next-integration/.
Vendor attestations/legal closure, owner metadata, hosted/protection, actual
guest/native runtime, signing/final deployment/publication remain pending. M9
stays owner-deferred. No host UI, guest, installation, trust or signing ran.

Current-helper AOT/layout privacy passes 649 files, zero findings. Final unit
confirmation passes 707/707, zero failed/skipped. Lock-line-ending regeneration
was detected after locked restores; complete JSON equality was checked before
restoring the 16 unchanged locks and exact reviewed app-lock bytes. No graph
change was hidden. Final reviewed-source MSIX/SBOM and runtime remain pending.

### 2026-11-09 — M10 DEP-18: Windows report-path spelling and hosted retry

Push CI 42536237534 at `8e562d8` failed 1/202 script tests in safe report writing;
restore/build/unit stages were skipped and evidence export/upload had no unit
reports. The failed run is preserved as FAIL. A real Windows 8.3 short/long alias
of the same directory reproduced the lexical containment mismatch. The checker
now establishes the root by directory identity and canonicalizes only after
raw-path traversal/link/junction checks; tracked/hardlink/ignore restrictions
remain. No app/dependency/identity/signing code changed.

All 33 focused and 204 full script tests pass on Python 3.13.14, zero skips. Local
707 unit, Debug/Release and both AOT/privacy proofs remain valid. Corrected hosted
main maintenance (build/tests plus both unsigned AOT targets) follows this commit;
actual hosted/protection/runtime/signing acceptance stays pending. Evidence:
artifacts/dep-release-ref-policy/alias-reproduction.json and alias-final-313.log;
artifacts/dep-production-next-integration/hosted-failure-42536237534.log and
alias-final-script-tests.log. No guest/UI/trust/signing/publication ran.

### 2026-11-09 — M10 DEP-15/16/18: hosted candidate acceptance

Manual main CI 42537269138 succeeds against `c5610bb`: build/security, 204 script
regressions, 707 unit tests (zero failed/skipped/unresolved), x64/ARM64 AOT/MSIX,
structure/privacy, bound app audits and qualified SBOM exports. Downloaded paired
handoff passes with release_authorized false; both qualified BOMs pass official
CycloneDX 1.6 schemas. Exact hashes/source and evidence limits are in
[dep16-hosted-candidate-validation.md](plans/dep16-hosted-candidate-validation.md).

The earlier `8e562d8` hosted script failure remains FAIL. Maintenance skips the
protected-tag step; identity/version/signer, legal/assets, actual protection,
full native/vendor/linked/projection closure and installed deployment remain
pending. M9 is owner-deferred. Source commits are pushed to existing private
main; no visibility, signing/protection setting, guest/UI/trust/install or public
release changed. Private artifacts are in
artifacts/dep-production-next-integration/hosted-42537269138/.

### 2026-11-09 — M10 DEP-13/16/17/18: owner choices and release research

Owner selected Wintodo, retained icons/backgrounds, public source after review,
a fresh production install with data-preserving future updates, and stable
tags starting at `v1.0.0` / `1.0.0.0`. A new production package family is needed;
no downgrade or removal of the owner's test installation is authorized.
The owner wants freemium official releases with free personal source builds.

[The signing/licensing recommendation](plans/deployment-signing-licensing-recommendation.md)
compares Store-managed MSIX signing, eligible Artifact Signing and commercial
CA signing, plus GPLv3/MIT/source-available commercial rights. Store-first and
the exact licence remain proposals; accepted ADR-018 is unchanged. Exact legal
publisher spelling, source/artwork rights, public contact and signer/identity
remain pending. The decision packet, deployment plan and release checklist
record these choices without closing runtime or final-package gates.

Gate: documentation PASS for seven files, 173 local links, code fences and
whitespace; builds, unit/UI/signing/deployment gates not rerun for documentation-only changes. Baseline
`44a4ef6`; no manifest, artwork, licence, machine/trust, billing, remote setting,
Store reservation or publication changed. M9 stays owner-deferred.

### 2026-11-09 — M10 DEP-16/17/18: selected Store-first and source policy

Owner explicitly selects Store-first under Univera LLC, reserves commercial
redistribution while allowing free self-builds, and supplies support@univera.app.
ADR-019 supersedes ADR-018's direct-first route; retained launch controls and
blocking signed-runtime/deployment/privacy requirements remain. M10 and the
deployment plan now describe reviewed Store uploads, actual signed delivery,
controlled certification/publication and a source-release draft rather than
first-release direct signing credentials/downloads.

The Store preparation and source-available licence draft are ready for review.
Exact Partner Center identity, copyright-owner authority, free community sharing,
asset rights and final component/Store legal compatibility remain pending.
Existing font-icon controls use Windows fonts without tracked font files;
the eight JPEGs and generic package logos still need provenance/licensing proof.
No asset, manifest or root licence was changed.

Gate: documentation PASS for 14 files, 240 local links, code fences and
whitespace; build/unit/UI, Store certification and installed-runtime gates not
run for these doc changes.
Baseline `44a4ef6`. No Store reservation/submission, machine/trust, signing,
billing, remote visibility/protection or publication action ran. M9 stays
owner-deferred.

### 2026-11-19 — M10 DEP-15: hosted restore regression

Read-only review of GitHub runs at `44a4ef6` confirmed the 16 November
scheduled run failed `NU1004`: SDK `10.0.404` requests ILLink tasks `10.0.15`
against locks for `10.0.14`. Local forced locked restore passed on `10.0.403`.
The last full hosted pass was 9 November. No new package was produced or
installed. The [deployment evidence register](plans/deployment-readiness.md#2026-11-19-hosted-restore-failure)
records the skipped stages, protection status and remaining Store gates.

### 2026-11-19 — M10: SDK servicing, production identity and English Store artwork

The old locks reproduce `NU1004` on 10.0.404. The exact SDK pin, reviewed
10.0.15 compiler/linker locks and unchanged supplier notice bodies resolve
that mismatch. Debug and Release x64 builds passed without warnings; 707 unit
and 206 script tests passed. The reserved family and version `1.0.0.0` are in
package source `a567c88`. A protected-ref check runs before any tag candidate.
The [English Store gallery](releases/store/en-US/README.md) contains five
captioned screenshots and five separate promo designs. Scoped WinUI review
found no new binding, accessibility or capability issue; no UI code changed.
Customer installation, real ARM64 execution, effective GitHub enforcement,
legal/vendor closure and Store publication remain pending.

### 2026-11-19 — M10: passing PR, inspected Store family and listing handoff

The hosted PR passed locked restore, build, 707 unit and 206 script tests.
Both local unsigned MSIX files passed identity, structure, privacy and NuGet
audit checks. The [register](plans/deployment-readiness.md#2026-11-19--pr-ci-and-local-store-candidates)
records their exact hashes and the limits of this evidence. Both packages
contain the nine verified Microsoft template icons and their MIT attribution.
The release guide separates the initial private Store audience from the
higher-version flight used to test updates. The
[English gallery](releases/store/en-US/README.md) now also contains original
text-free hero artwork for the Store banner. The signed deployment and manual
checks remain open; no release tag, submission or publication took place.

**Branding follow-up:** Microsoft's desktop certification guide checks for
default template images. The proposed icon family matches all nine existing
file dimensions and ICO frame sizes; the light/dark/16–48 px preview is
in ADR-021. It has not been applied to the packages or certified.

### 2026-11-19 — M10: Fluent icon review and Store gallery

The owner rejected the stacked-tile icon and decorative gradients. [Lift and
Glide](adr/ADR-021-store-package-icon-proposal.md) now have transparent SVG
masters, eight PNGs and a six-frame ICO each. Review covered light and dark
and actual 16–48 px sizes. Both sets match the shipped asset dimensions.
Neither has been selected or applied; the inspected MSIX hashes are unchanged.

The [English listing](releases/store/en-US/README.md) now has five full-window
WintodoTest captures on solid backgrounds, five separate promos and an original
harbour illustration. The cover pairs two real My Day captures. The Microsoft
To Do chooser uses a demo identity; the iCalendar export returned five tasks
with recurrence. An earlier capture showed the success banner but did not
recover the file from the requested directory; the repeat verified the actual
export. All eleven images are RGB PNGs at 1920 × 1080. Visual and OCR review
of the Store screenshots, caption lengths and ZIP contents passed. Store
certification and the installed appearance of the selected icon remain pending.

### 2026-11-19 — M10: Glide and final gallery framing

The owner selected [Glide](adr/ADR-021-store-package-icon-proposal.md). Both
local unsigned x64/ARM64 MSIX from clean source `aa59ff4` contain the eight
approved PNGs, the six-frame ICO and the retained supplier notice. No other
package inputs changed. [Exact hashes and handoff](plans/deployment-readiness.md#2026-11-19--glide-packages-and-store-gallery):
structure, identity, privacy, SBOM schema, archive signatures and paired input
checks passed. Debug and Release x64 builds had zero warnings/errors; 707/707
unit and 206/206 script tests passed.

Six new English guest captures use the real Glide title-bar icon. The
[gallery](releases/store/en-US/README.md) replaces the square OS edge and
stacked outlines with one antialiased hairline. Promo type shares the window
edges, with 60 px above the title and 29–30 px clear below the supporting
line. A paper checklist with two ticks replaces the sailboat; its lower third
is clear for the Store overlay. All four screenshot corners, 320 px previews,
OCR, captions, the 14 ZIP entries and the five-task iCalendar export passed
review. [Capture evidence and reproduction](releases/store/artwork/README.md).

The old local Debug AppX folder belonged to a previous build. Its icon and
identity failed preflight; the guest used the current SDK-generated recipe
instead. This was a Debug capture, not a signed installation. Eight background
rights, the remaining legal/native/protection work, Store certification and
the owner's installed x64/native ARM64 tests are still open.

### 2026-11-19 — M10: Partner Center draft populated

[Submission 1](plans/deployment-store-first-preparation.md#partner-center-draft--19-november-2026) remains **In draft**. Partner Center shows both `1.0.0.0` architectures and both English listings as complete. The package form was reopened to verify that only Desktop is selected. The `en` import placed screenshots 4 and 5 out of order; the listing editor was used to set the import and iCalendar screenshots and their captions in the intended slots. The final server CSV contained all 27 prepared fields for each locale, and both reopened galleries matched the five source screenshots in order.

The saved audience is private, with no automatic public date or selected tester group. The manual publication hold, Productivity category and English certification notes were read back. Pricing and Properties are incomplete; age ratings have not been started. No certification, publication, signed installation or runtime gate was run. The uploaded candidates are from `aa59ff4`, not a final reviewed `main` build.

### 2026-11-20 — M10: free public launch settings and IARC preview

The owner selected a free public launch without a tester group and approved the Store privacy text. [Submission 1](plans/deployment-store-first-preparation.md#partner-center-draft--20-november-2026) returned retail price `0`, Public audience, public discoverability and the full 4,556-character privacy text after reopening. Manual publication remains selected. The refreshed overview shows four sections Complete and Age ratings In Progress. The nine factual IARC answers were checked before preview; the service showed PEGI 3 and ESRB Everyone. The publisher-only Terms of Use and age-of-majority declaration was left unchecked. No app code or package was changed, submitted or published.

### 2026-11-20 — M10: publisher saved the age ratings

After the owner's Save, the refreshed Wintodo overview returned **Complete** for all five required sections and enabled **Submit for certification**. The saved ratings include PEGI 3 and ESRB E. No submission was sent; manual publication remains selected. The two local upload files still match the recorded candidate hashes. Each contains all eight background JPEGs with the same bytes as the source tree. [PR #5](https://github.com/Dvaderfun/wintodo/pull/5) is still a draft: `build-and-test` passed at `6c9f8c4`, and the release matrix was skipped. Remote `main` remains at `44a4ef6` with the old test identity/version; the uploaded production-family candidates are from `aa59ff4`.

### 2026-11-20 — M10: first-party rights and PR #5 review

[ADR-023](adr/ADR-023-first-party-rights-and-draft-artwork.md) records the
individual rights holder, official publisher and the owner's draft-only artwork
instruction. The root licence permits free, distinctly branded community
builds and reserves official branding and monetization. The pre-merge x64 Debug
build completed with zero warnings/errors; all four suites passed 707/707 with
zero skips. This change does not alter any package input. No Store
certification, publication or repository visibility change is part of this step.

### 2026-11-20 — M10: merge reviewed Store source and start the main build

[PR #5](https://github.com/Dvaderfun/wintodo/pull/5) merged after hosted CI
passed. Local Debug and Release x64 had zero warnings/errors. The final PR
reports show four complete suites, zero NuGet advisories across all nine
projects and zero source/history secret-scan findings. The
[main package handoff](plans/deployment-store-first-preparation.md#reviewed-main-packages--20-november-2026)
identifies the run, immutable source and the separate Partner Center readback.

### 2026-11-20 — M10: enlarge Glide at taskbar sizes

[ADR-024](adr/ADR-024-glide-taskbar-sizing.md) tightens the crop around the
existing Glide mark. At 24 px the silhouette covers 22 × 18 px, up from
20 × 15 px at the same alpha threshold. The dark and light shell variants
cover 24–96 px, and the small window ICO frames use the same crop. The six
other package PNGs are byte-identical; the 64, 128 and 256 px ICO frames
retain identical pixels.

Debug x64 built with zero warnings/errors, and all 707 unit tests passed.
The generated package recipe and Windows resource index contain all 14
taskbar variants. The WintodoTest VM verified the installed debug assets by
hash and captured the enlarged Glide mark on the Windows taskbar. The
already installed host app and Store draft packages were not replaced.

### 2026-11-20 — Gap below the task composer when scrolling

Lists that start with untitled active tasks no longer pin an invisible group
header. This prevents WinUI from clipping the first visible cards by the height
of the upcoming Completed header. Planned date buckets and named search groups
still pin their headings. The composer keeps its 12 DIP gap to the list.

The list stability fixture now includes a completed task. The gate scrolls to
the middle and checks the rendered cards at the top of the viewport. Debug x64
built with zero warnings or errors. All 707 unit tests passed sequentially;
the initial parallel run missed the 5 ms smart-list query budget (5.519 ms).
At 100% scaling the VM captures show the composer gap shrinking from 76 px
to the specified 12 px. The VM used the host-seeded synthetic database because
its SDK cannot build the seeder at the repository's current SDK pin.
The fixed build passed the visual spacing, star and reorder checks (3/4).
The completion scroll-position check still failed: the reference row moved
356 px after completion (baseline: −360 px). The full gate remains open.

## 2026-11-21 — M10 dependency servicing candidate: native SDK privacy blocked

The [2.7.0 SDK, SQLite and tooling candidate](plans/2026-11-21-dependency-servicing.md)
builds cleanly in x64 Debug/Release and publishes native x64 and ARM64. The
nine-project NuGet audit found no advisories. The full suite passed 706/707
twice; the focused 10k performance class passed 2/2 and both full runs missed
My Day's unchanged 5 ms budget. The structural/privacy gate rejected each
unsigned MSIX on 16 byte-identical Microsoft supplier DLLs. No gate was
waived. A separate 2.5.1 fallback preserves the other servicing updates.

### 2026-11-21 — M10: verify the native Claude CLI and scoped plugin updates

The [workstation runner](guides/workstation-maintenance.md) now checks the native
Claude Code installation's chosen channel and services four known enabled user
plugins through their publishers. A live run verified CLI 2.1.330, Figma
2.2.157 → 2.2.211 and Security Guidance 2.0.16 → 2.0.21; the other two stayed
at 1.0.0. All ten scoped installation identities and their enabled states
were preserved, including six disabled records. Eight isolated tests passed.

## 2026-11-21 — M10 dependency fallback and packaged Settings notice

Both [final x64/ARM64 unsigned AOT fallback packages](plans/2026-11-21-dependency-servicing.md)
pass structural and checkout-root privacy checks with zero findings/advisories;
the packaged English Settings licence resource matches all 14 central pins
and labels. Updated the SQLite engine/provider, Windows SDK build tools,
WinApp CLI and analyzer, xUnit and TRX; kept Windows App SDK 2.5.1 because
2.7.0 vendor DLLs failed the unchanged privacy gate. Stable 2.6.4 and 2.6.5
supplier inputs also contain the blocked marker. Clean Debug build passes;
one full four-project run is 706/707, no skips: all smart lists met 5 ms, but
10k FTS worst warm was 428.653 ms against 60 ms. No waived or retried gate,
host UI automation, sign, install or deployment.

## 2026-11-21 — M8 / M10: signed side-by-side Wintodo DEV appearance preview

The owner chose Wintodo's task cards, the Gallery-style selected marker and the WinUI title typography for a private trial. Package source: `4817007237892ae97d6760a07f35f5d17304de6a`. The signed x64 MSIX `Wintodo-DEV-1.0.1.179-x64.msix` has SHA-256 `643068a84160f8aa976901188dde78cc3026950a27331a00a21d7674aee43e7f`. Artwork readback covered 20 PNGs and the seven-frame window ICO. The separate package family, DEV title resources, activation and startup registrations were checked. Structure and privacy passed on the signed package (335 entries; no findings). The host retained only Store Wintodo 1.0.1.0; no host launch, registration or certificate trust change was part of the build. The [recorded unit timing](PERF.md#2026-11-21--hybrid-dev-preview-full-x64-suite) is from a full 707/707 run, not a change to the unrelated fallback search budget.

The original .179 passed its standard guest interaction smoke but was superseded after its enabled marker was found to have only 1.04–1.48:1 contrast on the retained cards across the four built-in palettes. `Wintodo-DEV-1.0.1.180-x64.msix` from `7fa57e14b257658b89309e308a9f365bf769fb8e` (SHA-256 `61fb3d464956a9d8e9c40c820e0ef5896602f48674a791788f34ae2499f35d8b`) uses the system’s ButtonText on ButtonFace in High Contrast. The corrected x64 Native AOT package passed signature, structure, DEV identity/activation, badge assets and privacy checks (335 entries; zero findings); the corrected resource keys were present in the signed package. No host app or certificate was installed.

The corrected MSIX also passed all six assertion groups in the clean `WintodoTest` VM: install/registration, Start/onboarding, five clickable cards and detail navigation, title edit (Escape, Enter and focus loss), selected marker in Desert, and keyboard single/multiselect/clear. The measured light-theme row pitch remained 54 px and the editor measured 250 × 47 px. At 96 DPI the Desert marker had a verified 14-pixel solid run against the adjacent card; its measured foreground/background colours yield 15.65:1 contrast. The original guest theme was restored and the VM shut down. The other three contrast palettes were calculated, not rendered. Owner hands-on acceptance, Dark and narrow-window visual checks remain open. See the [preview notes and captures](design/hybrid-preview.md).

Owner follow-up (21 November): DEV .180 was checked in person and “looks normal for me.” This records acceptance of the combined appearance; it does not assert a specific theme, width or Narrator test, or a release to Store.

## M10 — Signed DEV update with data integrity fixes (2026-11-21)

**Source and package:** `dev/preview` at `5b857272` combines the accepted
DEV appearance and the four fixes from `fix/nov21-integrity`. The signed
x64 Native AOT MSIX is `Wintodo-DEV-1.0.1.188-x64.msix`, under
`artifacts/dev-preview/1.0.1.188-5b857272/` in the main checkout. SHA-256:
`1695963d55bf8def27786c6f1701194bb5df5f6f7a8dd4b149c300ce80fa8796`.
It uses the existing DEV signer and package family. Locked restore, the
signature and structural checks, all 21 DEV badge assets, all four compiled
DEV labels and final privacy scan (335 files, zero findings) passed.

**Host gates:** The Debug x64 build with warnings as errors passed cleanly.
The first full run was 719/720: the unchanged loopback Graph deadline fixture
cancelled before its fallback request was observed. All three cases passed
in isolation. The full suite rerun after packaging and guest execution passed
720/720 with none skipped. No code or timing threshold changed for that test.

**Guest gate:** The exact signed package passed 7/7 in WintodoTest. Installing
over .180 preserved its synthetic task, note and onboarding state. A new
note typed immediately before closing persisted on restart. Cards, list
title editing, multiple selection and the rendered Desert contrast marker
also passed. All seven PNGs were reviewed. Log:
`run-dev-preview-gate-20261121-124531.log`.

**Delivery:** The installer is ready for the owner to update using App Installer.
The host still has DEV .180. Store Wintodo and hosted CI were left unchanged;
the guide records how to add a separate DEV packaging job if builds become routine.

## Branch cleanup and My Day PR review (2026-11-21)

**DEV:** `5a6a53e` carries the integrity architecture notes and the Settings
and M4 regression gates into `dev/preview`. All four production fixes were
already in the signed .188 build. No application source or dependencies
changed. The x64 build passed with warnings as errors. Both full suite runs
were 719/720: the existing loopback import deadline check's fallback case
cancelled before a request was observed. The isolated check passed 3/3.
No timing threshold or fixture changed.

**Guest:** M4 passed 9/9 and the restart round-trip. Settings passed 9/10,
including F2 rename, starring and undo. The week-start calendar scenario
did not complete because the UI automation tool timed out focusing the
Week starts on control. All ten available screenshots were reviewed. Log:
`run-dev-integrity-regression-gate-20261121-144031.log`.

**Local branches:** Kept `main`, `dev/preview` and `maintenance/nov21-review`.
The latter has separate workstation-control work. Removed eight retired
branch names, kept their exact tips under `refs/archive/branches/<old-name>`,
and left the existing checkouts and artifacts in place at those tips.
To recreate a branch, use `git branch <old-name> refs/archive/branches/<old-name>`.
Remote branches were not changed.

| Archived local branch | Tip | Reason |
|---|---|---|
| `design/dev-hybrid-winui` | `31c2eac` | The accepted design is in DEV. |
| `design/nov21-gallery-comparison` | `53aa662` | The comparison is retained for reference; its alternative design was not selected. |
| `fix/nov21-integrity` | `7d6c116` | DEV has the four fixes and their regression gates. The original review evidence is retained. |
| `maintenance/nov21-dependencies` | `d607622` | Evaluation history already reachable from DEV. |
| `maintenance/nov21-dependencies-fallback` | `1c46d2a` | The verified fallback is already in DEV. |
| `maintenance/nov21-health` | `7cc8016` | This checkpoint is included in the retained maintenance history. |
| `maintenance/nov21-proposals` | `eff7732` | The same patch is in DEV as `8158974`. |
| `maintenance/nov21-sdk27-evaluation` | `6cf6451` | The evaluation and its privacy gate failure are retained; the newer SDK was not adopted. |

**PR #8:** [Written review](plans/2026-11-21-pr-8-my-day-review.md). The
proposal adds automatic due-today membership and same-day dismissal. A
synthetic regression verified that accepting a server-side rename currently
makes the dismissed task reappear. The PR is open and was not merged.

## 2026-11-21 — owner controls and observable workstation checks

The owner can open Maintenance.cmd for both actual jobs, run a manual Wintodo inventory, switch registrations to inventory only, or pause/resume future triggers. Opening the menu performs no update. Wintodo keeps dated JSON/Markdown summaries and distinguishes review, incomplete checks, alias publication and a notification request from actual delivery. The two registrations retained their previous enabled states, update permissions and schedules. Readback of exported task definitions matched both jobs' original triggers, settings and principals; only Saturday’s registered action changed, to the revised runner. No third job, administrator permission, machine-wide event history change or tool update was required.

A real manual inventory at 02:39 local completed the component checks, but replacing the previous latest Markdown returned access denied. The previous file and the dated result survived. Subsequent rights probes succeeded: the exact cause of the original denial is not established. The corrected publisher replaces existing files while retaining permissions, tries each current alias independently, and records incomplete publication separately. Windows fixtures covered open files, the original ACL and retry timing. The live owner “Check Wintodo now” command at 02:44 local ran the corrected snapshot 6969DA7328B36225 in check-only mode: the dated receipt and both latest files agreed, result 1 for repository pins only, zero incomplete checks and zero reported updates. This was a manual check, not evidence that the next scheduled trigger has fired. The prior legacy and failed-publication summaries were retained.

## Maintenance controls merged into DEV (2026-11-21)

Merged `maintenance/nov21-review` at `cb362c6` into `dev/preview`. Kept
the verified .188 status and the original workstation history when resolving
`PROGRESS.md`. The merge adds the owner controls and dated report handling
without changing app source, dependencies, build configuration or workflows.
No new installer is needed. The live schedules and installed runner were not
changed.

All 242 script tests passed, including the temporary scheduler-control and
workstation-runner fixtures, and all four changed PowerShell scripts parsed
cleanly. This was verification of the workstation changes, with no new app
or UI gate run.

[PR #8 received a Codex-assisted Request changes review](https://github.com/Dvaderfun/wintodo/pull/8#pullrequestreview-6006242546)
on its exact `6a67c4a` revision. The PR was not merged.

### 2026-11-22 — Verify the vendored WinUI skills on main and dev

Both branches keep Microsoft's exact MIT notice in both mirrors. All 11 selected
skill and reference files match each branch's upstream commit. The refreshes
were exercised in scratch checkouts, including rejection of an incorrect pin.
Main retains v0.7.1; its x64 build passed with zero warnings, all 707 unit tests
and all 206 script tests passed. DEV retains WinAppCli v0.8.0; its weekly vendor
proposal also verifies both copies of the license and includes upstream changes.
The main skill refresh changed no app behavior and claimed no new UI gate result.

### 2026-11-22 — Consolidate development and verify the surviving checkout

`dev` includes the previous `dev/preview` and `maintenance/nov21-review` heads.
The unselected Gallery layout and the SDK 2.7.0 evaluation remain archived.
All 12 linked checkouts had clean indexes and working trees before removal.
Their 20,965 ignored files (11,242,594,867 bytes) matched their archived copies
by SHA-256. Three older detached snapshots had identical full trees in `main`.
The local recovery guide is `artifacts/worktree-recovery/20261122-consolidation/README.md`.

Eleven independent historical dependency clones under `artifacts/` also had no
unmerged product work. Their source snapshots and private SQLite diagnostics
remain in place; their Git metadata was backed up separately. The private
recovery material is not part of the repository or the app package.

From the primary checkout, DEV built with zero warnings; all 720 unit tests
and all 243 script tests passed. The Settings gate in WintodoTest passed 10/10,
including the week-start scenario that previously timed out. All ten captures
were reviewed (`run-settings-gate-20261122-021256.log`). No release or new
installer is implied by these checks.

The app XAML uses explicit modes on all 456 compiled bindings on `main` and
457 on `dev`; both have 12 two-way text editor bindings with immediate updates.
The design audit still found a 2-DIP sync-account gap and four hardcoded
navigation icon sizes. These visual details were not changed by consolidation.

### 2026-11-22 — Refresh the GitHub README

The README now pairs the Glide icon and official Microsoft Store button with
the Store gallery’s My Day capture. The button and screenshot follow the
reader’s light or dark theme. Three linked badges show the Windows requirement,
supported processors and source licence. Both themes were rendered locally;
the badges wrapped at phone width, and all local targets, badge images and the
Wintodo Store link were verified. On `dev`, the x64 build passed without
warnings and all 720 unit tests passed.

### 2026-11-22 — My Day includes tasks due today

[PR #8](https://github.com/Dvaderfun/wintodo/pull/8) adds automatic My Day
membership for tasks due today and lets people dismiss them for the local
calendar day without changing the due date. The follow-up preserves local
dismissals across CalDAV conflict adoption and remote moves. Dismissal and
undo notify store listeners without changing sync metadata unless the manual
pin changes. The contributor reported a clean x64 build, all 718 unit tests
passing, and a disposable schema-5 upgrade with a successful backup restore
and re-upgrade. They added the guest gate but did not run it on their host.

The initial PR revision passed 709 unit tests. At the later dismissal review
the x64 build treated warnings as errors and 718 tests passed. That review
also confirmed that adding a dismissed task back clears the dismissal, and that
the sidebar count, row indicator, detail pane and shared undo follow the change.
The installed DEV profile was not opened; the contributor's host lacked the
Hyper-V management tools to run the guest gate at that stage.

The owner accepted merging the reviewed revision into `dev` first, with the
remaining fixes to follow there. The merge keeps DEV's edit draining and
text-only saves in the detail pane.

### 2026-11-22 — My Day follow-up on DEV

Merged `c07f510` into local `dev` as `8c2d00e` before making the fixes.
Due-date changes from a row update My Day and the open detail while preserving
the text editor. The SQLite query, sidebar count, and rollover timer share
the first valid instant of the local day, handling repeated and skipped
midnight.

The Debug x64 build passed with no warnings. All 13 focused data cases
passed, including repeated and skipped midnight, CalDAV dismissals, and
the disposable schema-5 upgrade and backup restore. WintodoTest passed the
My Day gate: automatic inclusion, dismissal, undo, manual pinning, rollover
on activation, and the row due-date change with detail open. The captured
row, count, and detail were visually checked
(`run-my-day-gate-20261122-172452.log`).

The full unit run passed 732/733, with no skips. Only the
[10,000-task My Day query benchmark](PERF.md#2026-11-22--my-day-after-pr-8)
missed the budget, both in the full suite and on its own. The threshold stays
at 5 ms. No installed profile or Store release was used.

### 2026-11-22 — My Day query and row updates on DEV

Migration 007 adds an index for live deadlines, including those of completed
tasks. The My Day query uses separate index lookups for pins and deadlines.
In the serial x64 Debug suite, all 738 tests passed without skips; the
[10,000-task My Day query](PERF.md#2026-11-22--indexed-my-day-query-on-dev)
took 3.653 ms against its unchanged 5 ms limit. The final build had zero
warnings and errors. Migration tests cover versions 1–7, backup restoration,
and rejecting version 8 without changing it.

In WintodoTest (Pacific time), the My Day gate passed automatic and pinned
recurring completion, undo, row and detail dates, the Planned heading and
accessible row date, and switching tasks or navigating to My Day while a
save was pending. Row completion and uncompletion also updated the open
checkbox. The newer-schema guard passed 5/5, including reopening the same
unchanged database. The first guest run timed out at the SQLite busy-wait
boundary; a second encountered a selector option unavailable in the guest.
The final run selected the actual list item and required the new detail or
list to load before releasing the fixture writer
(`run-local-my-day-review-batch-20261122-213131.log`).

### 2026-11-22 — My Day row dates and local midnight

Changing a due date from a row refreshes the open task's date and My Day
membership without replacing its text fields. The My Day query, sidebar count,
and rollover timer use the same first valid instant of the local calendar day,
including ambiguous or skipped midnight. The guest gate now checks the open
detail pane after changing the row's deadline. The earlier [query timings](PERF.md#2026-11-22--my-day-after-pr-8)
are from the reviewed PR and DEV revisions; this entry makes no build, unit,
or guest gate claim for the main integration.

### 2026-11-22 — My Day review fixes on the main integration

The My Day query uses indexed pins and deadlines while preserving list order,
completed-task filtering, and one result per task. Finishing an automatically
included recurring occurrence removes it once its deadline moves to another day;
a pinned occurrence stays in My Day. The open editor follows row completion and
uncompletion; a saved My Day toggle refreshes its task even after selection or
navigation changes. Planned, row text, detail, and the row's accessible name
use the same calendar date for all-day and timed deadlines.

The Debug x64 build passed with zero warnings and all 725 unit tests passed
without skips. The [10,000-task My Day query](PERF.md#2026-11-22--indexed-my-day-query-on-the-main-integration)
took 3.641 ms against its unchanged 5 ms limit. Tests cover pin/due overlap,
query ordering and limits, UTC−07 calendar dates, upgrades through schema 007,
backup restoration, and rejection of schema 008.

In WintodoTest (Pacific time), the expanded My Day gate passed recurrence,
undo, row and detail updates, Planned and accessible dates, and switching
tasks or opening My Day while a save was waiting. The newer-schema guard
passed 5/5; its recovery dialog and the My Day row/detail capture were
visually checked (`run-local-my-day-review-batch-20261122-213557.log`).

### 2026-11-23 — Signed My Day DEV installer

Built `Wintodo-DEV-1.0.1.222-x64.msix` from `b6988b22` using the existing
DEV signer. The signed package matched its recorded SHA-256; the structural
and privacy checks passed, including a scan of all 335 payload files.

WintodoTest passed all seven installed-package checks. Updating from .188
preserved the task, note and onboarding state; a note edited immediately
before closing .222 survived restart. The card layout, title editing, high
contrast and keyboard selection checks also passed
(`run-dev-preview-gate-20261122-215658.log`). This was a local DEV build.

### 2026-11-23 — Give repeating tasks a first due date (M4)

Choosing Repeat on an undated task sets an all-day deadline of today in both
the detail pane and the composer. An explicit deadline is kept. Completing from
a row waits for the open editor to save the repeat rule. An older repeating
task with neither a due date nor a start date gains its next due date when
completed; undo restores the previously missing date. Start-only calendar
tasks keep their start-only schedule. The x64 build passed without warnings
and all 742 unit tests passed, with no skips.

WintodoTest passed all five composer and detail checks: selecting Daily showed
**Due Today**, row completion advanced it to **Due Tomorrow**, and completing
a new Weekly task from detail advanced it to **Due Next week**. Selecting
Weekly also preserved an explicit **Due Tomorrow**. The detail screenshot
showed both the due date and Daily in their active styles
(`run-composer-layout-gate-20261122-221009.log`).

The signed x64 Native AOT installer **1.0.1.224** passed the signature,
structure and privacy checks. WintodoTest passed all eight installed-package
checks when upgrading from **1.0.1.222**. The old daily task and note survived
the update and restart. Completing the task made it due tomorrow with the
same UID and an unchecked box (`run-dev-preview-gate-20261122-221746.log`).

### 2026-11-23 — Integrate DEV with main and verify maintenance on Windows short paths

The integration retains both branches' My Day measurements and guest gate
records. The x64 solution built with zero warnings. The first hosted check
exposed two workstation test assumptions about the spelling of a Windows
temporary path. Both failures reproduced with an actual 8.3 alias. The
maintenance fixture now registers the runner path exactly as the installer
does, and the locked-report test verifies the identity of the dated file.
Both focused tests passed with the same alias; production code is unchanged
by these test corrections.

### 2026-11-28 — Prepare native client projects and a shared compatibility case

Added Linux, macOS and mobile project homes alongside the existing Windows
solution. ADR-028 proposes their ownership and the boundary with optional paid
hosted CalDAV. The first shared case exercises a title edit on the existing
Tasks.org fixture and preserves the task UIDs, step relationship, all-day date
and original vendor property. The Windows x64 build passed with zero warnings
and errors; all 764 unit tests passed, none skipped. No non-Windows binary,
hosted service or live-server interoperability result is claimed.

### 2026-11-28 — Add project skills for the new clients

Added six skills for mobile KMP/Android, SwiftUI, GTK 4, CalDAV interoperability,
Compose performance and Kotlin/Native builds. The two publisher packages and
the selected SwiftUI references are pinned with their licenses. A fresh agent
session discovered all six and routed Android, Mac and cross-device examples
to the intended workflows. Both skill integrity checks and four existing WinUI
vendor-update regression tests passed. Windows x64 built without warnings or
errors; all 764 unit tests passed, none skipped. No platform toolchain was
installed and no non-Windows app or live service was exercised.

### 2026-11-28 — Prefer publisher skills and verify their update path

Added Google's Android CLI and edge-to-edge packages alongside its Compose
performance package and JetBrains' Kotlin/Native build skill. Removed the
generic mobile and SwiftUI wrappers and community SwiftUI excerpts; the Apple
guides now point directly to Xcode's built-in skills. The two remaining
Wintodo skills have explicit maintenance triggers and checked project and
publisher references. The read-only updater verified all four client packages
against their publisher revisions and both mirrors. Its five Git update cases
and the two offline integrity checks passed. Windows x64 built without warnings
or errors and all 764 unit tests passed. Xcode was not exercised on this host.
