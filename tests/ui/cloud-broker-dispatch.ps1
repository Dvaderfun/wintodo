param([Parameter(Mandatory)][string]$AppDirectory)
if ($env:WINTODO_ALLOW_LOCAL_UI -ne '1' -or
    (Get-ItemPropertyValue 'HKLM:\SOFTWARE\Microsoft\Virtual Machine\Guest\Parameters' VirtualMachineName -ErrorAction SilentlyContinue) -cne 'WintodoTest') {
    throw 'The synthetic broker dispatch test runs only in WintodoTest.'
}
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'sync-sign-in-options.ps1')
. (Join-Path $PSScriptRoot 'SuggestionsFixtureSql.ps1')
$fixture = Join-Path $PSScriptRoot '..\fixtures\cloud\windows-broker-dispatch.json'
$asset = Join-Path $AppDirectory 'Assets\WintodoCloud.json'
if ((Get-FileHash -LiteralPath $fixture).Hash -ne (Get-FileHash -LiteralPath $asset).Hash) {
    throw 'Expected the packaged synthetic loopback Cloud registration.'
}
$directory = Join-Path $PSScriptRoot ('artifacts\cloud-sign-in\' + [guid]::NewGuid().ToString('N'))
$database = Join-Path $directory 'pilot.db'
New-Item -ItemType Directory -Path $directory -Force | Out-Null
$results = [Collections.Generic.List[object]]::new()
$appPid = 0
$observer = $null
$thumb = (Get-Content -LiteralPath 'C:\wintodo\cloud-broker-cert.txt' -Raw).Trim()
if ($thumb -notmatch '\A[0-9a-fA-F]{40}\z') { throw 'Expected the prepared guest certificate.' }
$certificate = Get-Item -LiteralPath "Cert:\CurrentUser\My\$thumb"
if (!$certificate.HasPrivateKey) { throw 'Guest HTTPS fixture has no private key.' }
Add-Type -Path (Join-Path $PSScriptRoot 'CloudSignInFixture.cs')
$server = [CloudSignInFixture]::new($certificate)
function Ui([string[]]$Arguments) {
    & winapp ui @Arguments -a $script:appPid | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "winapp ui failed ($LASTEXITCODE): $($Arguments -join ' ')" }
}
function Save-CloudFailureEvidence {
    if (!$script:appPid) { return }
    Add-Type -AssemblyName UIAutomationClient,UIAutomationTypes
    $hwnd = (Get-Process -Id $script:appPid).MainWindowHandle
    $window = [System.Windows.Automation.AutomationElement]::FromHandle($hwnd)
    $states = foreach ($id in 'Todo.Settings.ScrollViewer','Todo.Settings.Sync.Status','Todo.Settings.Sync.ListSummary','Todo.Settings.Sync.Now',
            'Todo.Settings.Cloud.Service','Todo.Settings.Cloud.Hint','Todo.Settings.Cloud.Status','Todo.Settings.Cloud.Connect','Todo.Settings.Cloud.CancelSignIn') {
        $c = [System.Windows.Automation.PropertyCondition]::new([System.Windows.Automation.AutomationElement]::AutomationIdProperty, $id)
        $peer = $window.FindFirst([System.Windows.Automation.TreeScope]::Descendants, $c)
        if (!$peer) { [ordered]@{id=$id; found=$false}; continue }
        $current = $peer.Current
        [ordered]@{id=$id; found=$true; name=$current.Name; enabled=$current.IsEnabled; offscreen=$current.IsOffscreen; bounds=$current.BoundingRectangle.ToString()}
    }
    $states | ConvertTo-Json -Depth 3 | Set-Content -LiteralPath (Join-Path $directory 'cloud-failure-controls.json')
    & winapp ui screenshot -w $hwnd -o (Join-Path $directory 'cloud-failure.png') | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Failed to capture the guest app window.' }
}
function Pass([string]$Name) { $results.Add(@{ name = $Name; status = 'PASS' }); Write-Host "PASS: $Name" }
try {
    $server.Start()
    $launch = winapp run $AppDirectory --detach --json -- --database-path $database | ConvertFrom-Json
    if ($LASTEXITCODE -ne 0 -or !$launch.ProcessId) { throw 'Configured package did not launch.' }
    $appPid = $launch.ProcessId
    Ui @('wait-for','Todo.Nav.Settings','-t','60000')
    Ui @('invoke','Todo.Nav.Settings')
    # Match the owner's Dark Settings surface. This preference belongs to the guest's scratch database.
    Ui @('wait-for','Todo.Settings.Theme','-t','10000')
    Ui @('focus','Todo.Settings.Theme')
    Ui @('send-keys','home down down enter','--via','send-input')
    Ui @('wait-for','Todo.Settings.Theme','--value','Dark','-t','5000')
    Ui @('wait-for','Todo.Settings.Cloud.Connect','-p','IsEnabled','--value','True','-t','10000')
    Ui @('wait-for','Todo.Settings.Cloud.Connect','-p','Name','--value','Sign in to Cloud')
    Ui @('wait-for','Todo.Settings.Cloud.Hint','-p','Name','--value','Sign in to check your access or review a free trial. You choose which lists on this PC to upload.')
    Ui @('wait-for','Todo.Settings.Cloud.CancelSignIn','--gone','-t','3000')
    Ui @('wait-for','Todo.Settings.Cloud.Status','--gone','-t','3000')
    Ui @('wait-for','Todo.Settings.Cloud.DeleteAccount','--gone','-t','3000')
    $hwnd = (Get-Process -Id $appPid).MainWindowHandle
    Show-SyncSignInOptions $appPid $hwnd (Join-Path $directory 'configured-sync-options.png') $true
    Pass 'Configured Settings offers both usable sign-in methods.'

    Ui @('invoke','Todo.Settings.Sync.Configure')
    Ui @('wait-for','Todo.Settings.Sync.Server','-t','5000')
    Ui @('wait-for','Todo.Settings.Sync.Username')
    Ui @('wait-for','Todo.Settings.Sync.Password')
    Ui @('invoke','Todo.Dialog.CalDav.Cancel')
    if ($server.HeldAuthorizations -ne 0 -or $server.Authorizations -ne 0) { throw 'The custom server dialog contacted the Cloud broker.' }
    Pass 'Custom CalDAV opens native server credentials without contacting the Cloud broker.'

    # The first browser page deliberately never redirects. Returning to the app must
    # allow cancellation and a fresh sign-in without restarting or provisioning anything.
    Ui @('invoke','Todo.Settings.Cloud.Connect')
    Ui @('wait-for','Todo.Settings.Cloud.CancelSignIn','-p','Name','--value','Cancel sign-in','-t','10000')
    Ui @('wait-for','Todo.Settings.Cloud.Hint','-p','Name','--value','Continue in your browser, then return to Wintodo. If you closed the tab, cancel here and try again.')
    Ui @('wait-for','Todo.Settings.Cloud.Connect','--gone','-t','3000')
    $until=[DateTime]::UtcNow.AddSeconds(45)
    while ($server.HeldAuthorizations -eq 0 -and [DateTime]::UtcNow -lt $until) { Start-Sleep -Milliseconds 100 }
    if ($server.HeldAuthorizations -eq 0) { throw 'The system browser did not reach the registered authorization endpoint.' }
    $start = [Diagnostics.ProcessStartInfo]::new((Join-Path $AppDirectory 'UiGate/CloudStatusNotification.exe'))
    $start.UseShellExecute = $false
    $start.CreateNoWindow = $true
    $start.RedirectStandardOutput = $true
    $start.ArgumentList.Add($hwnd.ToInt64().ToString())
    $observer = [Diagnostics.Process]::Start($start)
    $subscribed = $observer.StandardOutput.ReadLineAsync()
    if (!$subscribed.Wait(10000) -or $subscribed.Result -cne 'READY') { throw 'The guest UIA notification observer did not subscribe.' }
    Ui @('invoke','Todo.Settings.Cloud.CancelSignIn')
    Ui @('wait-for','Todo.Settings.Cloud.CancelSignIn','--gone','-t','10000')
    Ui @('wait-for','Todo.Settings.Cloud.Connect','-p','IsEnabled','--value','True','-t','10000')
    Ui @('wait-for','Todo.Settings.Sync.Configure','-p','IsEnabled','--value','True','-t','10000')
    Ui @('wait-for','Todo.Settings.Cloud.Status','-p','Name','--value','Cloud sign-in was cancelled.','-t','5000')
    if (!$observer.WaitForExit(32000) -or $observer.ExitCode -ne 0) { throw 'Missing cancellation notification Wintodo.CloudStatus.' }
    if ($server.VerifiedExchanges -ne 0 -or $server.Registrations -ne 0 -or $server.TrialStarts -ne 0) { throw 'Cancelling browser sign-in contacted the account API.' }
    Pass 'Cancelling restores both methods, raises the Wintodo.CloudStatus UIA notification, and creates no account or token.'

    $server.HoldRedirect = $false
    Ui @('invoke','Todo.Settings.Cloud.Connect')
    Ui @('wait-for','Todo.Settings.Sync.Password','--gone','-t','5000')
    Ui @('wait-for','Todo.Dialog.Cloud.Trial.Confirm','-t','75000')
    if ($server.Authorizations -lt 1 -or $server.VerifiedExchanges -ne 1 -or $server.Registrations -ne 1 -or $server.StatusReads -ne 1) {
        throw 'Expected the configured authorization endpoint, callback, PKCE exchange and authenticated account/status requests.'
    }
    Pass 'The system browser returned to Wintodo; the fixture verified the PKCE exchange, registration and access check.'
    Ui @('wait-for','Todo.Dialog.Cloud.Trial.Confirm','-p','Name','--value','Start 7-day free trial')
    Ui @('invoke','Todo.Dialog.Cloud.Trial.Cancel')
    Ui @('wait-for','Todo.Dialog.Cloud.Trial.Cancel','--gone','-t','5000')
    Ui @('wait-for','Todo.Settings.Cloud.Status','-p','Name','--value','Your trial','--contains','-t','5000')
    Ui @('wait-for','Todo.Settings.Cloud.Connect','-p','IsEnabled','--value','True','-t','5000')
    if ($server.TrialStarts -ne 0 -or $server.DeviceRequests -ne 0) { throw 'Declining the trial activated Cloud.' }
    Pass 'The trial requires a separate choice. Cancel creates no trial or device.'

    Ui @('wait-for','Todo.Settings.Cloud.DeleteAccount','-p','IsEnabled','--value','True','-t','5000')
    Ui @('invoke','Todo.Settings.Cloud.DeleteAccount')
    Ui @('wait-for','Todo.Dialog.Cloud.DeleteAccount.Confirm','-t','10000')
    Ui @('wait-for','Todo.Dialog.Cloud.DeleteAccount.Body','-p','Name','--value','Sign in again as Jamie Example','--contains','-t','5000')
    & winapp ui screenshot -w $hwnd -o (Join-Path $directory 'delete-after-trial-declined.png') | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Failed to capture the deletion dialog.' }
    Ui @('invoke','Todo.Dialog.Cloud.DeleteAccount.Confirm')
    Ui @('wait-for','Todo.Settings.Cloud.Status','-p','Name','--value','deleted from the server','--contains','-t','75000')
    Ui @('wait-for','Todo.Settings.Cloud.DeleteAccount','--gone','-t','5000')
    if ($server.VerifiedExchanges -ne 2 -or $server.StatusReads -ne 2 -or $server.AccountDeletes -ne 1 -or
        $server.Registrations -ne 1 -or $server.TrialStarts -ne 0 -or $server.DeviceRequests -ne 0) {
        throw 'Expected one verified deletion without another registration, trial or device.'
    }
    Pass 'A person who declined the trial can delete their registration without connecting this PC.'

    # Reopen the same scratch store as a returning PC. The fixture has one linked
    # list and has previously verified access; its fixed clock is now past expiry.
    # No device password or provider session is needed to show this state.
    Stop-Process -Id $appPid -ErrorAction Stop
    Wait-Process -Id $appPid -Timeout 10 -ErrorAction SilentlyContinue
    $appPid = 0
    $clock = Join-Path $directory 'expired-clock.txt'
    Set-Content -LiteralPath $clock -Value '2026-12-10T12:00:00Z'
    Invoke-SuggestionsFixtureSql $database @'
BEGIN IMMEDIATE;
INSERT INTO accounts(display_name,server_url,username,credential_key,principal_url,home_set_url)
SELECT 'Cloud account ' || owner || ' on 127.0.0.1:41874',dav,owner,'Wintodo.Cloud.dev_0123456789abcdef0123456789abcdef.fixture',dav || owner || '/',dav || owner || '/'
FROM (SELECT 'https://127.0.0.1:41874/dav/' AS dav,'acc_0123456789abcdef0123456789abcdef' AS owner);
INSERT INTO lists(uid,display_name,sort_order,created_utc,modified_utc,account_id,remote_url)
SELECT 'fixture-linked-list','Shared errands',1,'2026-12-01T00:00:00.0000000Z','2026-12-01T00:00:00.0000000Z',id,home_set_url || 'tasks/' FROM accounts;
INSERT INTO tasks(uid,list_id,summary,sort_order,created_utc,modified_utc)
SELECT 'fixture-kept-task',id,'Local copy stays on delete',1,'2026-12-01T00:00:00.0000000Z','2026-12-01T00:00:00.0000000Z' FROM lists WHERE uid='fixture-linked-list';
INSERT INTO settings(key,value) SELECT 'cloud.' || credential_key || '.until','2026-12-08T12:00:00.0000000+00:00' FROM accounts;
COMMIT;
'@
    $localUid = Invoke-SuggestionsFixtureSql $database 'SELECT uid FROM lists WHERE is_default=1 AND account_id IS NULL AND is_deleted=0'
    if (!$localUid) { throw 'Expected the scratch store to have a private default list.' }
    $requestsBeforeRestart = $server.ApiRequests
    $server.HoldRedirect = $true
    $launch = winapp run $AppDirectory --detach --json -- --database-path $database --clock-file $clock | ConvertFrom-Json
    if ($LASTEXITCODE -ne 0 -or !$launch.ProcessId) { throw 'Configured package did not reopen the connected fixture.' }
    $appPid = $launch.ProcessId
    Ui @('wait-for','Todo.Nav.Settings','-t','60000')
    Ui @('invoke','Todo.Nav.Settings')
    Ui @('wait-for','Todo.Settings.Sync.Status','-p','Name','--value','Cloud sync is paused','-t','15000')
    Ui @('wait-for','Todo.Settings.Sync.ListSummary','-p','Name','--value','1 list is set to sync automatically.')
    Ui @('wait-for','Todo.Settings.Sync.Account','--gone','-t','5000')
    Ui @('wait-for','Todo.Settings.Cloud.Service','--gone','-t','3000')
    Ui @('wait-for','Todo.Settings.Sync.Now','--gone','-t','3000')
    Ui @('wait-for','Todo.Settings.Cloud.Status','-p','Name','--value','Your edits are saved on this device.','--contains')
    $pausedImage = Join-Path $directory 'configured-sync-paused.png'
    Save-VisibleSyncOptions $appPid (Get-Process -Id $appPid).MainWindowHandle $pausedImage $true -Paused
    Ui @('wait-for','Todo.Settings.Cloud.Connect','-p','Name','--value','Check Cloud access')
    Ui @('wait-for','Todo.Settings.Cloud.Connect','-p','IsEnabled','--value','True')
    Ui @('wait-for','Todo.Settings.Cloud.Connect','-p','IsOffscreen','--value','False','-t','5000')
    $held = $server.HeldAuthorizations
    Ui @('invoke','Todo.Settings.Cloud.Connect')
    Ui @('wait-for','Todo.Settings.Cloud.CancelSignIn','-t','10000')
    $until = [DateTime]::UtcNow.AddSeconds(45)
    while ($server.HeldAuthorizations -eq $held -and [DateTime]::UtcNow -lt $until) { Start-Sleep -Milliseconds 100 }
    if ($server.HeldAuthorizations -eq $held) { throw 'Checking Cloud access did not reach the synthetic browser.' }
    Ui @('invoke','Todo.Settings.Cloud.CancelSignIn')
    Ui @('wait-for','Todo.Settings.Cloud.Connect','-p','IsEnabled','--value','True','-t','10000')
    Ui @('wait-for','Todo.Settings.Sync.Now','--gone','-t','3000')
    Ui @('wait-for','Todo.Settings.Sync.Status','-p','Name','--value','Cloud sync is paused')
    Ui @('wait-for',"Todo.Settings.Sync.List.$localUid",'-p','IsEnabled','--value','False')
    $linkedToggle = 'Todo.Settings.Sync.List.fixture-linked-list'
    Ui @('wait-for',$linkedToggle,'-p','IsEnabled','--value','True')
    Ui @('invoke',$linkedToggle)
    Ui @('wait-for','Todo.Settings.Sync.ListSummary','-p','Name','--value','No lists selected on this PC.','-t','5000')
    Ui @('wait-for',$linkedToggle,'--value','Off','-t','5000')
    Ui @('wait-for',$linkedToggle,'-p','IsEnabled','--value','False')
    if ($server.ApiRequests -ne $requestsBeforeRestart) { throw 'Expired access or cancelling its recheck sent an account or DAV request.' }
    Pass 'An expired connected PC keeps its list, shows recovery guidance, and permits turning a list off without starting a transfer or enabling a new list.'

    $server.HoldRedirect = $false
    Ui @('invoke','Todo.Settings.Cloud.Connect')
    Ui @('wait-for','Todo.Settings.Sync.Account','-p','Name','--value','Jamie Example','-t','75000')
    Ui @('wait-for','Todo.Settings.Cloud.Connect','-p','IsEnabled','--value','True','-t','10000')
    $profileMatches = Invoke-SuggestionsFixtureSql $database "SELECT COUNT(*) FROM accounts WHERE display_name='Jamie Example' AND username='acc_0123456789abcdef0123456789abcdef'"
    if ($server.VerifiedExchanges -ne 3 -or $server.StatusReads -ne 3 -or $profileMatches -ne 1 -or
        $server.DeviceRequests -ne 0 -or $server.TrialStarts -ne 0) { throw 'Rechecking the bound account did not save its verified label independently of identity and access.' }
    Pass 'The Windows OAuth SDK delivered the profile on recheck; the connection shows the provider name, keeps its DAV login and grants no access.'

    Ui @('wait-for','Todo.Settings.Cloud.DeleteAccount','-p','IsEnabled','--value','True','-t','10000')
    Ui @('invoke','Todo.Settings.Cloud.DeleteAccount')
    Ui @('wait-for','Todo.Dialog.Cloud.DeleteAccount.Confirm','-t','10000')
    Ui @('wait-for','Todo.Dialog.Cloud.DeleteAccount.ManageSubscription')
    Ui @('invoke','Todo.Dialog.Cloud.DeleteAccount.Cancel')
    Ui @('wait-for','Todo.Dialog.Cloud.DeleteAccount.Cancel','--gone','-t','5000')
    if ($server.AccountDeletes -ne 1 -or $server.VerifiedExchanges -ne 3) { throw 'Cancelling Cloud account deletion contacted the service.' }

    $server.DifferentStatusOwner = $true
    Ui @('invoke','Todo.Settings.Cloud.DeleteAccount')
    Ui @('wait-for','Todo.Dialog.Cloud.DeleteAccount.Confirm','-t','10000')
    Ui @('invoke','Todo.Dialog.Cloud.DeleteAccount.Confirm')
    Ui @('wait-for','Todo.Settings.Cloud.Status','-p','Name','--value','verify this Cloud account','--contains','-t','75000')
    Ui @('wait-for','Todo.Settings.Cloud.DeleteAccount','-p','IsEnabled','--value','True','-t','10000')
    $links = Invoke-SuggestionsFixtureSql $database "SELECT COUNT(*) FROM lists l JOIN accounts a ON a.id=l.account_id WHERE l.uid='fixture-linked-list' AND a.username='acc_0123456789abcdef0123456789abcdef'"
    if ($server.VerifiedExchanges -ne 4 -or $server.StatusReads -ne 4 -or $server.AccountDeletes -ne 1 -or $links -ne 1) {
        throw 'A different browser identity must not delete or disconnect the linked account.'
    }
    Pass 'Switching to another Cloud identity with the same name leaves both accounts and the local link intact.'
    $server.DifferentStatusOwner = $false

    Ui @('invoke','Todo.Settings.Cloud.DeleteAccount')
    Ui @('wait-for','Todo.Dialog.Cloud.DeleteAccount.Confirm','-t','10000')
    Ui @('invoke','Todo.Dialog.Cloud.DeleteAccount.Confirm')
    Ui @('wait-for','Todo.Settings.Cloud.Status','-p','Name','--value','deleted from the server','--contains','-t','75000')
    Ui @('wait-for','Todo.Settings.Sync.ConnectedCard','--gone','-t','5000')
    Ui @('wait-for','Todo.Settings.Cloud.DeleteAccount','--gone','-t','5000')
    Ui @('wait-for','Todo.Settings.Cloud.Connect','-p','IsEnabled','--value','True','-t','5000')
    $accountsLeft = Invoke-SuggestionsFixtureSql $database "SELECT COUNT(*) FROM accounts"
    $tasksLeft = Invoke-SuggestionsFixtureSql $database "SELECT COUNT(*) FROM tasks WHERE uid='fixture-kept-task' AND is_deleted=0"
    $listsLeft = Invoke-SuggestionsFixtureSql $database "SELECT COUNT(*) FROM lists WHERE uid='fixture-linked-list' AND account_id IS NULL AND is_deleted=0"
    if ($server.VerifiedExchanges -ne 5 -or $server.StatusReads -ne 5 -or $server.AccountDeletes -ne 2 -or
        $accountsLeft -ne 0 -or $tasksLeft -ne 1 -or $listsLeft -ne 1) {
        throw "Unexpected Cloud delete outcome: exchanges=$($server.VerifiedExchanges) deletes=$($server.AccountDeletes) accounts=$accountsLeft tasks=$tasksLeft lists=$listsLeft"
    }
    Pass 'In-app Cloud account deletion calls DELETE /v1/account after browser verification and preserves local tasks and lists.'
} catch {
    $failure = $_
    try { Save-CloudFailureEvidence } catch { Write-Warning "Could not capture gate diagnostics: $($_.Exception.Message)" }
    $results.Add(@{ name = 'Cloud sign-in options'; status = 'FAIL'; detail = $failure.Exception.Message;
        heldAuthorization = $server.HeldAuthorizations; authorization = $server.Authorizations; verifiedExchange = $server.VerifiedExchanges; registrations = $server.Registrations;
        accessChecks = $server.StatusReads; lastFixtureFailure = $server.LastFailure })
    Write-Host "Synthetic broker: held=$($server.HeldAuthorizations) authorization=$($server.Authorizations) exchange=$($server.VerifiedExchanges) register=$($server.Registrations) status=$($server.StatusReads) last failure=$($server.LastFailure)"
    throw $failure
} finally {
    if ($observer) { if (!$observer.HasExited) { $observer.Kill() }; $observer.Dispose() }
    if ($appPid) { Stop-Process -Id $appPid -ErrorAction SilentlyContinue }
    $server.Dispose()
    $certificate.Dispose()
    $results | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $directory 'results.json')
}
