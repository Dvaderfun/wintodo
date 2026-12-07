# Check first connection on an authorized Pixel

This gate installs **com.univera.wintodo.syncgate** and its instrumentation
package on an already paired Pixel 10 Pro over wireless ADB. It refuses to
reuse an existing installation with either ID. The regular app, its accounts
and its data are never opened. Unlock the test phone and leave it available.

From `mobile/`, build the isolated pair (PowerShell, project JDK/SDK already
configured):

```powershell
$env:ORG_GRADLE_PROJECT_wintodoDeviceSyncGate = 'true'
# Disposable public registration to enable the callback in this isolated package.
# The instrumentation intercepts broker requests with an in-memory fixture.
$env:ORG_GRADLE_PROJECT_wintodoCloudIssuer = 'https://fixture.invalid'
$env:ORG_GRADLE_PROJECT_wintodoCloudOrigin = 'https://fixture.invalid'
$env:ORG_GRADLE_PROJECT_wintodoCloudClientId = 'fixture-only'
$env:ORG_GRADLE_PROJECT_wintodoCloudScope = 'CloudSync.Access'
.\gradlew.bat --no-daemon --no-parallel --max-workers=1 :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest
Remove-Item Env:ORG_GRADLE_PROJECT_wintodoDeviceSyncGate
Remove-Item Env:ORG_GRADLE_PROJECT_wintodoCloudIssuer,Env:ORG_GRADLE_PROJECT_wintodoCloudOrigin,Env:ORG_GRADLE_PROJECT_wintodoCloudClientId,Env:ORG_GRADLE_PROJECT_wintodoCloudScope
```

From the repository root, find the paired `_adb-tls-connect._tcp` serial with
the installed SDK's `adb devices -l`. Use the workspace's existing Radicale
3.9.2 Python environment, OpenSSL, ADB and AAPT2:

```powershell
artifacts/android-caldav-live/venv/Scripts/python.exe mobile/tools/pixel-sync/run.py --serial '<paired-TLS-serial>' --adb artifacts/mobile-local/sdk/platform-tools/adb.exe --aapt2 artifacts/mobile-local/sdk/build-tools/36.0.0/aapt2.exe
```

The runner checks both package IDs, launches an HTTPS Radicale instance
on host loopback and reserves a fresh reverse port on the selected device.
Use the physical Pixel by default. If the developer explicitly authorizes an
emulator **for this test session**, the runner also accepts
`--test-emulator --serial emulator-<port>` for the read-only
**WintodoMobileReview_API36** AVD. An unavailable Pixel does not authorize
starting QEMU; ask first and wait for the developer’s answer.
Only the instrumentation's copy of Wintodo's HTTP client trusts the temporary
certificate. No certificate is installed in the device or system trust store.
The phone enters the synthetic credentials, publishes one existing list and
receives a peer completion. A second independent SQLite store checks both
original UIDs and that the unselected task never reached the provider.

The publication group also exercises an already active Cloud account. A
disposable broker and DAV response fixture drive the real Android Keystore,
XML parser, list picker and local database. The phone downloads a task from
the existing server **Tasks** list while its own **Tasks** list stays private.
This check uses no provider sign-in or production service.

A second check sends a synthetic browser return through Android's actual
package-scoped callback activity and checks its state. A Compose test taps
the configured browser button, checks the OAuth/PKCE intent and returns to
the trial offer. The runner saves only the app’s Settings, chooser and
connected-account surfaces from the synthetic fixture as PNGs.
Omit the four Cloud properties to exercise the unregistered picker and verify
that the OS does not route the callback to Wintodo. It does not sign in
to a real identity provider, purchase anything, or prove the browser's
provider consent UI. The runner also exercises the account form, conflict
review and Android job regressions. The foreground test leaves My Day open,
publishes a new list with a synthetic peer task, and checks that the row appears without a tap.
A local edit then uploads without contacting the other unchanged collection.
Finally the runner removes only its
own reverse port, packages and disposable server. Redacted results stay in
`artifacts/pixel-sync/`.

On **2026-12-01**, an isolated Android API 37 device passed all **9
checks** against Radicale 3.9.2: selective first publication and peer edit,
the native synthetic OAuth return, and seven account form, conflict and
background-job regressions. The two gate packages and ADB reverse were
removed.

The two-path account chooser then passed **11/11** on the same phone with a
configured fixture: both chooser destinations, custom-list publication,
PKCE intent and trial return, native callback routing, and the existing form,
conflict and job checks. The runner removed its test packages and reverse port.

After that run, Android added stricter account isolation and a check that
leaving the trial offer starts a fresh Cloud sign-in on the next visit. The
final host run passed all **32 Android unit tests**, including read-only
reauthentication, and built configured and unregistered packages. The updated
session-lifetime check and unregistered UI run are pending on the device;
the earlier 11 passes do not include those final checks.

On **2026-12-03**, the final configured UX update passed **13/13** checks on\nan isolated Android API 36 device against the same disposable Radicale fixture.
Returning from **Review upload** created no server list or local binding.
Confirming uploaded the selected list and its step, and a second client’s
edit returned to the phone. The synthetic browser handoff showed the trial
offer; **Not now** discarded the session. An account with no connected lists
offered setup and did not report that sync was up to date. When a device
credential had been saved and list discovery failed, the account remained
visible and its private phone task stayed unbound. The isolated packages,
reverse port and disposable server were removed. This run used a synthetic identity.
