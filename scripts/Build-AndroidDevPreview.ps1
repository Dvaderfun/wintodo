#requires -Version 7.0
[CmdletBinding()]
param(
    [string]$Python = 'py',
    [string[]]$PythonArgs = @('-3.13')
)

$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$mobile = Join-Path $repo 'mobile'
$output = Join-Path $repo 'artifacts/cloud-dev/android'
$null = New-Item -ItemType Directory -Force -Path $output
$registrationPath = Join-Path $output ("registration-" + [guid]::NewGuid().ToString('N') + ".json")
try {
    & $Python @PythonArgs (Join-Path $PSScriptRoot 'Prepare-CloudRegistration.py') --production-dev android --output $registrationPath
    if ($LASTEXITCODE -ne 0) { throw 'Could not verify the production Android DEV registration.' }
    $registration = Get-Content -Raw -LiteralPath $registrationPath | ConvertFrom-Json
    $origin = $registration.ApiOrigin.TrimEnd('/')
    $clientId = $registration.ClientId
    $scope = $registration.Scope

    $properties = @('-PwintodoDeviceSyncGate=false', "-PwintodoCloudIssuer=$origin",
        "-PwintodoCloudOrigin=$origin", "-PwintodoCloudClientId=$clientId", "-PwintodoCloudScope=$scope")
    Push-Location -LiteralPath $mobile
    try {
        & .\gradlew.bat @properties :androidApp:assembleDebug
        if ($LASTEXITCODE -ne 0) { throw "Android DEV build failed ($LASTEXITCODE)." }
    } finally { Pop-Location }

    $generated = Join-Path $mobile 'androidApp/build/generated/source/buildConfig/debug/com/univera/wintodo/BuildConfig.java'
    $buildConfig = Get-Content -Raw -LiteralPath $generated
    $expected = @{ CLOUD_ISSUER=$origin; CLOUD_ORIGIN=$origin; CLOUD_CLIENTID=$clientId; CLOUD_SCOPE=$scope }
    foreach ($field in $expected.Keys) {
        if (!$buildConfig.Contains(('{0} = "{1}";' -f $field,$expected[$field]))) {
            throw "Android DEV build did not use the selected registration ($field)."
        }
    }
    $apkDirectory = Join-Path $mobile 'androidApp/build/outputs/apk/debug'
    $metadata = Get-Content -Raw -LiteralPath (Join-Path $apkDirectory 'output-metadata.json') | ConvertFrom-Json
    if ($metadata.applicationId -cne 'com.univera.wintodo.debug' -or
        @($metadata.elements).Count -ne 1 -or $metadata.elements[0].outputFile -ne 'androidApp-debug.apk') {
        throw 'Unexpected APK metadata; the DEV package must keep the existing Debug identity.'
    }
    $apk = Join-Path $apkDirectory 'androidApp-debug.apk'
    $sha256 = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()
    $dest = Join-Path $output ("production-" + $sha256.Substring(0,12))
    $null = New-Item -ItemType Directory -Force -Path $dest
    Copy-Item -LiteralPath $apk -Destination $dest
    [ordered]@{applicationId=$metadata.applicationId;cloudTarget='production';cloudOrigin=$origin;
        cloudClientId=$clientId;sha256=$sha256} | ConvertTo-Json |
        Set-Content -LiteralPath (Join-Path $dest 'build.json') -Encoding utf8NoBOM
    Write-Output "Built: $(Join-Path $dest 'androidApp-debug.apk')"
} finally {
    if (Test-Path -LiteralPath $registrationPath) { Remove-Item -LiteralPath $registrationPath }
}
