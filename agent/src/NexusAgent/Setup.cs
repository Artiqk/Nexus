using System.Security.Cryptography;

namespace Nexus.Agent;

/// <summary>
/// Installation en un double-clic, pour l'exécutable téléchargé depuis le tableau de bord :
/// appairage (adresse et code déjà fournis par le serveur, sinon demandés), copie de l'exécutable
/// dans %LOCALAPPDATA%\Nexus\bin, démarrage avec Windows et lancement.
/// Relancé sur un exécutable plus récent, il sert de mise à jour : l'appairage est gardé, sauf si
/// l'exécutable contient un code, demandé exprès pour appairer ce PC à ce serveur.
/// </summary>
internal static class Setup
{
    /// <summary>
    /// Vrai si un double-clic doit lancer l'installation plutôt que l'agent : PC pas encore
    /// appairé, ou exécutable téléchargé lancé ailleurs que depuis son emplacement installé.
    /// </summary>
    public static bool IsNeeded() =>
        !IsPaired() || (Embedded.Read() is not null && !IsInstalledCopy());

    public static async Task<int> RunAsync()
    {
        Console.Title = "Nexus Agent setup";
        Console.WriteLine($"Nexus agent {Watchdog.AgentVersion()} setup");
        Console.WriteLine();
        var embedded = Embedded.Read();

        if (IsPaired())
        {
            if (embedded is not { Server: { Length: > 0 } server, Code: { Length: > 0 } code })
            {
                Console.WriteLine("This PC is already paired: keeping its pairing.");
            }
            else
            {
                Console.WriteLine($"Pairing this PC with {server}, code {code}.");
                // Fichier relancé après coup : le code a déjà servi, l'appairage en place reste bon.
                if (!await Pairing.RunAsync(server, code))
                    Console.WriteLine("The current pairing is kept. To change it, download the agent again with a new code.");
            }
        }
        else if (!await PairAsync(embedded))
        {
            return Watchdog.ExitFailed;
        }

        // Une version qui tourne déjà verrouille son exécutable : on l'arrête avant de le remplacer.
        if (Watchdog.IsRunning() && !Watchdog.Stop())
        {
            Log.Error("The running agent did not stop. Close NexusAgent.exe from Task Manager, then run this again.");
            return Watchdog.ExitFailed;
        }
        if (!IsInstalledCopy())
        {
            Directory.CreateDirectory(Path.GetDirectoryName(AgentPaths.InstalledExecutable)!);
            File.Copy(AgentPaths.Executable, AgentPaths.InstalledExecutable, overwrite: true);
        }
        Autostart.Enable(AgentPaths.InstalledExecutable);
        Watchdog.StartDetached(AgentPaths.InstalledExecutable);

        Console.WriteLine();
        Log.Info($"Installed in {AgentPaths.InstalledExecutable}");
        Log.Info("The agent now runs in the background and starts with Windows.");
        if (!IsInstalledCopy()) Console.WriteLine("You can delete the downloaded file.");
        return 0;
    }

    /// <summary>Appaire avec l'adresse et le code fournis, en demandant ce qui manque. Trois essais de code.</summary>
    private static async Task<bool> PairAsync(Embedded? embedded)
    {
        var server = embedded?.Server;
        if (string.IsNullOrWhiteSpace(server))
        {
            server = Ask("Server address (e.g. https://nexus.example.com): ");
            if (server is null) return false;
        }
        else
        {
            Console.WriteLine($"Server: {server}");
        }

        var code = embedded?.Code;
        for (var attempt = 0; attempt < 3; attempt++)
        {
            if (string.IsNullOrWhiteSpace(code))
            {
                Console.WriteLine("Create an agent pairing code in the dashboard (Add a device).");
                code = Ask("Pairing code: ");
                if (code is null) return false;
            }
            else
            {
                Console.WriteLine($"Pairing code: {code}");
            }
            if (await Pairing.RunAsync(server, code)) return true;
            code = null; // Code expiré ou déjà utilisé : on en demande un autre.
        }
        return false;
    }

    private static string? Ask(string prompt)
    {
        Console.Write(prompt);
        var answer = Console.ReadLine()?.Trim();
        return string.IsNullOrEmpty(answer) ? null : answer;
    }

    private static bool IsPaired()
    {
        if (!File.Exists(AgentPaths.Config)) return false;
        try
        {
            return TokenStore.Load() is not null;
        }
        catch (CryptographicException)
        {
            return false; // Jeton d'un autre compte Windows : il faut appairer à nouveau.
        }
    }

    private static bool IsInstalledCopy() =>
        string.Equals(Path.GetFullPath(AgentPaths.Executable), Path.GetFullPath(AgentPaths.InstalledExecutable), StringComparison.OrdinalIgnoreCase);
}
