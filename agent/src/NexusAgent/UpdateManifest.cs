using System.Globalization;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;
using System.Text.RegularExpressions;

namespace Nexus.Agent;

/// <summary>
/// Ce qui accompagne une mise à jour (PROTOCOLE.md, « Mise à jour de l'agent ») : version, taille
/// et empreinte du fichier, signées ensemble. Tout vient du serveur, donc rien n'est cru avant
/// <see cref="Refusal"/>. Aucune dépendance à Windows : agent/tests le vérifie partout.
/// </summary>
internal sealed partial record UpdateManifest(
    [property: JsonPropertyName("version")] string Version,
    [property: JsonPropertyName("size")] long Size,
    [property: JsonPropertyName("sha256")] string Sha256,
    [property: JsonPropertyName("signature")] string Signature)
{
    /// <summary>L'agent autonome fait environ 40 Mo : au-delà, même signé, ce n'est pas lui.</summary>
    public const long MaxSize = 150L * 1024 * 1024;

    // Trois nombres seulement : la version sert aussi de nom de dossier.
    [GeneratedRegex(@"\A[0-9]{1,5}\.[0-9]{1,5}\.[0-9]{1,5}\z")]
    private static partial Regex VersionFormat();

    public static UpdateManifest Create(string version, Stream file, ECDsa key)
    {
        var unsigned = new UpdateManifest(version, file.Length, Hash(file), "");
        var signature = key.SignData(unsigned.SignedText(), HashAlgorithmName.SHA256, DSASignatureFormat.Rfc3279DerSequence);
        return unsigned with { Signature = Convert.ToBase64String(signature) };
    }

    /// <summary>Pourquoi refuser cette mise à jour, ou null si elle est signée et plus récente.</summary>
    /// <param name="publicKey">SubjectPublicKeyInfo en base64.</param>
    public string? Refusal(string publicKey, string currentVersion)
    {
        if (Version is null || Sha256 is null || Signature is null) return "incomplete manifest";
        if (!VersionFormat().IsMatch(Version)) return "invalid version";
        if (!IsSignedWith(publicKey)) return "wrong signature";
        if (System.Version.Parse(Version) <= System.Version.Parse(currentVersion)) return $"{Version} is not newer than {currentVersion}";
        if (Size is <= 0 or > MaxSize) return "invalid size";
        return null;
    }

    /// <summary>Vrai si le fichier entier est bien celui qui a été signé.</summary>
    public bool Matches(Stream file) => file.Length == Size && Hash(file) == Sha256;

    public string ToJson() => JsonSerializer.Serialize(this);

    /// <exception cref="JsonException">Le texte n'est pas un manifeste.</exception>
    public static UpdateManifest Parse(string json) =>
        JsonSerializer.Deserialize<UpdateManifest>(json) ?? throw new JsonException("Empty update manifest.");

    private bool IsSignedWith(string publicKey)
    {
        try
        {
            using var key = ECDsa.Create();
            key.ImportSubjectPublicKeyInfo(Convert.FromBase64String(publicKey), out _);
            return key.VerifyData(SignedText(), Convert.FromBase64String(Signature), HashAlgorithmName.SHA256, DSASignatureFormat.Rfc3279DerSequence);
        }
        catch (Exception error) when (error is FormatException or CryptographicException)
        {
            return false;
        }
    }

    private byte[] SignedText() =>
        Encoding.UTF8.GetBytes($"nexus-agent-update-v1\n{Version}\n{Size.ToString(CultureInfo.InvariantCulture)}\n{Sha256}\n");

    private static string Hash(Stream file)
    {
        file.Position = 0;
        return Convert.ToHexStringLower(SHA256.HashData(file));
    }
}
