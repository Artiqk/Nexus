namespace Nexus.Agent;

/// <summary>
/// Emplacements des fichiers de l'agent. Tout est dans le profil de l'utilisateur
/// (%LOCALAPPDATA%\Nexus) : l'agent tourne dans sa session, sans droits administrateur.
/// </summary>
internal static class AgentPaths
{
    public static string Folder { get; } = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Nexus");

    /// <summary>Adresse du serveur et identité de l'appareil, en clair.</summary>
    public static string Config => Path.Combine(Folder, "config.json");

    /// <summary>Le jeton, chiffré avec DPAPI.</summary>
    public static string Token => Path.Combine(Folder, "token.bin");

    /// <summary>La clé d'identité de SEC_CHAT, chiffrée avec DPAPI.</summary>
    public static string CipherIdentity => Path.Combine(Folder, "cipher.bin");

    public static string Log => Path.Combine(Folder, "agent.log");

    /// <summary>NexusAgent.exe lui-même : relancé par la surveillance et par la clé Run.</summary>
    public static string Executable =>
        Environment.ProcessPath ?? throw new InvalidOperationException("Cannot find the agent executable.");

    /// <summary>Emplacement de l'agent installé par « setup » (exécutable téléchargé).</summary>
    public static string InstalledExecutable => Path.Combine(Folder, "bin", "NexusAgent.exe");

    public static void EnsureFolder() => Directory.CreateDirectory(Folder);
}
