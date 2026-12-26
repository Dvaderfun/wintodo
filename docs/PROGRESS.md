# Project status

## Current state

**Windows ships in the Microsoft Store.** The last verified Store install is
`1.0.1.0`. On December 26 the unsigned x64 and ARM64 Store qualification
packages and [2.0 rehearsal](plans/dep18-candidate-handoff.md) passed structure
and privacy checks. Both extracted x64 layouts passed the
[billing control checks](guides/windows-store-qualification.md) in `WintodoTest`.
Real checkout and restore need a Store-installed flight. The native
dependency inventory and signed package checks are still open.

Windows on `dev` supports bounded `429 Retry-After` backoff and in-app Cloud
account deletion with local task retention, even after declining a trial.
The build passed with zero warnings, all 884 .NET tests passed with default
parallelism and all 273 script checks passed. The guest passed 25/25 import,
10/10 configured sign-in and 5/5 newer-database checks. The
[attachment gate](plans/dep10-attachment-provenance.md) passed 4/5. Windows
showed the expected warning. The corrected test still needs to verify that
Notepad opens and the Internet marker remains.
M11 (deep subtasks) and M12 (tags and saved filters) are outside this release.

**Production My Day sync:** On December 8 the owner confirmed that tasks added
on Windows appear on the Pixel 10 Pro and vice versa with both DEV apps open,
without manual refresh. **Next Cloud gate:** publish a new custom list and
check that its tasks reach the other device while an unselected local list
stays private. The December 26 [isolated Windows run](plans/safe-sync.md#windows-account-deletion-and-cross-device-checks--2026-12-26)
passed selective sharing and offline restart. The Pixel was unavailable.

The December 10 Windows/Android library run passed selective sharing,
offline restart with peer edits, and a fresh 359-resource download against
the released server code on disposable SQL. The packaged Windows VM also
published only the chosen list, kept its offline completion through restart,
and received a peer task on reconnect without manual refresh. The physical
Pixel 10 Pro passed all 16 [isolated Android checks](../mobile/tools/pixel-sync/README.md)
on Android API 37 on December 10. The open app kept an unshared list local,
queued an offline task and exchanged edits with its test peer after reconnect
without a refresh. Both test packages were removed. These runs used test
peers. In a separate December 10 production check, the open Windows DEV
app received a new server list and its updated task without manual refresh.
It removed the task after the server deleted it; the list stayed available.
Production receipt on the Pixel was not confirmed for this task. Explicit
publication of a local list from an installed app still needs a hosted check.

In a separate test, the packaged Windows VM
received a synthetic peer's My Day task in 5.1 s without losing the draft;
its own new task reached the fixture in 1.0 s. Showing and then separating
one of two same-named custom calendars also passed. The Windows and Android
libraries kept My Day dates, UIDs and list identities in both directions
against Radicale. The updated Pixel 10 Pro passed all 16 isolated account and
sync checks, including a newly published list appearing in open My Day, a
phone edit reaching the synthetic peer, and grouping only the chosen Tasks
list.
Earlier library tests passed on Nextcloud and the private service. The [safe sync plan](plans/safe-sync.md#order-of-rollout)
records those results and the remaining first-connection cases.

**Cloud signup and billing are not public.** With a
[publisher registration](guides/cloud-sync-pilot.md), Windows and Android can
open browser sign-in, check account access and offer an eligible seven-day
trial on request. The [client test record](plans/safe-sync.md#cloud-setup-and-connected-settings--2026-12-03)
covers synthetic sign-in, list publication and paused accounts. The next gate
is signing in on Windows and Android with the same test account and verifying
the trial end date and task transfer on both devices. Repeat for each enabled
provider. [Apple sign-in](guides/wintodo-identity-providers.md#when-ios-is-ready-apple-sign-in)
is deferred to iOS. Purchase and restore have their own
[release gates](plans/safe-sync.md#work-and-release-gates). The
[Windows Store qualification build](guides/windows-store-qualification.md)
and the protected 2.0 build include native purchase and restore controls.
Maintenance and DEV builds keep checkout disabled.

A [disposable SQL and client run](plans/safe-sync.md#sql-library-quotas-removed--2026-12-04)
passed the 358-task paged handoff without a library quota. Qualify the updated
server and both clients on the hosted tier before expanding availability.

**Other clients:** The [mobile organizer](../mobile/README.md) works offline.
Android also supports CalDAV; background sync and reminder timing under
battery restrictions still need device checks. iOS exchanges calendar files; its Mac build and
simulator gate, network sync and notification delivery remain open.
[Linux](../desktop/linux/README.md) and [macOS](../desktop/macos/README.md)
have project homes. Windows is the only shipping client.

| Open Windows gate | Where to resume |
|---|---|
| Verify purchase, restore, renewal, expiry and refunds with a Store-associated installation. | [Store qualification](guides/windows-store-qualification.md) · [Safe sync plan](plans/safe-sync.md#work-and-release-gates) |
| Pixel 10 Pro wireless ADB verification (pending device availability over Wi-Fi) and hosted two-device custom-list publish test. | [Isolated Pixel checks](../mobile/tools/pixel-sync/README.md) · [M13 procedure](guides/release-checklist.md#m13-real-server-convergence-and-conflicts) |
| M6–M8: import an exported calendar into Nextcloud Tasks or Thunderbird; check a reminder after reboot and the visible badge; listen with Narrator. | [Owner checklist and result rows](guides/release-checklist.md#result-record) |
| M13: all three conflict choices passed on x64 Debug and Native AOT with a local test server. Repeat with the final installed package and finish Radicale and Nextcloud convergence checks. | [M13 procedure](guides/release-checklist.md#m13-real-server-convergence-and-conflicts) |
| Microsoft To Do import: the personal-account gate passed. Work/school sign-in, consent and import still need an owner test. | [Import acceptance](IMPORT-PLAN.md#10-as-built-2026-10-19) |
| M9: the owner deferred the full idle performance matrix. Native ARM64 runtime performance is unmeasured. | [M9 gate and measurements](PERF.md#m9-gate-result) |
| M10: verify the protected tag run and native dependency provenance, then exercise clean install, update with retained data and uninstall on x64 and native ARM64. | [GitHub rules](guides/ci.md#repository-rules) · [Deployment gate matrix](plans/dep19-deployment-gate-matrix.md#requirement-to-evidence-matrix) · [Release plan](plans/deployment-readiness.md) |

**Source release:** Rights for the original Store backgrounds remain unverified.
All eight replacements on `dev` have documented CC0 provenance. [Written contributor consent in #14](https://github.com/Dvaderfun/wintodo/issues/14#issuecomment-7416582569)
is recorded; [ADR-027](adr/ADR-027-mpl-2-0-open-source-license.md) is accepted and
the MPL-2.0 change on `dev` is cleared to merge to `main`.

## History

[Progress archive through 2026-12-01](PROGRESS-ARCHIVE.md#history). New gate
results and deviations belong in the plan or PR for the work.
