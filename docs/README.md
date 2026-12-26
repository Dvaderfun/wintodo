# Documentation index

Read what the task needs, not everything. Start from `AGENTS.md`, then
`ARCHITECTURE.md`, then the spec or guide for your task.

## Specs — read before changing the area

| Doc | Read before |
|---|---|
| [Client layout and Cloud Sync](adr/ADR-028-client-repository-topology.md) | Starting work on an additional platform or hosted onboarding |
| [Safe sync delivery plan](plans/safe-sync.md) | First connection, explicit list uploads, account switching, Cloud trials, native subscriptions and their release gates |
| [Cloud sign-in providers](guides/wintodo-identity-providers.md) | Verify native sign-in across devices and see the current limits on iOS |
| [Cloud Sync client and service contract](guides/cloud-sync-pilot.md) | Configure Windows and Android DEV for restricted production and verify selected-list sync across devices |
| [Windows Store billing qualification](guides/windows-store-qualification.md) | Build the restricted Store flight and qualify the monthly and annual subscriptions before taking payments |
| [Shared client contracts](../contracts/README.md) | Changing behavior that another device or CalDAV client can observe |
| [DESIGN.md](DESIGN.md) | Writing or changing any XAML, theme resource, motion, or keyboard map |
| [DATA-MODEL.md](DATA-MODEL.md) | Changing models, the SQLite schema, or the `VTODO` mapping |
| [../PLAN.md](../PLAN.md) | Starting a milestone (scope, deliverables, gate) or touching a §7 budget |
| [UX-PLAN.md](UX-PLAN.md) | Picking up a UX work package (`UX-xx`): status table, scope, acceptance |
| [IMPORT-PLAN.md](IMPORT-PLAN.md) | Onboarding and Microsoft To Do import (`IMP-xx`): status, design, open owner steps |

## Plans

All new planning documents belong under `docs/plans/`.

The [November project review and prioritized checklist](plans/2026-11-project-health-and-release.md)
tracks the data-integrity findings, WinUI comparison, dependency servicing and performance work.
The [workstation maintenance guide](guides/workstation-maintenance.md) explains the local weekly
job and the separate update PRs and reports on GitHub.

| Plan | Scope |
|---|---|
| [Deployment readiness and GitHub release](plans/deployment-readiness.md) | Audit remediation, data/API security, privacy, CI/CD, signing and final deployment gates (`DEP-01`–`DEP-20`) |
| [Windows release decisions](plans/deployment-owner-decisions.md) | Public distribution terms, package identity, and update checks |
| [Windows signing and licensing references](plans/deployment-signing-licensing-recommendation.md) | Store signing and the licence for this version |
| [Microsoft Store package handoff](plans/deployment-store-first-preparation.md) | Public package identity and installed-update verification |
| [MPL-2.0 source licence](../LICENSE) | First-party source code and documentation under Mozilla Public License 2.0 (ADR-027) |
| [Trademarks and brand assets](../TRADEMARKS.md) | Official Wintodo name, Glide icon/logo, Store identity, and excluded asset rules |
| [Contributing guide](../CONTRIBUTING.md) | Inbound = outbound MPL-2.0 contribution terms and build/test commands |
| [Recoverable synced moves implementation plan](plans/dep04-synced-moves.md) | DEP-04 baseline reproduction and accepted durable recovery under ADR-017 |
| [Downloaded attachment provenance](plans/dep10-attachment-provenance.md) | DEP-10 Internet-zone metadata, Windows opening policy and verification limits |
| [Production override policy proposal](plans/dep12-production-overrides.md) | DEP-12 launch/storage/clock inventory, affected AOT gates and concrete owner policy choices |
| [Native dependency/toolchain review](plans/dep02-toolchain-review.md) | DEP-02 exact native origins, upstream advisory dispositions and remaining runner/tool provenance gaps |
| [Source archive and asset privacy review](plans/dep13-source-privacy-review.md) | DEP-13 archive exclusions, fixture byte preservation, asset metadata and pending attribution/licensing choices |
| [Exact-package inspection preparation](plans/dep16-package-inspection.md) | DEP-16 reusable MSIX structural/privacy gate and pending final identity/payload/deployment evidence |
| [Clean-source unsigned candidate validation](plans/dep16-local-candidate-validation.md) | DEP-16 exact x64/ARM64 package hashes, locked packaging correction and remaining signed/deployment gates |
| [Exact native/toolchain evidence](plans/dep15-exact-toolchain-evidence.md) | DEP-02/15 numeric tool versions/hashes, evaluated SDK selections and pending actual invocation/hosted proof |
| [Bound unsigned candidate pair](plans/dep16-bound-candidate-validation.md) | DEP-16/18 fresh clean-source packages with exact audit/source/target graph bindings |
| [Reproducible retained-code evidence](plans/dep16-retained-code-evidence.md) | DEP-02/16 exact-MSIX/private-PDB positive symbol observations, with full closure still incomplete |
| [Installed-package smoke preparation](plans/dep19-installed-package-smoke.md) | DEP-19 guest-only preflight and smoke assertions for an already installed signed package |
| [Release documentation preparation](plans/dep17-release-docs.md) | DEP-17 source-backed privacy/installation drafts and remaining owner/publication decisions |
| [Shipped dependency notices review](plans/dep17-third-party-notices-review.md) | DEP-17 exact inherited notice additions, runtime/tool distinctions and unresolved redistribution/ownership proof |

The [privacy policy](releases/PRIVACY.md) is published with Wintodo 1.0 in the Microsoft Store. The
[installation, update and recovery guide](releases/INSTALLATION.md) is also included under `docs/releases/`.
Store and Cloud documentation must reflect the services actually available. Publisher drafts are kept privately until approved.

## Records

| Doc | What it holds |
|---|---|
| [Current state](PROGRESS.md#current-state) | What ships, open gates and the plans to resume. Record new results and deviations in the relevant plan or PR. |
| [Progress archive](PROGRESS-ARCHIVE.md#history) | Frozen milestone and gate records through 2026-12-01; consult for historical evidence. |
| [PERF.md](PERF.md) | Every measured perf row from `scripts/Measure-Perf.ps1`. No estimates. |
| [adr/README.md](adr/README.md) | Architecture decisions — index and template |

## Guides — how to do a task

- [guides/build-and-run.md](guides/build-and-run.md) — prerequisites, build, run, debug a crash, AOT publish
- [guides/testing.md](guides/testing.md) — unit tests, UI gate scripts, AutomationIds, writing a new gate
- [guides/local-artifact-retention.md](guides/local-artifact-retention.md) — expire local preview and gate outputs, retain evidence, review VM checkpoints
- [guides/diagnostics.md](guides/diagnostics.md) — safe app traces, private diagnostic limits and sanitized CI test summaries
- [guides/network-limits.md](guides/network-limits.md) — response, attachment and import byte budgets, deadlines and staging cleanup
- [guides/migrations.md](guides/migrations.md) — adding a SQLite schema migration
- [guides/performance.md](guides/performance.md) — measuring, recording, and the budget rules
- [guides/packaging.md](guides/packaging.md) — unsigned tag artifacts, reserved identity and Store handoff
- [English Store gallery](releases/store/en-US/README.md) — five desktop screenshots, captions, listing copy and promotional renders; [capture sources and rerender instructions](releases/store/artwork/README.md)
- [guides/ci.md](guides/ci.md) — pinned Actions, redacted scanner/audit gates, trusted AOT cadence and remaining enforcement decisions
- [guides/release-checklist.md](guides/release-checklist.md) — UX-20 owner-run checks, M10 decisions and clean-install acceptance
- [guides/ai-tooling.md](guides/ai-tooling.md) — instruction files, vendored skills, WinApp CLI, MCP servers

## Fixtures

- [../tests/fixtures/ical/README.md](../tests/fixtures/ical/README.md) — provenance of the iCalendar corpus
- [../tests/fixtures/mstodo/README.md](../tests/fixtures/mstodo/README.md) — hand-written Microsoft Graph To Do responses
