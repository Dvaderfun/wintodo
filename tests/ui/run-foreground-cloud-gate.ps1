param([switch]$CustomListRecovery)
# Exercise the real packaged app, PasswordVault and sync timers against synthetic loopback peers.
if ($env:WINTODO_ALLOW_LOCAL_UI -ne '1' -or
    (Get-ItemPropertyValue 'HKLM:\SOFTWARE\Microsoft\Virtual Machine\Guest\Parameters' VirtualMachineName -ErrorAction SilentlyContinue) -cne 'WintodoTest') {
    throw 'The foreground Cloud gate runs only in WintodoTest.'
}
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'SuggestionsFixtureSql.ps1')
$root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$layout = Join-Path $root 'artifacts\cloud-signin-ui-pilot'
if ((Get-FileHash (Join-Path $layout 'Assets\WintodoCloud.json')).Hash -cne
    (Get-FileHash (Join-Path $PSScriptRoot '..\fixtures\cloud\windows-broker-dispatch.json')).Hash) { throw 'Expected a synthetic loopback registration.' }
$dir = Join-Path $PSScriptRoot ('artifacts\foreground-cloud\' + [guid]::NewGuid().ToString('N'))
$null = New-Item -ItemType Directory -Path $dir
$ready = Join-Path $dir 'dav-ready'
$db = Join-Path $dir 'fixture.db'
$clockFile = Join-Path $dir 'clock'
$day = (Get-Date).Date.AddHours(12)
$day.ToUniversalTime().ToString('O') | Set-Content -LiteralPath $clockFile
$date = $day.ToString('yyyy-MM-dd', [Globalization.CultureInfo]::InvariantCulture)
$trace = Join-Path $dir 'app.trace'
$thumb = (Get-Content -LiteralPath 'C:\wintodo\cloud-broker-cert.txt' -Raw).Trim()
if ($thumb -notmatch '\A[0-9a-fA-F]{40}\z') { throw 'Missing the prepared guest certificate.' }
$cert = Get-Item -LiteralPath "Cert:\CurrentUser\My\$thumb"
Add-Type -Path (Join-Path $PSScriptRoot 'CloudSignInFixture.cs')
$broker = [CloudSignInFixture]::new($cert)
$socket = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, 0)
$socket.Start()
$port = $socket.LocalEndpoint.Port
$socket.Stop()
$broker.DavFixturePort = $port
$broker.HoldRedirect = $false
$dav = $null
$appPid = 0
$report = [ordered]@{ status = 'FAIL' }
function Ui([string[]]$Arguments) {
    & winapp ui @Arguments -a $script:appPid | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "winapp ui failed: $($Arguments -join ' ')" }
}
function Find-Peer([string]$Id) {
    $condition = [System.Windows.Automation.PropertyCondition]::new([System.Windows.Automation.AutomationElement]::AutomationIdProperty,$Id)
    $script:window.FindFirst([System.Windows.Automation.TreeScope]::Descendants,$condition)
}
function Select-TasksView([string]$ListUid, [string]$Label) {
    Ui @('invoke','Todo.Nav.Settings')
    Ui @('wait-for','Todo.Settings.ScrollViewer','-t','10000')
    $scroll = (Find-Peer 'Todo.Settings.ScrollViewer').GetCurrentPattern([System.Windows.Automation.ScrollPattern]::Pattern)
    $id = "Todo.Settings.Sync.TasksView.$ListUid"
    foreach ($position in @(0,15,30,45,60,75,90,100)) {
        if ($scroll.Current.VerticallyScrollable) { $scroll.SetScrollPercent(-1,$position) }
        Start-Sleep -Milliseconds 200
        $action = Find-Peer $id
        if ($null -ne $action -and !$action.Current.IsOffscreen -and $action.Current.IsEnabled -and $action.Current.Name -ceq $Label) {
            if ($Label -ceq 'Show as a separate list on this PC') {
                $picture = Join-Path $dir 'connected-tasks-settings.png'
                & winapp ui screenshot -w (Get-Process -Id $appPid).MainWindowHandle -o $picture | Out-Null
                if ($LASTEXITCODE -ne 0 -or !(Test-Path $picture)) { throw 'The synthetic connected Settings screenshot was not saved.' }
            }
            Ui @('invoke',$id)
            return
        }
    }
    throw "Expected a visible action '$Label' on the selected collection."
}
function Publish-CustomTasks([string]$Slug, [string]$Uid) {
    $address = "http://127.0.0.1:$port/cal/$Slug/"
    $body = '<c:mkcalendar xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:d="DAV:"><d:set><d:prop><d:displayname>Tasks</d:displayname></d:prop></d:set></c:mkcalendar>'
    Invoke-RestMethod -Uri $address -CustomMethod MKCALENDAR -Body $body -ContentType 'application/xml' | Out-Null
    $ical = @('BEGIN:VCALENDAR','VERSION:2.0','PRODID:-//Wintodo//Guest Peer//EN','BEGIN:VTODO',
        "UID:$Uid",'DTSTAMP:20261201T120000Z',"SUMMARY:$Uid",'END:VTODO','END:VCALENDAR','') -join [Environment]::NewLine
    Invoke-RestMethod -Uri ($address + "$Uid.ics") -Method Put -Body $ical -ContentType 'text/calendar' | Out-Null
}
try {
    $dav = Start-Process pwsh -WindowStyle Hidden -PassThru -ArgumentList @('-NoProfile','-File',
        (Join-Path $PSScriptRoot 'm13-caldav-server.ps1'),'-Port',"$port",'-ReadyFile',$ready) -RedirectStandardError (Join-Path $dir 'dav.err')
    $limit = [DateTime]::UtcNow.AddSeconds(30)
    while (!(Test-Path $ready)) {
        if ($dav.HasExited -or [DateTime]::UtcNow -gt $limit) { throw 'The guest DAV peer failed to start.' }
        Start-Sleep -Milliseconds 100
    }
    $broker.Start()
    $launch = winapp run $layout --detach --json -- --database-path $db --clock-file $clockFile --trace-file $trace | ConvertFrom-Json
    if ($LASTEXITCODE -ne 0 -or !$launch.ProcessId) { throw 'The guest package failed to launch.' }
    $appPid = $launch.ProcessId
    $interactiveDeadline = [DateTime]::UtcNow.AddMinutes(3)
    while (!(Test-Path $trace) -or !(Select-String -LiteralPath $trace -Pattern '^WINTODO_PERF_INTERACTIVE_MS=' -Quiet)) {
        if (!(Get-Process -Id $appPid -ErrorAction SilentlyContinue) -or [DateTime]::UtcNow -gt $interactiveDeadline) {
            throw 'The cold guest package did not reach its interactive frame.'
        }
        Start-Sleep -Milliseconds 200
    }
    Ui @('wait-for','Todo.Nav.Settings','-t','60000')
    if ($CustomListRecovery) {
        . (Join-Path $PSScriptRoot 'foreground-cloud-custom-lists.ps1') -Prepare
    }
    Ui @('invoke','Todo.Nav.Settings')
    Ui @('wait-for','Todo.Settings.Cloud.Connect','-p','IsEnabled','--value','True','-t','10000')
    Ui @('invoke','Todo.Settings.Cloud.Connect')
    if ($CustomListRecovery) {
        . (Join-Path $PSScriptRoot 'foreground-cloud-custom-lists.ps1')
        $report.status = 'PASS'
        Write-Host 'The packaged app published only the selected list. Its offline completion and the new peer task converged after restart.'
        return
    }
    Ui @('wait-for','Todo.Settings.Sync.Now','-p','IsEnabled','--value','True','-t','75000')
    Ui @('wait-for','Todo.Settings.Sync.ListSummary','-p','Name','--value','1 list is set to sync automatically.')
    if ($broker.DeviceRequests -ne 1) { throw 'The synthetic connected device was not issued.' }
    Ui @('invoke','Todo.Nav.MyDay')
    Ui @('wait-for','Todo.List.AddTaskBox','-p','IsOffscreen','--value','False','-t','10000')
    Ui @('focus','Todo.List.AddTaskBox')
    Ui @('set-value','Todo.List.AddTaskBox','My unfinished draft')
    Add-Type -AssemblyName UIAutomationClient,UIAutomationTypes
    $script:window = [System.Windows.Automation.AutomationElement]::FromHandle((Get-Process -Id $appPid).MainWindowHandle)
    $ical = @('BEGIN:VCALENDAR','VERSION:2.0','PRODID:-//Wintodo//Guest Peer//EN','BEGIN:VTODO',
        'UID:foreground-peer-task','DTSTAMP:20261201T120000Z','SUMMARY:Phone to open My Day',
        "X-WINTODO-MYDAY:$date",'END:VTODO','END:VCALENDAR','') -join [Environment]::NewLine
    $watch = [Diagnostics.Stopwatch]::StartNew()
    Invoke-RestMethod -Uri "http://127.0.0.1:$port/cal/tasks/foreground-peer-task.ics" -Method Put -Body $ical -ContentType 'text/calendar' | Out-Null
    do {
        $row = Find-Peer 'Todo.Row.foreground-peer-task'
        if ($watch.Elapsed.TotalSeconds -gt 12) { throw 'The peer task did not appear in the open My Day screen within 12 seconds.' }
        if ($null -ne $row -and !$row.Current.IsOffscreen) { break }
        Start-Sleep -Milliseconds 100
    } while ($true)
    $report.peerToVisibleMs = $watch.ElapsedMilliseconds
    Ui @('wait-for','Todo.List.AddTaskBox','--value','My unfinished draft','-t','3000')
    Ui @('set-value','Todo.List.AddTaskBox','Windows to phone')
    $add = (Find-Peer 'Todo.Composer.AddButton').GetCurrentPattern([System.Windows.Automation.InvokePattern]::Pattern)
    $watch.Restart()
    $add.Invoke()
    do {
        $state = Invoke-RestMethod -Uri "http://127.0.0.1:$port/fixture-state"
        $sent = @($state.resources | Where-Object { $_.calendar -match '(?m)^SUMMARY:Windows to phone\r?$' -and
                    $_.calendar -match "(?m)^X-WINTODO-MYDAY:$date\r?$" })
        if ($sent.Count -eq 1) { break }
        if ($watch.Elapsed.TotalSeconds -gt 12) { throw 'The local My Day task did not reach the peer with its date.' }
        Start-Sleep -Milliseconds 100
    } while ($true)
    $report.visibleToPeerMs = $watch.ElapsedMilliseconds
    Publish-CustomTasks '11111111-1111-4111-8111-111111111111' 'chosen-custom-task'
    Publish-CustomTasks '22222222-2222-4222-8222-222222222222' 'unrelated-custom-task'
    $until = [DateTime]::UtcNow.AddSeconds(15)
    do {
        $chosen = Invoke-SuggestionsFixtureSql $db "SELECT l.uid FROM lists l JOIN tasks t ON t.list_id=l.id WHERE t.uid='chosen-custom-task'"
        $unrelated = Invoke-SuggestionsFixtureSql $db "SELECT l.uid FROM lists l JOIN tasks t ON t.list_id=l.id WHERE t.uid='unrelated-custom-task'"
        if ($chosen -and $unrelated -and $chosen -cne $unrelated) { break }
        if ([DateTime]::UtcNow -gt $until) { throw 'The newly published calendars did not arrive automatically as two distinct lists.' }
        Start-Sleep -Milliseconds 150
    } while ($true)
    Select-TasksView $chosen 'Show in built-in Tasks on this PC'
    Ui @('wait-for',"Todo.Settings.Sync.TasksView.$chosen",'-p','Name','--value','Show as a separate list on this PC','-t','5000')
    Ui @('invoke','Todo.Nav.DefaultList')
    Ui @('wait-for','Todo.Row.foreground-peer-task','-t','5000')
    Ui @('wait-for','Todo.Row.chosen-custom-task','-t','5000')
    Ui @('wait-for','Todo.Row.unrelated-custom-task','--gone','-t','3000')
    Select-TasksView $chosen 'Show as a separate list on this PC'
    Ui @('wait-for',"Todo.Settings.Sync.TasksView.$chosen",'-p','Name','--value','Show in built-in Tasks on this PC','-t','5000')
    Ui @('invoke','Todo.Nav.DefaultList')
    Ui @('wait-for','Todo.Row.foreground-peer-task','-t','5000')
    Ui @('wait-for','Todo.Row.chosen-custom-task','--gone','-t','3000')
    Ui @('invoke',"Todo.Nav.UserList.$chosen")
    Ui @('wait-for','Todo.Row.chosen-custom-task','-t','5000')
    Ui @('wait-for','Todo.Row.unrelated-custom-task','--gone','-t','3000')
    $report.customTasksChoice = 'PASS'
    $report.status = 'PASS'
    Write-Host "Open My Day received the peer with its draft intact; local task reached DAV. UI waits: $($report.peerToVisibleMs) / $($report.visibleToPeerMs) ms."
} catch {
    $report.error = $_.Exception.Message
    $report.broker = $broker.LastFailure
    $report.deviceRequests = $broker.DeviceRequests
    $report.statusReads = $broker.StatusReads
    if ($appPid) {
        & winapp ui screenshot -a $appPid -o (Join-Path $dir 'failure.png') | Out-Null
        & winapp ui inspect -a $appPid --depth 15 --json | Set-Content -LiteralPath (Join-Path $dir 'failure-tree.json')
    }
    throw
} finally {
    $report | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $dir 'result.json')
    if ($appPid) { Stop-Process -Id $appPid -ErrorAction SilentlyContinue }
    $broker.Dispose()
    $cert.Dispose()
    if ($dav -and !$dav.HasExited) { Stop-Process -Id $dav.Id -ErrorAction SilentlyContinue }
}
