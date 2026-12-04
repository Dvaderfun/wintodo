# ADR-031 — Use the Microsoft Store for Windows Cloud subscriptions

- **Status:** proposed; owner acknowledgement required before changing the Windows API rule or adding the adapter.
- **Date:** 2026-12-01
- **Supersedes:** nothing; extends the hosted-service boundary in [ADR-028](ADR-028-client-repository-topology.md).
- **Owner acknowledgement:** pending.

## Context

[Wintodo Cloud](../plans/safe-sync.md) calls for native monthly and annual
subscriptions. Microsoft documents subscription add-ons through
`Windows.Services.Store.StoreContext`. The repository's Windows API rule
currently permits only notifications and PasswordVault among UWP-era APIs.
There is no approved Windows purchase path under that rule.

## Proposed decision

Allow **only the `Windows.Services.Store` APIs required by the Windows app's
Wintodo Cloud billing adapter** to read its subscription add-ons and localized
prices, show Microsoft purchase UI, restore an existing purchase, and supply
the Microsoft customer ID needed for the service to verify that account's
subscription. Keep the adapter in `Wintodo.App`. This exception grants no use
of UWP XAML, `CoreWindow`, or the legacy `Windows.ApplicationModel.Store` APIs.
Initialize the Store context with the owning WinUI window's HWND before opening
purchase UI, as required for a desktop app.

The service grants the seven-day trial once per eligible Cloud account without
asking for payment. Do not configure a second Store trial. After expiry, the
user chooses the monthly or annual Microsoft Store add-on and confirms the
Store's price and renewal terms. An existing paid Cloud entitlement works on
other supported devices without repurchasing. Renewal and cancellation stay
with the originating store.

Associate a purchase with the signed-in Cloud account. The private service
independently verifies the product, ownership, billing state and paid-through
date with Microsoft. Client purchase success or a locally cached license is
not authority to issue a DAV credential. A restore verifies an existing
purchase without requesting another charge. Repeating it, or delivering a
renewal twice, cannot extend access twice. Keep publisher keys on the service
and customer Store IDs and purchase evidence out of the task database and logs.
Offline use and bring-your-own CalDAV remain free.

## Consequences and release gates

The Microsoft Store package identity, two Partner Center subscription add-ons,
and service-side Microsoft Store authorization must exist before this flow can
be qualified. Use owner-provided test products/accounts to check both periods,
cancelled and incomplete purchase, repeated restore, renewal, cancellation at
term, expiry and refund. Prove that a second device sees the verified term and
that another Cloud account cannot claim it. Build both Native AOT targets and
exercise the packaged Windows adapter with a store-associated test installation
before enabling purchases. This proposal does not assert a successful purchase
or authorize creating products.

## Alternatives considered

A web checkout does not meet the native purchase requirement. Granting Cloud
access from a local Store license does not independently establish ownership
or revocation across devices. Leaving Windows purchases unavailable preserves
the current hard rule and is the fallback until the owner accepts the exception.

## Microsoft references

- [Enable subscription add-ons](https://learn.microsoft.com/windows/uwp/monetize/enable-subscription-add-ons-for-your-app)
- [Initialize WinRT UI objects with a desktop window](https://learn.microsoft.com/windows/apps/develop/ui-input/display-ui-objects)
- [Get subscriptions for a user](https://learn.microsoft.com/windows/uwp/monetize/get-subscriptions-for-a-user)
- [Manage product entitlements from a service](https://learn.microsoft.com/windows/uwp/monetize/view-and-grant-products-from-a-service)
