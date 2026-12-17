# Run through Invoke-VmGate with -Include tests/ui/artifacts/schema-guard/seed-v10.db.
# M13 owns its own DAV fixture/database; the schema gate copies its synthetic seed.
if ($env:WINTODO_ALLOW_LOCAL_UI -ne '1') { throw 'Run the safe sync UI gates in WintodoTest.' }
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false # collect both child exit codes even if the first fails
$results = foreach ($gate in 'run-m13-gate.ps1', 'run-schema-guard-gate.ps1') {
    Write-Host "Starting $gate"
    & pwsh -NoProfile -File (Join-Path $PSScriptRoot $gate) | Out-Host
    $code = $LASTEXITCODE
    Write-Host "$gate exit=$code"
    [pscustomobject]@{ gate = $gate; exitCode = $code }
}
$directory = Join-Path $PSScriptRoot ('artifacts\safe-sync\' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $directory -Force | Out-Null
$results | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $directory 'results.json')
if (@($results | Where-Object exitCode -ne 0).Count) { exit 1 }
