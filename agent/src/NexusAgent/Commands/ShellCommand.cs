using System.Diagnostics;
using System.Text;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// Exécute une ligne de commande avec cmd.exe. N'est annoncée au serveur que si
/// "shell": true dans config.json (règle 4 du protocole).
/// C'est la seule commande qui passe une ligne entière à un interpréteur : c'est son rôle,
/// et c'est pour ça qu'elle est désactivée par défaut.
/// </summary>
internal sealed class ShellCommand : ICommand
{
    private const int MaxOutputChars = 100_000;
    /// <summary>Ligne ajoutée par l'agent en fin de sortie (mode console) : le dossier après la commande.</summary>
    private const string CwdMarker = "::NEXUS-CWD::";
    private static readonly TimeSpan Timeout = TimeSpan.FromSeconds(55); // Sous les 60 s du serveur.

    public string Id => CommandIds.Shell;

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var values = Parameters.Read(parameters, "command", "cwd");
        var command = values.OptionalText("command", 2000)
            ?? throw CommandError.InvalidParameter("command is required.");
        // Mode console (app 0.16) : le dossier de la commande précédente. Absent : le dossier de l'utilisateur, comme avant.
        var cwd = values.OptionalText("cwd", 260);
        var console = cwd is not null;
        if (console && !Directory.Exists(cwd)) cwd = null;

        // cmd.exe écrit dans la page de code « OEM » de la console (850 en français).
        var encoding = Encoding.GetEncoding((int)Native.GetOEMCP());
        var start = new ProcessStartInfo("cmd.exe")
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
        start.ArgumentList.Add("/d"); // Ignore les scripts AutoRun du registre.
        if (console)
        {
            // !CD! et !ERRORLEVEL! se lisent après la commande (expansion retardée), pas à la lecture de la ligne.
            // shortcut: /v:on fait disparaître les « ! » isolés des commandes console ; passer à un cmd.exe gardé ouvert si ça gêne.
            start.ArgumentList.Add("/v:on");
            command += $" & set NEXUS_EXIT=!ERRORLEVEL! & echo.{CwdMarker}!CD! & exit !NEXUS_EXIT!";
        }
        start.ArgumentList.Add("/c");
        start.ArgumentList.Add(command);

        Log.Info($"shell: {command}");
        using var process = Process.Start(start) ?? throw new CommandError("SHELL_FAILED", "Cannot start cmd.exe.");
        process.StandardInput.Close();
        var stdout = process.StandardOutput.ReadToEndAsync(cancel);
        var stderr = process.StandardError.ReadToEndAsync(cancel);

        using var limit = CancellationTokenSource.CreateLinkedTokenSource(cancel);
        limit.CancelAfter(Timeout);
        try
        {
            await process.WaitForExitAsync(limit.Token);
        }
        catch (OperationCanceledException)
        {
            process.Kill(entireProcessTree: true);
            cancel.ThrowIfCancellationRequested(); // ABORT, pas un délai dépassé.
            throw new CommandError("TIMEOUT", $"The command was still running after {Timeout.TotalSeconds:0} s and was stopped.");
        }

        var output = await stdout;
        if (!console) return new { exit_code = process.ExitCode, stdout = Truncate(output), stderr = Truncate(await stderr) };
        var at = output.LastIndexOf(CwdMarker, StringComparison.Ordinal);
        string? after = null;
        if (at >= 0)
        {
            after = output[(at + CwdMarker.Length)..].Trim();
            output = output[..at];
        }
        return new { exit_code = process.ExitCode, stdout = Truncate(output), stderr = Truncate(await stderr), cwd = after };
    }

    private static string Truncate(string text) =>
        text.Length <= MaxOutputChars ? text : text[..MaxOutputChars] + "\n[output truncated]";
}
