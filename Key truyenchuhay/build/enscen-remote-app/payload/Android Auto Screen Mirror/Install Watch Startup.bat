@echo off
set "APP=%~dp0Android Auto Screen Mirror Watch.bat"
set "STARTUP=%APPDATA%\Microsoft\Windows\Start Menu\Programs\Startup"
powershell -NoProfile -ExecutionPolicy Bypass -Command "$s=(New-Object -ComObject WScript.Shell).CreateShortcut((Join-Path $env:STARTUP 'Android Auto Screen Mirror Watch.lnk')); $s.TargetPath=$env:APP; $s.WorkingDirectory=(Split-Path $env:APP); $s.Save()"
echo Installed startup watcher. It will auto-open mirror when USB/wireless ADB is available.
pause
