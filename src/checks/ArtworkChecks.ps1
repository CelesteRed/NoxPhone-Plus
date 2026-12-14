# Run with Windows PowerShell. No media sessions or devices are queried.
$ErrorActionPreference = 'Stop'
$path = Join-Path $PSScriptRoot '../main/resources/assets/phone/nowplaying.ps1'
$source = Get-Content -Raw -LiteralPath $path
$start = $source.IndexOf('Add-Type')
$end = $source.IndexOf('$mgr =')
if ($start -lt 0 -or $end -lt $start) { throw 'Missing WinRT initialization' }
. ([scriptblock]::Create($source.Substring($start, $end - $start)))
$tokens = $errors = $null
$ast = [System.Management.Automation.Language.Parser]::ParseInput($source, [ref]$tokens, [ref]$errors)
if ($errors.Count) { throw 'Script parse failed' }
foreach ($name in @('Art','Read-PhoneArtwork')) {
    $definition = $ast.Find({param($node) $node -is [System.Management.Automation.Language.FunctionDefinitionAst] -and $node.Name -eq $name}, $true)
    . ([scriptblock]::Create($definition.Extent.Text))
}
$null = [Windows.Storage.Streams.InMemoryRandomAccessStream, Windows.Storage.Streams, ContentType = WindowsRuntime]
$null = [Windows.Storage.Streams.RandomAccessStreamReference, Windows.Storage.Streams, ContentType = WindowsRuntime]
foreach ($size in @(0, 32768, 4194305)) {
    $mock = [Windows.Storage.Streams.InMemoryRandomAccessStream]::new()
    $io = [System.IO.WindowsRuntimeStreamExtensions]::AsStream($mock)
    try {
        $io.SetLength($size)
        if ($size -gt 0) { $io.WriteByte(45); $io.Flush() }
        $reference = [Windows.Storage.Streams.RandomAccessStreamReference]::CreateFromStream($mock)
        $r = Art @{Thumbnail = $reference}
        if ($size -eq 32768) {
            $bytes = [Convert]::FromBase64String($r)
            if ($bytes[0] -ne 45 -or $bytes.Length -ne $size) { throw "Wrong artwork bytes $($bytes.Length), first $($bytes[0]), want $size" }
        } elseif ($r) { throw 'Artwork bounds failed' }
        "PASS WinRT fixture $size bytes"
    } finally {
        $io.Dispose()
    }
}
