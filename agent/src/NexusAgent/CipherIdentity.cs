using System.Security.Cryptography;
using System.Text;

namespace Nexus.Agent;

/// <summary>
/// La clé d'identité de ce PC pour SEC_CHAT : chaque téléphone la retient à sa première discussion et
/// refuse toute autre ensuite. Créée une seule fois, gardée comme le jeton (DPAPI, compte Windows de
/// l'utilisateur) ; elle survit aux mises à jour et à un nouvel appairage.
/// </summary>
internal static class CipherIdentity
{
    private static readonly byte[] Entropy = Encoding.UTF8.GetBytes("Nexus agent cipher identity v1");
    private static readonly Lock Gate = new();

    public static ECDsa Load()
    {
        lock (Gate)
        {
            if (File.Exists(AgentPaths.CipherIdentity))
            {
                try
                {
                    var saved = ECDsa.Create();
                    saved.ImportPkcs8PrivateKey(ProtectedData.Unprotect(File.ReadAllBytes(AgentPaths.CipherIdentity), Entropy, DataProtectionScope.CurrentUser), out _);
                    return saved;
                }
                catch (CryptographicException error)
                {
                    // Fichier abîmé, ou venu d'un autre compte : une nouvelle clé, que le téléphone fera accepter.
                    Log.Error($"cipher: the identity key is unreadable, a new one is made: {error.Message}");
                }
            }
            var key = ECDsa.Create(ECCurve.NamedCurves.nistP256);
            AgentPaths.EnsureFolder();
            File.WriteAllBytes(AgentPaths.CipherIdentity, ProtectedData.Protect(key.ExportPkcs8PrivateKey(), Entropy, DataProtectionScope.CurrentUser));
            return key;
        }
    }
}
