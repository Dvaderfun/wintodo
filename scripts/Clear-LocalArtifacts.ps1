#requires -Version 7.0
<#
.SYNOPSIS
Lists expired Wintodo preview, verification, scratch, and UI test artifacts. Pass -Apply to remove them.
#>
[CmdletBinding(SupportsShouldProcess)]
param(
    [switch]$Apply,
    [ValidateRange(0, 3650)]
    [int]$AdHocDays = 14
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'ArtifactRetention.Common.ps1')

$checkout = Split-Path -Parent $PSScriptRoot
$gitCommon = git -C $checkout rev-parse --path-format=absolute --git-common-dir
if ($LASTEXITCODE -ne 0 -or -not $gitCommon) { throw 'Cannot locate the main checkout.' }
$mainCheckout = Split-Path -Parent $gitCommon
$previewPath = 'artifacts/dev-preview'
$artifactsPath = 'artifacts'
$uiPath = 'tests/ui/artifacts'
foreach ($scope in @(@($mainCheckout, $previewPath), @($checkout, $artifactsPath), @($checkout, $uiPath))) {
    $tracked = git -C $scope[0] ls-files -- $scope[1]
    if ($LASTEXITCODE -ne 0 -or $tracked) { throw "Cleanup requires an untracked output tree: $($scope[1])." }
}

$now = [DateTime]::UtcNow
$preview = Get-ArtifactDirectory (Join-Path $mainCheckout $previewPath)
$artifacts = Get-ArtifactDirectory (Join-Path $checkout $artifactsPath)
$ui = Get-ArtifactDirectory (Join-Path $checkout $uiPath)

function Select-ExpiredRuns($Entries, [int]$KeepCount = 3, [int]$KeepDays = 30) {
    $cutoff = $now.AddDays(-$KeepDays)
    $Entries | Sort-Object LastWriteUtc -Descending | Select-Object -Skip $KeepCount |
        Where-Object LastWriteUtc -lt $cutoff
}

function Select-ExpiredByAge($Parent, [IO.FileSystemInfo[]]$Children, [int]$Days) {
    $cutoff = $now.AddDays(-$Days)
    foreach ($child in $Children) {
        if ($Days -gt 0 -and $child.LastWriteTimeUtc -ge $cutoff) { continue }
        $entry = Get-ArtifactEntry $Parent $child.Name
        if ($entry -and $entry.LastWriteUtc -lt $cutoff) { $entry }
    }
}

$managedTopLevel = @('dev-preview', 'store-qualification', 'ci-security', 'cloud-dev',
    'android-caldav-live', 'pixel-sync', 'mobile-local')

$candidates = @(
    if ($preview -and -not (Test-Path -LiteralPath (Join-Path $preview.FullName '.keep'))) {
        $work = Get-ArtifactDirectory (Join-Path $preview.FullName 'work')
        if ($work -and -not (Test-Path -LiteralPath (Join-Path $work.FullName '.keep'))) {
            $workDirs = @(Get-ChildItem -LiteralPath $work.FullName -Directory -Force |
                Where-Object Name -cmatch '^[0-9a-f]{10}$')
            Select-ExpiredByAge $work $workDirs 3
        }

        $installers = @(foreach ($child in Get-ChildItem -LiteralPath $preview.FullName -Directory -Force) {
            if ($child.Name -cnotmatch '^(\d{1,5}(?:\.\d{1,5}){3})-([0-9a-f]{8})$' -or
                $child.Attributes -band [IO.FileAttributes]::ReparsePoint) { continue }
            $version = [version]$Matches[1]
            $commit = $Matches[2]
            $fileName = "Wintodo-DEV-$version-x64.msix"
            $receiptPath = Join-Path $child.FullName 'build.json'
            if (-not (Test-Path -LiteralPath $receiptPath -PathType Leaf)) { continue }
            if ((Get-Item -LiteralPath $receiptPath -Force).Attributes -band [IO.FileAttributes]::ReparsePoint) { continue }
            try { $receipt = Get-Content -LiteralPath $receiptPath -Raw | ConvertFrom-Json -AsHashtable }
            catch { Write-Warning "Skipping unreadable preview receipt: $receiptPath"; continue }
            if ($receipt.identity -cne 'Wintodo.Hybrid.Dev' -or $receipt.version -cne "$version" -or
                $receipt.file -cne $fileName -or $receipt.source -cnotmatch ('^' + $commit + '[0-9a-f]{32}$')) { continue }
            if (Test-Path -LiteralPath (Join-Path $child.FullName '.keep')) { continue }
            $entry = Get-ArtifactEntry $child $fileName
            if ($entry -and !$entry.Directory) {
                $entry | Add-Member -NotePropertyName Version -NotePropertyValue $version -PassThru
            }
        })
        if ($installers.Count) {
            $installed = @(Get-AppxPackage -Name 'Wintodo.Hybrid.Dev' | ForEach-Object { [version]$_.Version })
            $installers | Sort-Object Version -Descending | Select-Object -Skip 3 |
                Where-Object { $_.Version -notin $installed -and $_.LastWriteUtc -lt $now.AddDays(-7) }
        }

        $loosePreviewFiles = @(Get-ChildItem -LiteralPath $preview.FullName -File -Force |
            Where-Object { $_.Name -cne '.keep' -and $_.Name -notlike '*.keep' })
        Select-ExpiredByAge $preview $loosePreviewFiles $AdHocDays
    }

    if ($artifacts -and -not (Test-Path -LiteralPath (Join-Path $artifacts.FullName '.keep'))) {
        $storeQual = Get-ArtifactDirectory (Join-Path $artifacts.FullName 'store-qualification')
        if ($storeQual -and -not (Test-Path -LiteralPath (Join-Path $storeQual.FullName '.keep'))) {
            $qualWork = @(Get-ChildItem -LiteralPath $storeQual.FullName -Directory -Force |
                Where-Object Name -cmatch '^work-[0-9a-f]{12}$')
            Select-ExpiredByAge $storeQual $qualWork 3
        }

        $ciSec = Get-ArtifactDirectory (Join-Path $artifacts.FullName 'ci-security')
        if ($ciSec -and -not (Test-Path -LiteralPath (Join-Path $ciSec.FullName '.keep'))) {
            Select-ExpiredRuns @(foreach ($run in Get-ChildItem -LiteralPath $ciSec.FullName -Directory -Force) {
                if ($run.Name -cmatch '^[0-9a-f]{32}$') { Get-ArtifactEntry $ciSec $run.Name }
            }) 3 7
        }

        $cloudDev = Get-ArtifactDirectory (Join-Path $artifacts.FullName 'cloud-dev')
        if ($cloudDev -and -not (Test-Path -LiteralPath (Join-Path $cloudDev.FullName '.keep'))) {
            $cloudAndroid = Get-ArtifactDirectory (Join-Path $cloudDev.FullName 'android')
            if ($cloudAndroid -and -not (Test-Path -LiteralPath (Join-Path $cloudAndroid.FullName '.keep'))) {
                Select-ExpiredRuns @(foreach ($build in Get-ChildItem -LiteralPath $cloudAndroid.FullName -Directory -Force) {
                    if ($build.Name -cmatch '^production-[0-9a-f]{12}$') { Get-ArtifactEntry $cloudAndroid $build.Name }
                }) 3 7
                $regTemps = @(Get-ChildItem -LiteralPath $cloudAndroid.FullName -File -Force |
                    Where-Object Name -cmatch '^registration-[0-9a-f]{32}\.json$')
                Select-ExpiredByAge $cloudAndroid $regTemps 1
            }
            $cloudVerif = Get-ArtifactDirectory (Join-Path $cloudDev.FullName 'verification')
            if ($cloudVerif -and -not (Test-Path -LiteralPath (Join-Path $cloudVerif.FullName '.keep'))) {
                $verifItems = @(Get-ChildItem -LiteralPath $cloudVerif.FullName -Force |
                    Where-Object { $_.Name -cne '.keep' -and $_.Name -notlike '*.keep' })
                Select-ExpiredByAge $cloudVerif $verifItems 7
            }
        }

        $caldavLive = Get-ArtifactDirectory (Join-Path $artifacts.FullName 'android-caldav-live')
        if ($caldavLive -and -not (Test-Path -LiteralPath (Join-Path $caldavLive.FullName '.keep'))) {
            Select-ExpiredRuns @(foreach ($run in Get-ChildItem -LiteralPath $caldavLive.FullName -Directory -Force) {
                if ($run.Name -ceq 'venv') { continue }
                if ($run.Name -cmatch '^(univera|handoff|nextcloud|dev-cutover)-') { Get-ArtifactEntry $caldavLive $run.Name }
            }) 3 7
            $caldavLogs = @(Get-ChildItem -LiteralPath $caldavLive.FullName -File -Force |
                Where-Object Name -like '*.log')
            Select-ExpiredByAge $caldavLive $caldavLogs 7
        }

        $pixelSync = Get-ArtifactDirectory (Join-Path $artifacts.FullName 'pixel-sync')
        if ($pixelSync -and -not (Test-Path -LiteralPath (Join-Path $pixelSync.FullName '.keep'))) {
            $pixelScratch = @(Get-ChildItem -LiteralPath $pixelSync.FullName -Directory -Force |
                Where-Object Name -cmatch '^(fixture|gate-apks|chooser)-')
            Select-ExpiredByAge $pixelSync $pixelScratch 7

            $pixelLogs = @(Get-ChildItem -LiteralPath $pixelSync.FullName -File -Force |
                Where-Object Name -like '*.log')
            Select-ExpiredByAge $pixelSync $pixelLogs 7

            $pixelCutoff = $now.AddDays(-14)
            $pixelRuns = @(Get-ChildItem -LiteralPath $pixelSync.FullName -File -Force |
                Where-Object { $_.Name -cmatch '^(\d{8}T\d{6}Z)(?:-[^.]+\.(?:png|txt)|\.json)$' } |
                Group-Object { $Matches[1] } |
                ForEach-Object {
                    $entries = @(foreach ($file in $_.Group) { Get-ArtifactEntry $pixelSync $file.Name })
                    if ($entries.Count -eq $_.Group.Count -and $entries.Count -gt 0) {
                        $latest = ($entries | Sort-Object LastWriteUtc -Descending | Select-Object -First 1).LastWriteUtc
                        [pscustomobject]@{ Stamp = $_.Name; LastWriteUtc = $latest; Entries = $entries }
                    }
                })
            $pixelRuns | Sort-Object LastWriteUtc -Descending | Select-Object -Skip 3 |
                Where-Object LastWriteUtc -lt $pixelCutoff |
                ForEach-Object { $_.Entries }
        }

        $mobileLocal = Get-ArtifactDirectory (Join-Path $artifacts.FullName 'mobile-local')
        if ($mobileLocal -and -not (Test-Path -LiteralPath (Join-Path $mobileLocal.FullName '.keep'))) {
            $mobileScratch = @(Get-ChildItem -LiteralPath $mobileLocal.FullName -Force |
                Where-Object { $_.Name -cne 'sdk' -and $_.Name -cne '.keep' -and $_.Name -notlike '*.keep' })
            Select-ExpiredByAge $mobileLocal $mobileScratch $AdHocDays
        }

        $adHocItems = @(Get-ChildItem -LiteralPath $artifacts.FullName -Force |
            Where-Object {
                $_.Name -cnotin $managedTopLevel -and
                $_.Name -cne '.keep' -and
                $_.Name -notlike '*.keep' -and
                $_.Name -cnotmatch '^retention-test-[0-9a-f]{32}$'
            })
        Select-ExpiredByAge $artifacts $adHocItems $AdHocDays
    }

    if ($ui -and -not (Test-Path -LiteralPath (Join-Path $ui.FullName '.keep'))) {
        foreach ($area in Get-ChildItem -LiteralPath $ui.FullName -Directory -Force) {
            if ($area.Attributes -band [IO.FileAttributes]::ReparsePoint -or
                (Test-Path -LiteralPath (Join-Path $area.FullName '.keep'))) { continue }
            if ($area.Name -eq 'vm') {
                $logs = Get-ChildItem -LiteralPath $area.FullName -File -Force |
                    Where-Object Name -match '^(run-[a-z0-9-]+|Measure-Perf)-\d{8}-\d{6}\.log$' |
                    Group-Object { $_.Name -replace '-\d{8}-\d{6}\.log$','' }
                foreach ($gate in $logs) {
                    Select-ExpiredRuns @(foreach ($log in $gate.Group) { Get-ArtifactEntry $area $log.Name }) 3 30
                }
                continue
            }
            $runPattern = if ($area.Name -eq 'perf') {
                '^\d{8}-\d{6}$'
            } else {
                '^(?:run-(?:\d{8}-\d{6}|[0-9a-f]{32})|[0-9a-f]{32}|[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})$'
            }
            Select-ExpiredRuns @(foreach ($run in Get-ChildItem -LiteralPath $area.FullName -Directory -Force) {
                if ($run.Name -cmatch $runPattern) { Get-ArtifactEntry $area $run.Name }
            }) 3 30
        }
    }
)

$planned = 0L
$removed = 0L
foreach ($entry in $candidates) {
    $planned += $entry.Bytes
    if ($Apply -and $PSCmdlet.ShouldProcess($entry.Path, 'Remove expired local artifact')) {
        $parent = Get-ArtifactDirectory (Split-Path -Parent $entry.Path)
        if ($parent) {
            # Recheck age, pins, and links before removing anything from the preview.
            $removed += Remove-ArtifactEntry $parent (Split-Path -Leaf $entry.Path) $entry
        }
    }
    '{0,9:N1} MiB  {1}' -f ($entry.Bytes / 1MB), $entry.Path
}
'{0} candidates, {1:N2} GiB eligible; {2:N2} GiB removed (logical file sizes).' -f $candidates.Count, ($planned / 1GB), ($removed / 1GB)
