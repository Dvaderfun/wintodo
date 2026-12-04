param([switch]$CompleteLayoutOnly)
$ErrorActionPreference='Stop'
$repo = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$layout = Join-Path $repo 'artifacts\cloud-signin-ui-pilot'
$registration = Join-Path $repo 'tests\fixtures\cloud\windows-broker-dispatch.json'
if (!$CompleteLayoutOnly) {
    & dotnet build (Join-Path $repo 'src\Wintodo.App\Wintodo.csproj') -p:Platform=x64 -p:WindowsAppSDKSelfContained=true `
        "-p:WintodoCloudRegistrationFile=$registration" "-p:OutDir=$layout/" -warnaserror -m:1 -nr:false -nologo
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}
# A separate OutDir keeps the ordinary package untouched. MSBuild's recipe
# references static package assets in the source tree and the NuGet cache;
# a loose layout copied into another machine must contain those assets itself.
$recipe = [xml](Get-Content -LiteralPath (Join-Path $layout 'Wintodo.build.appxrecipe') -Raw)
foreach ($entry in $recipe.SelectNodes('//*[local-name()="AppxPackagedFile"]')) {
    $dest = [IO.Path]::GetFullPath((Join-Path $layout $entry.PackagePath))
    if (!$dest.StartsWith($layout + '\', [StringComparison]::OrdinalIgnoreCase)) { throw 'Invalid recipe package path.' }
    if (!(Test-Path -LiteralPath $dest)) {
        [void](New-Item -ItemType Directory -Path (Split-Path -Parent $dest) -Force)
        Copy-Item -LiteralPath $entry.Include -Destination $dest
    }
}
if ((Get-FileHash -LiteralPath $registration).Hash -ne (Get-FileHash -LiteralPath (Join-Path $layout 'Assets\WintodoCloud.json')).Hash) { throw 'Wrong broker fixture.' }

# Only the guest's synthetic layout carries this test observer; no app dependency or release asset.
$vswhere = Join-Path ${env:ProgramFiles(x86)} 'Microsoft Visual Studio/Installer/vswhere.exe'
$vsroot = & $vswhere -latest -products '*' -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath
if (!$vsroot) { throw 'The existing x64 C++ build tools are required for the UIA notification check.' }
& (Join-Path $vsroot 'Common7/Tools/Launch-VsDevShell.ps1') -Arch amd64 -HostArch amd64 -SkipAutomaticLocation | Out-Null
$probeDirectory = New-Item -ItemType Directory -Force -Path (Join-Path $layout 'UiGate')
$probe = Join-Path $probeDirectory.FullName 'CloudStatusNotification.exe'
$obj = Join-Path $repo 'artifacts/CloudStatusNotification.obj'
& cl.exe /nologo /std:c++20 /EHsc /MT /W4 /WX (Join-Path $PSScriptRoot 'CloudStatusNotification.cpp') "/Fo:$obj" "/Fe:$probe" /link ole32.lib user32.lib
if ($LASTEXITCODE -ne 0) { throw 'Cloud notification observer failed to compile.' }
