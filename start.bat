@echo off
setlocal EnableExtensions DisableDelayedExpansion

if not exist "%~dp0start.ps1" (
    echo Fehler: start.ps1 fehlt. Bitte den Projektordner auf Vollstaendigkeit pruefen. 1>&2
    if "%~1"=="" pause >nul
    exit /b 1
)

"%SystemRoot%\System32\WindowsPowerShell\v1.0\powershell.exe" -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0start.ps1" %*
exit /b %ERRORLEVEL%
