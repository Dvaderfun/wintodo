# Qualify Wintodo Cloud billing through Microsoft Store

This procedure builds unsigned packages for a **restricted Store flight**. It uses
the shipping Wintodo identity so that Windows can look up the right subscription
add-ons. Only the flight and the [protected 2.0 release](ci.md#build-and-release-gates)
enable Store billing. A DEV or sideloaded package does not establish that the real Store
works. See [ADR-031](../adr/ADR-031-native-windows-cloud-billing.md) and the
[client/service contract](cloud-sync-pilot.md#native-store-qualification).

Only the publisher can supply a Store-associated test installation and a
verified Cloud registration. A local build does not confirm a real price,
purchase, renewal or refund. The Store supplies the localized price and term;
ordinary client tests must not incur a charge.

## Build and inspect the exact packages

Use PowerShell 7.4+, the SDK in `global.json`, Python 3.13+, the installed
x64 and ARM64 MSVC AOT toolchains, and a checkout with the app and build
inputs committed. From an approved production tester network:

```powershell
# Substitute the version actually reserved for this flight in Partner Center.
.\scripts\Build-CloudStoreQualification.ps1 -PackageVersion 1.0.2.0
```

The helper checks production TLS, OAuth discovery, the account challenge and
the Windows callback using the same verified production registration as DEV.
Missing production DNS or an unavailable endpoint stops the build; a fixture
registration is never an input. It archives the source revision including
the reviewed Windows App SDK vendor profile used by the privacy checks, changes
only the flight version in each isolated manifest and builds separate x64 and
ARM64 Native AOT MSIXs. Both must contain the original Wintodo Store identity
and the exact verified registration. Each package must pass the same
architecture, manifest and privacy inspection used for ordinary releases.

The output is `artifacts/store-qualification/<version>-<commit>/`: two
unsigned MSIX files, per-architecture structural and privacy reports, and a receipt with
the source revision, both package hashes and the registration hash. The
maintenance check (`--require-cloud-disabled`) rejects these packages. The
public 2.0 policy (`--store-cloud-registration`) also rejects a 1.x flight.
The builder neither uploads nor signs them. Do not feed these packages to the
public release workflow. For a separately authorized flight, use Partner
Center’s current submission requirements, keep the tester audience restricted
and verify the Store-installed identity and version on the test device.

## Check which controls appear, without purchasing

Build the ordinary Debug x64 app without a Cloud registration. Supply the
repo-relative path to a loose x64 qualification package with its manifest,
assets and compiled XAML. The following runs both packages in `WintodoTest`:

```powershell
$layout = 'artifacts\qualification-ui\win-x64' # substitute the actual layout
.\scripts\Invoke-VmGate.ps1 -Gate run-cloud-store-qualification-gate.ps1 -NoWarmup `
    -Include $layout -GateArguments @('-QualificationLayout', $layout)
```

The gate opens Settings and checks the Restore, subscription options and
Manage renewal controls. They must be absent in the ordinary build and have
the expected accessible names and enabled state in the qualification build.
It never invokes these controls or signs in. The VM log goes under
`tests/ui/artifacts/vm/`. This check requires no Store account and does not
establish that the production API, Store catalog or billing lifecycle works.

**2026-12-07: passed** on `WintodoTest` for the ordinary Debug x64 build and a
Release Native AOT x64 qualification layout with the production-shaped public
registration values. All three
controls were absent in ordinary Settings; all three had the expected name
and were enabled in qualification Settings. No sign-in or purchase was
attempted. Local log: `run-cloud-store-qualification-gate-20261207-002649.log`.

**2026-12-16 and 17** — The x64 qualification and release rehearsal layouts
passed the same availability checks against the ordinary Debug app in
`WintodoTest`. The packaged XAML is in `resources.pri`. The guest logs are
`run-cloud-store-qualification-gate-20261216-215636.log` and
`run-cloud-store-qualification-gate-20261216-220132.log` (UTC).
Each run used the extracted MSIX layout without a Store account or purchase.

**2026-12-26** — Source `9ce5270b615b` produced a provisional unsigned
`1.9.1.0` pair for private testing. The x64 and ARM64 packages passed
structure and privacy checks. Both carried the same verified public
registration as the [2.0 rehearsal](../plans/dep18-candidate-handoff.md).
In `WintodoTest`, Restore, plan selection and renewal management were absent
from ordinary Settings and enabled with the expected names in each extracted
x64 layout. The logs are `run-cloud-store-qualification-gate-20261226-002938.log`
and `run-cloud-store-qualification-gate-20261226-003136.log` (UTC).
No package was submitted and no checkout or restore was performed.

## Record the result

Using the designated Wintodo account, verify the Store's actual product,
price and interval for each duration. Cancel an attempted purchase first
and confirm access does not change. Once the no-charge arrangement is
confirmed, qualify both durations, interrupted purchase, restore after
reinstall, and access on another device without repurchasing. Verify that
another Wintodo account cannot claim the purchase. Turn off renewal and
prove access lasts through the paid date. Check renewal, expiry and refund
with the apps closed; a stale response must not reactivate a refunded term.
Keep only non-secret results, build identity, timestamps and observed access
states in the gate record. Reaching a purchase dialog or building an MSIX
does not pass these tests.

Microsoft: [package flights](https://learn.microsoft.com/windows/apps/publish/package-flights),
[in-app purchases and testing](https://learn.microsoft.com/windows/uwp/monetize/in-app-purchases-and-trials),
[subscription add-ons](https://learn.microsoft.com/windows/uwp/monetize/enable-subscription-add-ons-for-your-app).
