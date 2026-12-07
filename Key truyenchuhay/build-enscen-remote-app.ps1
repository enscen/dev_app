$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$toolsRoot = 'D:\codex-android-toolchain'
$env:JAVA_HOME = Join-Path $toolsRoot 'jdk-17'
$env:ANDROID_HOME = Join-Path $toolsRoot 'android-sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:ANDROID_HOME\cmdline-tools\latest\bin;$toolsRoot\gradle-8.0\bin;$env:Path"

$outputDir = Join-Path $repoRoot 'Enscen Remote App'
$packageBuildDir = Join-Path $repoRoot 'build\enscen-remote-app'
$payloadRoot = Join-Path $packageBuildDir 'payload'
$mirrorImageDir = Join-Path $repoRoot 'remote\AndroidRemoteMirror\dist\Enscen Remote App'
$smoothImageDir = Join-Path $repoRoot 'desktop\PhoneMirrorCodes\dist\Android Auto Screen Mirror'
$apkSource = Join-Path $repoRoot 'remote\AndroidRemoteHost\build\outputs\apk\debug\remoteAndroidHost-debug.apk'
$payloadZip = Join-Path $packageBuildDir 'EnscenRemotePayload.zip'
$launcherSource = Join-Path $packageBuildDir 'EnscenRemoteLauncher.cs'
$launcherExe = Join-Path $packageBuildDir 'Enscen Remote App.exe'
$finalApk = Join-Path $outputDir 'Enscen Remote App.apk'
$finalExe = Join-Path $outputDir 'Enscen Remote App.exe'

$cscCandidates = @(
    Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
    Join-Path $env:WINDIR 'Microsoft.NET\Framework\v4.0.30319\csc.exe'
)
$csc = $cscCandidates | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $csc) {
    throw 'C# compiler not found. Expected .NET Framework csc.exe.'
}

function Stop-EnscenBuildProcesses {
    Get-CimInstance Win32_Process | Where-Object {
        $_.Name -in @('Android Remote Screen Mirror.exe', 'Android Auto Screen Mirror.exe', 'Enscen Remote App.exe', 'scrcpy.exe', 'java.exe', 'javaw.exe', 'adb.exe') -and
        ($_.CommandLine -match 'AndroidRemoteMirror|Android Remote Screen Mirror|Android Auto Screen Mirror|PhoneMirrorCodes|Enscen Remote App|remote\\AndroidRemoteMirror|desktop\\PhoneMirrorCodes')
    } | ForEach-Object {
        Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue
    }
}

function Quote-CSharpArgument([string]$value) {
    if ($null -eq $value) {
        return '""'
    }
    return '"' + ($value -replace '\\', '\\' -replace '"', '\"') + '"'
}

Push-Location $repoRoot
try {
    Stop-EnscenBuildProcesses
    Remove-Item -Recurse -Force $packageBuildDir, $outputDir -ErrorAction SilentlyContinue
    New-Item -ItemType Directory -Force -Path $packageBuildDir, $outputDir | Out-Null

    gradle.bat --no-daemon --console=plain :remoteAndroidHost:assembleDebug
    powershell.exe -ExecutionPolicy Bypass -File remote\AndroidRemoteMirror\build.ps1
    powershell.exe -ExecutionPolicy Bypass -File desktop\PhoneMirrorCodes\build.ps1

    if (-not (Test-Path $apkSource)) {
        throw "APK not found: $apkSource"
    }
    if (-not (Test-Path (Join-Path $mirrorImageDir 'Enscen Remote App.exe'))) {
        throw "Windows app image not found: $mirrorImageDir"
    }
    if (-not (Test-Path (Join-Path $smoothImageDir 'Android Auto Screen Mirror.exe'))) {
        throw "Smooth Windows app image not found: $smoothImageDir"
    }

    New-Item -ItemType Directory -Force -Path $payloadRoot | Out-Null
    Copy-Item -Recurse -Force $mirrorImageDir (Join-Path $payloadRoot 'Enscen Remote App')
    Copy-Item -Recurse -Force $smoothImageDir (Join-Path $payloadRoot 'Android Auto Screen Mirror')
    Compress-Archive -Path (Join-Path $payloadRoot '*') -DestinationPath $payloadZip -Force
    $payloadHash = (Get-FileHash -Algorithm SHA256 $payloadZip).Hash.ToLowerInvariant()

    $launcherCode = @"
using System;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Windows.Forms;

internal static class EnscenRemoteLauncher
{
    private const string PayloadResourceName = "payload.zip";
    private const string PayloadHash = "$payloadHash";
    private const string AppRootName = "Enscen Remote App";
    private const string FallbackFolderName = "Enscen Remote App";
    private const string FallbackExeName = "Enscen Remote App.exe";
    private const string SmoothFolderName = "Android Auto Screen Mirror";
    private const string SmoothExeName = "Android Auto Screen Mirror.exe";

    [STAThread]
    private static int Main(string[] args)
    {
        try
        {
            string localAppData = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
            string appRoot = Path.Combine(localAppData, AppRootName);
            string installDir = Path.Combine(appRoot, PayloadHash.Substring(0, 16));
            string markerPath = Path.Combine(installDir, ".payload-" + PayloadHash + ".ok");
            string fallbackExe = Path.Combine(installDir, FallbackFolderName, FallbackExeName);
            string smoothExe = Path.Combine(installDir, SmoothFolderName, SmoothExeName);

            if (!File.Exists(markerPath) || !File.Exists(fallbackExe) || !File.Exists(smoothExe))
            {
                ExtractPayload(installDir, markerPath);
                CleanupOldPayloads(appRoot, installDir);
            }

            string targetExe = ShouldLaunchSmoothMirror(smoothExe, args) ? smoothExe : fallbackExe;

            ProcessStartInfo startInfo = new ProcessStartInfo();
            startInfo.FileName = targetExe;
            startInfo.WorkingDirectory = Path.GetDirectoryName(targetExe);
            startInfo.UseShellExecute = true;
            startInfo.Arguments = JoinArguments(args);
            Process.Start(startInfo);
            return 0;
        }
        catch (Exception ex)
        {
            MessageBox.Show(ex.ToString(), "Enscen Remote App", MessageBoxButtons.OK, MessageBoxIcon.Error);
            return 1;
        }
    }

    private static bool ShouldLaunchSmoothMirror(string smoothExe, string[] args)
    {
        if (HasArg(args, "--remote") || HasArg(args, "--wireless") || HasArg(args, "--qr") || HasArg(args, "--lan") || HasArg(args, "--external"))
        {
            return false;
        }
        if (HasArg(args, "--smooth") || HasArg(args, "--scrcpy") || HasArg(args, "--usb"))
        {
            return true;
        }

        string adbExe = Path.Combine(Path.GetDirectoryName(smoothExe), "app", "tools", "scrcpy", "adb.exe");
        if (!File.Exists(adbExe))
        {
            return false;
        }

        try
        {
            ProcessStartInfo startInfo = new ProcessStartInfo();
            startInfo.FileName = adbExe;
            startInfo.Arguments = "devices";
            startInfo.WorkingDirectory = Path.GetDirectoryName(adbExe);
            startInfo.UseShellExecute = false;
            startInfo.CreateNoWindow = true;
            startInfo.RedirectStandardOutput = true;
            startInfo.RedirectStandardError = true;
            using (Process process = Process.Start(startInfo))
            {
                if (!process.WaitForExit(2500))
                {
                    try { process.Kill(); } catch { }
                    return false;
                }
                string output = process.StandardOutput.ReadToEnd() + "\n" + process.StandardError.ReadToEnd();
                return HasReadyAdbDevice(output);
            }
        }
        catch
        {
            return false;
        }
    }

    private static bool HasReadyAdbDevice(string adbDevicesOutput)
    {
        if (String.IsNullOrEmpty(adbDevicesOutput))
        {
            return false;
        }
        string[] lines = adbDevicesOutput.Replace("\r", "").Split('\n');
        foreach (string rawLine in lines)
        {
            string line = rawLine.Trim();
            if (line.Length == 0 || line.StartsWith("List of devices", StringComparison.OrdinalIgnoreCase))
            {
                continue;
            }
            string[] parts = line.Split(new char[] { ' ', '\t' }, StringSplitOptions.RemoveEmptyEntries);
            if (parts.Length >= 2 && String.Equals(parts[1], "device", StringComparison.OrdinalIgnoreCase))
            {
                return true;
            }
        }
        return false;
    }

    private static bool HasArg(string[] args, string expected)
    {
        if (args == null)
        {
            return false;
        }
        foreach (string arg in args)
        {
            if (String.Equals(arg, expected, StringComparison.OrdinalIgnoreCase))
            {
                return true;
            }
        }
        return false;
    }

    private static void ExtractPayload(string installDir, string markerPath)
    {
        if (Directory.Exists(installDir))
        {
            Directory.Delete(installDir, true);
        }
        Directory.CreateDirectory(installDir);

        Assembly assembly = Assembly.GetExecutingAssembly();
        using (Stream payload = assembly.GetManifestResourceStream(PayloadResourceName))
        {
            if (payload == null)
            {
                throw new InvalidOperationException("Missing embedded payload: " + PayloadResourceName);
            }
            using (ZipArchive archive = new ZipArchive(payload, ZipArchiveMode.Read))
            {
                foreach (ZipArchiveEntry entry in archive.Entries)
                {
                    string fullPath = Path.GetFullPath(Path.Combine(installDir, entry.FullName));
                    string safeRoot = Path.GetFullPath(installDir) + Path.DirectorySeparatorChar;
                    if (!fullPath.StartsWith(safeRoot, StringComparison.OrdinalIgnoreCase))
                    {
                        throw new InvalidOperationException("Blocked unsafe payload entry: " + entry.FullName);
                    }

                    if (String.IsNullOrEmpty(entry.Name))
                    {
                        Directory.CreateDirectory(fullPath);
                        continue;
                    }

                    string parent = Path.GetDirectoryName(fullPath);
                    if (!String.IsNullOrEmpty(parent))
                    {
                        Directory.CreateDirectory(parent);
                    }
                    entry.ExtractToFile(fullPath, true);
                }
            }
        }

        File.WriteAllText(markerPath, DateTime.UtcNow.ToString("O"));
    }

    private static void CleanupOldPayloads(string appRoot, string currentInstallDir)
    {
        if (!Directory.Exists(appRoot))
        {
            return;
        }
        foreach (string directory in Directory.GetDirectories(appRoot))
        {
            if (String.Equals(Path.GetFullPath(directory), Path.GetFullPath(currentInstallDir), StringComparison.OrdinalIgnoreCase))
            {
                continue;
            }
            try
            {
                Directory.Delete(directory, true);
            }
            catch
            {
            }
        }
    }

    private static string JoinArguments(string[] args)
    {
        if (args == null || args.Length == 0)
        {
            return String.Empty;
        }
        string[] quoted = new string[args.Length];
        for (int i = 0; i < args.Length; i++)
        {
            quoted[i] = QuoteArgument(args[i]);
        }
        return String.Join(" ", quoted);
    }

    private static string QuoteArgument(string value)
    {
        if (String.IsNullOrEmpty(value))
        {
            return "\"\"";
        }
        return "\"" + value.Replace("\\", "\\\\").Replace("\"", "\\\"") + "\"";
    }
}
"@

    [System.IO.File]::WriteAllText($launcherSource, $launcherCode, [System.Text.UTF8Encoding]::new($false))
    & $csc /nologo /target:winexe /platform:anycpu /optimize+ /out:$launcherExe /resource:"$payloadZip,payload.zip" /reference:System.IO.Compression.dll /reference:System.IO.Compression.FileSystem.dll /reference:System.Windows.Forms.dll $launcherSource
    if ($LASTEXITCODE -ne 0) {
        throw "csc failed with exit code $LASTEXITCODE"
    }

    Copy-Item -Force $apkSource $finalApk
    Copy-Item -Force $launcherExe $finalExe

    Write-Host 'Built Enscen Remote App package:'
    Get-ChildItem -File $outputDir | Select-Object Name, Length, LastWriteTime | Format-Table -Auto
} finally {
    Pop-Location
}
