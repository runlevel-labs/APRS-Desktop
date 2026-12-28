[CmdletBinding(DefaultParameterSetName = 'Start')]
param(
    [Parameter(ParameterSetName = 'Check')]
    [switch]$Check,

    [Parameter(ParameterSetName = 'Build')]
    [switch]$Build
)

function Get-Jdk21FromJava {
    param([string]$Java)

    if (-not (Test-Path -LiteralPath $Java -PathType Leaf -ErrorAction SilentlyContinue)) {
        return
    }

    $details = (& $Java '-XshowSettings:properties' '-version' 2>&1 | ForEach-Object { [string]$_ }) -join "`n"
    if ($LASTEXITCODE -ne 0 -or $details -notmatch '(?m)^\s*java\.specification\.version = 21\r?$') {
        return
    }

    # A PATH entry may be a shim. Use the JDK location reported by Java itself.
    $installation = [regex]::Match($details, '(?m)^\s*java\.home = ([^\r\n]+)')
    $version = [regex]::Match($details, '(?m)^\s*java\.version = ([^\r\n]+)')
    if (-not $installation.Success -or -not $version.Success) {
        return
    }

    $jdkRoot = $installation.Groups[1].Value
    $javac = "$jdkRoot\bin\javac.exe"
    if (-not (Test-Path -LiteralPath "$jdkRoot\bin\java.exe" -PathType Leaf) -or
        -not (Test-Path -LiteralPath $javac -PathType Leaf)) {
        return
    }
    $compilerVersion = & $javac -version 2>&1
    if ($LASTEXITCODE -eq 0 -and ($compilerVersion -join "`n") -match '(?m)^javac 21(?:[.\-+]|\r?$)') {
        [PSCustomObject]@{ Home = $jdkRoot; Version = $version.Groups[1].Value }
    }
}

function Find-Jdk21 {
    if ($env:JAVA_HOME) {
        $configuredHome = $env:JAVA_HOME.Trim().Trim('"')
        if ($configuredHome) {
            $jdk = Get-Jdk21FromJava "$configuredHome\bin\java.exe"
            if ($jdk) { return $jdk }
        }
        Write-Host 'Hinweis: JAVA_HOME verweist auf kein lauffähiges JDK 21. Suche nach einer vorhandenen Installation.'
    }

    foreach ($command in (Get-Command java.exe -CommandType Application -All -ErrorAction SilentlyContinue)) {
        $jdk = Get-Jdk21FromJava $command.Source
        if ($jdk) { return $jdk }
    }

    $searchRoots = @(
        "$env:USERPROFILE\.jdks"
        "$env:USERPROFILE\.gradle\jdks"
    )
    if ($env:GRADLE_USER_HOME) {
        $searchRoots += "$env:GRADLE_USER_HOME\jdks"
    }
    foreach ($parent in @($env:ProgramFiles, ${env:ProgramFiles(x86)}, "$env:LOCALAPPDATA\Programs")) {
        if (-not $parent) { continue }
        foreach ($vendor in @('Eclipse Adoptium', 'Java', 'Microsoft', 'BellSoft', 'Amazon Corretto', 'Zulu')) {
            $searchRoots += "$parent\$vendor"
        }
    }

    foreach ($root in $searchRoots) {
        foreach ($installation in (Get-ChildItem -LiteralPath $root -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending)) {
            $jdk = Get-Jdk21FromJava "$($installation.FullName)\bin\java.exe"
            if ($jdk) { return $jdk }
        }
    }

    Get-Jdk21FromJava "$env:ProgramFiles\Android\Android Studio\jbr\bin\java.exe"
}

function Stop-Launcher {
    param([string]$Message, [int]$Code = 1)

    [Console]::Error.WriteLine("Fehler: $Message")
    if (-not ($Check -or $Build -or [Console]::IsInputRedirected)) {
        [void](Read-Host 'Zum Schließen die Eingabetaste drücken')
    }
    exit $Code
}

$jdk = Find-Jdk21
if (-not $jdk) {
    Stop-Launcher 'Es wurde kein lauffähiges JDK 21 mit javac gefunden. Bitte ein JDK 21 installieren oder JAVA_HOME auf dessen Installationsordner setzen. Der Ordner muss bin\java.exe und bin\javac.exe enthalten. Eine Java-Version 25 genügt für den Projekt-Build allein nicht.'
}

Set-Location -LiteralPath $PSScriptRoot
foreach ($file in @('gradlew.bat', 'gradle\wrapper\gradle-wrapper.jar', 'gradle\wrapper\gradle-wrapper.properties')) {
    if (-not (Test-Path -LiteralPath $file -PathType Leaf)) {
        Stop-Launcher "Die Gradle-Wrapper-Datei $file fehlt. Bitte den Projektordner auf Vollständigkeit prüfen."
    }
}

$env:JAVA_HOME = $jdk.Home
$env:Path = "$($jdk.Home)\bin;$env:Path"
Write-Host "JDK $($jdk.Version) gefunden: $env:JAVA_HOME"

if ($Check) {
    Write-Host 'Java und die Gradle-Wrapper-Dateien sind für den Start verfügbar.'
    exit 0
}

if ($Build) {
    & .\gradlew.bat clean build
} else {
    Write-Host 'RUNLEVEL LABS Packet Monitor startet in einem maximierten App-Fenster. Der Monitor ist unter http://127.0.0.1:8080/ erreichbar.'
    Write-Host 'Zum Beenden im APRS-Fenster Beenden wählen oder das Fenster schließen.'
    & .\gradlew.bat run
}
$gradleExitCode = $LASTEXITCODE
if ($gradleExitCode -ne 0) {
    Stop-Launcher 'Gradle konnte den Vorgang nicht abschließen. Die Meldung oberhalb dieser Zeile enthält die Ursache.' $gradleExitCode
}
exit 0
