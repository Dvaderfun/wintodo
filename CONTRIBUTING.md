# Contributing to Wintodo

Thank you for your interest in contributing to Wintodo!

## Licence for contributions

Wintodo's first-party source code and documentation are licensed under the
[Mozilla Public License 2.0 (MPL-2.0)](LICENSE).

By submitting a pull request, patch, or other contribution to this repository,
you represent that you have the right to submit it and agree that your
contribution is licensed under the **MPL-2.0** (no separate Contributor License
Agreement is required; you retain copyright to your contributions).

Brand names, icons, and visual assets are excluded from MPL-2.0 and governed by
[TRADEMARKS.md](TRADEMARKS.md).

## Before you start

This is a public client repository. Include what a user or contributor needs:
the wire protocol, public app identities and endpoints, localized price display,
restore behavior, approved customer terms, and tests with invented accounts.
Keep proposed prices, store-console drafts, business forecasts, infrastructure
costs, operational identities and recovery records in the private service
repository. Keep signing and service credentials in secret storage. Check the
whole outgoing Git history before pushing: deleting a draft in a later commit
does not remove it from an earlier one.

1. Read [ARCHITECTURE.md](ARCHITECTURE.md) and [AGENTS.md](AGENTS.md) for the
   project layout, hard rules, and coding conventions.
2. Choose a project: [Windows](docs/guides/build-and-run.md), [Linux](desktop/linux/README.md),
   [macOS](desktop/macos/README.md), or [mobile](mobile/README.md). Only Windows
   has a build today. Each project documents its own tools and verification.
3. If your change affects what another device reads or writes, include a case
   in the [shared client contracts](contracts/README.md). Local UI or packaging
   changes stay with their platform.

For the existing Windows solution, set up the pinned .NET SDK and WinApp CLI
using the Windows guide, then run:

```powershell
dotnet build Wintodo.sln -p:Platform=x64 -warnaserror
dotnet test  Wintodo.sln -p:Platform=x64
```

For larger features or design changes, please open an issue first so we can
align on scope and UX.
