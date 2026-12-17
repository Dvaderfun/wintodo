# Check availability only. This guest has no Store test account and makes no purchases.
param([Parameter(Mandatory)][string]$QualificationLayout)
$ErrorActionPreference = 'Stop'
if ($env:WINTODO_ALLOW_LOCAL_UI -ne '1' -or
    (Get-ItemPropertyValue 'HKLM:\SOFTWARE\Microsoft\Virtual Machine\Guest\Parameters' VirtualMachineName -ErrorAction SilentlyContinue) -cne 'WintodoTest') {
    throw 'Run this gate in WintodoTest with Invoke-VmGate.ps1.'
}
$root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$ordinary = Join-Path $root 'src\Wintodo.App\bin\x64\Debug\net10.0-windows10.0.26100.0\win-x64'
$qualifying = Join-Path $root $QualificationLayout
if (Test-Path -LiteralPath (Join-Path $ordinary 'Assets/WintodoCloud.json')) { throw 'Expected the unconfigured ordinary layout.' }
$asset = Get-Content -LiteralPath (Join-Path $qualifying 'Assets/WintodoCloud.json') -Raw | ConvertFrom-Json
if ($asset.ApiOrigin.TrimEnd('/') -cne 'https://wintodo.univera.app' -or $asset.ClientId -cne 'wintodo-production-windows') {
    throw 'Expected the Windows production registration in the qualification layout.'
}
$run = New-Item -ItemType Directory -Path (Join-Path $PSScriptRoot ('artifacts\store-qualification\' + [guid]::NewGuid().ToString('N')))
$labels = [ordered]@{
    Restore = 'Restore a Microsoft Store purchase'
    Subscribe = 'See subscription options'
    Manage = 'Manage renewal in your Microsoft account'
}
function Ui([int]$target, [string[]]$arguments) {
    & winapp ui @arguments -a $target | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "winapp ui failed: $($arguments -join ' ')" }
}
foreach ($mode in 'ordinary', 'qualification') {
    $layout = if ($mode -eq 'ordinary') { $ordinary } else { $qualifying }
    $db = Join-Path $run.FullName "$mode.db"
    $launch = winapp run $layout --detach --json -- --database-path $db | ConvertFrom-Json
    if ($LASTEXITCODE -ne 0 -or !$launch.ProcessId) { throw "Could not launch the $mode layout." }
    $target = [int]$launch.ProcessId
    try {
        Ui $target @('wait-for','Todo.Nav.Settings','-t','60000')
        Ui $target @('invoke','Todo.Nav.Settings')
        Ui $target @('wait-for','Todo.Settings.Sync.Configure','-p','IsEnabled','--value','True','-t','10000')
        foreach ($key in $labels.Keys) {
            $id = "Todo.Settings.Cloud.Store.$key"
            if ($mode -eq 'ordinary') { Ui $target @('wait-for',$id,'--gone','-t','3000') }
            else {
                Ui $target @('wait-for',$id,'-p','Name','--value',$labels[$key],'-t','6000')
                Ui $target @('wait-for',$id,'-p','IsEnabled','--value','True','-t','3000')
            }
        }
        Write-Host "PASS: $mode Store control visibility; no sign-in, commerce or renewal control invoked."
    } finally { Stop-Process -Id $target -ErrorAction SilentlyContinue }
}
