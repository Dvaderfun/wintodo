# Configure Wintodo Cloud sign-in in a client

Windows and Android open the system browser to sign in. The account service uses a
shared web registration for each enabled provider. The native client receives a
short-lived Wintodo session after code exchange with PKCE, and a distinct,
revocable CalDAV password per device. A provider access token, ID token, or
matching email is not proof of access to a Wintodo account.

## Register the native clients

Both distributed DEV apps verify the production HTTPS service and their own
public client ID before packaging. The provider's web callback belongs to the account service. The
return from that service to a native app is separate:

| Client | Native return |
| --- | --- |
| Windows | Loopback HTTP on the port chosen by the app |
| Android DEV | com.univera.wintodo.debug://oauth/cloud |
| Android Release (future; currently disabled) | com.univera.wintodo://oauth/cloud |

The direct flow uses the CloudSync.Access scope and requires S256 PKCE.
Use the exact return for the distributed Android variant. Keep provider secrets
and server configuration outside of the client and its source tree. The
[Cloud client guide](cloud-sync-pilot.md) covers the public Windows and Android
build inputs. Without those inputs, the app explains why Cloud sign-in is
unavailable and custom CalDAV remains usable.

## Verify on two devices

1. Use a designated test identity and a configured build on both devices. Cancel
   the browser sign-in once; check that retry is available and that no trial,
   device password or list upload was created.
2. Sign in again from Windows. If offered the trial, first decline it and
   verify access is unchanged. Then explicitly activate it and publish a
   sample list with a task and a step. Leave a second sample list local.
3. Sign in from Android with the same provider and account. Check the same trial
   end date, one copy of the shared task and step, and no private list. Rename
   the task, sync both devices and check that Windows receives the edit.
4. Repeat the isolation check with another test identity and repeat the
   two-device run for each enabled provider. Record pass/fail and client
   versions without recording credentials, account IDs or redirect URLs.

If the browser cannot return to Wintodo, check the native client ID and allowed
return for the installed variant. If the provider rejects its own callback,
refer that result to the service operator.

## When iOS is ready: Apple sign-in

Apple sign-in is deferred until the iOS client can sync. The implementation
must qualify Apple's web and native account behavior, cancellation, private
email relay, deletion and revocation. See [Apple's sign-in
documentation](https://developer.apple.com/sign-in-with-apple/). Apple
credentials stay separate from Wintodo sessions and CalDAV device passwords.

Purchases and restore are separate from sign-in. Follow the
[native store qualification](cloud-sync-pilot.md#native-store-qualification)
before enabling paid subscriptions.
