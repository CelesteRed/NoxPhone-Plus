param([string]$OriginalJar = "")
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$target = Join-Path $PSScriptRoot 'original\noxphone-1.18.2.jar'
if ($OriginalJar) {
    $source = (Resolve-Path $OriginalJar).Path
    if ($source -ne $target) { Copy-Item -LiteralPath $source -Destination $target }
}
if (!(Test-Path $target)) { throw 'Pass -OriginalJar with the path to your original NoxPhone JAR.' }
$expected = ((Get-Content 'reference\original.sha256' -Raw).Trim() -split '\s+')[0]
if ((Get-FileHash $target -Algorithm SHA256).Hash.ToLowerInvariant() -ne $expected) { throw 'Wrong original JAR (SHA-256 mismatch).' }
if (!(Get-Command java -ErrorAction SilentlyContinue)) { throw 'Install a JDK 21 and configure JAVA_HOME/PATH first.' }
if (!(Get-Command javac -ErrorAction SilentlyContinue)) { throw 'A full JDK, not just Java runtime, is required.' }
$cache = Join-Path $PSScriptRoot 'tools-cache'
$gradle = Join-Path $cache 'gradle-9.2.1\bin\gradle.bat'
if (!(Test-Path $gradle)) {
    New-Item -ItemType Directory -Force $cache | Out-Null
    $zip = Join-Path $cache 'gradle-9.2.1-bin.zip'
    $url = 'https://services.gradle.org/distributions/gradle-9.2.1-bin.zip'
    Invoke-WebRequest -Uri $url -OutFile $zip
    $checksum = (Invoke-RestMethod -Uri "$url.sha256").Trim()
    if ((Get-FileHash $zip -Algorithm SHA256).Hash.ToLowerInvariant() -ne $checksum.ToLowerInvariant()) { throw 'Gradle checksum mismatch.' }
    Expand-Archive $zip -DestinationPath $cache -Force
}
& $gradle wrapper --gradle-version 9.2.1
if ($LASTEXITCODE -ne 0) { throw 'Gradle wrapper setup failed.' }
& $gradle '-Precover' recoverSource
if ($LASTEXITCODE -ne 0) { throw 'Recovery failed. Show the output to Codex; do not start feature work yet.' }
Write-Host 'Recovery completed. Next run .\gradlew.bat build; fix decompiler errors before adding features.'
