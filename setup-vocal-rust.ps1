# Prepare the Rust targets used by app/src/main/cpp/CMakeLists.txt.
param([switch]$AssembleDebug)
$ErrorActionPreference = 'Stop'
$targets = @('aarch64-linux-android', 'armv7-linux-androideabi')
$toolchainHome = Join-Path $PSScriptRoot '.soundly-rust'
$toolchains = Join-Path $toolchainHome 'rustup/toolchains'
$cargoBase = if ($env:CARGO_HOME) { $env:CARGO_HOME } else { Join-Path $env:USERPROFILE '.cargo' }

function Test-AndroidRust([string]$compiler) {
    if (!$compiler -or !(Test-Path -LiteralPath $compiler)) { return $false }
    foreach ($target in $targets) {
        $libDir = & $compiler --print target-libdir --target $target 2>$null
        if ($LASTEXITCODE -ne 0 -or !$libDir -or !(Test-Path -LiteralPath $libDir)) { return $false }
    }
    return $true
}

$compiler = Get-ChildItem -Path $toolchains -Directory -Filter 'stable-*' -ErrorAction SilentlyContinue |
    ForEach-Object { Join-Path $_.FullName 'bin/rustc.exe' } |
    Where-Object { Test-AndroidRust $_ } |
    Select-Object -First 1
if (!$compiler) { $compiler = Join-Path $cargoBase 'bin/rustc.exe' }
if (!(Test-AndroidRust $compiler)) {
    $rustup = Join-Path $cargoBase 'bin/rustup.exe'
    if (!(Test-Path -LiteralPath $rustup)) {
        $installed = Get-Command rustup.exe -ErrorAction SilentlyContinue
        if ($installed) { $rustup = $installed.Source }
    }

    $previousCargoHome = $env:CARGO_HOME
    $previousRustupHome = $env:RUSTUP_HOME
    try {
        $env:CARGO_HOME = Join-Path $toolchainHome 'cargo'
        $env:RUSTUP_HOME = Join-Path $toolchainHome 'rustup'
        if (!(Test-Path -LiteralPath $rustup)) {
            $rustup = Join-Path $env:CARGO_HOME 'bin/rustup.exe'
        }
        if (!(Test-Path -LiteralPath $rustup)) {
            $uri = 'https://static.rust-lang.org/rustup/dist/x86_64-pc-windows-msvc/rustup-init.exe'
            $installer = Join-Path ([IO.Path]::GetTempPath()) ('soundly-rustup-' + [guid]::NewGuid() + '.exe')
            $hashFile = "$installer.sha256"
            try {
                Invoke-WebRequest -UseBasicParsing -Uri "$uri.sha256" -OutFile $hashFile
                $checksum = ((Get-Content -LiteralPath $hashFile -Raw).Trim() -split '\s+')[0]
                Invoke-WebRequest -UseBasicParsing -Uri $uri -OutFile $installer
                if ((Get-FileHash -Algorithm SHA256 -LiteralPath $installer).Hash -ne $checksum) {
                    throw 'Rust installer checksum mismatch.'
                }
                & $installer -y --profile minimal --default-toolchain none --no-modify-path
                if ($LASTEXITCODE -ne 0) { throw 'Rustup installation failed.' }
            } finally {
                if (Test-Path -LiteralPath $installer) { Remove-Item -LiteralPath $installer }
                if (Test-Path -LiteralPath $hashFile) { Remove-Item -LiteralPath $hashFile }
            }
        }
        & $rustup toolchain install stable --profile minimal --target ($targets -join ',') --no-self-update
        if ($LASTEXITCODE -ne 0) { throw 'Could not install Rust and the Android standard libraries.' }
    } finally {
        $env:CARGO_HOME = $previousCargoHome
        $env:RUSTUP_HOME = $previousRustupHome
    }
}
if ($AssembleDebug) {
    Push-Location $PSScriptRoot
    try {
        & .\gradlew.bat :app:assembleDebug
        if ($LASTEXITCODE -ne 0) { throw 'Soundly debug build failed.' }
    } finally { Pop-Location }
}
