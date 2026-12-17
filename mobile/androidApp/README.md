# Android app

The Android app owns its Jetpack Compose screens, navigation, accessibility,
notification permissions, and scheduling when the app is in the background.
Protect account credentials using Android's platform facilities. Send task
edits and sync requests to the [shared Kotlin module](../shared/README.md).

The app uses Android 8.0 (API 26) or later. It compiles against SDK 37.1
and targets Android 17 (API 37). The Compose BOM selects Material 3 1.5.0
and its stable `MaterialExpressiveTheme`. Each list's palette covers its
background, task rows, heading, and buttons in light and dark mode. My Day
uses warm terracotta. Choose **List actions → List options → List color** on
a real list to change its palette. **Settings → List theme → Material You**
uses the wallpaper palette throughout on Android 12 and later, or Material's
default light/dark colors on older releases. Your saved list colors stay intact.

If SDK 37.1 is missing, select it in Android Studio's SDK Manager under
**Show Package Details**, or run `android sdk install 'platforms;android-37.1'`.

From `mobile/` on Windows, using the default Android Studio and SDK paths:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
if (-not (Test-Path -LiteralPath './local.properties')) {
    $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
}
.\gradlew.bat :shared:jvmTest :shared:testAndroidHostTest :androidApp:testDebugUnitTest :androidApp:lintDebug :androidApp:assembleDebug
```

On macOS or Linux, use `./gradlew` with the same tasks. The debug APK is at
`androidApp/build/outputs/apk/debug/androidApp-debug.apk`, with application
ID `com.univera.wintodo.local` without a Cloud registration. For device UI
checks, use the physical Pixel 10 Pro over wireless ADB as described in
[the agent instructions](../../AGENTS.md#choose-the-client-first).
The [list chooser](../docs/android-home-and-my-day.png) opens with My Day,
Important, Planned, All, Completed and Tasks, followed by your personal lists
and groups. Search is in the top right. The bottom bar keeps **New list** at
the start and the **New group** folder-plus at the far end as you scroll. Create a group, then
tap the **+** next to its name to add a list to it. Tap anywhere on the Wintodo
header to expand the [workspace menu](../docs/android-workspace-menu.png).
The chevron sits beside the title. The menu opens **Add account** (or
**Accounts & sync** once connected), **Calendar files**, and [**Settings**](../docs/android-settings.png). Tap the header
again or use Back to collapse the menu without losing your place in the list.
For the previous layout, choose **Settings → Home screen → Classic**.

[Search](../docs/android-search.png) opens ready to type. It looks in task
titles, notes and steps; a matching step opens its parent task. Clear the
field to start over without leaving Search.

[Calendar files](../docs/android-calendar-files.png) imports an `.ics` file as
a new list or saves a copy of an existing list. If there is only one list,
Export goes straight to Android's file picker. Expand **About calendar files**
to see which fields can be exchanged. Under **Settings → Licenses**, you can
read the [software and asset notices](../third-party-licenses.md) offline.

Open **My Day** and tap **Suggestions** at the bottom beside **+** to pick tasks
from your other lists. Task rows have filled surfaces with a small gap between
them and rounded group ends. Faint rules appear only in unused space on My Day and personal
lists. Tap a title for details or hold it to select; the circle and star act
independently. Swipe **right** on an unfinished task to add it to My Day without
moving it out of its list. If the task is already in My Day, the swipe tells
you that. Swipe **left** to delete the task immediately; **Undo** in the snackbar
restores it and its steps. Both actions are also
available from TalkBack on the row.

With Android touch feedback enabled, slowly swipe a task and the row feels
more resistant as you drag farther: soft pulses get stronger and closer
together. Slide back toward the center and they soften; hold still and they
stop. A distinct tick marks the action threshold. Lift your finger and a
separate confirmation tells you the task was added to My Day or deleted. A
short, fast My Day flick gives just the confirmation. An abandoned swipe or
an already-added task never confirms. Phones without a suitable actuator
use Android's soft tick where available, or just the ready and saved cues.
Saving a new task or step gives a confirmation; checking or reopening it, starring
it, or changing its My Day membership uses Android's on/off feedback. **Move up**
and **Move down** give one tick per move. Sync and opening a list stay quiet.

In [task details](../docs/android-task-detail.png), the owning list appears in
the toolbar. Complete or star the task beside its title, or choose **Add step**
underneath. My Day and the due date apply immediately. Tap the title or note
to edit in place; the checkmark or Back saves that field, and × cancels it.
**More** contains move, manual reordering and delete. When entering a new step,
Back closes the entry; tap **Add step** again to return to its draft.
Below the note, [**Created**](../docs/android-task-history.png) shows the date
and time in your device's time zone.
Later edits and completion have their own timestamps. Calendar imports keep
the original creation time if supplied; otherwise they show when you imported the task.

**Remind me** offers one hour from now, tomorrow morning or a date and time you
pick. A task can remind you without a due date. Allow notifications when
prompted; tapping a reminder opens the task. Android may delay reminders to
save battery. **Repeat** offers daily, weekdays, weekly, monthly, yearly and
custom intervals, including specific weekdays. If you set a repeat on an
undated task, its first occurrence is due today. Checking it off advances the
same task and its reminder by one occurrence. Use the × beside either row to
remove that setting.

Tap **+** for the [quick task editor](../docs/android-task-capture.png). Its upper
corners are rounded and its lower edge meets the keyboard. Type a title, then
use **Done** or the up arrow to save and type the next one. A task goes into
the list you opened; from a smart view it goes into **Tasks**, with the usual
My Day, Important or Planned defaults. Use **More → Move** in details to change
lists later.

For a local smoke test, add a date and note, close and reopen the editor
to check the draft, then save two tasks without dismissing the keyboard.
Check that optional choices from the first task do not carry to the second.
Add a step, search by its name, move the parent, delete it and undo. In Settings,
import the Tasks.org fixture, export the list and check the UIDs and vendor field. Check Important, Planned
and My Day. Turn off **Show completed tasks in lists** in Settings, finish
the task, force-stop and reopen. Completed still contains it; reopening it
restores the task to its list with its star, date and note.

For navigation and motion, scroll a populated list, open a task, then cancel
and complete a predictive Back gesture. The list should return at the same
position. Check both swipe edges, RTL layout and disabled system animations.
Keep a draft, close the editor, select and deselect a task, then reopen the
editor. The draft should still be there and opening the keyboard should move
the editor without shifting the rows behind it.

Use the [Pixel test procedure](../tools/pixel-sync/README.md) to install the
isolated instrumentation package and target the paired phone's ADB serial. The
[swipe test](src/androidTest/kotlin/com/univera/wintodo/TaskRowSwipeTest.kt)
drives the actual organizer with a temporary database and checks that Undo
restores the original task, its My Day membership and its checklist. The
[motion tests](src/androidTest/kotlin/com/univera/wintodo/TaskSwipeMotionTest.kt)
check intermediate positions after release;
[capture](src/androidTest/kotlin/com/univera/wintodo/QuickCaptureTest.kt) checks
the keyboard edge and successive saves, and
[group creation](src/androidTest/kotlin/com/univera/wintodo/HomeGroupTest.kt)
exercises both home layouts.

For an on-device reminder check, set a reminder a few minutes ahead without a
due date, allow notifications and leave the app. Tap the notification and check
that it opens the right task. Set a weekly repeat, check the task off and verify
its next due date and reminder. Clear the reminder and confirm it no longer
fires. Repeat after reboot and with battery saver on to check device timing.

The [command icons](../tools/update-material-symbols.py) are Google's
[Material Symbols Rounded](https://fonts.google.com/icons). Both apps bundle
the [Apache 2.0 licence](../licenses/MaterialSymbols-LICENSE.txt).
The launcher uses Wintodo's [Glide artwork](../../docs/plans/assets/store-icon-glide.svg).
The [themed icon](../docs/android-launcher-icon.png) has a separate monochrome
layer with a transparent fold so the shape stays legible in the launcher’s colors.

Choose **Add account → Custom CalDAV server** to use a provider's HTTPS URL
and app password, then select one or
more task calendars. You can also select phone lists to upload into new server
calendars. **Review upload** lists their names and task counts and shows the
destination account. Only **Upload and sync** starts the upload; **Back to
lists** lets you change or cancel it. To keep existing phone tasks private on
an empty account, create a separate synced Tasks list instead. Creating
a calendar requires an account or server URL and write permission. A phone list
is attached only after the server confirms the new calendar; retrying after a
lost reply checks the original calendar before sharing any tasks. The Android Keystore protects the credential file and it
is excluded from backups. On Android 17+, grant [local-network access](https://developer.android.com/privacy-and-security/local-network-permission) for a
server on your LAN if prompted; its HTTPS certificate must still be trusted.
Android schedules a periodic job with a network requirement while an account
has connected lists; battery restrictions can delay it. **Sync now** works
without waiting. In [**Settings → Accounts & sync**](../docs/android-connected-sync.png), you can see which lists
are connected, when Wintodo last checked them during this session, and any
conflicting edits. An account without lists offers **Choose task lists**.

### Reconnecting a calendar

Disconnecting leaves the calendar's tasks on the phone. If you also delete
that local list, reselecting the same account and calendar recovers its tracked
tasks; it doesn't delete the calendar on your server. A task you individually
deleted offline remains a pending deletion. Deleting the entire detached list
doesn't publish tasks you created only on the phone and discarded with it.
If an upload lost its reply, reconnect checks the original server resource.
An accepted, unchanged task can reappear without a second upload; different
content is left untouched. An interrupted read can reconnect once. A write
with a lost reply is reconciled using the task's saved upload state.

After restoring Android app data on a new phone, your tasks are available
offline. Account passwords do not transfer. Add the same account again and
select its calendars to resume syncing pending edits.

In earlier preview builds, deleting a disconnected list erased the local
record of which account owned its tasks. If you already did this and the app
reports skipped items after reconnecting, the server copy is still available
in another CalDAV client or from a fresh Wintodo profile. Check it there; keep
the existing phone data if it contains local work. If the old list's **Undo**
is still available, it can recover the local copy for comparison. There is
no automatic in-place merge for those missing records; importing an export
into the same phone does not resolve duplicate UIDs.

The [Radicale and Nextcloud handoff checks](../tools/caldav-gate/README.md) use the Android
transport, real mobile and Windows databases, and the Windows sync service.
On a designated test phone, also capture offline, restart and reconnect with
the app closed. Check actual background delivery and notification timing;
a host integration run does not establish either.
The [physical Pixel gate](../tools/pixel-sync/README.md) uses a separately
installed test identity, the app's account UI and a disposable HTTPS provider.

The list chooser adds server calendars; it cannot stop one previously connected
calendar independently. **Disconnect** currently stops the whole account and
retains the phone copies. Discovery filters task-capable calendars but does
not label read-only ones. You can read those tasks; edits may later encounter
a server permissions error. Check the provider's write permission before
using a list for two-way edits.

### Wintodo Cloud Sync

While Wintodo is visible, it checks the Cloud account for changes about every
five seconds. A changed, connected list refreshes the open screen, including
My Day. A list newly published from another device also appears; previously
declined or disconnected lists stay as they were. When upgrading an older
installation, use **Add lists to sync** to add any calendars that already
existed but weren't connected. An unchanged list doesn't download tasks.
Edits on this phone are queued immediately and sent after a short delay; if the phone is offline the
edits stay on it. When Wintodo is in the background Android schedules sync.

**Add account** offers **Wintodo Cloud Sync** and **Custom CalDAV server**.
From the repository root, build the Android DEV APK with
`.\scripts\Build-AndroidDevPreview.ps1`. This uses the production Cloud
registration on the existing `com.univera.wintodo.debug` app identity.
The builder requires verified production registration and records the APK hash and
configured target in `artifacts/cloud-dev/android/`. It does not install or
launch the APK.

The Cloud option stays visible without a registration and explains that
sign-in is unavailable; its browser callback is disabled. Unconfigured local
builds use `com.univera.wintodo.local`. Ordinary Release never bundles a
DEV registration and disables the callback. For a disposable fixture, use the
[isolated sync gate](../tools/pixel-sync/README.md) with
`wintodoDeviceSyncGate=true` and all four public Gradle properties:
`wintodoCloudIssuer` (the Wintodo account service's HTTPS origin without a trailing slash),
`wintodoCloudClientId` (the Android public client ID configured on that server),
`wintodoCloudScope` (the literal `CloudSync.Access`) and
`wintodoCloudOrigin` (the same HTTPS origin serving `/v1/account` and `/dav/`).
The service must permit the exact DEV redirect
`com.univera.wintodo.debug://oauth/cloud`. The isolated test uses
`com.univera.wintodo.syncgate://oauth/cloud`. A future shipping Cloud release
will need its own public registration and callback. Android fetches
`/.well-known/oauth-authorization-server` and checks the issuer, endpoints
and public client code flow with S256 PKCE. It never receives an upstream
provider token or secret. Legacy brokers with a distinct issuer or a
resource-qualified scope use their configured OpenID discovery path.

**Wintodo Cloud Sync → Continue in browser** opens the publisher’s sign-in page.
The production account service provides the sign-in methods shown in the browser. Apple sign-in is [deferred until iOS is ready](../../docs/guides/wintodo-identity-providers.md#when-ios-is-ready-apple-sign-in).
Sign in with the same provider and account you used on your other device.
If the browser reports that the request expired, return to Wintodo, choose
**Cancel sign-in** if it is still waiting, then **Continue in browser** to
start again. Checking access does not start a trial; **Not now** returns to
sync settings. **Start 7-day free trial** is explicit and does not charge
a store account. A paid account skips this step. Only the revocable device
password is retained, in the Android Keystore-protected vault; sign in again
to check access or remove this phone. Leaving the Cloud setup page clears its
in-memory session; your browser may still remember you. Managing an existing account requires the
same account to sign in. The check only reads account status: choosing a different
login neither registers it nor shows its trial or devices.
Before saving a device password or listing
calendars, Android checks that the hosted service reports the signed-in account
as both the principal and calendar home. It stops if either belongs to a different
account. Existing private lists require explicit
upload consent; the confirmation names the account and server. On a brand-new organizer, the built-in Tasks list connects to
the managed account's canonical Tasks calendar, so future quick captures sync
without creating a second Tasks list. An edited, populated or previously linked
organizer always gets the list review. An expired account keeps local tasks and pending edits.

If this phone previously published its built-in Tasks under a separate address,
opening the connected Cloud account now groups those tasks into the pinned Tasks
view. New captures go to the Cloud built-in calendar. Existing tasks still sync
to their original calendar. A new phone cannot tell which custom calendar used
to be pinned on another device: expand the connected lists, open the menu for
that exact list and choose **Show in Tasks**. Use **Show separately**
to undo this on this phone. A shared name alone never groups lists.

If **Your Cloud access is active** appears but the lists do not open, your
account check succeeded. Use **Choose task lists** to retry opening the list
picker. To download a Windows list, select its **On the server** row and leave
the **Only on this phone** row unselected, even if the names match. Use
**Check account access** if the app says the browser session expired, or
**Reconnect this phone** if it says the device credential was rejected. You do
not need to disconnect the account, clear app data or start another trial.

If the app is updated to target another Cloud service, the old managed
connection pauses. Android keeps its lists, pending edits and device credential
for the original service. Sign in to the new service as a separate account;
nothing uploads from the old connection. Reinstalling a build for the original
service can resume it if its access and device credential are still valid.

Cloud unit tests exercise PKCE, trial
and paid access, credential reuse, expiry and revocation against a disposable
HTTPS issuer/API. The isolated Pixel gate checks both chooser paths and the
browser intent. With a configured test build it also checks Android returning
to the registered activity; without registration it checks that the callback
cannot resolve. Its Settings, chooser and connected-account screenshots use
the fixture’s synthetic data. Production social
registrations, a real provider browser sign-in, Google Play monthly/annual
purchases and restore, and a real Cloud second-device handoff are separate gates.
