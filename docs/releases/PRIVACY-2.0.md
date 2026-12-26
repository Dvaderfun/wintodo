# Wintodo privacy policy

Publisher: Univera LLC. Contact: support@univera.app. This policy applies to Wintodo 2.0 for Windows.

You can use Wintodo completely locally without signing in. Your tasks and lists stay on your Windows device unless you turn on Built-In Wintodo Cloud Sync, connect your own CalDAV server, export, or share them. Wintodo has no built-in telemetry, advertising, or analytics SDKs.

## What stays on your device

Wintodo stores task titles, notes, dates, reminders, steps, list membership, completion history, settings and sync records in a local database. It also preserves extra calendar properties from imported iCalendar files. Attachments are copied to local app storage, with their filenames, paths relative to that storage, sizes and content types. Downloaded Microsoft attachments are staged locally before being saved. Where supported, Windows marks those downloads as coming from the Internet without storing the source URL or account identity in the marker.

If you connect a CalDAV account, Wintodo records its display name, username, server and calendar addresses. Passwords and app passwords are kept separately in Windows PasswordVault. If you import from Microsoft To Do, the app records the source account identifier, display name or email, last import time and item links so it can recognize a repeat import. Closing the import wizard does not remove imported items or this history.

The default database and attachments are in the app’s local storage. If you start Wintodo with a custom database location, attachments, import staging and credentials keep their usual locations. A local clock override can affect dates and reminders for that launch. Text or links sent to Wintodo through Windows Share use the default local database and the real clock.

## When information leaves your device

Built-In Wintodo Cloud Sync is optional. When you sign in through your browser, Microsoft provides an account identifier that Wintodo Cloud (`wintodo.univera.app`) uses to recognize your account. Wintodo saves a separate sync credential for each device in Windows PasswordVault.

Univera LLC stores your Cloud account, registered devices, trial and subscription records, and the tasks and lists you choose to sync in Microsoft Azure SQL in Sweden Central, Sweden. Data travels over HTTPS and is encrypted at rest. File attachments stay on your device. Wintodo Cloud does not transfer their contents.

You can start a seven-day Wintodo Cloud trial without payment details. The trial ends without an automatic charge. If you subscribe, Microsoft Store processes the payment and manages renewal. Wintodo Cloud uses purchase verification records and subscription status from Microsoft to determine your access. Univera LLC does not receive your payment card details.

CalDAV sync: When you connect your own CalDAV server and sync a list, the server you select receives your credentials and the task data in that list, including changes to tasks you imported. Wintodo also reads tasks and changes from that server. Use a trusted HTTPS server. Its access, retention and privacy rules apply.

Microsoft To Do import: Microsoft handles sign-in in your browser. Wintodo reads profile details, lists, tasks, steps, linked resources and the attachments chosen for import. It requests the Microsoft permissions Tasks.ReadWrite and User.Read because the list-changes endpoint requires the broader permission. The import sends read requests only; it does not change your tasks in Microsoft To Do. The access token stays in memory for the import session. Closing the wizard does not sign you out of your browser or revoke consent previously given to Microsoft.

Export, attachments and links: Wintodo writes exported tasks and retained calendar properties to the file location you choose. People you give the file to can read it. Opening an attachment or a link hands it to the application registered with Windows; that application or service has its own privacy practices.

## Notifications and diagnostics

Windows reminders and taskbar features can show task information on your device. Your Windows notification and lock-screen settings control who can see reminder text. Wintodo has no publisher-operated advertising, analytics or crash-upload service. Its diagnostic traces use operation names, error categories, HTTP status codes, counts and timings; they exclude task text, account names, credentials and URLs. Persistent diagnostic trace files are a Debug-build feature. Windows, connected providers and other applications can have their own diagnostics. Review any crash dump or log before sharing it for support.

## Your choices and deletion

You choose which accounts to connect, which lists to sync or import, and where to export. Disconnecting a sync account removes its local saved credential while keeping your tasks on this device; disconnecting does not by itself erase data held on an external CalDAV server or Wintodo Cloud.

To delete your Cloud account, open **Settings → Synchronization → Delete Cloud account** and confirm your Microsoft sign-in. You can also contact support@univera.app. Deletion immediately removes the account, device registrations, synced lists and tasks, subscription links and active sign-in sessions from the live Cloud database. Your local tasks and lists stay on your PC. If you previously had trial or paid access, Wintodo Cloud keeps a one-way hash of the account identity to prevent another free trial. Database backups are retained for seven days in Sweden Central.

**Deleting your Cloud account does not cancel your Microsoft Store subscription.** To stop renewal, visit [Microsoft account services](https://account.microsoft.com/services). When Cloud access expires, you can still use and export your local tasks.

Deleting a task, list or import marks records as deleted so undo and synchronization can work. It does not immediately erase every copy. Removing an attachment deletes its managed local copy when accessible; your original file, exports, migration backups and copies held by a provider may remain. Exported files and custom databases may be outside the app’s storage. Do not rely on uninstalling to erase all data or credentials. Back up anything you want to keep before resetting or removing the app.

For privacy, security or support questions, contact support@univera.app. A description of the issue is usually enough; share task or account contents only if needed and agreed.
