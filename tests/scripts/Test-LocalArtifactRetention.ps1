#requires -Version 7.0
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
. (Join-Path $repo 'scripts/ArtifactRetention.Common.ps1')
$testRoot = Get-ArtifactDirectory (Join-Path $repo 'artifacts')
if (!$testRoot) {
    $null = New-Item -ItemType Directory -Path (Join-Path $repo 'artifacts')
    $testRoot = Get-ArtifactDirectory (Join-Path $repo 'artifacts')
}
$testName = 'retention-test-' + [guid]::NewGuid().ToString('N')
$testRepo = Join-Path $testRoot.FullName $testName
$old = [DateTime]::UtcNow.AddDays(-45)

function Get-AppxPackage($Name) {
    if ($Name -cne 'Wintodo.Hybrid.Dev') { throw 'Unexpected package lookup.' }
    [pscustomobject]@{ Version = [version]'1.0.1.1' }
}

function Write-Fixture([string]$Relative, [string]$Contents = 'fixture') {
    $path = Join-Path $testRepo $Relative
    $null = [IO.Directory]::CreateDirectory((Split-Path -Parent $path))
    [IO.File]::WriteAllText($path, $Contents)
}

function Set-FixtureTime([string[]]$Relatives, [DateTime]$UtcTime) {
    foreach ($relative in $Relatives) {
        (Get-Item -LiteralPath (Join-Path $testRepo $relative) -Force).LastWriteTimeUtc = $UtcTime
    }
}

function Require-Path([string]$Relative, [bool]$Present) {
    if ((Test-Path -LiteralPath (Join-Path $testRepo $Relative)) -ne $Present) {
        throw "Expected present=${Present}: $Relative"
    }
}

try {
    $null = New-Item -ItemType Directory -Path (Join-Path $testRepo 'scripts')
    git -C $testRepo init -q
    if ($LASTEXITCODE -ne 0) { throw 'Fixture Git initialization failed.' }
    Copy-Item -LiteralPath @((Join-Path $repo 'scripts/Clear-LocalArtifacts.ps1'),
        (Join-Path $repo 'scripts/ArtifactRetention.Common.ps1')) -Destination (Join-Path $testRepo 'scripts')
    $cleanup = Join-Path $testRepo 'scripts/Clear-LocalArtifacts.ps1'

    foreach ($number in 1..5) {
        $revision = "1.0.1.$number"
        $commit = ('{0:x8}' -f $number)
        $folder = "artifacts/dev-preview/$revision-$commit"
        $file = "Wintodo-DEV-$revision-x64.msix"
        Write-Fixture "$folder/$file"
        Write-Fixture "$folder/build.json" (@{ identity = 'Wintodo.Hybrid.Dev'; version = $revision;
            file = $file; source = $commit + ('1' * 32) } | ConvertTo-Json -Compress)
        Write-Fixture "tests/ui/artifacts/sample/run-2026100${number}-010203/results.json"
        Write-Fixture "tests/ui/artifacts/vm/run-sample-gate-2026100${number}-010203.log"
        Write-Fixture ("artifacts/ci-security/{0:x32}/report.json" -f $number)
        Write-Fixture ("artifacts/cloud-dev/android/production-{0:x12}/androidApp-debug.apk" -f $number)
        Write-Fixture "artifacts/android-caldav-live/univera-run0000${number}/data.txt"
        Write-Fixture "artifacts/pixel-sync/2026100${number}T010203Z.json"
        Write-Fixture "artifacts/pixel-sync/2026100${number}T010203Z-settings.png"
        Write-Fixture ("tests/ui/artifacts/bare-guid/{0:x32}/results.json" -f $number)
    }
    Write-Fixture 'artifacts/dev-preview/work/012345678a/old-build.bin'
    Write-Fixture 'artifacts/dev-preview/work/012345678b/recent-build.bin'
    Write-Fixture 'artifacts/dev-preview/work/012345678c/pinned.bin'
    Write-Fixture 'artifacts/dev-preview/work/012345678c/.keep'
    Write-Fixture 'artifacts/dev-preview/work/012345678d/nested/build.bin'
    Write-Fixture 'artifacts/store-qualification/work-0123456789ab/stage.bin'
    Write-Fixture 'artifacts/store-qualification/1.0.2.0-0123456789ab/build.json'
    Write-Fixture 'artifacts/cloud-dev/verification/old-verif/build.bin'
    Write-Fixture 'artifacts/android-caldav-live/venv/Scripts/python.exe'
    Write-Fixture 'artifacts/android-caldav-live/old.log'
    Write-Fixture 'artifacts/pixel-sync/chooser-old/app.apk'
    Write-Fixture 'artifacts/mobile-local/sdk/platform-tools/adb.exe'
    Write-Fixture 'artifacts/mobile-local/avd/pixel.img'
    Write-Fixture 'artifacts/adhoc-old/scratch.bin'
    Write-Fixture 'artifacts/adhoc-recent/scratch.bin'
    Write-Fixture 'artifacts/adhoc-pinned/preserve.bin'
    Write-Fixture 'artifacts/adhoc-pinned/.keep'
    Write-Fixture 'tests/ui/artifacts/sample/seed.db'
    Write-Fixture 'tests/ui/artifacts/sample/run-20261001-010203/.keep'
    Write-Fixture 'tests/ui/artifacts/vm/run-sample-gate-20261001-010203.log.keep'
    Write-Fixture 'tests/ui/artifacts/vm/PERF-20261001-010203.md'
    Write-Fixture 'junction-target/preserve.bin'

    foreach ($item in Get-ChildItem -LiteralPath $testRepo -Recurse) {
        if ($item.FullName -match '[\\/]artifacts[\\/]') { $item.LastWriteTimeUtc = $old }
    }
    foreach ($number in 1..5) {
        $stamp = $old.AddDays($number)
        $hex32 = '{0:x32}' -f $number
        $hex12 = '{0:x12}' -f $number
        Set-FixtureTime @(
            "tests/ui/artifacts/sample/run-2026100${number}-010203",
            "tests/ui/artifacts/sample/run-2026100${number}-010203/results.json",
            "tests/ui/artifacts/vm/run-sample-gate-2026100${number}-010203.log",
            "artifacts/ci-security/$hex32",
            "artifacts/ci-security/$hex32/report.json",
            "artifacts/cloud-dev/android/production-$hex12",
            "artifacts/cloud-dev/android/production-$hex12/androidApp-debug.apk",
            "artifacts/android-caldav-live/univera-run0000${number}",
            "artifacts/android-caldav-live/univera-run0000${number}/data.txt",
            "artifacts/pixel-sync/2026100${number}T010203Z.json",
            "artifacts/pixel-sync/2026100${number}T010203Z-settings.png",
            "tests/ui/artifacts/bare-guid/$hex32",
            "tests/ui/artifacts/bare-guid/$hex32/results.json"
        ) $stamp
    }
    Set-FixtureTime @('artifacts/dev-preview/work/012345678b/recent-build.bin', 'artifacts/adhoc-recent/scratch.bin') ([DateTime]::UtcNow)
    $junctionParent = Join-Path $testRepo 'artifacts/dev-preview/work/012345678d'
    $junction = Join-Path $junctionParent 'link'
    $null = New-Item -ItemType Junction -Path $junction -Target (Join-Path $testRepo 'junction-target')
    (Get-Item -LiteralPath $junctionParent).LastWriteTimeUtc = $old

    # Six entries (one pinned) leave two older, unpinned entries eligible per area.
    Write-Fixture 'tests/ui/artifacts/sample/run-20260930-010203/results.json'
    Write-Fixture 'tests/ui/artifacts/vm/run-sample-gate-20260930-010203.log'
    Set-FixtureTime @(
        'tests/ui/artifacts/sample/run-20260930-010203',
        'tests/ui/artifacts/sample/run-20260930-010203/results.json',
        'tests/ui/artifacts/vm/run-sample-gate-20260930-010203.log'
    ) $old.AddDays(-1)

    $expired = @(
        'artifacts/dev-preview/work/012345678a',
        'artifacts/dev-preview/1.0.1.2-00000002/Wintodo-DEV-1.0.1.2-x64.msix',
        'artifacts/store-qualification/work-0123456789ab',
        ('artifacts/ci-security/{0:x32}' -f 1),
        ('artifacts/ci-security/{0:x32}' -f 2),
        ('artifacts/cloud-dev/android/production-{0:x12}' -f 1),
        ('artifacts/cloud-dev/android/production-{0:x12}' -f 2),
        'artifacts/cloud-dev/verification/old-verif',
        'artifacts/android-caldav-live/univera-run00001',
        'artifacts/android-caldav-live/univera-run00002',
        'artifacts/android-caldav-live/old.log',
        'artifacts/pixel-sync/chooser-old',
        'artifacts/pixel-sync/20261001T010203Z.json',
        'artifacts/pixel-sync/20261001T010203Z-settings.png',
        'artifacts/pixel-sync/20261002T010203Z.json',
        'artifacts/pixel-sync/20261002T010203Z-settings.png',
        'artifacts/mobile-local/avd',
        'artifacts/adhoc-old',
        'tests/ui/artifacts/sample/run-20260930-010203',
        'tests/ui/artifacts/sample/run-20261002-010203',
        'tests/ui/artifacts/vm/run-sample-gate-20260930-010203.log',
        'tests/ui/artifacts/vm/run-sample-gate-20261002-010203.log',
        ('tests/ui/artifacts/bare-guid/{0:x32}' -f 1),
        ('tests/ui/artifacts/bare-guid/{0:x32}' -f 2)
    )
    $retained = @(
        'artifacts/dev-preview/work/012345678b',
        'artifacts/dev-preview/work/012345678c',
        'artifacts/dev-preview/work/012345678d',
        'junction-target/preserve.bin',
        'artifacts/dev-preview/1.0.1.1-00000001/Wintodo-DEV-1.0.1.1-x64.msix',
        'artifacts/dev-preview/1.0.1.2-00000002/build.json',
        'artifacts/dev-preview/1.0.1.3-00000003/Wintodo-DEV-1.0.1.3-x64.msix',
        'artifacts/store-qualification/1.0.2.0-0123456789ab/build.json',
        ('artifacts/ci-security/{0:x32}/report.json' -f 3),
        ('artifacts/cloud-dev/android/production-{0:x12}/androidApp-debug.apk' -f 3),
        'artifacts/android-caldav-live/venv/Scripts/python.exe',
        'artifacts/android-caldav-live/univera-run00003/data.txt',
        'artifacts/pixel-sync/20261003T010203Z.json',
        'artifacts/mobile-local/sdk/platform-tools/adb.exe',
        'artifacts/adhoc-recent/scratch.bin',
        'artifacts/adhoc-pinned/preserve.bin',
        'tests/ui/artifacts/sample/run-20261001-010203/results.json',
        'tests/ui/artifacts/sample/seed.db',
        'tests/ui/artifacts/sample/run-20261003-010203/results.json',
        'tests/ui/artifacts/vm/run-sample-gate-20261001-010203.log',
        'tests/ui/artifacts/vm/PERF-20261001-010203.md',
        ('tests/ui/artifacts/bare-guid/{0:x32}/results.json' -f 3)
    )

    $expectedCount = $expired.Count
    foreach ($mode in @(@{}, @{ Apply = $true; WhatIf = $true })) {
        $report = & $cleanup @mode -WarningAction SilentlyContinue
        if ($report[-1] -notmatch "^$expectedCount candidates,") {
            throw "Unexpected cleanup plan (expected $expectedCount): $($report[-1])"
        }
        foreach ($path in $expired) { Require-Path $path $true }
    }
    $null = & $cleanup -Apply -WarningAction SilentlyContinue
    foreach ($path in $expired) { Require-Path $path $false }
    foreach ($path in $retained) { Require-Path $path $true }
    $again = @(& $cleanup -WarningAction SilentlyContinue)
    if ($again[-1] -notmatch '^0 candidates,') { throw "Cleanup should be idempotent: $($again[-1])" }

    git -C $testRepo add -- 'tests/ui/artifacts/sample/seed.db'
    if ($LASTEXITCODE -ne 0) { throw 'Could not stage the fixture seed.' }
    try {
        $null = & $cleanup -Apply
        throw 'Expected refusal to clean a tracked output tree.'
    } catch {
        if ($_ -notmatch 'Cleanup requires an untracked output tree') { throw }
    }
    Write-Output 'Local artifact retention passed.'
} finally {
    if ($junction -and (Test-Path -LiteralPath $junction)) { [IO.Directory]::Delete($junction) }
    $null = Remove-ArtifactEntry $testRoot $testName
}
