# From a Rust 1.87.0 shell, pass the unmodified crates.io archive for nnnoiseless 0.5.2.
param([Parameter(Mandatory)][string]$Archive)
$ErrorActionPreference = 'Stop'
$archivePath = (Resolve-Path -LiteralPath $Archive).Path
if ((Get-FileHash -LiteralPath $archivePath).Hash -ne '805d5964d1e7a0006a7fdced7dae75084d66d18b35f1dfe81bd76929b1f8da0c') {
    throw 'Unexpected nnnoiseless crate'
}
$work = Join-Path $PSScriptRoot "../../tools-cache/build-nn-$([guid]::NewGuid())"
New-Item -ItemType Directory -Path $work | Out-Null
tar -xf $archivePath -C $work
if ($LASTEXITCODE) { throw 'Extraction failed' }
Push-Location "$work/nnnoiseless-0.5.2"
try {
    Copy-Item "$PSScriptRoot/Cargo.toml","$PSScriptRoot/Cargo.lock" . -Force
    # The optional model file loader requires Unix file descriptors. Only use the built-in model.
    $source = Get-Content src/capi.rs -Raw
    $source = $source.Substring(0, $source.IndexOf('/// Load a custom model')).Replace('use libc::FILE;', '').Replace('use std::fs::File;', '').Replace('use std::io::Read;', '')
    [IO.File]::WriteAllText((Resolve-Path src/capi.rs).Path, $source)
    cargo build --locked --release --features capi
    if ($LASTEXITCODE) { throw 'Native build failed' }
    Get-ChildItem target/release -File | Where-Object Extension -In '.dll','.so','.dylib' | Get-FileHash
} finally {
    Pop-Location
}
