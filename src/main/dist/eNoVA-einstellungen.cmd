@echo off
setlocal

rem Oeffnet nur das Fenster "Einstellungen" des eNoVA-Editors
rem (Absender, Zeilenenden der XML-Ausgabe, Adresse der Online-Hilfe).
rem Gespeichert wird in sender-config.xml, xml-output-config.xml und help-config.properties.

cd /d "%~dp0"

set "ENOVA_HOME=%~dp0"

rem Ohne Schreibrechte im Programmverzeichnis (z. B. C:\Program Files) einmalig
rem als Administrator neu starten. Wird das abgelehnt, zeigt der Dialog die Werte nur an.
set "PROBE=%~dp0.enova-schreibtest.tmp"
(type nul > "%PROBE%") 2>nul
if exist "%PROBE%" (
    del "%PROBE%" >nul 2>&1
    goto start
)

if /i "%~1"=="--admin" goto start

powershell -NoProfile -Command "Start-Process -FilePath '%~f0' -ArgumentList '--admin' -Verb RunAs" >nul 2>&1
if not errorlevel 1 goto end

:start
start "" "%~dp0app\bin\javaw.exe" ^
    -cp "%~dp0app\app-libs\*" ^
    de.muenchen.enovaeditor.Launcher --einstellungen

:end
endlocal
exit
