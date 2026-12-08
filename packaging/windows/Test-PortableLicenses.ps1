param(
    [Parameter(Mandatory = $true)] [string] $ArchivePath,
    [Parameter(Mandatory = $true)] [string] $StagingDirectory,
    [Parameter(Mandatory = $true)] [string] $ImageDirectory
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem

function Get-ArchiveEntryHash($Entry) {
    $stream = $Entry.Open()
    try { (Get-FileHash -InputStream $stream -Algorithm SHA256).Hash }
    finally { $stream.Dispose() }
}

function Assert-ArchiveFile($Entries, [string] $Path, [string] $Source) {
    if (-not $Entries.ContainsKey($Path)) { throw "Missing ZIP entry: $Path" }
    $expectedHash = (Get-FileHash -LiteralPath $Source -Algorithm SHA256).Hash
    if ((Get-ArchiveEntryHash $Entries[$Path]) -ne $expectedHash) {
        throw "SHA-256 mismatch: $Path"
    }
}

$appName = Split-Path -Leaf $ImageDirectory
$appInput = Join-Path $StagingDirectory 'app-input'
$notices = (Get-Item -LiteralPath (Join-Path $StagingDirectory 'notices')).FullName
$runtimeLegal = (Get-Item -LiteralPath (Join-Path $ImageDirectory 'runtime/legal')).FullName
$packageFiles = @{
    'README.txt' = $true
    'app/.jpackage.xml' = $true
}
$packageFiles["$appName.exe"] = $true
$packageFiles["app/$appName.cfg"] = $true
$expectedNotices = @{}
foreach ($file in Get-ChildItem -LiteralPath $notices -File -Recurse -Force) {
    $path = $file.FullName.Substring($notices.Length + 1).Replace('\', '/')
    $expectedNotices.Add($path, $file.FullName)
}
foreach ($path in @('LICENSE', 'NOTICE', 'THIRD_PARTY_LICENSES', 'THIRD-PARTY.md', 'licenses/TEMURIN-RUNTIME.md')) {
    if (-not $expectedNotices.ContainsKey($path)) { throw "Missing staged notice: $path" }
}

$archive = [IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $ArchivePath).Path)
try {
    $entries = @{}
    foreach ($entry in $archive.Entries) {
        $path = $entry.FullName.Replace('\', '/')
        if ($path.EndsWith('/')) { continue }
        if ($entries.ContainsKey($path)) { throw "Duplicate ZIP entry: $path" }
        $entries.Add($path, $entry)
    }

    # Compare complete JARs so their original notices are preserved without unpacking them.
    foreach ($jar in Get-ChildItem -LiteralPath $appInput -Filter '*.jar' -File -Force) {
        $path = "app/$($jar.Name)"
        Assert-ArchiveFile $entries $path $jar.FullName
        $packageFiles.Add($path, $true)
    }

    # Every remaining loose file is a notice. Accept equal content inside the runtime and JARs.
    $pathsByHash = @{}
    $loosePaths = @($entries.Keys | Where-Object { $_ -notlike 'runtime/*' -and -not $packageFiles.ContainsKey($_) } | Sort-Object)
    foreach ($path in $loosePaths) {
        $hash = Get-ArchiveEntryHash $entries[$path]
        if ($pathsByHash.ContainsKey($hash)) {
            throw "Duplicate loose license content (SHA-256 $hash): $($pathsByHash[$hash]) and $path"
        }
        $pathsByHash.Add($hash, $path)
    }
    foreach ($path in $loosePaths) {
        if (-not $expectedNotices.ContainsKey($path)) { throw "Unexpected loose file in ZIP: $path" }
    }
    foreach ($path in $expectedNotices.Keys) {
        Assert-ArchiveFile $entries $path $expectedNotices[$path]
    }

    $runtimeNotices = @(Get-ChildItem -LiteralPath $runtimeLegal -File -Recurse -Force)
    if (-not $runtimeNotices) { throw 'No runtime notices in the jpackage image.' }
    foreach ($file in $runtimeNotices) {
        $path = $file.FullName.Substring($runtimeLegal.Length + 1).Replace('\', '/')
        Assert-ArchiveFile $entries "runtime/legal/$path" $file.FullName
    }
    Write-Output "Portable ZIP license check passed ($($loosePaths.Count) loose notices, $($runtimeNotices.Count) runtime notices)."
} finally {
    $archive.Dispose()
}
