# Prepara los APK firmados para GitHub Releases. -Apk acepta un archivo o la carpeta donde Android Studio los deja
# (app/release). El universal es obligatorio: es el unico que entienden las versiones ya instaladas.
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

$aapt = Join-Path $buildTools.FullName 'aapt2.exe'
$apksigner = Join-Path $buildTools.FullName 'apksigner.bat'
$supportedAbis = 'arm64-v8a', 'armeabi-v7a'

$sources = @(if (Test-Path -LiteralPath $Apk -PathType Container) {
    Get-ChildItem -LiteralPath $Apk -Filter '*.apk' -File
} else {
    Get-Item -LiteralPath $Apk
})
if (-not $sources) {
    throw "There are no APK files in $Apk."
}

$apks = foreach ($file in $sources) {
    $badging = & $aapt dump badging $file.FullName
    if ($LASTEXITCODE -ne 0) {
        throw "Could not read the metadata of $($file.Name)."
    }
    $package = @($badging | Where-Object { $_ -like 'package:*' })[0]
    if ($package -notmatch "^package: name='com\.soundly' versionCode='([1-9][0-9]*)' versionName='([0-9][A-Za-z0-9.+-]{0,63})'") {
        throw "$($file.Name): expected a com.soundly APK with a positive versionCode and a release versionName such as 2.1."
    }
    $versionCode = $Matches[1]
    $versionName = $Matches[2]
    if ($package -match "\bsplit='" -or ($badging -contains 'application-debuggable')) {
        throw "$($file.Name): generate a signed, non-debuggable APK for the full app."
    }

    $signature = & $apksigner verify --print-certs $file.FullName
    if ($LASTEXITCODE -ne 0) {
        throw "Sign $($file.Name) with the Soundly release key before preparing it."
    }

    $nativeLine = @($badging | Where-Object { $_ -match '^(alt-)?native-code:' }) -join ' '
    $abis = @([regex]::Matches($nativeLine, "'([^']+)'") | ForEach-Object { $_.Groups[1].Value } | Where-Object { $_ -in $supportedAbis })
    if (-not $abis) {
        throw "$($file.Name) does not contain native code for $($supportedAbis -join ' or ')."
    }
    [pscustomobject]@{
        Path = $file.FullName
        VersionCode = $versionCode
        VersionName = $versionName
        Signer = @($signature | Where-Object { $_ -match 'certificate SHA-256 digest: ' } | ForEach-Object { ($_ -split 'digest: ')[1] }) -join ','
        # Vacio en el APK universal.
        Abi = if ($abis.Count -eq 1) { $abis[0] } else { '' }
    }
}

if (@($apks | Select-Object VersionCode, VersionName, Signer -Unique).Count -ne 1) {
    throw 'All the APK files must have the same version and signing key.'
}
if (@($apks | Group-Object Abi | Where-Object Count -gt 1)) {
    throw 'There is more than one APK for the same architecture.'
}
if (-not ($apks | Where-Object { -not $_.Abi })) {
    throw 'The universal APK is missing. Installed versions can only update with it.'
}

$tag = "v$($apks[0].VersionName)"
$outputDirectory = Join-Path (Split-Path -Parent $PSScriptRoot) "build/github-release/$tag"
$null = New-Item -ItemType Directory -Path $outputDirectory -Force
foreach ($item in $apks | Sort-Object Abi) {
    $suffix = if ($item.Abi) { "-$($item.Abi)" } else { '' }
    $destination = Join-Path $outputDirectory "Soundly-$($item.VersionCode)$suffix.apk"
    if ($item.Path -ne $destination) {
        Copy-Item -LiteralPath $item.Path -Destination $destination -Force
    }
    [pscustomobject]@{
        Tag = $tag
        Apk = $destination
        Sha256 = (Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash.ToLowerInvariant()
    }
}
