using System.Buffers.Binary;
using System.Security.Cryptography;
using System.Text;

namespace Nexus.Agent;

/// <summary>
/// Le chiffrement d'une discussion SEC_CHAT, côté PC (PROTOCOLE.md, « Discussion chiffrée »). Les clés
/// ne servent qu'à cette discussion et ne quittent pas la mémoire. Le serveur ne peut ni lire, ni
/// changer, ni rejouer un message : tout écart lève une <see cref="CryptographicException"/>.
/// </summary>
internal sealed class CipherLine : IDisposable
{
    private const int KeyBytes = 32;
    private const int NonceBytes = 12;
    private const int TagBytes = 16;
    private const int CurveBytes = 26;

    private readonly byte[] _phone;
    private readonly byte[] _pc;
    private long _received;
    private long _sent;

    public string Key { get; }
    public string Ephemeral { get; }
    public string Signature { get; }

    /// <param name="identity">La clé d'identité de ce PC, celle que le téléphone retient.</param>
    /// <param name="offer">La clé que le téléphone a créée pour cette discussion, SPKI en base64.</param>
    public CipherLine(ECDsa identity, string deviceId, string phoneKey, string offer, string chat)
        : this(identity, ECDiffieHellman.Create(ECCurve.NamedCurves.nistP256), deviceId, phoneKey, offer, chat) { }

    /// <summary>Avec une clé donnée, pour les contrôles ; elle est libérée ici.</summary>
    internal CipherLine(ECDsa identity, ECDiffieHellman mine, string deviceId, string phoneKey, string offer, string chat)
    {
        using (mine)
        using (var theirs = ECDiffieHellman.Create())
        {
            var ephemeral = mine.ExportSubjectPublicKeyInfo();
            var bytes = Decode(offer);
            // Une clé P-256 commence toujours par les mêmes octets, qui nomment la courbe.
            if (bytes.Length != ephemeral.Length || !bytes.AsSpan(0, CurveBytes).SequenceEqual(ephemeral.AsSpan(0, CurveBytes)))
                throw new CryptographicException("The offer is not a P-256 key.");
            theirs.ImportSubjectPublicKeyInfo(bytes, out _);

            Key = Convert.ToBase64String(identity.ExportSubjectPublicKeyInfo());
            Ephemeral = Convert.ToBase64String(ephemeral);
            var text = Encoding.UTF8.GetBytes($"nexus-cipher:1:{deviceId}:{phoneKey}:{offer}:{Key}:{Ephemeral}:{chat}");
            Signature = Convert.ToBase64String(identity.SignData(text, HashAlgorithmName.SHA256, DSASignatureFormat.Rfc3279DerSequence));

            var secret = mine.DeriveRawSecretAgreement(theirs.PublicKey);
            var salt = SHA256.HashData(text);
            _phone = HKDF.DeriveKey(HashAlgorithmName.SHA256, secret, KeyBytes, salt, "phone"u8.ToArray());
            _pc = HKDF.DeriveKey(HashAlgorithmName.SHA256, secret, KeyBytes, salt, "pc"u8.ToArray());
            CryptographicOperations.ZeroMemory(secret);
        }
    }

    /// <summary>Le message n du téléphone, ou null s'il a déjà été reçu (renvoyé après une coupure).</summary>
    public string? Open(long n, string @sealed)
    {
        if (n <= _received && n > 0) return null;
        if (n != _received + 1) throw new CryptographicException("A message is missing.");
        var bytes = Decode(@sealed);
        if (bytes.Length < TagBytes) throw new CryptographicException("The message is too short.");
        var plain = new byte[bytes.Length - TagBytes];
        using var aes = new AesGcm(_phone, TagBytes);
        aes.Decrypt(Nonce(n), bytes.AsSpan(0, plain.Length), bytes.AsSpan(plain.Length), plain);
        _received = n;
        return Encoding.UTF8.GetString(plain);
    }

    /// <summary>Chiffre le message suivant du PC.</summary>
    public (long N, string Sealed) Seal(string text)
    {
        var plain = Encoding.UTF8.GetBytes(text);
        var bytes = new byte[plain.Length + TagBytes];
        using var aes = new AesGcm(_pc, TagBytes);
        aes.Encrypt(Nonce(++_sent), plain, bytes.AsSpan(0, plain.Length), bytes.AsSpan(plain.Length));
        return (_sent, Convert.ToBase64String(bytes));
    }

    private static byte[] Decode(string text)
    {
        try
        {
            return Convert.FromBase64String(text);
        }
        catch (FormatException error)
        {
            throw new CryptographicException("This is not base64.", error);
        }
    }

    private static byte[] Nonce(long n)
    {
        var nonce = new byte[NonceBytes];
        BinaryPrimitives.WriteInt64BigEndian(nonce.AsSpan(NonceBytes - sizeof(long)), n);
        return nonce;
    }

    public void Dispose()
    {
        CryptographicOperations.ZeroMemory(_phone);
        CryptographicOperations.ZeroMemory(_pc);
    }
}
