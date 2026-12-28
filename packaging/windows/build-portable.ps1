param(
    [Parameter(Mandatory = $true)] [string] $RuntimeSourceArchive,
    [switch] $Offline,
    [ValidateRange(1, 999)] [int] $ReleaseCandidate
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem

function Assert-ReleaseJar([string] $Path, [string] $Module, [string[]] $Resources = @()) {
    $jar = [IO.Compression.ZipFile]::OpenRead($Path)
    try {
        foreach ($entry in $jar.Entries) {
            $name = $entry.FullName
            if ($name.EndsWith('/') -or $name -cmatch '^runlevel/aprs/(?:[^/]+/)*[^/]+\.class$') { continue }
            if ($name -cin @('META-INF/MANIFEST.MF', "META-INF/runlevel.aprs_$Module.kotlin_module") -or $name -cin $Resources) { continue }
            throw "Unexpected release JAR entry in $Module`: $name"
        }
    } finally {
        $jar.Dispose()
    }
}

$appName = 'RUNLEVEL LABS Packet Monitor'
$runtimeVersion = '21.0.13.1+2'
$sourceName = 'OpenJDK21U-jdk-sources_21.0.13.1_2.tar.gz'
$sourceHash = '427e3eaec042f61c93258b5a42c86f3ddbad45a2ba95132dd4a3e3c07414bc8c'
$source = (Resolve-Path -LiteralPath $RuntimeSourceArchive).Path
if ((Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash -ne $sourceHash) {
    throw 'Die Prüfsumme des Temurin-Quellarchivs stimmt nicht.'
}
if ($env:OS -ne 'Windows_NT' -or -not $env:JAVA_HOME) {
    throw "Für den Build JAVA_HOME auf Eclipse Temurin $runtimeVersion für Windows x64 setzen."
}
$jdk = (Resolve-Path -LiteralPath $env:JAVA_HOME).Path
$release = Get-Content -Raw -LiteralPath (Join-Path $jdk 'release')
if ($release -notmatch ('(?m)^IMPLEMENTOR_VERSION="Temurin-' + [regex]::Escape($runtimeVersion) + '"\r?$') -or
    $release -notmatch '(?m)^OS_ARCH="x86_64"\r?$' -or $release -notmatch '(?m)^OS_NAME="Windows"\r?$') {
    throw "Eclipse Temurin $runtimeVersion für Windows x64 erforderlich."
}

$project = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).Path
$licenseCheck = Join-Path $PSScriptRoot 'Test-PortableLicenses.ps1'
& (Join-Path $PSScriptRoot 'tests/PortableLicenses.Tests.ps1')
Push-Location -LiteralPath $project
try {
    $gradleArgs = @('--console=plain', '--warning-mode', 'all', 'clean', 'build', 'stageWindowsApp')
    if ($Offline) { $gradleArgs = @('--offline') + $gradleArgs }
    & (Join-Path $project 'gradlew.bat') @gradleArgs
    if ($LASTEXITCODE -ne 0) { throw "Gradle-Build fehlgeschlagen (Exitcode $LASTEXITCODE)." }

    $staging = Join-Path $project 'build/windows/staging'
    $appInput = Join-Path $staging 'app-input'
    $unexpectedInput = Get-ChildItem -LiteralPath $appInput -Force | Where-Object { $_.PSIsContainer -or $_.Extension -ne '.jar' }
    if ($unexpectedInput) { throw ('jpackage-Eingabe enthaelt Dateien ausserhalb des JAR-Klassenpfads: ' + ($unexpectedInput.Name -join ', ')) }
    $jar = Get-ChildItem -LiteralPath $appInput -Filter 'runlevel-aprs-desktop-*.jar' | Select-Object -First 1
    if ($jar.Name -notmatch '^runlevel-aprs-desktop-(([0-9]+\.[0-9]+\.[0-9]+)(-RC[1-9][0-9]{0,2})?)\.jar$') {
        throw 'Die Versionsnummer konnte nicht aus der Anwendungs-JAR gelesen werden.'
    }
    $version = $Matches[1]
    $windowsVersion = $Matches[2]
    $candidate = $Matches[3]
    if ($PSBoundParameters.ContainsKey('ReleaseCandidate')) {
        if ($candidate -cne "-RC$ReleaseCandidate") {
            throw 'ReleaseCandidate does not match gradle/version.properties.'
        }
        $candidate = "-RC$ReleaseCandidate"
    }
    $packageVersion = "$windowsVersion$candidate"
    # Only the app's public assets may accompany its compiled code in the portable distribution.
    $releaseResources = @(
        'geo/places.tsv.gz', 'version.properties'
        'web/app.js', 'web/desktop-controls.js', 'web/tool-windows.js', 'web/i18n.js', 'web/index.html'
        'web/map-preferences.js', 'web/map-view.js', 'web/messages-view.js', 'web/navigation.svg', 'web/own-station.js'
        'web/place-search.js', 'web/sonde-charts.js', 'web/sonde-map.js', 'web/sondes-view.js'
        'web/station-details.js', 'web/station-format.js', 'web/station-sidebar.js', 'web/style.css'
        'web/branding/runlevel-labs-logo.png', 'web/locales/de.js', 'web/locales/en.js'
        'web/symbols/aircraft.svg', 'web/symbols/boat.svg', 'web/symbols/computer.svg', 'web/symbols/digipeater.svg', 'web/symbols/item.svg'
        'web/symbols/object.svg', 'web/symbols/portable.svg', 'web/symbols/station.svg', 'web/symbols/vehicle.svg', 'web/symbols/weather.svg'
        'web/vendor/leaflet/LICENSE', 'web/vendor/leaflet/leaflet.css', 'web/vendor/leaflet/leaflet.js'
        'web/vendor/leaflet/images/layers-2x.png', 'web/vendor/leaflet/images/layers.png'
        'web/vendor/leaflet/images/marker-icon-2x.png', 'web/vendor/leaflet/images/marker-icon.png', 'web/vendor/leaflet/images/marker-shadow.png'
    )
    Assert-ReleaseJar $jar.FullName 'runlevel-aprs-desktop' $releaseResources
    Assert-ReleaseJar (Join-Path $appInput "aprs-decoder-$version.jar") 'aprs-decoder'

    $dest = Join-Path $project 'build/windows/image'
    $portable = (New-Item -ItemType Directory -Force -Path (Join-Path $project 'build/windows/portable')).FullName
    & (Join-Path $jdk 'bin/jpackage.exe') --type app-image --name $appName `
        --vendor 'RUNLEVEL LABS' --description "Desktop-Leitstelle für APRS-IS $packageVersion" `
        --copyright '© 2026 RUNLEVEL LABS · DH9RAM · Application Apache-2.0 · OpenJDK launcher see runtime/legal' `
        --icon (Join-Path $PSScriptRoot 'runlevel-labs.ico') `
        --input $appInput --dest $dest --app-version $windowsVersion `
        --main-jar $jar.Name --main-class 'runlevel.aprs.MainKt' `
        --java-options '-Drunlevel.aprs.portableDataDir=$BINDIR/data'
    if ($LASTEXITCODE -ne 0) { throw "jpackage fehlgeschlagen (Exitcode $LASTEXITCODE)." }

    $image = Join-Path $dest $appName
    # Windows 10/11 supplies the UCRT. The user obtains the x64 MSVC runtime from Microsoft.
    $runtimeBin = Join-Path $image 'runtime/bin'
    $microsoftRuntime = '^(?:api-ms-win-(?:core|crt)-.+|(?:msvcp|vcruntime)140(?:_[^.]+)?|ucrtbase)\.dll$'
    Get-ChildItem -LiteralPath $runtimeBin -File -Filter '*.dll' |
        Where-Object { $_.Name -match $microsoftRuntime } |
        ForEach-Object { Remove-Item -LiteralPath $_.FullName }

    $notices = Join-Path $staging 'notices'
    Get-ChildItem -LiteralPath $notices | Copy-Item -Destination $image -Recurse
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'README.txt') -Destination $image
    # Numeric Windows version, full candidate identifier in the archive name.
    $zipName = ($appName -replace ' ', '-') + "-$packageVersion-Public-Windows-x64-Portable.zip"
    $zip = Join-Path $portable $zipName
    $pendingZip = Join-Path $dest "$zipName.pending"
    try {
        [IO.Compression.ZipFile]::CreateFromDirectory($image, $pendingZip, [IO.Compression.CompressionLevel]::Optimal, $false)
        & $licenseCheck -ArchivePath $pendingZip -StagingDirectory $staging -ImageDirectory $image
        Move-Item -LiteralPath $pendingZip -Destination $zip
    } finally {
        if (Test-Path -LiteralPath $pendingZip) { Remove-Item -LiteralPath $pendingZip }
    }
    $runtimeSource = Join-Path $portable $sourceName
    Copy-Item -LiteralPath $source -Destination $runtimeSource
    foreach ($file in @($zip, $runtimeSource)) {
        $hash = (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash.ToLowerInvariant()
        $checksum = "$file.sha256"
        "$hash  $([IO.Path]::GetFileName($file))" | Set-Content -LiteralPath $checksum -Encoding ascii
        $recorded = ((Get-Content -Raw -LiteralPath $checksum) -split '\s+')[0]
        if ($recorded -ne (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash) {
            throw "Die Prüfsummendatei stimmt nicht: $file"
        }
        Write-Output "$file ($((Get-Item -LiteralPath $file).Length) Bytes) SHA-256 $hash"
    }
} finally {
    Pop-Location
}
