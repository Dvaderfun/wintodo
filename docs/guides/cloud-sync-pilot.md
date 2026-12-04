# Qualifying Wintodo Cloud Sync

Use this with the [delivery plan](../plans/safe-sync.md). Cloud account access uses a delegated OAuth access token. CalDAV uses a distinct, revocable device password. Microsoft To Do import has its own client registration and Graph scopes; neither a Graph token, an ID token nor a store receipt is a Cloud API access token.

## Try Cloud on your phone and PC

1. On Android, open **Settings → Accounts & sync**. On Windows, open **Settings → Synchronization**. Choose **Wintodo Cloud Sync**. If Android already shows an account, use **Add account** to connect another one.
2. Continue in the browser. Use the same sign-in method and account on both devices. For qualification, use a designated test identity. If the browser says the request expired, close that tab, cancel the pending sign-in in Wintodo, and start again from the app.
3. Return to Wintodo to review your access. If it offers a seven-day trial, you can decline and keep using the app offline. Signing in doesn’t start the trial.
4. Review the lists. A list already on the server can sync to this device. To upload an existing local list, select it, check the list name and destination, and confirm. Leave a list unselected to keep it local.
5. On the other device, sign in to the same account and open the synced list. To check the connection, add a disposable task to that list, sync, and look for it on the other device. Settings shows which lists are connected; adding an account alone doesn’t prove a task transferred.

## Native client / service contract

| Action (authenticated) | Behavior |
|---|---|
| `POST /v1/account` | Idempotent registration. Returns `account_id` and grants no sync access. |
| `GET /v1/account/status` | Returns `account_id`, `state`, and UTC `access_until` only for active access. A status check never starts a trial. |
| `POST /v1/account/trial` | Explicit, idempotent activation. An eligible account receives seven days on the service clock; repeat activation, reinstall and a second device cannot extend it. |
| `POST /v1/account/devices` | Requires active access. Returns `account_id`, `device_id`, and a one-time device password. Store only the password in the OS credential store. Use the account ID as the DAV username at `/dav/`. |
| `GET /v1/account/devices` | Lists device IDs and creation dates without returning passwords. At the device limit, the owner chooses which device to revoke; none is selected automatically. |
| `DELETE /v1/account/devices/{device_id}` | Revoke that device only. Does not remove any tasks or calendars. |

States: `trial_available`, `trial_active`, `paid_active`, `expired`. The app must check the account returned on every call, stop on unknown or inconsistent states, and not upload if access is unavailable. A DAV 401 can mean expiry or revocation: sign in and check account status before replacing a device credential. No OAuth tokens or store receipts belong in SQLite.

## Connect the apps to the account service

Both apps show **Wintodo Cloud Sync** and **Custom CalDAV server** as separate options. A publisher registration enables the Cloud sign-in action. Without one, the app explains that Cloud sign-in is unavailable and custom CalDAV remains usable.

Microsoft and Google sign-in use the [native client registration and two-device checklist](wintodo-identity-providers.md). Apple sign-in stays deferred until the [iOS gate](wintodo-identity-providers.md#when-ios-is-ready-apple-sign-in) is complete.

The Wintodo backend hosts the provider chooser. It verifies the Microsoft or Google sign-in using the same **web** registration for both native apps and looks up the verified provider identity in Wintodo's account database. The native app receives a short-lived opaque session from Wintodo. It never uses a provider or Microsoft Graph token to call the account API. No external customer directory is needed. An Android user signing in with Microsoft will still purchase through Google Play once purchases are available; their active subscription belongs to that Wintodo account.

Before configuring a build, the publisher needs:

- A single HTTPS origin hosting the account endpoints above, `/dav/`, and the Wintodo sign-in endpoints. A custom DAV server alone does not provide the Cloud account or sign-in API.
- A web registration at the service for each enabled provider. Native clients have no provider secret or provider app ID.
- Two public client IDs configured in Wintodo's backend, one per native app. Windows returns via `http://localhost:<ephemeral-port>/`. Android returns via `com.univera.wintodo://oauth/cloud` for Release or `com.univera.wintodo.debug://oauth/cloud` for ordinary Debug. Allow only the exact Android return for the distributed variant. The native scope is the literal `CloudSync.Access`.

Use [Prepare-CloudRegistration.py](../../scripts/Prepare-CloudRegistration.py)
with the issuer and public Windows client ID supplied for your test environment.
Replace the example values before running the script:

    python scripts/Prepare-CloudRegistration.py --issuer https://cloud.example.invalid --api-origin https://cloud.example.invalid --windows-client-id windows-public-client --scope CloudSync.Access --output artifacts/WintodoCloud.json

The script checks the [OAuth authorization server metadata](https://www.rfc-editor.org/rfc/rfc8414) at `/.well-known/oauth-authorization-server` and the unauthenticated account status challenge. It requires `/authorize`, `/token`, an exact issuer match and S256 PKCE. Direct sign-in does not advertise an ID token or require a JWKS URI. An incompatible or missing document stops the check. Previously configured external brokers with a distinct issuer or a resource-qualified scope keep using their existing OpenID discovery path. Neither kind of metadata proves a successful provider login.

The [current Windows Store privacy policy](../releases/PRIVACY.md) describes the existing offline/BYO release. Before distributing a build with live Cloud sign-in, publish the corresponding Cloud privacy, retention and account deletion terms.

## Configured Windows build

Build with `-p:WintodoCloudRegistrationFile=<absolute JSON file>`. The public registration is packaged in `Assets/WintodoCloud.json` with the same format Windows already consumes:

```json
{
  "ApiOrigin": "https://cloud.example.invalid/",
  "AuthorizationEndpoint": "https://cloud.example.invalid/authorize",
  "TokenEndpoint": "https://cloud.example.invalid/token",
  "ClientId": "windows-public-client",
  "Scope": "CloudSync.Access"
}
```

Run the [two-device checks](wintodo-identity-providers.md#verify-on-two-devices) before public signup. Cloud grants the seven-day trial itself; leave store introductory trials off. See [native store qualification](#native-store-qualification) before enabling purchases.

On Windows, **Sign in to Cloud** first signs in and checks existing
access. If the browser tab closes early, **Cancel sign-in** restores both
choices; the browser request also times out after ten minutes. Only an explicit **Start 7-day free trial** confirmation begins
the trial. Active users skip that step. A managed account can use **Check
Cloud access** to verify an expiry or recover a missing or revoked device
password without removing its local task lists. Checking a Windows device
password only reads the calendar home. The device remains identified as Cloud
after an interrupted setup or package change. Without a matching service
registration, sync pauses and the connected card explains how to resume.
Settings identifies the destination by Cloud account ID and server before
publishing a private list. Pending edits resume after account, access, principal
and calendar home are verified. An offline server is not a reason to
issue a replacement password. Configured Android Debug and Release builds
use the same account endpoints; see the [Android registration and test instructions](../../mobile/androidApp/README.md#wintodo-cloud-sync).

After setup, Windows Settings shows the current sync status, Cloud access
and how many lists are selected. The Cloud account ID and server appear in
the confirmation when you publish a list or disconnect. When access is active,
choose a server list to sync or a local list to review for upload. If Settings shows
[Cloud sync is paused](../design/windows-cloud-paused.png), your edits stay
on this PC. Choose **Check Cloud access** and
sign in with the same account to check whether sync can resume. While paused,
you can turn a list off; you can't start syncing a new one. **Disconnect**
asks before stopping sync on this PC; **Keep syncing** is the default.

## Test the sign-in screens without a personal account

For Windows, use the ordinary self-contained x64 Debug build, then build the separate configured layout and run both in the disposable guest:

```powershell
dotnet build Wintodo.sln -p:Platform=x64 -p:WindowsAppSDKSelfContained=true -warnaserror
.\tests\ui\Build-SyncSignInPilot.ps1
.\scripts\Invoke-VmGate.ps1 -Gate run-sync-sign-in-gate.ps1 -Include artifacts\cloud-signin-ui-pilot
```

The configured fixture uses two HTTPS loopback ports and a temporary certificate inside `WintodoTest` only. It can verify the browser callback and account requests without using an upstream provider. The pilot builder uses the x64 MSVC and Windows SDK toolchain to build a guest-only UI Automation observer: cancelling Cloud sign-in must raise `Wintodo.CloudStatus`. This verifies event delivery; listening with Narrator is a separate check. The ordinary build checks that Cloud explains its availability and custom CalDAV still works. On Android use the [isolated Pixel runner](../../mobile/tools/pixel-sync/README.md). Neither gate proves consent at Microsoft, Google or Apple; run those with registered test identities before release.

## Native store qualification

Before enabling a paid storefront, qualify the native purchase UI, the
server's signed transaction verification and the full purchase lifecycle.
The native store determines the displayed price and renewal terms. Use
Apple StoreKit 2 verified transactions, compare the app account token to
the authenticated Cloud account and finish only after durable delivery.
Google Play purchase tokens and Microsoft Store collection/purchase records
need their respective server verification, ownership binding, renewal and
revocation paths. Store product IDs, installed builds, verified sandbox
purchases and cross-device restores are release evidence; local entitlement
fixtures are not.

For the Windows pilot, the publisher must provide the two subscription
add-on IDs, a store-associated package, and a service identity authorized
for product collections and purchases in Partner Center. The [Windows API
proposal](../adr/ADR-031-native-windows-cloud-billing.md) covers the native
purchase UI. Do not put publisher credentials in the app. The paid storefront has not been qualified.
