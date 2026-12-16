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
    private static readonly TimeSpan Timeout = TimeSpan.FromSeconds(55); // Sous les 60 s du serveur.

    public string Id => CommandIds.Shell;

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var command = Parameters.Read(parameters, "command").OptionalText("command", 2000)
            ?? throw CommandError.InvalidParameter("command is required.");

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
            WorkingDirectory = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile),
        };
        start.ArgumentList.Add("/d"); // Ignore les scripts AutoRun du registre.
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
            throw new CommandError("TIMEOUT", $"The command was still running after {Timeout.TotalSeconds:0} s and was stopped.");
        }

        return new { exit_code = process.ExitCode, stdout = Truncate(await stdout), stderr = Truncate(await stderr) };
    }

    private static string Truncate(string text) =>
        text.Length <= MaxOutputChars ? text : text[..MaxOutputChars] + "\n[output truncated]";
}
