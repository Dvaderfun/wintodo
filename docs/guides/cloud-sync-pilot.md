# Qualifying Wintodo Cloud Sync

Use this with the [delivery plan](../plans/safe-sync.md). Cloud account access uses a delegated OAuth access token. CalDAV uses a distinct, revocable device password. Microsoft To Do import has its own client registration and Graph scopes; neither a Graph token, an ID token nor a store receipt is a Cloud API access token.

## Try Cloud on your phone and PC

Use production-configured Windows and Android DEV builds with the same
approved tester account. Both devices need internet access; they do not need
to share a network. Changing the service origin does not transfer calendars or
authorize using credentials from a previous origin.

1. On Android, open **Settings → Accounts & sync**. On Windows, open **Settings → Synchronization**. Choose **Wintodo Cloud Sync**. If Android already shows an account, use **Add account** to connect another one.
2. Continue in the browser with a **designated test account for an enabled provider**. Use the same sign-in method and account on both devices. If the browser says the request expired, close that tab, cancel the pending sign-in in Wintodo, and start again from the app.
3. Return to Wintodo to review your access. Signing in doesn’t start the trial. If it offers a seven-day trial, first decline and verify that no trial started. Sign in again and explicitly start the trial for the rest of this check.
4. Create a disposable local list with a task and a step, and another list to keep private. Select only the first list, review its name and destination, and confirm the upload. A list already on the server can sync to this device.
5. On the other device, sign in to the same account. Check that Wintodo shows the same trial end date and the published test task and its step exactly once. The unselected list should stay private. Edit the task on the second device and check that the change arrives on the first. Settings shows which lists are connected; adding an account alone doesn’t prove a task transferred.

## Native client / service contract

| Action (authenticated) | Behavior |
|---|---|
| `POST /v1/account` | Idempotent registration. Returns `account_id` and grants no sync access. |
| `GET /v1/account/status` | Returns `account_id`, `state`, and UTC `access_until` only for active access. A status check never starts a trial. |
| `POST /v1/account/trial` | Explicit, idempotent activation. An eligible account receives seven days on the service clock; repeat activation, reinstall and a second device cannot extend it. |
| `POST /v1/account/devices` | Requires active access. Returns `account_id`, `device_id`, and a one-time device password. Store only the password in the OS credential store. Use the account ID as the DAV username at `/dav/`. |
| `GET /v1/account/devices` | Lists device IDs and creation dates without returning passwords. At the device limit, the owner chooses which device to revoke; none is selected automatically. |
| `DELETE /v1/account/devices/{device_id}` | Revoke that device only. Does not remove any tasks or calendars. |
| `DELETE /v1/account` | Erase the signed-in account and its server data. On Windows, reauthenticate and check the status response against the confirmed account ID with the same token before sending DELETE. Only HTTP 204 confirms deletion. |

States: `trial_available`, `trial_active`, `paid_active`, `expired`. The app must check the account returned on every call, stop on unknown or inconsistent states, and not upload if access is unavailable. A DAV 401 can mean expiry or revocation: sign in and check account status before replacing a device credential. No OAuth tokens or store receipts belong in SQLite.

## Connect the apps to the account service

Both apps show **Wintodo Cloud Sync** and **Custom CalDAV server** as separate options. A publisher registration enables the Cloud sign-in action. Without one, the app explains that Cloud sign-in is unavailable and custom CalDAV remains usable.

The [Windows DEV builder](design-dev-preview.md#rebuild) and
[Android DEV builder](../../mobile/androidApp/README.md#wintodo-cloud-sync)
use the production route: `https://wintodo.univera.app`, using
`wintodo-production-windows` or `wintodo-production-android`. A configured
DEV build needs production's trusted HTTPS, OAuth discovery, account challenge
and native callback to pass before packaging. Disposable providers use separate test layouts or Android's isolated test package. Ordinary Store
and Android Release builds contain no Cloud registration. Provider
consent and cross-device convergence still require the live account checks below.

Use a designated test identity for each enabled provider and repeat the two-device check.
See the [provider setup reference](wintodo-identity-providers.md). Leave Apple out
of the customer sign-in flow until the [iOS checklist](wintodo-identity-providers.md#when-ios-is-ready-apple-sign-in) is complete.

The Wintodo backend hosts the provider chooser. It verifies the Microsoft or Google sign-in using the same **web** registration for both native apps and looks up the verified provider identity in Wintodo's account database. The native app receives a short-lived opaque session from Wintodo. It never uses a provider or Microsoft Graph token to call the account API. No external customer directory is needed. An Android user signing in with Microsoft will still purchase through Google Play once purchases are available; their active subscription belongs to that Wintodo account.

Before configuring a build, the publisher needs:

- A single HTTPS origin hosting the account endpoints above, `/dav/`, and the Wintodo sign-in endpoints. A custom DAV server alone does not provide the Cloud account or sign-in API.
- A web registration at the service for each enabled provider. Native clients have no provider secret or provider app ID.
- Two public client IDs configured in Wintodo's backend, one per native app. Windows returns via `http://localhost:<ephemeral-port>/`. Android DEV returns via `com.univera.wintodo.debug://oauth/cloud`. A shipping Android Cloud release would need its own registration and callback. The native scope is the literal `CloudSync.Access`.

Use [Prepare-CloudRegistration.py](../../scripts/Prepare-CloudRegistration.py)
to check the production route used by DEV:

    python scripts/Prepare-CloudRegistration.py --production-dev windows --output artifacts/WintodoCloud.json

The script checks the [OAuth authorization server metadata](https://www.rfc-editor.org/rfc/rfc8414) at `/.well-known/oauth-authorization-server` and the unauthenticated account status challenge. It requires `/authorize`, `/token`, an exact issuer match and S256 PKCE. Direct sign-in does not advertise an ID token or require a JWKS URI. An incompatible or missing document stops the check. Previously configured external brokers with a distinct issuer or a resource-qualified scope keep using their existing OpenID discovery path. Neither kind of metadata proves a successful provider login.

The [current Windows Store privacy policy](../releases/PRIVACY.md) describes the
shipping offline/BYO release. Publish the approved Cloud retention, export and
account deletion terms before making hosted signup public.

## Configured Windows build

For an isolated configured Debug layout, build with
`-p:WintodoCloudRegistrationFile=<absolute JSON file>`. For a signed DEV
Release package, use the DEV builder. The public registration is packaged in
`Assets/WintodoCloud.json`:

```json
{
  "ApiOrigin": "https://cloud.example.invalid/",
  "AuthorizationEndpoint": "https://cloud.example.invalid/authorize",
  "TokenEndpoint": "https://cloud.example.invalid/token",
  "ClientId": "windows-public-client",
  "Scope": "CloudSync.Access"
}
```

Use the production registrations and run the [two-device check](#try-cloud-on-your-phone-and-pc) before public signup. Cloud grants the seven-day trial itself; leave store introductory trials off. See [native store qualification](#native-store-qualification) before enabling purchases.

On Windows, **Sign in to Cloud** first signs in and checks existing
access. If the browser tab closes early, **Cancel sign-in** restores both
choices; the browser request also times out after ten minutes. Only an explicit **Start 7-day free trial** confirmation begins
the trial. Active users skip that step. A managed account can use **Check
Cloud access** to verify an expiry or recover a missing or revoked device
password without removing its local task lists. Checking a Windows device
password only reads the calendar home. The device remains identified as Cloud
after an interrupted setup or package change. Without a matching service
registration, sync pauses and the connected card explains how to resume.
Windows and Android show the name supplied by Microsoft or Google after a
verified Cloud sign-in. If the service or provider supplies no name, the client
uses its Wintodo Cloud label. Existing connections need no reset; the next sign-in
can update the name. The display name never selects or authorizes a calendar. Pending edits resume after account, access, principal
and calendar home are verified. An offline server is not a reason to
issue a replacement password. Configured Android DEV builds
use the same account endpoints; see the [Android registration and test instructions](../../mobile/androidApp/README.md#wintodo-cloud-sync).

**Deleting a test account on Windows.** Use a disposable account. After
declining the trial, choose **Delete Cloud account** on the Cloud card.
After restarting without a connection, sign in again to see the action.
Cancel once and verify no browser opens. Confirm and sign in to a different
test account, even one with the same display name. Both accounts should
remain intact. Repeat with the original identity and confirm the server
removed the account without starting a trial or registering a device.
Separately repeat with a connected test account and verify its local lists
and tasks remain usable after restart. Manage any Microsoft Store
subscription separately. Deleting the Cloud account does not stop renewal.

After setup, Windows Settings shows the current sync status, Cloud access
and how many lists are selected. The upload confirmation names the destination
and identifies the server. Two lists with the same title remain separate. When access is active,
choose a server list to sync or a local list to review for upload. If Settings shows
[Cloud sync is paused](../design/windows-cloud-paused.png), your edits stay
on this PC. Choose **Check Cloud access** and
sign in with the same account to check whether sync can resume. While paused,
you can turn a list off; you can't start syncing a new one. **Disconnect**
asks before stopping sync on this PC; **Keep syncing** is the default.

With Cloud connected and both apps open, a task added in a synced list should
appear on the other device within a few seconds on a healthy connection. My Day
is a view: the task stays in its list and carries the date you added it to My Day.
A list marked **Only on this PC** or **Only on this phone** stays private until
you choose to share it.

An older installation may have uploaded its built-in Tasks as a separate list.
The originating device can recognize both calendars and show them together;
existing tasks stay in their original calendars and new captures go to built-in
Cloud Tasks. On a second PC, use **Settings → Synchronization → Lists to sync**
and **Show in built-in Tasks on this PC** on the exact connected list. On Android,
expand the account’s connected lists and select **Show in Tasks** from that list’s
display options. You can show it separately again without affecting the server.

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
server's transaction verification and the full purchase lifecycle.
Display the store's localized price and renewal terms. Windows is the first
store being qualified. Android DEV can use the Cloud account's existing access;
it cannot sell a Google Play subscription. Google Play still needs purchase
token verification, ownership binding, renewal and revocation. iOS needs network
sync first, then verified StoreKit 2 transactions bound to the signed-in Cloud
account and finished only after durable delivery. Qualify each store on an
installed build with its actual products and a cross-device restore.

For the [Windows qualification build](windows-store-qualification.md), test
restore without a charge and handle a cancelled or interrupted purchase without
granting access. A restricted flight is not a free purchase sandbox. Only the
publisher can qualify the real subscription lifecycle. The [Windows API decision](../adr/ADR-031-native-windows-cloud-billing.md) explains the native
purchase UI and why paid access always needs server verification.
