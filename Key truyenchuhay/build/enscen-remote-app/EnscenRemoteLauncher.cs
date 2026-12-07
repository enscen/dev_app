using System;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Windows.Forms;

internal static class EnscenRemoteLauncher
{
    private const string PayloadResourceName = "payload.zip";
    private const string PayloadHash = "579c7da255c293af580df7189d7785103afd64e7202158dd17925a7a7763add0";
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