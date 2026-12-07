$ErrorActionPreference = 'Stop'

$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$repoRoot = Split-Path -Parent (Split-Path -Parent $projectRoot)
$toolsRoot = 'D:\codex-android-toolchain'
$jdkHome = Join-Path $toolsRoot 'jdk-17'

if (-not (Test-Path (Join-Path $jdkHome 'bin\javac.exe'))) {
    throw "JDK not found: $jdkHome"
}

function Quote-JavacArg([string]$value) {
    return '"' + ($value -replace '\\', '/') + '"'
}

$javaBin = Join-Path $jdkHome 'bin'
$env:Path = "$javaBin;$env:Path"

$buildDir = Join-Path $projectRoot 'build'
$classesDir = Join-Path $buildDir 'classes'
$appInputDir = Join-Path $buildDir 'app'
$distDir = Join-Path $projectRoot 'dist'
$libsDir = Join-Path $projectRoot 'libs'

Remove-Item -Recurse -Force $buildDir, $distDir -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path $classesDir, $appInputDir, $distDir | Out-Null

$classpath = (Get-ChildItem -Path $libsDir -Filter '*.jar' -ErrorAction SilentlyContinue | ForEach-Object { $_.FullName }) -join ';'
$sources = Get-ChildItem -Path (Join-Path $projectRoot 'src') -Recurse -Filter '*.java' | ForEach-Object { $_.FullName }
$javacArgs = Join-Path $buildDir 'javac.args'
$javacArgLines = @(
    '-encoding'
    'UTF-8'
)
if ($classpath) {
    $javacArgLines += @(
        '-classpath'
        (Quote-JavacArg $classpath)
    )
}
$javacArgLines += @(
    '-d'
    (Quote-JavacArg $classesDir)
)
$javacArgLines += $sources | ForEach-Object { Quote-JavacArg $_ }
[System.IO.File]::WriteAllLines($javacArgs, $javacArgLines, [System.Text.UTF8Encoding]::new($false))

& (Join-Path $javaBin 'javac.exe') "@$javacArgs"
if ($LASTEXITCODE -ne 0) {
    throw "javac failed with exit code $LASTEXITCODE"
}

$manifest = Join-Path $buildDir 'MANIFEST.MF'
Set-Content -Path $manifest -Encoding ASCII -Value @(
    'Manifest-Version: 1.0'
    'Main-Class: com.utcbase64.remotemirror.AndroidRemoteMirrorApp'
    'Class-Path: libs/zxing-core-3.5.3.jar'
    ''
)

$jarPath = Join-Path $appInputDir 'AndroidRemoteMirror.jar'
& (Join-Path $javaBin 'jar.exe') cfm $jarPath $manifest -C $classesDir .
if ($LASTEXITCODE -ne 0) {
    throw "jar failed with exit code $LASTEXITCODE"
}

if (Test-Path $libsDir) {
    Copy-Item -Recurse -Force $libsDir (Join-Path $appInputDir 'libs')
}

& (Join-Path $javaBin 'jpackage.exe') `
    --type app-image `
    --name 'Enscen Remote App' `
    --app-version 1.0.0 `
    --input $appInputDir `
    --main-jar AndroidRemoteMirror.jar `
    --dest $distDir `
    --vendor 'UTC Base64'
if ($LASTEXITCODE -ne 0) {
    throw "jpackage failed with exit code $LASTEXITCODE"
}

$platformToolsSource = 'D:\codex-android-toolchain\android-sdk\platform-tools'
$appImageDir = Join-Path $distDir 'Enscen Remote App'
$bundledPlatformTools = Join-Path $appImageDir 'platform-tools'
if (Test-Path (Join-Path $platformToolsSource 'adb.exe')) {
    New-Item -ItemType Directory -Force -Path $bundledPlatformTools | Out-Null
    foreach ($name in @('adb.exe', 'AdbWinApi.dll', 'AdbWinUsbApi.dll')) {
        Copy-Item -Force (Join-Path $platformToolsSource $name) (Join-Path $bundledPlatformTools $name)
    }
}

Write-Host "Built: $(Join-Path $distDir 'Enscen Remote App\Enscen Remote App.exe')"
