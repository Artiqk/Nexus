using System.ComponentModel;
using System.Diagnostics;
using System.Text;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// Exécute une ligne de commande avec cmd.exe ou Windows PowerShell. N'est annoncée au serveur que si
/// "shell": true dans config.json (règle 4 du protocole).
/// C'est la seule commande qui passe une ligne entière à un interpréteur : c'est son rôle,
/// et c'est pour ça qu'elle est désactivée par défaut.
/// </summary>
/// <param name="live">Reçoit la fin de stdout et de stderr pendant que la commande tourne, à chaque changement.</param>
internal sealed class ShellCommand(Func<string, string, Task>? live = null) : ICommand
{
    private const int MaxOutputChars = 100_000;
    /// <summary>Le téléphone montre les 200 dernières lignes, et relit tout à chaque fois.</summary>
    private const int MaxLiveChars = 16_000;
    private static readonly TimeSpan Timeout = TimeSpan.FromMinutes(10); // Sous les 610 s du serveur.
    private static readonly TimeSpan LiveEvery = TimeSpan.FromMilliseconds(500);
    /// <summary>Le programme fini, le temps de lire ses dernières lignes.</summary>
    private static readonly TimeSpan LastOutput = TimeSpan.FromSeconds(2);

    public string Id => CommandIds.Shell;

    /// <summary>La même commande, qui envoie sa sortie au fur et à mesure.</summary>
    public ShellCommand For(Func<string, string, Task> output) => new(output);

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var values = Parameters.Read(parameters, "command", "cwd", "shell");
        var command = values.OptionalText("command", 2000)
            ?? throw CommandError.InvalidParameter("command is required.");
        var powerShell = values.OptionalText("shell", 20) switch
        {
            null or "cmd" => false,
            "powershell" => true,
            _ => throw CommandError.InvalidParameter("shell must be cmd or powershell."),
        };
        // Mode console (app 0.16) : le dossier de la commande précédente. Absent : le dossier de l'utilisateur, comme avant.
        var cwd = values.OptionalText("cwd", 260);
        var console = cwd is not null;
        if (console && !Directory.Exists(cwd)) cwd = null;

        // Les deux écrivent dans la page de code « OEM » de la console (850 en français).
        var encoding = Encoding.GetEncoding((int)Native.GetOEMCP());
        var start = new ProcessStartInfo(powerShell ? Path.Combine(Environment.SystemDirectory, "WindowsPowerShell", "v1.0", "powershell.exe") : "cmd.exe")
        {
            UseShellExecute = false,
            CreateNoWindow = true,
            RedirectStandardInput = true, // Une commande qui attend une saisie reçoit une fin de fichier.
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            StandardOutputEncoding = encoding,
            StandardErrorEncoding = encoding,
            WorkingDirectory = cwd ?? Environment.GetFolderPath(Environment.SpecialFolder.UserProfile),
        };
        Log.Info($"shell ({(powerShell ? "powershell" : "cmd")}): {command}");
        if (powerShell)
        {
            // Sans profil, comme cmd sans AutoRun. Les scripts .ps1 suivent la règle d'exécution du PC.
            foreach (var argument in new[] { "-NoLogo", "-NoProfile", "-NonInteractive", "-OutputFormat", "Text", "-Command" }) start.ArgumentList.Add(argument);
            command = ShellText.PowerShell(command);
        }
        else
        {
            start.ArgumentList.Add("/d"); // Ignore les scripts AutoRun du registre.
            if (console)
            {
                // shortcut: /v:on fait disparaître les « ! » isolés des commandes console ; passer à un cmd.exe gardé ouvert si ça gêne.
                start.ArgumentList.Add("/v:on");
                command = ShellText.Cmd(command);
            }
            start.ArgumentList.Add("/c");
        }
        start.ArgumentList.Add(command);

        using var process = Start(start);
        process.StandardInput.Close();
        var stdout = new OutputTail(MaxOutputChars);
        var stderr = new OutputTail(MaxOutputChars);
        var ended = new CancellationTokenSource();
        var reading = Task.WhenAll(ReadAsync(process.StandardOutput, stdout, ended.Token), ReadAsync(process.StandardError, stderr, ended.Token));
        var finished = new CancellationTokenSource();
        var sending = live is null ? Task.CompletedTask : SendLiveAsync(live, stdout, stderr, finished.Token);

        using var limit = CancellationTokenSource.CreateLinkedTokenSource(cancel);
        limit.CancelAfter(Timeout);
        try
        {
            await process.WaitForExitAsync(limit.Token);
        }
        catch (OperationCanceledException)
        {
            Kill(process);
            cancel.ThrowIfCancellationRequested(); // ABORT, pas un délai dépassé.
            throw new CommandError("TIMEOUT", $"The command was still running after {Timeout.TotalMinutes:0} min and was stopped.");
        }
        finally
        {
            // Un programme laissé ouvert (« start notepad ») garde la sortie : on ne l'attend pas.
            await Task.WhenAny(reading, Task.Delay(LastOutput, CancellationToken.None));
            ended.Cancel();
            finished.Cancel();
            await sending; // Rien ne doit partir après le résultat.
        }

        var (output, after) = ShellText.Split(stdout.Read(MaxOutputChars));
        var errors = stderr.Read(MaxOutputChars);
        if (!console) return new { exit_code = process.ExitCode, stdout = output, stderr = errors };
        return new { exit_code = process.ExitCode, stdout = output, stderr = errors, cwd = after };
    }

    private static Process Start(ProcessStartInfo start)
    {
        try
        {
            if (Process.Start(start) is { } process) return process;
        }
        catch (Win32Exception error)
        {
            Log.Error($"shell: {error.Message}");
        }
        throw new CommandError("SHELL_FAILED", $"Cannot start {Path.GetFileName(start.FileName)}.");
    }

    private static void Kill(Process process)
    {
        try
        {
            process.Kill(entireProcessTree: true);
        }
        catch (Exception error) when (error is AggregateException or Win32Exception or InvalidOperationException)
        {
            // Un programme lancé en administrateur, par exemple : le reste est bien arrêté.
            Log.Error($"shell: could not stop everything: {error.Message}");
        }
    }

    /// <summary>Lit au fur et à mesure. Petit tampon : StreamReader attend sinon qu'il soit plein.</summary>
    private static async Task ReadAsync(StreamReader reader, OutputTail into, CancellationToken ended)
    {
        var buffer = new char[1024];
        try
        {
            int count;
            while ((count = await reader.ReadAsync(buffer, ended)) > 0) into.Append(buffer.AsSpan(0, count));
        }
        catch (Exception error) when (error is OperationCanceledException or IOException or ObjectDisposedException)
        {
            // La commande est finie : ce qui est lu suffit.
        }
    }

    private static async Task SendLiveAsync(Func<string, string, Task> live, OutputTail stdout, OutputTail stderr, CancellationToken finished)
    {
        var sent = (Out: "", Err: "");
        try
        {
            while (true)
            {
                await Task.Delay(LiveEvery, finished);
                var now = (Out: ShellText.Visible(stdout.Read(MaxLiveChars)), Err: stderr.Read(MaxLiveChars));
                if (now == sent) continue;
                await live(now.Out, now.Err);
                sent = now;
            }
        }
        catch (OperationCanceledException)
        {
            // La commande est finie.
        }
        catch (Exception error)
        {
            // Le direct est un confort : il ne doit pas coûter le résultat.
            Log.Error($"shell: live output stopped: {error.Message}");
        }
    }
}
