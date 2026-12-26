param(
    [Parameter(Mandatory)]
    [int]$AppPid,
    [Parameter(Mandatory)]
    [int]$ServerPort,
    [Parameter(Mandatory)]
    [string]$AppDirectory,
    [Parameter(Mandatory)]
    [string]$DatabasePath,
    [Parameter(Mandatory)]
    [string]$ClockFile,
    [Parameter(Mandatory)]
    [string]$ArtifactDirectory,
    [switch]$VerifyTimers,
    [switch]$ExpectUnavailableCloud
)
# Local desktop input requires explicit owner permission for this session.
if ($env:WINTODO_ALLOW_LOCAL_UI -ne '1') {
    throw 'Local UI automation is disabled on this main machine. Use an isolated VM/Sandbox, or obtain owner permission for this session before setting WINTODO_ALLOW_LOCAL_UI=1. See docs/guides/testing.md.'
}


$ErrorActionPreference = "Continue"
$PSNativeCommandUseErrorActionPreference = $true
$pass = 0
$fail = 0
$results = @()
$mainHwnd = $null
$initialAppPid = $AppPid
$firstTrace = Join-Path $ArtifactDirectory 'first.trace'
$restartTrace = Join-Path $ArtifactDirectory 'restart.trace'
$accountName = 'long-account-for-responsive-settings-' + ('w' * 38) + '@example.test'

# The Debug gate observes the live dispatcher timers; AOT has no file listener.
function Assert-TimerTrace([string]$TraceFile, [string]$Marker, [int]$Count = 1) {
    if (-not $VerifyTimers) { return }
    $deadline = [DateTime]::UtcNow.AddSeconds(5)
    do {
        if (Test-Path -LiteralPath $TraceFile) {
            $matchesFound = @(Select-String -LiteralPath $TraceFile -SimpleMatch "WINTODO_SHELL_TIMERS=$Marker").Count
            if ($matchesFound -eq $Count) { return }
            if ($matchesFound -gt $Count) { break }
        }
        Start-Sleep -Milliseconds 100
    } while ([DateTime]::UtcNow -lt $deadline)
    throw "Expected $Count '$Marker' timer trace(s), found $matchesFound."
}

for ($attempt = 0; $attempt -lt 30 -and -not $mainHwnd; $attempt++) {
    Start-Sleep -Milliseconds 250
    $mainHwnd = (winapp ui list-windows -a $AppPid --json 2>$null |
        ConvertFrom-Json |
        Where-Object { $_.title -eq "Wintodo" } |
        Select-Object -First 1).hwnd
}
if (-not $mainHwnd) {
    throw "The Wintodo main window was not found."
}

$handle = [IntPtr]::new([long]$mainHwnd)
. (Join-Path $PSScriptRoot 'sync-sign-in-options.ps1')

function Get-LayoutPeer([string]$Id) {
    $condition = [System.Windows.Automation.PropertyCondition]::new([System.Windows.Automation.AutomationElement]::AutomationIdProperty, $Id)
    $peer = $windowPeer.FindFirst([System.Windows.Automation.TreeScope]::Descendants, $condition)
    if (!$peer) { throw "Missing layout peer '$Id' in window $mainHwnd." }
    $peer
}
function Get-LayoutBounds($Peer) {
    $current = $Peer.Current
    $rect = $current.BoundingRectangle
    [pscustomobject]@{ automationId = $current.AutomationId; isOffscreen = $current.IsOffscreen
        x = $rect.X; y = $rect.Y; width = $rect.Width; height = $rect.Height }
}

function Test-UI {
    param([string]$Name, [scriptblock]$Script)

    try {
        $ErrorActionPreference = "Stop"
        $output = & $Script 2>&1
        if ($LASTEXITCODE -eq 0) {
            $script:pass++
            $script:results += @{ name = $Name; status = "PASS" }
        } else {
            throw "$output"
        }
    } catch {
        $script:fail++
        $script:results += @{ name = $Name; status = "FAIL"; detail = "$($_.Exception.Message) [$(([string]$_.InvocationInfo.Line).Trim())]" }
    } finally {
        $global:LASTEXITCODE = 0
    }
}

function Take-Screenshot {
    param([string]$Name)

    winapp ui screenshot -a $AppPid -o (Join-Path $ArtifactDirectory $Name) 2>$null |
        Out-Null
}

function Set-FixtureTask([string]$Uid, [string]$Title = $Uid, [switch]$Completed, [switch]$Revised) {
    $status = if ($Completed) { 'COMPLETED' } else { 'NEEDS-ACTION' }
    $sequence = if ($Completed -or $Revised) { 2 } else { 1 }
    $calendar = @('BEGIN:VCALENDAR', 'VERSION:2.0', 'PRODID:-//Wintodo//M13 Fixture//EN',
        'BEGIN:VTODO', "UID:$Uid", 'DTSTAMP:20261120T120000Z', "SUMMARY:$Title", "SEQUENCE:$sequence",
        'X-M13-UNMODELED:preserve-me',
        "STATUS:$status", 'END:VTODO', 'END:VCALENDAR', '') -join "`r`n"
    Invoke-RestMethod -Method Put -Uri "http://127.0.0.1:$ServerPort/cal/tasks/$Uid.ics" `
        -Headers @{ 'X-Wintodo-Fixture-Peer' = '1' } -ContentType 'text/calendar; charset=utf-8' -Body $calendar | Out-Null
}

function Get-SyncToggle([string]$Name, [string]$ExpectedId) {
    $groupId = 'Todo.Settings.Sync.Lists'
    Add-Type -AssemblyName UIAutomationClient,UIAutomationTypes
    $windowPeer = [System.Windows.Automation.AutomationElement]::FromHandle($handle)
    $viewer = Get-LayoutPeer 'Todo.Settings.ScrollViewer'
    $scroll = $viewer.GetCurrentPattern([System.Windows.Automation.ScrollPattern]::Pattern)
    $condition = [System.Windows.Automation.PropertyCondition]::new([System.Windows.Automation.AutomationElement]::NameProperty, $Name)
    # SettingsExpander realizes its rows as the user scrolls. A connected account
    # can be ready while some list rows are still outside the viewport.
    $none = [System.Windows.Automation.ScrollPattern]::NoScroll
    $seen = [Collections.Generic.HashSet[string]]::new()
    foreach ($percent in @($scroll.Current.VerticalScrollPercent) + @(0, 10, 20, 30, 40, 50, 60, 70, 80, 90, 100)) {
        if ($scroll.Current.VerticallyScrollable) { $scroll.SetScrollPercent($none, $percent) }
        $until = [DateTime]::UtcNow.AddSeconds(2)
        while ($scroll.Current.VerticallyScrollable -and [Math]::Abs($scroll.Current.VerticalScrollPercent - $percent) -gt 1 -and [DateTime]::UtcNow -lt $until) { Start-Sleep -Milliseconds 50 }
        $group = Get-LayoutPeer $GroupId
        $matches = @($group.FindAll([System.Windows.Automation.TreeScope]::Descendants, $condition) |
            Where-Object { !$_.Current.IsOffscreen -and $_.Current.AutomationId -like 'Todo.Settings.Sync.List.*' -and (!$ExpectedId -or $_.Current.AutomationId -eq $ExpectedId) })
        if ($matches.Count -eq 1) { return $matches[0].Current.AutomationId }
        if ($matches.Count -gt 1) { throw "Multiple visible '$Name' toggles under '$GroupId'." }
        foreach ($row in $group.FindAll([System.Windows.Automation.TreeScope]::Descendants, [System.Windows.Automation.Condition]::TrueCondition)) {
            if ($row.Current.AutomationId -like 'Todo.Settings.Sync.List.*') { [void]$seen.Add($row.Current.Name) }
        }
        if (!$scroll.Current.VerticallyScrollable) { break }
    }
    Take-Screenshot "missing-$GroupId.png"
    throw "Could not find a visible '$Name' toggle under '$GroupId' while scrolling Settings. Observed list rows: [$($seen -join ', ')]."
}

function Add-LocalTask([string]$Title) {
    winapp ui wait-for 'Todo.List.AddTaskBox' -w $mainHwnd -p IsOffscreen --value 'False' -t 10000 | Out-Null
    winapp ui focus 'Todo.List.AddTaskBox' -w $mainHwnd | Out-Null
    winapp ui wait-for 'Todo.Composer.AddButton' -w $mainHwnd -t 3000 | Out-Null
    winapp ui set-value 'Todo.List.AddTaskBox' $Title -w $mainHwnd | Out-Null
    winapp ui invoke 'Todo.Composer.AddButton' -w $mainHwnd | Out-Null
    winapp ui wait-for 'Todo.List.AddTaskBox' -w $mainHwnd --value '' -t 5000 | Out-Null
}

function Get-FixtureState { Invoke-RestMethod -Uri "http://127.0.0.1:$ServerPort/fixture-state" }

Test-UI "Fresh database hides the navigation sync status" {
    winapp ui wait-for "Todo.Nav.Settings" -w $mainHwnd -t 5000
    winapp ui wait-for "Todo.Nav.SyncStatus" -w $mainHwnd --gone -t 5000
    winapp ui wait-for "Todo.Nav.SyncStatus.Text" -w $mainHwnd --gone -t 5000
    Assert-TimerTrace $firstTrace 'startup;SYNC=absent;MIDNIGHT=running'
    Assert-TimerTrace $firstTrace 'sync;' 0
}
Test-UI 'Create two device-only tasks before connecting' {
    winapp ui invoke 'Todo.Nav.DefaultList' -w $mainHwnd
    Add-LocalTask 'Chosen local task'
    winapp ui invoke 'Todo.Nav.NewListButton' -w $mainHwnd
    winapp ui set-value 'Todo.Nav.NewListNameBox' 'Keep private' -w $mainHwnd
    winapp ui send-keys enter --target 'Todo.Nav.NewListNameBox' -w $mainHwnd --via send-input
    winapp ui wait-for 'Todo.List.TitleButton' -w $mainHwnd --value 'Keep private' -t 5000
    Add-LocalTask 'Unselected private task'
}
Test-UI "Open Settings" {
    winapp ui invoke "Todo.Nav.Settings" -w $mainHwnd
    winapp ui wait-for "Todo.Settings.Sync.Configure" -w $mainHwnd -t 5000
}
Test-UI 'Settings explains both sync options and only offers available actions' {
    winapp ui wait-for 'Todo.Settings.Sync.Configure' -w $mainHwnd -p Name --value 'Sign in to server' -t 5000
    winapp ui wait-for 'Todo.Settings.Sync.Configure' -w $mainHwnd -p IsEnabled --value 'True' -t 3000
    $hasCloudAction = Test-Path -LiteralPath (Join-Path $AppDirectory 'Assets/WintodoCloud.json')
    if ($ExpectUnavailableCloud -and $hasCloudAction) { throw 'Expected an ordinary layout without Cloud registration.' }
    if (!$hasCloudAction) {
        winapp ui wait-for 'Todo.Settings.Cloud.Hint' -w $mainHwnd -p Name --value 'Not available in this version.' -t 3000
        winapp ui wait-for 'Todo.Settings.Cloud.Connect' -w $mainHwnd --gone -t 3000
    } else {
        winapp ui wait-for 'Todo.Settings.Cloud.Connect' -w $mainHwnd -p Name --value 'Sign in to Cloud' -t 3000
        winapp ui wait-for 'Todo.Settings.Cloud.Connect' -w $mainHwnd -p IsEnabled --value 'True' -t 3000
    }
    winapp ui wait-for 'Todo.Settings.Cloud.CancelSignIn' -w $mainHwnd --gone -t 3000
    winapp ui wait-for 'Todo.Settings.Cloud.Status' -w $mainHwnd --gone -t 3000
    Show-SyncSignInOptions $AppPid $handle (Join-Path $ArtifactDirectory '01-sync-options.png') $hasCloudAction
}
Take-Screenshot "01-sync-disconnected.png"

Test-UI "Configure dialog enables submit and clears password on cancel" {
    winapp ui invoke "Todo.Settings.Sync.Configure" -w $mainHwnd
    winapp ui wait-for 'Sign in to your CalDAV server' --type Text -w $mainHwnd -t 5000
    winapp ui wait-for "Todo.Settings.Sync.Connect" -w $mainHwnd -p IsEnabled --value "False" -t 3000
    winapp ui set-value "Todo.Settings.Sync.Server" "http://127.0.0.1:$ServerPort/" -w $mainHwnd
    winapp ui set-value "Todo.Settings.Sync.Username" "alice" -w $mainHwnd
    winapp ui send-keys "secret" --target "Todo.Settings.Sync.Password" -w $mainHwnd --via send-input
    winapp ui wait-for "Todo.Settings.Sync.Connect" -w $mainHwnd -p IsEnabled --value "True" -t 3000
    Take-Screenshot "01a-connect-dialog.png"
    winapp ui invoke "Todo.Dialog.CalDav.Cancel" -w $mainHwnd
    winapp ui invoke "Todo.Settings.Sync.Configure" -w $mainHwnd
    winapp ui wait-for "Todo.Settings.Sync.Server" -w $mainHwnd --value "http://127.0.0.1:$ServerPort/" -t 3000
    winapp ui wait-for "Todo.Settings.Sync.Connect" -w $mainHwnd -p IsEnabled --value "False" -t 3000
}
Test-UI "Failed connect remains in the dialog and allows retry" {
    winapp ui set-value "Todo.Settings.Sync.Server" "invalid server address" -w $mainHwnd
    winapp ui send-keys "secret" --target "Todo.Settings.Sync.Password" -w $mainHwnd --via send-input
    winapp ui invoke "Todo.Settings.Sync.Connect" -w $mainHwnd
    winapp ui wait-for "Todo.Dialog.CalDav.Error" -w $mainHwnd -t 5000
    winapp ui wait-for "Todo.Settings.Sync.Connect" -w $mainHwnd -p IsEnabled --value "True" -t 3000
    winapp ui wait-for "Todo.Nav.SyncStatus" -w $mainHwnd --gone -t 3000
    Take-Screenshot "01b-connect-error.png"
}
Test-UI "Enter CalDAV account" {
    winapp ui set-value "Todo.Settings.Sync.Server" "http://127.0.0.1:$ServerPort/" -w $mainHwnd
    winapp ui set-value "Todo.Settings.Sync.Username" $accountName -w $mainHwnd
    winapp ui wait-for "Todo.Settings.Sync.Connect" -w $mainHwnd -p IsEnabled --value "True" -t 3000
}
Test-UI "Connect and discover VTODO list" {
    # Confirm the synthetic discovery routes are serving now, not just that the
    # fixture listener started minutes ago. These requests cannot change DAV state.
    foreach ($route in @(@('/', 'current-user-principal'), @('/principal/', 'calendar-home-set'), @('/cal/', 'supported-calendar-component-set'))) {
        $probe = Invoke-WebRequest -CustomMethod PROPFIND -Uri "http://127.0.0.1:$ServerPort$($route[0])" -Headers @{'X-Wintodo-Fixture-Probe'='1'} -NoProxy -TimeoutSec 10
        if ($probe.StatusCode -ne 207 -or $probe.Content -notlike "*$($route[1])*" ) { throw "Synthetic DAV discovery route $($route[0]) is not ready." }
    }
    winapp ui invoke "Todo.Settings.Sync.Connect" -w $mainHwnd
    winapp ui wait-for "Todo.Settings.Sync.Account" -w $mainHwnd --value $accountName -t 10000
    winapp ui wait-for "Todo.Settings.Sync.Status" -w $mainHwnd --value "Up to date" -t 10000
    winapp ui wait-for 'Todo.Settings.Sync.ListSummary' -w $mainHwnd --value '1 list is set to sync automatically.' -t 5000
    winapp ui wait-for "Todo.Nav.SyncStatus" -w $mainHwnd -p IsOffscreen --value "False" -t 5000
    winapp ui wait-for "Todo.Nav.SyncStatus.Text" -w $mainHwnd --value "Up to date" -t 5000
    $script:remoteToggle = Get-SyncToggle 'Sync server list: Tasks'
    winapp ui wait-for $remoteToggle -w $mainHwnd --value "On" -t 3000
    $script:localToggle = Get-SyncToggle 'Upload device list: Tasks'
    winapp ui wait-for $localToggle -w $mainHwnd --value "Off" -t 3000
    $script:privateToggle = Get-SyncToggle 'Upload device list: Keep private'
    winapp ui wait-for $privateToggle -w $mainHwnd --value "Off" -t 3000
    $serverUid = $remoteToggle.Substring('Todo.Settings.Sync.List.'.Length)
    winapp ui wait-for 'Todo.Nav.DefaultList' -w $mainHwnd -p Name --value 'Tasks (on this device)' --contains -t 3000
    winapp ui wait-for "Todo.Nav.UserList.$serverUid" -w $mainHwnd -p Name --value 'Tasks (on server)' -t 3000
    $state = Get-FixtureState
    if ($state.created -ne 0 -or @($state.resources).Count -ne 0) { throw 'Connecting sent private data.' }
    Assert-TimerTrace $firstTrace 'account;SYNC=running;MIDNIGHT=running'
    Assert-TimerTrace $firstTrace 'sync;' 0 # Connect performs its own initial sync.
}
Take-Screenshot "02-sync-connected.png"

function Assert-SyncLayout([int]$WindowWidth) {
    Add-Type -AssemblyName UIAutomationClient,UIAutomationTypes
    $windowPeer = [System.Windows.Automation.AutomationElement]::FromHandle($handle)
    $original = Get-LayoutBounds $windowPeer
    $scale = [SyncGateWindow]::GetDpiForWindow($handle) / 96.0
    if ($scale -le 0 -or $original.width -le 0 -or $original.height -le 0) { throw 'Window bounds or DPI unavailable.' }
    $targetWidth = [int][Math]::Round($WindowWidth * $scale)
    try {
        [SyncGateWindow]::Resize($handle, $targetWidth, $original.height)
        $actual = Get-LayoutBounds $windowPeer
        if ([Math]::Abs($actual.width - $targetWidth) -gt 1) { throw "Expected $WindowWidth DIPs, got $($actual.width / $scale)." }
        $viewer = Get-LayoutPeer 'Todo.Settings.ScrollViewer'
        $scroll = $viewer.GetCurrentPattern([System.Windows.Automation.ScrollPattern]::Pattern)
        $nowPeer = Get-LayoutPeer 'Todo.Settings.Sync.Now'
        $disconnectPeer = Get-LayoutPeer 'Todo.Settings.Sync.Disconnect'
        $samples = [Collections.Generic.List[object]]::new()
        # Use the ScrollViewer's own pattern and raw UIA bounds, including offscreen
        # controls. Both actions must be fully within the same live viewport.
        for ($percent = 0; $percent -le 100; $percent += 5) {
            $scroll.SetScrollPercent([System.Windows.Automation.ScrollPattern]::NoScroll, $percent)
            $until = [DateTime]::UtcNow.AddSeconds(2)
            while ([Math]::Abs($scroll.Current.VerticalScrollPercent - $percent) -gt 1 -and [DateTime]::UtcNow -lt $until) {
                Start-Sleep -Milliseconds 50
            }
            $viewport = Get-LayoutBounds $viewer
            $now = Get-LayoutBounds $nowPeer
            $disconnect = Get-LayoutBounds $disconnectPeer
            $samples.Add([ordered]@{ scrollPercent = $scroll.Current.VerticalScrollPercent; viewport = $viewport; syncNow = $now; disconnect = $disconnect })
            # UIA clips BoundingRectangle to the viewport. A newly visible slice of
            # Disconnect can already end at the viewport bottom but is not a full button.
            if (!$now.isOffscreen -and !$disconnect.isOffscreen -and
                $now.height -ge (32 * $scale - 1) -and $disconnect.height -ge (32 * $scale - 1) -and
                $now.y -ge $viewport.y -and $disconnect.y -ge $viewport.y -and
                [Math]::Max(($now.y + $now.height), ($disconnect.y + $disconnect.height)) -le $viewport.y + $viewport.height) { break }
        }
        [ordered]@{ windowWidthDip = $WindowWidth; scale = $scale; window = $actual; samples = $samples.ToArray() } |
            ConvertTo-Json -Depth 6 | Set-Content -LiteralPath (Join-Path $ArtifactDirectory "02b-sync-account-${WindowWidth}dip.json")
        Take-Screenshot "02b-sync-account-${WindowWidth}dip.png"
        foreach ($button in @($now, $disconnect)) {
            if ($button.isOffscreen -or $button.width -lt (72 * $scale - 1) -or $button.height -lt (32 * $scale - 1) -or
                $button.x -lt [Math]::Max($actual.x, $viewport.x) -or $button.y -lt $viewport.y -or
                $button.x + $button.width -gt [Math]::Min(($actual.x + $actual.width), ($viewport.x + $viewport.width)) -or
                $button.y + $button.height -gt $viewport.y + $viewport.height) {
                throw "$($button.automationId) is clipped at $WindowWidth DIPs."
            }
        }
        if ($WindowWidth -eq 640) {
            if ([Math]::Abs($now.x - $disconnect.x) -gt 1 -or $now.y + $now.height -gt $disconnect.y) {
                throw 'Expected Sync now above Disconnect at 640 DIPs.'
            }
        } elseif ([Math]::Abs($now.y - $disconnect.y) -gt 1 -or $now.x + $now.width -gt $disconnect.x) {
            throw 'Expected Sync now beside Disconnect at wide width.'
        }
    } finally {
        [SyncGateWindow]::Resize($handle, $original.width, $original.height)
    }
}
Test-UI "Long account keeps both Sync actions stacked and visible at 640 DIPs" { Assert-SyncLayout 640 }
Test-UI "Long account keeps both Sync actions side by side and visible at 1160 DIPs" { Assert-SyncLayout 1160 }

Test-UI "Per-list sync toggle changes" {
    $remoteToggle = Get-SyncToggle 'Sync server list: Tasks' $remoteToggle
    winapp ui invoke $remoteToggle -w $mainHwnd
    winapp ui wait-for $remoteToggle -w $mainHwnd --value "Off" -t 5000
    winapp ui wait-for 'Todo.Settings.Sync.ListSummary' -w $mainHwnd --value 'Choose a list below to start syncing.' -t 5000
    winapp ui wait-for $remoteToggle -w $mainHwnd -p IsEnabled --value "True" -t 5000
    winapp ui invoke $remoteToggle -w $mainHwnd
    winapp ui wait-for $remoteToggle -w $mainHwnd --value "On" -t 10000
    winapp ui wait-for $remoteToggle -w $mainHwnd -p IsEnabled --value "True" -t 10000
}
Test-UI 'Canceling upload keeps both lists and their tasks private' {
    $localToggle = Get-SyncToggle 'Upload device list: Tasks' $localToggle
    winapp ui invoke $localToggle -w $mainHwnd
    winapp ui wait-for 'Todo.Dialog.PublishList.Cancel' -w $mainHwnd -t 5000
    Take-Screenshot '02b-publish-consent.png'
    winapp ui invoke 'Todo.Dialog.PublishList.Cancel' -w $mainHwnd
    winapp ui wait-for $localToggle -w $mainHwnd --value 'Off' -t 5000
    $state = Get-FixtureState
    if ($state.created -ne 0 -or @($state.resources).Count -ne 0) { throw 'Cancel created a calendar or uploaded a task.' }
}
Test-UI 'A same-named local list can be reviewed and queued during a server list read' {
    $localToggle = Get-SyncToggle 'Upload device list: Tasks' $localToggle
    $localUid = $localToggle.Substring('Todo.Settings.Sync.List.'.Length)
    $remoteUid = $remoteToggle.Substring('Todo.Settings.Sync.List.'.Length)
    if ($localUid -eq $remoteUid) { throw 'Same-named lists must have independent switches.' }
    winapp ui wait-for 'Todo.Settings.Sync.Now' -w $mainHwnd -p IsEnabled --value 'True' -t 10000
    $holdRead = Join-Path $ArtifactDirectory 'hold-tasks-read'
    [IO.File]::WriteAllText($holdRead, 'hold')
    try {
        winapp ui invoke 'Todo.Settings.Sync.Now' -w $mainHwnd
        winapp ui wait-for "Todo.Settings.Sync.Progress.$remoteUid" -w $mainHwnd -t 5000
        winapp ui wait-for $localToggle -w $mainHwnd -p IsEnabled --value 'True' -t 3000
        winapp ui invoke $localToggle -w $mainHwnd
        winapp ui wait-for 'Todo.Dialog.PublishList.Upload' -w $mainHwnd -t 5000
        winapp ui invoke 'Todo.Dialog.PublishList.Upload' -w $mainHwnd
        winapp ui wait-for "Todo.Settings.Sync.Activity.$localUid" -w $mainHwnd --value 'Waiting to sync…' -t 3000
        winapp ui wait-for "Todo.Settings.Sync.Progress.$localUid" -w $mainHwnd --gone -t 3000
        winapp ui wait-for "Todo.Settings.Sync.Progress.$remoteUid" -w $mainHwnd -t 3000
    } finally {
        [IO.File]::Delete($holdRead)
    }
    $deadline = [DateTime]::UtcNow.AddSeconds(12)
    do {
        $state = Get-FixtureState
        if (@($state.resources).Count -gt 0) { break }
        Start-Sleep -Milliseconds 150
    } while ([DateTime]::UtcNow -lt $deadline)
    $resources = @($state.resources)
    if ($state.created -ne 1 -or $resources.Count -ne 1 -or $resources[0].path -like '/cal/tasks/*' -or
        $resources[0].calendar -notmatch '(?m)^SUMMARY:Chosen local task\r?$') {
        throw 'Expected just the selected task in a newly created calendar.'
    }
    $privateToggle = Get-SyncToggle 'Upload device list: Keep private' $privateToggle
    winapp ui wait-for $privateToggle -w $mainHwnd --value 'Off' -t 3000
    $localToggle = Get-SyncToggle 'Sync server list: Tasks' $localToggle
    winapp ui wait-for $localToggle -w $mainHwnd --value 'On' -t 5000
    winapp ui wait-for 'Todo.Settings.Sync.ListSummary' -w $mainHwnd --value '2 lists are set to sync automatically.' -t 5000
    winapp ui wait-for 'Todo.Settings.Sync.Now' -w $mainHwnd -p IsEnabled --value 'True' -t 10000
    winapp ui wait-for "Todo.Settings.Sync.Progress.$localUid" -w $mainHwnd --gone -t 3000
}
Test-UI "Manual Sync now succeeds" {
    Set-FixtureTask 'suggestion-original'
    winapp ui invoke "Todo.Settings.Sync.Now" -w $mainHwnd
    winapp ui wait-for "Todo.Settings.Sync.Status" -w $mainHwnd --value "Up to date" -t 10000
}
Test-UI 'Open Suggestions reflects a remote add and completion after background sync' {
    winapp ui invoke 'Todo.Nav.MyDay' -w $mainHwnd
    winapp ui wait-for 'Todo.Suggestions.Open' -w $mainHwnd -p IsOffscreen --value 'False' -t 5000
    winapp ui invoke 'Todo.Suggestions.Open' -w $mainHwnd
    winapp ui wait-for 'Todo.Suggestions.Add.suggestion-original' -w $mainHwnd -t 10000
    winapp ui wait-for 'Todo.Suggestions.Add.suggestion-new' -w $mainHwnd --gone -t 3000

    Set-FixtureTask 'suggestion-original' -Completed
    Set-FixtureTask 'suggestion-new'
    # Activation syncs after one minute; advance only the app's clock within the same day.
    # The gate makes no SQLite writes and leaves the same My Day pane open throughout.
    [SyncGateWindow]::ShowWindowAsync($handle, 6) | Out-Null
    Start-Sleep -Milliseconds 500
    Assert-TimerTrace $firstTrace 'minimize;SYNC=running;MIDNIGHT=off'
    $time = [DateTime]::new(2026, 11, 20, 12, 2, 0).ToUniversalTime()
    [IO.File]::WriteAllText("$ClockFile.next", $time.ToString('O'))
    [IO.File]::Move("$ClockFile.next", $ClockFile, $true)
    [SyncGateWindow]::ShowWindowAsync($handle, 9) | Out-Null
    [SyncGateWindow]::SetForegroundWindow($handle) | Out-Null

    winapp ui wait-for 'Todo.Suggestions.Add.suggestion-new' -w $mainHwnd -t 15000
    winapp ui wait-for 'Todo.Suggestions.Add.suggestion-original' -w $mainHwnd --gone -t 5000
    winapp ui wait-for 'Todo.Suggestions.Close' -w $mainHwnd -p IsOffscreen --value 'False' -t 3000
    Assert-TimerTrace $firstTrace 'restore;SYNC=running;MIDNIGHT=running'
    Take-Screenshot '02a-open-suggestions-after-sync.png'
}
Test-UI "Restart restores account and resumes sync" {
    Stop-Process -Id $script:AppPid -ErrorAction Stop
    Wait-Process -Id $script:AppPid -Timeout 10 -ErrorAction SilentlyContinue
    $traceArgs = @()
    if ($VerifyTimers) { $traceArgs = @('--trace-file', $restartTrace) }
    $launch = winapp run $AppDirectory `
        --detach `
        --json `
        -- `
        --database-path $DatabasePath --clock-file $ClockFile @traceArgs |
        ConvertFrom-Json
    if ($LASTEXITCODE -ne 0 -or -not $launch.ProcessId) {
        throw "Wintodo restart failed."
    }

    $script:AppPid = [int]$launch.ProcessId
    $script:mainHwnd = $null
    for ($attempt = 0; $attempt -lt 30 -and -not $script:mainHwnd; $attempt++) {
        Start-Sleep -Milliseconds 250
        $script:mainHwnd = (winapp ui list-windows -a $script:AppPid --json 2>$null |
            ConvertFrom-Json |
            Where-Object { $_.title -eq "Wintodo" } |
            Select-Object -First 1).hwnd
    }
    if (-not $script:mainHwnd) {
        throw "The restarted Wintodo window was not found."
    }

    winapp ui wait-for "Todo.Nav.SyncStatus.Text" -w $script:mainHwnd --value "Up to date" -t 15000
    winapp ui invoke "Todo.Nav.Settings" -w $script:mainHwnd
    winapp ui wait-for "Todo.Settings.Sync.Account" -w $script:mainHwnd --value $accountName -t 5000
    winapp ui wait-for "Todo.Settings.Sync.Status" -w $script:mainHwnd --value "Up to date" -t 5000
    Assert-TimerTrace $restartTrace 'startup;SYNC=running;MIDNIGHT=running'
    Assert-TimerTrace $restartTrace 'sync;' 1
}
Test-UI "New sync controls expose AutomationIds" {
    $required = @(
        "Todo.Nav.SyncStatus",
        "Todo.Settings.Sync.Account",
        "Todo.Settings.Sync.Status",
        "Todo.Settings.Sync.Now",
        "Todo.Settings.Sync.Disconnect"
    )
    foreach ($automationId in $required) {
        winapp ui wait-for $automationId -w $mainHwnd -t 3000 | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "$automationId was not found." }
    }
}
foreach ($choice in 'Mine', 'Theirs', 'Both') {
    Test-UI "Conflict chooser keeps $choice and converges on the server and this PC" {
        $uid = 'conflict-' + $choice.ToLowerInvariant()
        $initial = "Plan $choice"
        $mine = "PC edit $choice"
        $theirs = "Peer edit $choice"
        $serverUid = $remoteToggle.Substring('Todo.Settings.Sync.List.'.Length)
        $offline = Join-Path $ArtifactDirectory 'tasks-offline'
        Set-FixtureTask $uid $initial
        winapp ui wait-for 'Todo.Settings.Sync.Now' -w $mainHwnd -p IsEnabled --value True -t 10000
        winapp ui invoke 'Todo.Settings.Sync.Now' -w $mainHwnd
        winapp ui wait-for 'Todo.Settings.Sync.Status' -w $mainHwnd --value 'Up to date' -t 15000
        winapp ui invoke "Todo.Nav.UserList.$serverUid" -w $mainHwnd
        winapp ui wait-for "Todo.Row.$uid" -w $mainHwnd -p Name --value $initial --contains -t 10000
        winapp ui invoke "Todo.Row.$uid" -w $mainHwnd
        winapp ui wait-for 'Todo.Detail.Title' -w $mainHwnd --value $initial -t 5000

        # Two edits of the same base revision, without writing the app database.
        [IO.File]::WriteAllText($offline, 'offline')
        try {
            Set-FixtureTask $uid $theirs -Revised
            winapp ui set-value 'Todo.Detail.Title' $mine -w $mainHwnd
            winapp ui invoke 'Todo.Detail.Close' -w $mainHwnd
            winapp ui wait-for "Todo.Row.$uid" -w $mainHwnd -p Name --value $mine --contains -t 10000
            winapp ui invoke 'Todo.Nav.Settings' -w $mainHwnd
            winapp ui wait-for 'Todo.Settings.Sync.Now' -w $mainHwnd -p IsEnabled --value True -t 10000
        } finally {
            [IO.File]::Delete($offline)
        }
        winapp ui invoke 'Todo.Settings.Sync.Now' -w $mainHwnd
        foreach ($button in 'Mine', 'Theirs', 'Both') {
            winapp ui wait-for "Todo.Dialog.SyncConflict.Keep$button" -w $mainHwnd -p Name --value "Keep $($button.ToLowerInvariant())" -t 15000
        }
        winapp ui wait-for $mine --type Text -w $mainHwnd -t 5000
        Take-Screenshot "02c-conflict-$choice.png"
        winapp ui invoke "Todo.Dialog.SyncConflict.Keep$choice" -w $mainHwnd
        winapp ui wait-for 'Todo.Dialog.SyncConflict.KeepBoth' -w $mainHwnd --gone -t 10000
        winapp ui wait-for 'Todo.Settings.Sync.Status' -w $mainHwnd --value 'Up to date' -t 15000

        # Keep both preserves the server UID and publishes the local edit under a fresh UID.
        $expected = if ($choice -eq 'Mine') { $mine } else { $theirs }
        $rows = @((Get-FixtureState).resources | Where-Object {
            $_.calendar -cmatch "(?m)^SUMMARY:(Plan|PC edit|Peer edit) $choice\r?$"
        })
        $original = @($rows | Where-Object { $_.path -ceq "/cal/tasks/$uid.ics" })
        $count = if ($choice -eq 'Both') { 2 } else { 1 }
        if ($rows.Count -ne $count -or $original.Count -ne 1 -or
            $original[0].calendar -cnotmatch "(?m)^UID:$uid\r?$" -or
            $original[0].calendar -cnotmatch "(?m)^SUMMARY:$expected\r?$" -or
            $original[0].calendar -cnotmatch '(?m)^X-M13-UNMODELED:preserve-me\r?$') {
            throw "Unexpected server version or lost calendar property after Keep $choice."
        }
        winapp ui invoke "Todo.Nav.UserList.$serverUid" -w $mainHwnd
        winapp ui wait-for "Todo.Row.$uid" -w $mainHwnd -p Name --value $expected --contains -t 10000
        if ($choice -eq 'Both') {
            $copy = $rows | Where-Object { $_.path -cne "/cal/tasks/$uid.ics" }
            if ($copy.calendar -cnotmatch "(?m)^SUMMARY:$mine\r?$" -or
                $copy.calendar -cnotmatch '(?m)^UID:([0-9a-f-]{36})\r?$') { throw 'Missing local copy.' }
            $copyUid = $Matches[1]
            if ($copy.path -cne "/cal/tasks/$copyUid.ics") { throw 'Unexpected copy resource.' }
            winapp ui wait-for "Todo.Row.$copyUid" -w $mainHwnd -p Name --value $mine --contains -t 10000
        } else {
            $discarded = if ($choice -eq 'Mine') { $theirs } else { $mine }
            winapp ui wait-for $discarded -w $mainHwnd --gone -t 5000
        }
        Take-Screenshot "02d-resolved-$choice.png"
        winapp ui invoke 'Todo.Nav.Settings' -w $mainHwnd
    }
}
Test-UI 'A server capacity rejection explains partial sync and keeps the local task' {
    winapp ui invoke 'Todo.Nav.DefaultList' -w $mainHwnd
    Add-LocalTask 'Capacity fixture task'
    winapp ui invoke 'Todo.Nav.Settings' -w $mainHwnd
    winapp ui wait-for 'Todo.Settings.Sync.Now' -w $mainHwnd -p IsEnabled --value 'True' -t 10000
    winapp ui invoke 'Todo.Settings.Sync.Now' -w $mainHwnd
    winapp ui wait-for 'Todo.Settings.Sync.Error' -w $mainHwnd -t 10000
    winapp ui wait-for 'Your CalDAV server reported a storage limit. Some changes may not have synced. Your local tasks are safe.' -w $mainHwnd -t 5000
    Take-Screenshot '03-sync-capacity.png'
    winapp ui invoke 'Todo.Nav.DefaultList' -w $mainHwnd
    winapp ui wait-for 'Capacity fixture task' -w $mainHwnd -t 5000
    winapp ui invoke 'Todo.Nav.Settings' -w $mainHwnd
}
Test-UI "Keeping this PC connected preserves the account; confirming disconnect removes it" {
    winapp ui wait-for 'Todo.Settings.Sync.Disconnect' -w $mainHwnd -p IsEnabled --value 'True' -t 10000
    winapp ui invoke "Todo.Settings.Sync.Disconnect" -w $mainHwnd
    winapp ui wait-for 'Todo.Dialog.Sync.Disconnect.Cancel' -w $mainHwnd -p Name --value 'Keep syncing' -t 5000
    winapp ui wait-for 'Todo.Dialog.Sync.Disconnect.Confirm' -w $mainHwnd -p Name --value 'Disconnect this PC' -t 5000
    Take-Screenshot '03-disconnect-confirmation.png'
    winapp ui invoke 'Todo.Dialog.Sync.Disconnect.Cancel' -w $mainHwnd
    winapp ui wait-for 'Todo.Dialog.Sync.Disconnect.Cancel' -w $mainHwnd --gone -t 3000
    winapp ui wait-for 'Todo.Settings.Sync.Account' -w $mainHwnd --value $accountName -t 5000
    # The dialog disappears before the async command has necessarily re-enabled its button.
    winapp ui wait-for 'Todo.Settings.Sync.Disconnect' -w $mainHwnd -p IsEnabled --value 'True' -t 10000
    winapp ui invoke 'Todo.Settings.Sync.Disconnect' -w $mainHwnd
    try {
        winapp ui wait-for 'Todo.Dialog.Sync.Disconnect.Confirm' -w $mainHwnd -p Name --value 'Disconnect this PC' -t 5000
    } catch {
        $window = [System.Windows.Automation.AutomationElement]::FromHandle([IntPtr]::new([long]$mainHwnd))
        $controls = $window.FindAll([System.Windows.Automation.TreeScope]::Descendants,
            [System.Windows.Automation.Condition]::TrueCondition) | ForEach-Object Current |
            Where-Object { $_.Name -in 'Disconnect this PC', 'Keep syncing' -or $_.AutomationId -like 'Todo.Dialog.Sync.Disconnect*' } |
            Select-Object AutomationId, Name, IsEnabled, IsOffscreen
        @($controls) | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $ArtifactDirectory 'disconnect-dialog-controls.json')
        throw
    }
    winapp ui invoke 'Todo.Dialog.Sync.Disconnect.Confirm' -w $mainHwnd
    winapp ui wait-for "Todo.Settings.Sync.Configure" -w $mainHwnd -t 5000
    winapp ui wait-for "Todo.Nav.SyncStatus" -w $mainHwnd --gone -t 5000
    winapp ui wait-for "Todo.Nav.SyncStatus.Text" -w $mainHwnd --gone -t 5000
    Assert-TimerTrace $restartTrace 'account;SYNC=absent;MIDNIGHT=running'
}
Take-Screenshot "03-sync-disconnected-again.png"

$results | ConvertTo-Json | Set-Content -LiteralPath (
    Join-Path $ArtifactDirectory "results.json"
) -Encoding utf8
Write-Host "M13 UI gate: $pass passed, $fail failed"
if ($fail -ne 0) {
    $results | Where-Object { $_.status -eq "FAIL" } | ForEach-Object {
        Write-Host "FAIL: $($_.name) - $($_.detail)"
    }
    if ($AppPid -ne $initialAppPid) {
        Stop-Process -Id $AppPid -ErrorAction SilentlyContinue
    }
    exit 1
}
if ($AppPid -ne $initialAppPid) {
    Stop-Process -Id $AppPid -ErrorAction SilentlyContinue
}
