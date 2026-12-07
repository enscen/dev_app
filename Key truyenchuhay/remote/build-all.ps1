$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent $PSScriptRoot
$toolsRoot = 'D:\codex-android-toolchain'
$env:JAVA_HOME = Join-Path $toolsRoot 'jdk-17'
$env:ANDROID_HOME = Join-Path $toolsRoot 'android-sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:ANDROID_HOME\cmdline-tools\latest\bin;$toolsRoot\gradle-8.0\bin;$env:Path"

Push-Location $repoRoot
try {
    gradle.bat --no-daemon --console=plain :remoteAndroidHost:assembleDebug
    powershell.exe -ExecutionPolicy Bypass -File remote\AndroidRemoteMirror\build.ps1

    New-Item -ItemType Directory -Force dist | Out-Null
    Copy-Item -Force remote\AndroidRemoteHost\build\outputs\apk\debug\remoteAndroidHost-debug.apk dist\Android-Remote-Screen-Host-debug.apk
    Compress-Archive -Path 'remote\AndroidRemoteMirror\dist\Android Remote Screen Mirror\*' -DestinationPath 'dist\Android-Remote-Screen-Mirror-windows.zip' -Force

    Write-Host 'Built remote stack:'
    Write-Host ' - dist\Android-Remote-Screen-Host-debug.apk'
    Write-Host ' - dist\Android-Remote-Screen-Mirror-windows.zip'
} finally {
    Pop-Location
}
