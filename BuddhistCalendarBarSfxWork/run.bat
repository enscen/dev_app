@echo off
set "APPDIR=%TEMP%\BuddhistCalendarBarPortable"
powershell -NoProfile -ExecutionPolicy Bypass -Command "if (Test-Path '%APPDIR%') { Remove-Item -Recurse -Force '%APPDIR%' }; New-Item -ItemType Directory -Force -Path '%APPDIR%' | Out-Null; Expand-Archive -LiteralPath '%~dp0BuddhistCalendarBar.zip' -DestinationPath '%APPDIR%' -Force"
start "" "%APPDIR%\Buddhist Calendar Bar.exe"