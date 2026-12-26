#requires -Version 7.4
<#
.SYNOPSIS
Build unsigned x64 and ARM64 Wintodo MSIXs for a restricted Microsoft Store flight.
Uses a fresh copy of the committed app for each architecture. Does not install,
sign, submit packages, create products, or start a purchase.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][version]$PackageVersion,
    [string]$Python = 'py',
    [string[]]$PythonArgs = @('-3.13')
)

$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
if ($PackageVersion.Major -lt 1 -or $PackageVersion.Revision -ne 0 -or
    $PackageVersion.Major -gt 65535 -or $PackageVersion.Minor -gt 65535 -or $PackageVersion.Build -gt 65535) {
    throw 'Choose a four-part Store flight version M.m.b.0 with 16-bit components.'
}
if ($env:WintodoCloudRegistrationFile -or $env:WintodoStoreQualification -or $env:WintodoStoreRelease -or $env:DefineConstants) {
    throw 'Unset ambient registration, Store build flags and DefineConstants. The helper selects them itself.'
}

$repo = Split-Path -Parent $PSScriptRoot
$inputs = @('src', '.editorconfig', 'Directory.Build.props', 'Directory.Build.targets', 'Directory.Packages.props',
    'global.json', 'NuGet.Config', 'scripts/Build-CloudStoreQualification.ps1',
    'scripts/Prepare-CloudRegistration.py', 'scripts/Test-ReleasePackage.py', 'scripts/Test-ReleasePrivacy.py',
    'scripts/windowsappsdk-2.7.0-vendor-profile.json')
$dirty = git -C $repo status --porcelain --untracked-files=all -- @inputs
if ($dirty) { throw 'Commit the app and qualification build inputs first. Uncommitted inputs cannot be used.' }
$revision = (git -C $repo rev-parse HEAD).Trim()
$base = Join-Path $repo 'artifacts/store-qualification'
$dest = Join-Path $base "$PackageVersion-$($revision.Substring(0,12))"
if (Test-Path -LiteralPath $dest) { throw "That qualified build already exists: $dest" }
$work = Join-Path $base ('work-' + [guid]::NewGuid().ToString('N').Substring(0,12))
$null = New-Item -ItemType Directory -Path $work
$review = Join-Path $work 'verified'
$null = New-Item -ItemType Directory -Path $review
$source = Join-Path $work 'source.zip'
git -C $repo archive --format=zip "--output=$source" $revision -- @inputs

$identity = '47371DermenzhyStudio.Wintodo'
$publisher = 'CN=03D194EC-2260-464A-80F9-EF22C07F62D0'
$registration = Join-Path $work 'WintodoCloud.json'
$packages = @()
$originalPath = $env:PATH
try {
    # Prefer the repo's pinned SDK installation when supplied on this machine.
    $toolset = Join-Path $repo 'artifacts/toolset/dotnet'
    if (Test-Path -LiteralPath (Join-Path $toolset 'dotnet.exe')) { $env:PATH = "$toolset;$env:PATH" }
    $vs = Join-Path ([Environment]::GetFolderPath('ProgramFilesX86')) 'Microsoft Visual Studio/Installer'
    $env:PATH = "$vs;$env:PATH"
    foreach ($arch in 'x64','ARM64') {
        $stage = Join-Path $work $arch
        Expand-Archive -LiteralPath $source -DestinationPath $stage
        Push-Location -LiteralPath $stage
        try {
            $manifest = Join-Path $stage 'src/Wintodo.App/Package.appxmanifest'
            $xml = [xml]::new()
            $xml.PreserveWhitespace = $true
            $xml.Load($manifest)
            $id = $xml.DocumentElement.Identity
            if ($id.GetAttribute('Name') -cne $identity -or $id.GetAttribute('Publisher') -cne $publisher) {
                throw 'The source manifest does not have the Wintodo Partner Center identity.'
            }
            if ($PackageVersion -le [version]$id.GetAttribute('Version')) {
                throw 'The reserved flight version must be newer than the checked-in public package.'
            }
            # Only the version in this private source copy changes. No source manifest or DEV identity is rewritten.
            $id.SetAttribute('Version', $PackageVersion.ToString())
            $xml.Save($manifest)
            if ($arch -eq 'x64') {
                & $Python @PythonArgs scripts/Prepare-CloudRegistration.py --production-dev windows --output $registration
            }
            $project = 'src/Wintodo.App/Wintodo.csproj'
            $rid = "win-$($arch.ToLowerInvariant())"
            $props = @("Platform=$arch",'Configuration=Release','PublishAot=true','SelfContained=true',
                'WindowsAppSDKSelfContained=true','PublishTrimmed=true','PublishReadyToRun=false',
                'TreatWarningsAsErrors=true','RestoreLockedMode=true','WintodoStoreQualification=true',
                "WintodoCloudRegistrationFile=$registration")
            $msbuild = $props | ForEach-Object { "-p:$_" }
            $defines = ((& dotnet msbuild $project @msbuild '-getProperty:DefineConstants') -join '').Split(';')
            if ('WINTODO_STORE_QUALIFICATION' -cnotin $defines -or 'WINTODO_CLOUD_REGISTRATION' -cnotin $defines -or
                'WINTODO_STORE_BILLING' -cnotin $defines -or 'WINTODO_STORE_RELEASE' -cin $defines -or
                'WINTODO_PRIVATE_PREVIEW' -cin $defines) { throw 'Wrong symbols for Store qualification.' }
            & dotnet restore $project -r $rid @msbuild --locked-mode -p:NuGetAudit=true -p:NuGetAuditMode=all -warnaserror
            # Resolve the CLI from the reviewed NuGet restore, as in shipping CI.
            $versions = [xml](Get-Content -Raw -LiteralPath 'Directory.Packages.props')
            $tool = @($versions.Project.ItemGroup.PackageVersion | Where-Object Include -eq 'Microsoft.Windows.SDK.BuildTools.WinApp')
            if ($tool.Count -ne 1) { throw 'Expected one pinned WinApp package.' }
            $assets = Get-Content -Raw -LiteralPath 'src/Wintodo.App/obj/project.assets.json' | ConvertFrom-Json -AsHashtable
            $cli = @($assets.packageFolders.Keys | ForEach-Object {
                Join-Path $_ "microsoft.windows.sdk.buildtools.winapp/$($tool[0].Version)/tools/win-x64/winapp.exe"
            } | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1)
            if ($cli.Count -ne 1) { throw 'The restored WinApp CLI is missing.' }
            $name = "Wintodo-StoreQualification-$PackageVersion-$arch.msix"
            $package = Join-Path $review $name
            $pack = @('package',$project,'--arch',$arch.ToLowerInvariant(),'--no-sign','--self-contained','--no-restore')
            foreach ($value in $props) { $pack += @('-p',$value) }
            & $cli[0] @pack --output $package
            $report = Join-Path $review "$arch-structure.json"
            & $Python @PythonArgs scripts/Test-ReleasePackage.py $package --architecture $arch --output $report --expected-identity $identity --expected-publisher $publisher --expected-version $PackageVersion.ToString() --store-qualification-registration $registration
            $privacy = Join-Path $review "$arch-privacy.json"
            & $Python @PythonArgs scripts/Test-ReleasePrivacy.py $package --private-root $repo --private-root $stage --require-architecture $arch --output $privacy
            $packages += [ordered]@{file=$name; architecture=$arch; sha256=(Get-FileHash -LiteralPath $package -Algorithm SHA256).Hash.ToLowerInvariant()}
        } finally { Pop-Location }
    }
    [ordered]@{purpose='restricted-store-qualification'; source=$revision; version=$PackageVersion.ToString();
        identity=$identity; publisher=$publisher; registrationSha256=(Get-FileHash -LiteralPath $registration).Hash.ToLowerInvariant();
        packages=$packages} | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath (Join-Path $review 'build.json') -Encoding utf8NoBOM
    # A single directory rename exposes both inspected files only after all checks pass. Never replace an older release.
    [IO.Directory]::Move($review, $dest)
    Write-Output "Verified qualification artifacts: $dest"
} finally {
    $env:PATH = $originalPath
    # The generated work directory contains no user inputs; never follow a substituted path during cleanup.
    $resolved = (Resolve-Path -LiteralPath $work).Path
    $parent = (Resolve-Path -LiteralPath $base).Path
    if ([IO.Path]::GetDirectoryName($resolved) -eq $parent -and [IO.Path]::GetFileName($resolved) -cmatch '^work-[0-9a-f]{12}$' -and
        !((Get-Item -LiteralPath $resolved).Attributes -band [IO.FileAttributes]::ReparsePoint) -and
        !(Get-ChildItem -LiteralPath $resolved -Recurse -Force -Attributes ReparsePoint | Select-Object -First 1)) {
        Remove-Item -LiteralPath $resolved -Recurse -Force
    } else { Write-Warning "Unexpected scratch path retained for review: $work" }
}
