using System.Security.Cryptography;
using System.Text;

namespace Nexus.Agent;

/// <summary>
/// Garde le jeton chiffré avec DPAPI, lié au compte Windows de l'utilisateur :
/// copié sur un autre compte ou un autre PC, le fichier est inutilisable.
/// </summary>
internal static class TokenStore
{
    // Sel propre à Nexus : un autre programme du même utilisateur qui appellerait
    // DPAPI sans le connaître ne pourrait pas déchiffrer le fichier par hasard.
    private static readonly byte[] Entropy = Encoding.UTF8.GetBytes("Nexus agent token v1");

    public static void Save(string token)
    {
        AgentPaths.EnsureFolder();
        var encrypted = ProtectedData.Protect(Encoding.UTF8.GetBytes(token), Entropy, DataProtectionScope.CurrentUser);
        File.WriteAllBytes(AgentPaths.Token, encrypted);
    }

    public static string? Load()
    {
        if (!File.Exists(AgentPaths.Token)) return null;
        var plain = ProtectedData.Unprotect(File.ReadAllBytes(AgentPaths.Token), Entropy, DataProtectionScope.CurrentUser);
        return Encoding.UTF8.GetString(plain);
    }

    public static void Delete() => File.Delete(AgentPaths.Token);
}
