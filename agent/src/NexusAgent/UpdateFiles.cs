using System.Text.Json;

namespace Nexus.Agent;

/// <summary>
/// Les fichiers d'une mise à jour, partagés par l'agent (qui télécharge) et la surveillance (qui
/// essaie). Une surveillance peut lancer un agent plus récent qu'elle jusqu'à la prochaine
/// ouverture de session : ne pas changer ces noms ni leur contenu sans penser aux anciennes versions.
/// </summary>
internal static class UpdateFiles
{
    private static string Bin => Path.Combine(AgentPaths.Folder, "bin");
    private static string Pending => Path.Combine(AgentPaths.Folder, "update.json");
    private static string Failed => Path.Combine(AgentPaths.Folder, "update-failed.txt");

    /// <summary>bin\0.19.0\NexusAgent.exe. La version a déjà été vérifiée : trois nombres.</summary>
    public static string Executable(string version) => Path.Combine(Bin, version, "NexusAgent.exe");

    public static bool IsDownloaded(UpdateManifest manifest)
    {
        if (!File.Exists(Executable(manifest.Version))) return false;
        using var file = File.OpenRead(Executable(manifest.Version));
        return manifest.Matches(file);
    }

    public static void SavePending(UpdateManifest manifest) => File.WriteAllText(Pending, manifest.ToJson());

    /// <summary>
    /// La mise à jour à essayer, revérifiée en entier, ou null. Le fichier rendu est ouvert :
    /// tant qu'il l'est, personne ne peut modifier l'exécutable.
    /// </summary>
    public static (string Version, FileStream File)? OpenPending(string currentVersion)
    {
        FileStream? file = null;
        try
        {
            var manifest = UpdateManifest.Parse(File.ReadAllText(Pending));
            var refusal = manifest.Refusal(UpdateKey.Public, currentVersion);
            if (refusal is null)
            {
                file = new FileStream(Executable(manifest.Version), FileMode.Open, FileAccess.Read, FileShare.Read);
                if (manifest.Matches(file)) return (manifest.Version, file);
                refusal = "the file changed on the disk";
            }
            Log.Error($"Watchdog: update refused: {refusal}.");
        }
        catch (Exception error) when (error is IOException or UnauthorizedAccessException or JsonException)
        {
            Log.Error($"Watchdog: cannot read the update: {error.Message}");
        }
        file?.Dispose();
        return null;
    }

    /// <summary>La dernière version qui n'a pas marché sur ce PC : elle n'est plus essayée.</summary>
    public static string? FailedVersion() => File.Exists(Failed) ? File.ReadAllText(Failed).Trim() : null;

    public static void MarkFailed(string version)
    {
        Quietly(() => File.WriteAllText(Failed, version));
        Quietly(() => Directory.Delete(Path.GetDirectoryName(Executable(version))!, recursive: true));
    }

    /// <summary>Supprime les versions téléchargées dépassées. bin\NexusAgent.exe, posé par « setup », reste.</summary>
    public static void DeleteOlderThan(string version)
    {
        if (!Directory.Exists(Bin)) return;
        foreach (var folder in Directory.GetDirectories(Bin))
        {
            // Un exécutable encore en cours (la surveillance d'avant) refuse d'être supprimé : ce sera la prochaine fois.
            if (Version.TryParse(Path.GetFileName(folder), out var found) && found < Version.Parse(version))
                Quietly(() => Directory.Delete(folder, recursive: true));
        }
    }

    private static void Quietly(Action action)
    {
        try
        {
            action();
        }
        catch (Exception error) when (error is IOException or UnauthorizedAccessException)
        {
            Log.Info($"Update files: {error.Message}");
        }
    }
}
