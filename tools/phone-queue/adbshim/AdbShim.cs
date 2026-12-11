// AdbShim: stands in for adb.exe inside a queue entry's process tree (12-10 focus guard).
//
// The queue runner starts every entry with LOCALAPPDATA and PATH pointing at a folder holding this program as
// Android\Sdk\platform-tools\adb.exe, so an entry's `& $adb -s $s shell input tap ...` lands here. It passes every
// call straight to the real adb (JB_REAL_ADB) with the console handles untouched (so `exec-out screencap -p > file`
// stays binary-clean), except a touch or text input command: for that it first looks at the foreground window, and when
// that is not the app (JB_FOCUS_GUARD) or a system screen the app opens, it sends NOTHING, prints
// "FAIL focus lost: <package>", appends the same line to JB_FOCUS_LOG and exits 4.
//
// Build:  csc /nologo /out:adb.exe AdbShim.cs   (tools\phone-queue\adbshim\build.ps1 does it)
using System;
using System.Diagnostics;
using System.IO;
using System.Text;
using System.Text.RegularExpressions;

static class AdbShim
{
    static readonly string[] Allowed = {
        "com.android.documentsui", "com.google.android.documentsui", "com.google.android.permissioncontroller",
        "com.android.permissioncontroller", "com.android.systemui", "com.android.intentresolver", "android"
    };

    static string Quote(string a)
    {
        if (a.Length > 0 && a.IndexOfAny(new[] { ' ', '\t', '"' }) < 0) return a;
        return "\"" + Regex.Replace(a, "(\\\\*)\"", "$1$1\\\"").TrimEnd() + (a.EndsWith("\\") ? "\\\\" : "") + "\"";
    }

    static int Run(string real, string[] args, bool capture, out string output)
    {
        var psi = new ProcessStartInfo(real, string.Join(" ", Array.ConvertAll(args, Quote)));
        psi.UseShellExecute = false;
        output = "";
        if (capture) { psi.RedirectStandardOutput = true; psi.CreateNoWindow = true; }
        using (var p = Process.Start(psi))
        {
            if (capture) output = p.StandardOutput.ReadToEnd();
            p.WaitForExit();
            return p.ExitCode;
        }
    }

    static string Foreground(string real, string serial)
    {
        var a = serial == null ? new[] { "shell", "dumpsys", "window" } : new[] { "-s", serial, "shell", "dumpsys", "window" };
        string o;
        Run(real, a, true, out o);
        foreach (var line in o.Split('\n'))
        {
            if (line.IndexOf("mCurrentFocus", StringComparison.Ordinal) < 0) continue;
            var m = Regex.Match(line, "([A-Za-z0-9_.]+)/[A-Za-z0-9_.$]+");
            return m.Success ? m.Groups[1].Value : "none";
        }
        return "none";
    }

    static string Resumed(string real, string serial)
    {
        var a = serial == null ? new[] { "shell", "dumpsys", "activity", "activities" } : new[] { "-s", serial, "shell", "dumpsys", "activity", "activities" };
        string o;
        Run(real, a, true, out o);
        foreach (var line in o.Split('\n'))
        {
            if (line.IndexOf("mResumedActivity", StringComparison.Ordinal) < 0 && line.IndexOf("topResumedActivity", StringComparison.Ordinal) < 0) continue;
            var m = Regex.Match(line, "([A-Za-z0-9_.]+)/[A-Za-z0-9_.$]+");
            return m.Success ? m.Groups[1].Value : "none";
        }
        return "none";
    }

    static int Main(string[] args)
    {
        string real = Environment.GetEnvironmentVariable("JB_REAL_ADB");
        if (string.IsNullOrEmpty(real) || !File.Exists(real))
        {
            Console.Error.WriteLine("adb shim: JB_REAL_ADB is not set to a real adb.exe");
            return 127;
        }
        // Hard refusal (owner, 12-10): the owner's own phone (model SM_N986U) is never touched, by model, not serial.
        string first = args.Length > 0 ? args[0] : "";
        string servSerial = null;
        for (int i = 0; i + 1 < args.Length; i++) if (args[i] == "-s") servSerial = args[i + 1];
        bool plain = first == "devices" || first == "connect" || first == "disconnect" || first == "version" || first == "mdns" ||
                     first == "start-server" || first == "kill-server" || first == "help" || first == "pair";
        if (!plain)
        {
            string devs;
            Run(real, new[] { "devices", "-l" }, true, out devs);
            int ready = 0; bool forbiddenTarget = false;
            foreach (var line in devs.Split('\n'))
            {
                var l = line.Trim();
                if (l.Length == 0 || l.StartsWith("List of")) continue;
                if (Regex.IsMatch(l, @"^\S+\s+device\s")) ready++;
                bool forb = Regex.IsMatch(l, @"\bmodel:SM_N986U\b");
                if (forb && servSerial != null && l.StartsWith(servSerial + " ")) forbiddenTarget = true;
                if (forb && servSerial == null) forbiddenTarget = true;   // adb would pick it (alone) or fail: either way, no
            }
            if (servSerial == null && ready > 1) forbiddenTarget = false;      // adb itself refuses an ambiguous target
            if (forbiddenTarget)
            {
                Console.WriteLine("REFUSED: that device is the owner's own phone and is never touched.");
                return 5;
            }
        }
        string want = Environment.GetEnvironmentVariable("JB_FOCUS_GUARD");
        string joined = string.Join(" ", args);
        bool touch = !string.IsNullOrEmpty(want) &&
            Regex.IsMatch(joined, @"\binput\s+(tap|swipe|text|draganddrop|motionevent|touchscreen|roll|press)\b");
        if (touch)
        {
            string serial = null;
            for (int i = 0; i + 1 < args.Length; i++) if (args[i] == "-s") serial = args[i + 1];
            string last = "none";
            for (int tries = 0; tries < 4; tries++)
            {
                last = Foreground(real, serial);
                if (last == want || Array.IndexOf(Allowed, last) >= 0) { last = null; break; }
                if (last != "none") break;
                System.Threading.Thread.Sleep(500);
            }
            // A PopupWindow (Studio's Marks & regions, popover sheets) holds focus under a window name with no package,
            // and focus can be briefly null; then the resumed activity says whose screen it is (12-11: queue 45/46 were
            // refused every tap inside the app's own popups).
            if (last == "none" && Resumed(real, serial) == want) last = null;
            if (last != null)
            {
                string msg = "FAIL focus lost: " + last;
                Console.WriteLine(msg + " (wanted " + want + "). Nothing was pressed.");
                string log = Environment.GetEnvironmentVariable("JB_FOCUS_LOG");
                if (!string.IsNullOrEmpty(log)) { try { File.AppendAllText(log, msg + Environment.NewLine, Encoding.UTF8); } catch { } }
                return 4;
            }
        }
        string ignore;
        return Run(real, args, false, out ignore);
    }
}
