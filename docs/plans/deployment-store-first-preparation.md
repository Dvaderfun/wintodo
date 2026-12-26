# Microsoft Store package handoff

The shipping app is [Wintodo by Univera LLC](https://apps.microsoft.com/detail/9PF4DX2BSF0X).
Use the [packaging guide](../guides/packaging.md) to build and inspect MSIXs and
the [release checklist](../guides/release-checklist.md) to verify updates.

## Owner-supplied identity handoff

The [production manifest](../../src/Wintodo.App/Package.appxmanifest) is the
source of the public package identity. Preserve the package family when
updating the Store app and keep DEV separate. The package identity does not
authorize access to a publisher account or the Cloud service.

## Controlled handoff

Record the reviewed source revision, architecture and digest of each
candidate. Keep credentials, submission records and unpublished listings in
the publisher's private workspace. Only Store-installed package evidence
proves the customer update path.

## Reviewed main packages — 20 November 2026

The initial desktop release used x64 and ARM64 packages with the production
identity. The [installation guide](../releases/INSTALLATION.md) describes the
shipping behavior.
