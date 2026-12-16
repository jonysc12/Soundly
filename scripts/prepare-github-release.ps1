[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [string]$Apk,
    [string]$AndroidSdk = $env:ANDROID_HOME
)

$ErrorActionPreference = 'Stop'
if (-not $AndroidSdk) {
    $AndroidSdk = Join-Path $env:LOCALAPPDATA 'Android/Sdk'
}
$buildTools = Get-ChildItem -LiteralPath (Join-Path $AndroidSdk 'build-tools') -Directory |
    Where-Object {
        $_.Name -match '^\d+\.\d+\.\d+$' -and
        (Test-Path -LiteralPath (Join-Path $_.FullName 'apksigner.bat')) -and
        (Test-Path -LiteralPath (Join-Path $_.FullName 'aapt2.exe'))
    } |
    Sort-Object { [version]$_.Name } -Descending |
    Select-Object -First 1
if (-not $buildTools) {
    throw 'Install Android SDK Build Tools or pass -AndroidSdk with the SDK path.'
}

$source = (Resolve-Path -LiteralPath $Apk).Path
$badging = & (Join-Path $buildTools.FullName 'aapt2.exe') dump badging $source
if ($LASTEXITCODE -ne 0) {
    throw 'Could not read the APK metadata.'
}
$package = @($badging | Where-Object { $_ -like 'package:*' })[0]
if ($package -notmatch "^package: name='com\.soundly' versionCode='([1-9][0-9]*)' versionName='([0-9][A-Za-z0-9.+-]{0,63})'") {
    throw 'Expected a com.soundly APK with a positive versionCode and a release versionName such as 2.1.'
}
$versionCode = $Matches[1]
$tag = "v$($Matches[2])"
if ($package -match "\bsplit='" -or ($badging -contains 'application-debuggable')) {
    throw 'Generate a signed, non-debuggable APK for the full app.'
}

& (Join-Path $buildTools.FullName 'apksigner.bat') verify $source
if ($LASTEXITCODE -ne 0) {
    throw 'Sign the APK with the Soundly release key before preparing it.'
}

$outputDirectory = Join-Path (Split-Path -Parent $PSScriptRoot) "build/github-release/$tag"
$null = New-Item -ItemType Directory -Path $outputDirectory -Force
$destination = Join-Path $outputDirectory "Soundly-$versionCode.apk"
if ($source -ne $destination) {
    Copy-Item -LiteralPath $source -Destination $destination -Force
}

[pscustomobject]@{
    Tag = $tag
    Apk = $destination
    Sha256 = (Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash.ToLowerInvariant()
}
