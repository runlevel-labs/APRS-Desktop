param(
    [Parameter(Mandatory = $true)] [string] $RuntimeSourceArchive,
    [switch] $Offline
)

$ErrorActionPreference = 'Stop'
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
Push-Location -LiteralPath $project
try {
    $gradleArgs = @('--console=plain', '--warning-mode', 'all', 'clean', 'build', 'stageWindowsApp')
    if ($Offline) { $gradleArgs = @('--offline') + $gradleArgs }
    & (Join-Path $project 'gradlew.bat') @gradleArgs
    if ($LASTEXITCODE -ne 0) { throw "Gradle-Build fehlgeschlagen (Exitcode $LASTEXITCODE)." }

    $input = Join-Path $project 'build/windows/app-input'
    $jar = Get-ChildItem -LiteralPath $input -Filter 'runlevel-aprs-desktop-*.jar' | Select-Object -First 1
    if ($jar.Name -notmatch '^runlevel-aprs-desktop-([0-9]+\.[0-9]+\.[0-9]+)\.jar$') {
        throw 'Die Versionsnummer konnte nicht aus der Anwendungs-JAR gelesen werden.'
    }
    $version = $Matches[1]
    $dest = Join-Path $project 'build/windows/image'
    $portable = (New-Item -ItemType Directory -Force -Path (Join-Path $project 'build/windows/portable')).FullName
    & (Join-Path $jdk 'bin/jpackage.exe') --type app-image --name $appName `
        --vendor 'RUNLEVEL LABS' --description 'Desktop-Leitstelle für APRS-Empfang' `
        --copyright '© 2026 Runlevel Labs · DH9RAM · Apache-2.0' `
        --icon (Join-Path $PSScriptRoot 'runlevel-labs.ico') `
        --input $input --dest $dest --app-version $version `
        --main-jar $jar.Name --main-class 'runlevel.aprs.MainKt'
    if ($LASTEXITCODE -ne 0) { throw "jpackage fehlgeschlagen (Exitcode $LASTEXITCODE)." }

    $image = Join-Path $dest $appName
    # Windows 10/11 supplies the UCRT. The user obtains the x64 MSVC runtime from Microsoft.
    $runtimeBin = Join-Path $image 'runtime/bin'
    $microsoftRuntime = '^(?:api-ms-win-(?:core|crt)-.+|(?:msvcp|vcruntime)140(?:_[^.]+)?|ucrtbase)\.dll$'
    Get-ChildItem -LiteralPath $runtimeBin -File -Filter '*.dll' |
        Where-Object { $_.Name -match $microsoftRuntime } |
        ForEach-Object { Remove-Item -LiteralPath $_.FullName }

    foreach ($entry in @('LICENSE', 'NOTICE', 'THIRD_PARTY_LICENSES', 'THIRD-PARTY.md', 'licenses')) {
        Copy-Item -LiteralPath (Join-Path $input $entry) -Destination $image -Recurse
    }
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'README.txt') -Destination $image
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'TEMURIN-RUNTIME.md') -Destination (Join-Path $image 'licenses')
    $zipName = ($appName -replace ' ', '-') + "-$version-Windows-x64-Portable.zip"
    $zip = Join-Path $portable $zipName
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    [IO.Compression.ZipFile]::CreateFromDirectory($image, $zip, [IO.Compression.CompressionLevel]::Optimal, $false)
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
