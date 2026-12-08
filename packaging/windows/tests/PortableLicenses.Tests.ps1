$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

$licenseCheck = Join-Path (Split-Path -Parent $PSScriptRoot) 'Test-PortableLicenses.ps1'
$tempRoot = (Resolve-Path -LiteralPath ([IO.Path]::GetTempPath())).Path
$work = Join-Path $tempRoot ('aprs-portable-licenses-' + [Guid]::NewGuid().ToString('N'))
[void][IO.Directory]::CreateDirectory($work)
$staging = Join-Path $work 'staging'
$image = Join-Path $work 'Fixture App'
$fixture = @{}

function Set-FixtureFile([string] $Path, [string] $Source, [string] $Content) {
    $file = Join-Path $work $Source
    [void][IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($file))
    [IO.File]::WriteAllText($file, $Content)
    $fixture.Add($Path, $file)
}

function Test-Archive(
    [string] $Name,
    [scriptblock] $Change = {},
    [string] $ExpectedError = '',
    [string] $DuplicateEntry = ''
) {
    $files = $fixture.Clone()
    & $Change $files
    $zip = Join-Path $work "$Name.zip"
    $archive = [IO.Compression.ZipFile]::Open($zip, [IO.Compression.ZipArchiveMode]::Create)
    try {
        foreach ($path in $files.Keys) {
            [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive, $files[$path], $path)
        }
        if ($DuplicateEntry) {
            [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive, $files[$DuplicateEntry], $DuplicateEntry)
        }
    } finally {
        $archive.Dispose()
    }

    try {
        & $licenseCheck -ArchivePath $zip -StagingDirectory $staging -ImageDirectory $image | Out-Null
    } catch {
        if (-not $ExpectedError -or -not $_.Exception.Message.StartsWith($ExpectedError)) { throw }
        Write-Output "Packaging test passed: $Name"
        return
    }
    if ($ExpectedError) { throw "Packaging test accepted invalid ZIP: $Name" }
    Write-Output "Packaging test passed: $Name"
}

try {
    Set-FixtureFile 'LICENSE' 'staging/notices/LICENSE' 'Project license'
    Set-FixtureFile 'NOTICE' 'staging/notices/NOTICE' 'Project copyright'
    Set-FixtureFile 'THIRD_PARTY_LICENSES' 'staging/notices/THIRD_PARTY_LICENSES' 'Dependency license inventory'
    Set-FixtureFile 'THIRD-PARTY.md' 'staging/notices/THIRD-PARTY.md' 'Third-party overview'
    Set-FixtureFile 'licenses/vendor.txt' 'staging/notices/licenses/vendor.txt' 'Vendor license'
    Set-FixtureFile 'licenses/TEMURIN-RUNTIME.md' 'staging/notices/licenses/TEMURIN-RUNTIME.md' 'Runtime source details'
    Set-FixtureFile 'runtime/legal/java.base/LICENSE' 'Fixture App/runtime/legal/java.base/LICENSE' 'Project license'
    Set-FixtureFile 'runtime/legal/java.desktop/LICENSE' 'Fixture App/runtime/legal/java.desktop/LICENSE' 'Project license'
    Set-FixtureFile 'README.txt' 'Fixture App/README.txt' 'Start instructions'
    Set-FixtureFile 'Fixture App.exe' 'Fixture App/Fixture App.exe' 'Launcher fixture'
    Set-FixtureFile 'app/Fixture App.cfg' 'Fixture App/app/Fixture App.cfg' 'Launcher configuration'
    Set-FixtureFile 'app/.jpackage.xml' 'Fixture App/app/.jpackage.xml' 'Packaging metadata'

    $jar = Join-Path $staging 'app-input/library.jar'
    [void][IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($jar))
    $library = [IO.Compression.ZipFile]::Open($jar, [IO.Compression.ZipArchiveMode]::Create)
    try {
        [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($library, $fixture['LICENSE'], 'META-INF/LICENSE')
        [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($library, $fixture['NOTICE'], 'META-INF/NOTICE')
    } finally {
        $library.Dispose()
    }
    $fixture.Add('app/library.jar', $jar)
    $changed = Join-Path $work 'changed.txt'
    [IO.File]::WriteAllText($changed, 'Different copyright or license text')

    Test-Archive 'preserved-distinct-notices-and-internal-copies'
    Test-Archive 'duplicate-root-entry' -DuplicateEntry 'LICENSE' -ExpectedError 'Duplicate ZIP entry: LICENSE'
    Test-Archive 'renamed-copy-under-app' { param($files) $files['app/extra.txt'] = $files['LICENSE'] } 'Duplicate loose license content (SHA-256 '
    Test-Archive 'root-license-repeated-in-central-licenses' { param($files) $files['licenses/apache.txt'] = $files['LICENSE'] } 'Duplicate loose license content (SHA-256 '
    Test-Archive 'duplicate-in-central-licenses' { param($files) $files['licenses/copy.txt'] = $files['licenses/vendor.txt'] } 'Duplicate loose license content (SHA-256 '
    Test-Archive 'distinct-extra-notice-under-app' { param($files) $files['app/extra.txt'] = $changed } 'Unexpected loose file in ZIP: app/extra.txt'
    Test-Archive 'missing-root-notice' { param($files) $files.Remove('NOTICE') } 'Missing ZIP entry: NOTICE'
    Test-Archive 'missing-central-license' { param($files) $files.Remove('licenses/vendor.txt') } 'Missing ZIP entry: licenses/vendor.txt'
    Test-Archive 'changed-central-license' { param($files) $files['licenses/vendor.txt'] = $changed } 'SHA-256 mismatch: licenses/vendor.txt'
    Test-Archive 'missing-runtime-license' { param($files) $files.Remove('runtime/legal/java.desktop/LICENSE') } 'Missing ZIP entry: runtime/legal/java.desktop/LICENSE'
    Test-Archive 'changed-library-jar' { param($files) $files['app/library.jar'] = $changed } 'SHA-256 mismatch: app/library.jar'
} finally {
    $resolvedWork = (Resolve-Path -LiteralPath $work).Path
    if ($resolvedWork -eq $work -and [IO.Path]::GetDirectoryName($resolvedWork) -eq $tempRoot.TrimEnd('\', '/')) {
        Remove-Item -LiteralPath $resolvedWork -Recurse -Force
    }
}
