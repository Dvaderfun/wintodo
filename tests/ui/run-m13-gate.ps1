param([switch]$Aot, [switch]$ExpectUnavailableCloud)
# Local desktop input requires explicit owner permission for this session.
if ($env:WINTODO_ALLOW_LOCAL_UI -ne '1') {
    throw 'Local UI automation is disabled on this main machine. Use an isolated VM/Sandbox, or obtain owner permission for this session before setting WINTODO_ALLOW_LOCAL_UI=1. See docs/guides/testing.md.'
}


$ErrorActionPreference = "Stop"

$repositoryRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$appDirectory = Join-Path $repositoryRoot (
    "src\Wintodo.App\bin\x64\Debug\" +
    "net10.0-windows10.0.26100.0\win-x64"
)
if ($Aot) {
    $appDirectory = Join-Path $repositoryRoot "publish\aot\win-x64"
}
$artifactDirectory = Join-Path $PSScriptRoot (
    "artifacts\m13\run-" + [DateTime]::UtcNow.ToString("yyyyMMdd-HHmmss")
)
$databasePath = Join-Path $artifactDirectory "m13-gate.db"
$readyFile = Join-Path $artifactDirectory "server-ready.txt"
$clockFile = Join-Path $artifactDirectory 'clock.txt'
$traceArgs = @()
if (-not $Aot) { $traceArgs = @('--trace-file', (Join-Path $artifactDirectory 'first.trace')) }
New-Item -ItemType Directory -Force -Path $artifactDirectory | Out-Null
[IO.File]::WriteAllText($clockFile, [DateTime]::new(2026, 11, 20, 12, 0, 0).ToUniversalTime().ToString('O'))

$tcp = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, 0)
$tcp.Start()
$port = ([Net.IPEndPoint]$tcp.LocalEndpoint).Port
$tcp.Stop()
$server = Start-Process pwsh `
    -ArgumentList @(
        "-NoProfile",
        "-File",
        (Join-Path $PSScriptRoot "m13-caldav-server.ps1"),
        "-Port",
        "$port",
        "-ReadyFile",
        $readyFile
    ) `
    -RedirectStandardError (Join-Path $artifactDirectory 'fixture-stderr.txt') `
    -WindowStyle Hidden `
    -PassThru

try {
    $startup = [Diagnostics.Stopwatch]::StartNew()
    while (!(Test-Path -LiteralPath $readyFile)) {
        if ($server.HasExited) { throw "The loopback fixture exited during startup ($($server.ExitCode)); see fixture-stderr.txt." }
        if ($startup.Elapsed.TotalSeconds -ge 60) { throw 'The loopback fixture did not become ready within 60 seconds.' }
        Start-Sleep -Milliseconds 100
    }

    $launch = winapp run $appDirectory `
        --detach `
        --json `
        -- `
        --database-path $databasePath --clock-file $clockFile @traceArgs |
        ConvertFrom-Json
    if ($LASTEXITCODE -ne 0 -or -not $launch.ProcessId) {
        throw "Wintodo M13 gate launch failed."
    }

    $appPid = [int]$launch.ProcessId
    try {
        if (!$Aot) {
            # The shell can publish its window before the composer accepts focus. Wait for
            # the observed interactive frame, not just the scheduled first paint.
            $trace = Join-Path $artifactDirectory 'first.trace'
            $deadline = [DateTime]::UtcNow.AddSeconds(120)
            do {
                if ((Test-Path -LiteralPath $trace) -and (Select-String -LiteralPath $trace -Pattern '^WINTODO_PERF_INTERACTIVE_MS=' -Quiet)) { break }
                if (!(Get-Process -Id $appPid -ErrorAction SilentlyContinue)) { throw 'The guest app exited before its interactive frame.' }
                if ([DateTime]::UtcNow -ge $deadline) { throw 'The guest app never reported an interactive frame.' }
                Start-Sleep -Milliseconds 200
            } while ($true)
        }
        & (Join-Path $PSScriptRoot "m13-sync.ps1") `
            -AppPid $appPid `
            -ServerPort $port `
            -AppDirectory $appDirectory `
            -DatabasePath $databasePath `
            -ClockFile $clockFile `
            -VerifyTimers:(-not $Aot) `
            -ExpectUnavailableCloud:$ExpectUnavailableCloud `
            -ArtifactDirectory $artifactDirectory
        if ($LASTEXITCODE -ne 0) {
            throw "M13 UI gate failed."
        }
    } finally {
        Stop-Process -Id $appPid -ErrorAction SilentlyContinue
    }
} finally {
    Stop-Process -Id $server.Id -ErrorAction SilentlyContinue
}

Write-Host "M13 UI gate: PASS"
Write-Host "Artifacts: $artifactDirectory"
