using System.Diagnostics;
using System.Text;
using System.Text.Json;
using Nexus.Agent.Commands;

namespace Nexus.Agent
{
    /// <summary>À la place du journal de l'agent : rien n'est écrit sur le disque.</summary>
    internal static class Log
    {
        public static void Info(string message) { }
        public static void Error(string message) => Console.WriteLine($"     log: {message}");
    }
}

/// <summary>SHELL : le texte partout, puis les vrais cmd.exe et powershell.exe, sur Windows seulement.</summary>
internal static class ShellTests
{
    private sealed record Answer(int Exit, string Out, string Err, string? Cwd, List<string> Live, double Seconds);

    public static async Task RunAsync(Action<string, bool> check)
    {
        Text(check);
        if (!OperatingSystem.IsWindows()) return;
        Encoding.RegisterProvider(CodePagesEncodingProvider.Instance);
        await CmdAsync(check);
        await PowerShellAsync(check);
        await StopAsync(check);
    }

    private static void Text(Action<string, bool> check)
    {
        var tail = new OutputTail(10);
        tail.Append("one\ntwo\n");
        check("shell, a short output is whole", tail.Read(100) == "one\ntwo\n");
        check("shell, the end from the start of a line", tail.Read(6) == "[earlier output cut]\ntwo\n");
        tail.Append("three\nfour\nfive\n");
        check("shell, a long output keeps its end", tail.Read(100) == "[earlier output cut]\nfive\n");
        tail.Append(new string('x', 30) + "\n");
        check("shell, one huge line is not lost", tail.Read(100) == "[earlier output cut]\n" + new string('x', 9) + "\n");

        check("shell, the folder leaves the output", ShellText.Split("hi\n::NEXUS-CWD::C:\\a\r\nlate\n") == ("hi\n", "C:\\a"));
        check("shell, no folder after exit", ShellText.Split("hi\n") == ("hi\n", null));
        check("shell, the folder is never shown live", ShellText.Visible("hi\n::NEXUS-CWD::C:") == "hi\n");
        check("shell, half a marker is not shown", ShellText.Visible("hi\n::NEX") == "hi\n");
        check("shell, a colon at the end is shown", ShellText.Visible("Name:") == "Name:");
    }

    private static async Task CmdAsync(Action<string, bool> check)
    {
        var a = await Run("echo hi", "~");
        check("cmd, output, exit code and folder", a is { Exit: 0, Err: "" } && a.Out.Trim() == "hi" && a.Cwd == Home);
        a = await Run("cd /d C:\\Windows", "~");
        check("cmd, the folder after cd", a is { Exit: 0, Cwd: "C:\\Windows" });
        a = await Run("cd", "C:\\Windows");
        check("cmd, starts in the folder kept", a.Out.Trim() == "C:\\Windows");
        a = await Run("echo one & ping -n 4 127.0.0.1 >nul & echo two", "~");
        check("cmd, the first line comes before the end", a.Live.Count > 0 && a.Live[0].Trim() == "one" && a.Out.Contains("two"));
        check("cmd, never the marker live", a.Live.All(text => !text.Contains("::")));
        a = await Run("cmd /c exit 7", "~");
        check("cmd, the exit code of a program", a.Exit == 7);
        a = await Run("echo déjà", "~");
        check("cmd, accents", a.Out.Trim() == "déjà");
        a = await Run("for /l %i in (1,1,30000) do @echo line %i", "~");
        check("cmd, a flood keeps its end and the folder", a.Out.StartsWith("[earlier output cut]\nline ") && a.Out.TrimEnd().EndsWith("line 30000") && a.Out.Length < 100_100 && a.Cwd == Home);
        a = await Run("if exist C:\\nope echo no", "~");
        check("cmd, an if that is false still gives the folder", a is { Exit: 0, Out: "" } && a.Cwd == Home);
        a = await Run("echo :)", "~");
        check("cmd, a lone parenthesis", a.Out.Trim() == ":)" && a.Cwd == Home);
        a = await Run("start /b waitfor /t 15 NexusTest", "~");
        check("cmd, a program left behind does not hold the answer", a is { Exit: 0 } && a.Seconds < 10);
        a = await Run("echo hi", null);
        check("cmd, RUN mode has no folder", a is { Exit: 0, Cwd: null } && a.Out.Trim() == "hi");
    }

    private static async Task PowerShellAsync(Action<string, bool> check)
    {
        var a = await Run("Write-Output hi", "~", "powershell");
        check("powershell, output, exit code and folder", a is { Exit: 0, Err: "" } && a.Out.Trim() == "hi" && a.Cwd == Home);
        a = await Run("cd C:\\Windows; (Get-Location).Path", "~", "powershell");
        check("powershell, the folder after cd", a is { Exit: 0, Cwd: "C:\\Windows" } && a.Out.Trim() == "C:\\Windows");
        a = await Run("cd HKLM:\\", "C:\\Windows", "powershell");
        check("powershell, the registry is not a folder", a.Cwd == "C:\\Windows");
        a = await Run("'one'; Start-Sleep 4; 'two'", "~", "powershell");
        check("powershell, the first line comes before the end", a.Live.Count > 0 && a.Live[0].Trim() == "one" && a.Out.Contains("two"));
        check("powershell, never the marker live", a.Live.All(text => !text.Contains("::")));
        a = await Run("ping -n 5 127.0.0.1", "~", "powershell");
        check("powershell, a program is live too", a.Live.Count >= 3 && a is { Exit: 0, Cwd: not null });
        a = await Run("[pscustomobject]@{ Alpha = 1; Beta = 'x' }", "~", "powershell");
        check("powershell, a table is whole", a.Out.Contains("Alpha") && a.Out.Contains('x') && a.Cwd == Home);
        a = await Run("'a' * 300", "~", "powershell");
        check("powershell, a long line is not cut", a.Out.Trim() == new string('a', 300));
        a = await Run("\"a \"\"b\"\" \" + 'c\\' # comment", "~", "powershell");
        check("powershell, quotes, backslash and comment", a.Out.Trim() == "a \"b\" c\\" && a.Cwd == Home);
        a = await Run("cmd /c exit 7", "~", "powershell");
        check("powershell, the exit code of a program", a is { Exit: 7, Cwd: not null });
        a = await Run("Get-Item C:\\nope", "~", "powershell");
        check("powershell, an error is readable", a is { Exit: 1, Cwd: not null } && a.Err.Contains("nope") && !a.Err.Contains("CLIXML"));
        a = await Run("Get-Item {", "~", "powershell");
        check("powershell, a line that makes no sense", a is { Exit: 1, Cwd: null } && a.Err.Length > 0);
        a = await Run("'x'; exit 3", "~", "powershell");
        check("powershell, exit", a is { Exit: 3, Cwd: null } && a.Out.Trim() == "x");
        a = await Run("'déjà'", "~", "powershell");
        check("powershell, accents", a.Out.Trim() == "déjà");
        a = await Run("Read-Host 'Name'", "~", "powershell");
        check("powershell, a question does not wait", a.Seconds < 20);
    }

    private static async Task StopAsync(Action<string, bool> check)
    {
        var refused = false;
        try { await Run("echo hi", "~", "bash"); }
        catch (CommandError error) { refused = error.Code == "INVALID_PARAMETER"; }
        check("shell, another interpreter: refused", refused);

        foreach (var shell in new[] { "cmd", "powershell" })
        {
            using var abort = new CancellationTokenSource();
            var before = Process.GetProcessesByName("PING").Length;
            var clock = Stopwatch.StartNew();
            var running = Run("ping -n 60 127.0.0.1", "~", shell, abort.Token);
            while (Process.GetProcessesByName("PING").Length == before && clock.Elapsed.TotalSeconds < 20) await Task.Delay(100);
            var started = Process.GetProcessesByName("PING").Length > before;
            abort.Cancel();
            var stopped = false;
            try { await running; }
            catch (OperationCanceledException) { stopped = true; }
            await Task.Delay(500);
            check($"{shell}, ABORT closes what it started", started && stopped && Process.GetProcessesByName("PING").Length <= before);
        }
    }

    private static string Home => Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);

    private static async Task<Answer> Run(string command, string? cwd, string? shell = null, CancellationToken cancel = default)
    {
        var parameters = new Dictionary<string, string> { ["command"] = command };
        if (cwd is not null) parameters["cwd"] = cwd;
        if (shell is not null) parameters["shell"] = shell;
        var live = new List<string>();
        var clock = Stopwatch.StartNew();
        var result = JsonSerializer.SerializeToElement(await new ShellCommand().For((stdout, _) => { live.Add(stdout); return Task.CompletedTask; })
            .RunAsync(JsonSerializer.SerializeToElement(parameters), cancel));
        var answer = new Answer(result.GetProperty("exit_code").GetInt32(), result.GetProperty("stdout").GetString()!, result.GetProperty("stderr").GetString()!,
            result.TryGetProperty("cwd", out var folder) ? folder.GetString() : null, live, clock.Elapsed.TotalSeconds);
        // Lu dans le journal de GitHub si un contrôle échoue.
        Console.WriteLine($"     {shell ?? "cmd"}: {command} -> {JsonSerializer.Serialize(answer with { Out = answer.Out[..Math.Min(300, answer.Out.Length)], Live = [.. live.Take(3).Select(text => text[..Math.Min(80, text.Length)])] })}");
        return answer;
    }
}
