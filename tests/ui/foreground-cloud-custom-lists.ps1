param([switch]$Prepare)
# Prepopulate the new, isolated guest database before connecting the app. All
# publication, offline completion, restart and recovery go through the real app.
if ($env:WINTODO_ALLOW_LOCAL_UI -ne '1' -or
    (Get-ItemPropertyValue 'HKLM:\SOFTWARE\Microsoft\Virtual Machine\Guest\Parameters' VirtualMachineName -ErrorAction SilentlyContinue) -cne 'WintodoTest') {
    throw 'This custom-list test runs only inside WintodoTest.'
}
$suffix = ([guid]::ParseExact((Split-Path -Leaf $dir),'N')).ToString('N').Substring(0,8)
$sharedName = "Shared gate $suffix"
$privateName = "Private gate $suffix"
$sharedUid = '92138792-06d1-4a86-95e9-81b723a0b6b6'
$privateUid = '6d33dd3e-53a1-4158-a46b-3820502555b0'
$seedUid = '700014ca-464d-48fc-af6c-a6031f254fb6'
$peerUid = '70d756f4-8b52-4216-8c70-03ff7ad8de75'
if ($Prepare) {
    if ((Invoke-SuggestionsFixtureSql $db 'SELECT COUNT(*) FROM tasks') -ne '0') { throw 'Expected a new scratch database.' }
    Invoke-SuggestionsFixtureSql $db @"
BEGIN IMMEDIATE;
INSERT INTO lists(uid,display_name,sort_order,created_utc,modified_utc) VALUES
 ('$sharedUid','$sharedName',10,'2026-12-01T12:00:00.0000000Z','2026-12-01T12:00:00.0000000Z'),
 ('$privateUid','$privateName',20,'2026-12-01T12:00:00.0000000Z','2026-12-01T12:00:00.0000000Z');
INSERT INTO tasks(uid,list_id,summary,is_dirty,created_utc,modified_utc,sort_order)
SELECT '$seedUid',id,'Share this fixture task',1,created_utc,modified_utc,10 FROM lists WHERE uid='$sharedUid'
UNION ALL SELECT '02b0322d-9c62-4dcb-8109-749c2e9505b3',id,'Private fixture task',1,created_utc,modified_utc,10 FROM lists WHERE uid='$privateUid';
INSERT INTO change_log(entity_type,entity_uid,operation,changed_utc)
SELECT 0,uid,0,created_utc FROM tasks;
COMMIT;
"@
    return
}
Add-Type -AssemblyName UIAutomationClient,UIAutomationTypes
function Read-FixtureDav { Invoke-RestMethod -Uri "http://127.0.0.1:$port/fixture-state" }
function Wait-FixtureCheck([string]$Failure, [scriptblock]$Check, [int]$Seconds = 20) {
    $deadline = [DateTime]::UtcNow.AddSeconds($Seconds)
    do {
        if (& $Check) { return }
        Start-Sleep -Milliseconds 150
    } while ([DateTime]::UtcNow -lt $deadline)
    throw $Failure
}
function Get-EnabledGuestControl([string]$Id) {
    Wait-FixtureCheck "Missing enabled control $Id in the guest's Wintodo window." {
        $control = Find-Peer $Id
        $control -and $control.Current.IsEnabled
    } 60
    Find-Peer $Id
}
function Invoke-GuestControl([string]$Id) {
    $control = Get-EnabledGuestControl $Id
    $action = $null
    if ($control.TryGetCurrentPattern([System.Windows.Automation.InvokePattern]::Pattern, [ref]$action)) { $action.Invoke() }
    elseif ($control.TryGetCurrentPattern([System.Windows.Automation.TogglePattern]::Pattern,[ref]$action)) { $action.Toggle() }
    elseif ($control.TryGetCurrentPattern([System.Windows.Automation.SelectionItemPattern]::Pattern,[ref]$action)) { $action.Select() }
    else { throw "The guest control $Id has no action pattern." }
}
function Check-FixtureInventory([int]$ResourceCount) {
    $state = Read-FixtureDav
    if ($state.created -ne 1 -or @($state.resources).Count -ne $ResourceCount -or
        @($state.resources | Where-Object { !$_.path.StartsWith($sharedPath, [StringComparison]::Ordinal) -or
            $_.calendar -match '(?m)^SUMMARY:Private fixture task\r?$' }).Count) {
        throw 'The DAV inventory did not contain only the expected public resources in the selected calendar.'
    }
}
$script:window = [System.Windows.Automation.AutomationElement]::FromHandle((Get-Process -Id $appPid).MainWindowHandle)
# In a populated installation the sync settings may be below the fold. Check
# the actual connected session, then scroll to the exact list being published.
Wait-FixtureCheck 'The app did not establish a synthetic Cloud session with just the canonical calendar selected.' {
    $broker.DeviceRequests -eq 1 -and
        (Invoke-SuggestionsFixtureSql $db "SELECT COUNT(*) FROM lists WHERE remote_url LIKE '%/tasks/' AND account_id IS NOT NULL") -eq '1' -and
        (Find-Peer 'Todo.Settings.Sync.ListSummary').Current.Name -ceq '1 list is set to sync automatically.'
} 180
$scroll = (Get-EnabledGuestControl 'Todo.Settings.ScrollViewer').GetCurrentPattern([System.Windows.Automation.ScrollPattern]::Pattern)
$sharedToggle = "Todo.Settings.Sync.List.$sharedUid"
foreach ($position in @(0,15,30,45,60,75,90,100)) {
    if ($scroll.Current.VerticallyScrollable) { $scroll.SetScrollPercent(-1,$position) }
    Start-Sleep -Milliseconds 200
    $option = Find-Peer $sharedToggle
    if ($option -and !$option.Current.IsOffscreen) { break }
}
if (!$option -or $option.Current.IsOffscreen -or !$option.Current.IsEnabled -or $option.Current.Name -cne "Upload device list: $sharedName" -or
    $option.GetCurrentPattern([System.Windows.Automation.TogglePattern]::Pattern).Current.ToggleState -ne 'Off') {
    throw 'The selected private list did not expose its own visible, unchecked upload switch.'
}
$before = Read-FixtureDav
if ($before.created -ne 0 -or @($before.resources).Count) { throw 'The app uploaded data before an explicit selection.' }
Invoke-GuestControl $sharedToggle
Invoke-GuestControl 'Todo.Dialog.PublishList.Upload'
Wait-FixtureCheck 'The explicitly shared task was not uploaded.' {
    @((Read-FixtureDav).resources | Where-Object { $_.calendar -match '(?m)^SUMMARY:Share this fixture task\r?$' }).Count -eq 1
}
$seed = (Read-FixtureDav).resources[0]
if ($seed.path -notmatch '^(/cal/[a-fA-F0-9-]+/)([a-fA-F0-9-]+)\.ics$' -or $Matches[2] -cne $seedUid) { throw 'The selected custom task lost its own resource address.' }
$sharedPath = $Matches[1]
if ($seed.calendar -notmatch "(?m)^UID:$seedUid\r?$") { throw 'The original task UID did not travel to the peer.' }
Check-FixtureInventory 1
$names = [xml](Invoke-WebRequest -CustomMethod PROPFIND -Uri "http://127.0.0.1:$port/cal/" -Headers @{Depth='1'}).Content
$collectionNames = @($names.SelectNodes("//*[local-name()='displayname' and namespace-uri()='DAV:']") | ForEach-Object InnerText)
if ($collectionNames.Count -ne 2 -or $collectionNames -cnotcontains $sharedName -or $collectionNames -ccontains $privateName) {
    throw 'An independent client did not discover exactly the canonical and selected lists.'
}
$report.selectivePublication = 'PASS'
Write-Host 'The peer discovered only the shared list and its original task.'
Invoke-GuestControl "Todo.Nav.UserList.$sharedUid"
[void](Get-EnabledGuestControl "Todo.Row.$seedUid")
$broker.DavOffline = $true
Invoke-GuestControl "Todo.Row.CompleteToggle.$seedUid"
Wait-FixtureCheck 'The real UI did not save the offline completion.' {
    (Invoke-SuggestionsFixtureSql $db "SELECT status FROM tasks WHERE uid='$seedUid'") -eq '2'
}
Wait-FixtureCheck 'There was no observed disconnected DAV request.' { $broker.DroppedDavRequests -gt 0 }
Check-FixtureInventory 1
if ((Read-FixtureDav).resources[0].calendar -match '(?m)^STATUS:COMPLETED\r?$') { throw 'The outage did not isolate the app from the server.' }
# A second client creates a new task while the Windows-only connection is down.
$addition = @('BEGIN:VCALENDAR','VERSION:2.0','PRODID:-//Wintodo//Guest Peer//EN','BEGIN:VTODO',
    "UID:$peerUid",'DTSTAMP:20261201T120000Z','SUMMARY:Created on the peer','END:VTODO','END:VCALENDAR','') -join "`r`n"
Invoke-RestMethod -Uri ("http://127.0.0.1:$port"+$sharedPath+$peerUid+'.ics') -Method Put -Body $addition -ContentType 'text/calendar' | Out-Null
Stop-Process -Id $appPid -ErrorAction Stop
Wait-Process -Id $appPid -Timeout 10 -ErrorAction SilentlyContinue
$appPid = 0
$launch = winapp run $layout --detach --json -- --database-path $db --clock-file $clockFile | ConvertFrom-Json
if ($LASTEXITCODE -ne 0 -or !$launch.ProcessId) { throw 'Could not reopen the packaged app while disconnected.' }
$appPid = [int]$launch.ProcessId
Wait-FixtureCheck 'The restarted package did not open its main window.' { (Get-Process -Id $appPid).MainWindowHandle -ne 0 } 120
$script:window = [System.Windows.Automation.AutomationElement]::FromHandle((Get-Process -Id $appPid).MainWindowHandle)
Invoke-GuestControl "Todo.Nav.UserList.$sharedUid"
Wait-FixtureCheck 'The shared list did not open on the restarted app.' { (Find-Peer 'Todo.List.TitleButton').Current.Name -ceq $sharedName }
if ((Invoke-SuggestionsFixtureSql $db "SELECT status FROM tasks WHERE uid='$seedUid'") -ne '2' -or
    (Invoke-SuggestionsFixtureSql $db "SELECT COUNT(*) FROM tasks WHERE uid='$peerUid'") -ne '0') {
    throw 'The original completion did not survive restart, or the disconnected app read the peer task.'
}
$report.offlineRestart = 'PASS'
Write-Host 'The packaged app restarted while DAV was disconnected and retained its completion.'
$broker.DavOffline = $false
# Deliberately leave this list open. No Sync now or foreground reactivation.
Wait-FixtureCheck 'Automatic reconnect did not upload the offline completion under the original UID.' {
    @((Read-FixtureDav).resources | Where-Object { $_.path -ceq $seed.path -and
        $_.calendar -match "(?m)^UID:$seedUid\r?$" -and $_.calendar -match '(?m)^STATUS:COMPLETED\r?$' }).Count -eq 1
} 60
Wait-FixtureCheck 'The new peer task did not appear on screen in the open custom list.' {
    $row = Find-Peer "Todo.Row.$peerUid"
    $row -and !$row.Current.IsOffscreen -and $row.Current.Name -like '*Created on the peer*'
} 30
Check-FixtureInventory 2
$converged = Invoke-SuggestionsFixtureSql $db "SELECT COUNT(*) FROM tasks t JOIN lists l ON t.list_id=l.id WHERE l.uid='$sharedUid' AND t.is_deleted=0"
if ($converged -ne '2') { throw 'Expected exactly the original and peer tasks in the same local list.' }
$private = Invoke-SuggestionsFixtureSql $db "SELECT COUNT(*) FROM lists l JOIN tasks t ON t.list_id=l.id WHERE t.summary='Private fixture task' AND t.is_deleted=0 AND l.remote_url IS NULL AND l.account_id IS NULL"
if ($private -ne '1') { throw 'The unselected task did not remain in an unbound local list.' }
$report.automaticReconnect = 'PASS'
$report.privateControl = 'PASS'
$report.postReconnectResources = 2
