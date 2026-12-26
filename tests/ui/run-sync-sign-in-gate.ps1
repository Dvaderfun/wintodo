param([string]$ConfiguredLayout = 'artifacts\cloud-signin-ui-pilot', [switch]$ConfiguredOnly)
if ($env:WINTODO_ALLOW_LOCAL_UI -ne '1' -or
    (Get-ItemPropertyValue 'HKLM:\SOFTWARE\Microsoft\Virtual Machine\Guest\Parameters' VirtualMachineName -ErrorAction SilentlyContinue) -cne 'WintodoTest') {
    throw 'Run the two-package sign-in gate in WintodoTest.'
}
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false
$root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
if (!$ConfiguredOnly) {
    if (Test-Path -LiteralPath (Join-Path $root 'src\Wintodo.App\bin\x64\Debug\net10.0-windows10.0.26100.0\win-x64\Assets\WintodoCloud.json')) {
        throw 'Expected an ordinary Debug package with no Cloud registration.'
    }
    & pwsh -NoProfile -File (Join-Path $PSScriptRoot 'run-m13-gate.ps1') -ExpectUnavailableCloud
    $ordinary = $LASTEXITCODE
}
& pwsh -NoProfile -File (Join-Path $PSScriptRoot 'cloud-broker-dispatch.ps1') -AppDirectory (Join-Path $root $ConfiguredLayout)
$configured = $LASTEXITCODE
if ($ConfiguredOnly) {
    Write-Host "Configured Cloud dispatch exit=$configured (ordinary M13 was not requested)"
    exit $configured
}
Write-Host "Ordinary M13 exit=$ordinary; configured Cloud dispatch exit=$configured"
if ($ordinary -ne 0 -or $configured -ne 0) { exit 1 }
