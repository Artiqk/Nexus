using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace Nexus.Agent;

/// <summary>
/// Réglages ajoutés à la fin de NexusAgent.exe par le serveur, au téléchargement depuis le
/// tableau de bord : son adresse, et parfois un code d'appairage. Ajouter des octets après un
/// exécutable ne change rien à son fonctionnement.
/// Format (le même que src/http/admin/routes/agent.js du serveur) : JSON en UTF-8,
/// sa longueur sur 4 octets petit-boutistes, puis « NEXUSCFG ».
/// </summary>
internal sealed record Embedded(
    [property: JsonPropertyName("server")] string? Server,
    [property: JsonPropertyName("code")] string? Code)
{
    private static readonly byte[] Magic = "NEXUSCFG"u8.ToArray();
    private const int MaxLength = 4096;

    /// <summary>Les réglages de cet exécutable, ou null s'il n'en a pas (agent compilé à la main).</summary>
    public static Embedded? Read()
    {
        try
        {
            using var file = new FileStream(AgentPaths.Executable, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete);
            if (file.Length < 12) return null;
            var tail = new byte[12];
            file.Seek(-12, SeekOrigin.End);
            file.ReadExactly(tail);
            if (!tail.AsSpan(4).SequenceEqual(Magic)) return null;
            var length = BitConverter.ToInt32(tail, 0);
            if (length <= 0 || length > MaxLength || length > file.Length - 12) return null;
            var json = new byte[length];
            file.Seek(-12 - length, SeekOrigin.End);
            file.ReadExactly(json);
            return JsonSerializer.Deserialize<Embedded>(Encoding.UTF8.GetString(json));
        }
        catch (Exception error) when (error is IOException or JsonException or UnauthorizedAccessException)
        {
            return null;
        }
    }
}
