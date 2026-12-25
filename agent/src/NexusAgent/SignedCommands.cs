using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using Nexus.Agent.Commands;

namespace Nexus.Agent;

/// <summary>
/// Vérifie que chaque commande vient d'un téléphone approuvé sur ce PC (PROTOCOLE.md,
/// « Commandes signées »). Le serveur ne fait que transmettre : il ne peut ni créer, ni changer,
/// ni rejouer une commande.
/// </summary>
internal sealed class SignedCommands
{
    /// <summary>Ce qu'un téléphone a signé, une fois tout vérifié.</summary>
    public sealed record Opened(string CmdId, JsonElement? Parameters, string Key);

    private const string Prefix = "nexus-command:1:";
    private const string CodeAlphabet = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private const int CodeLength = 16;
    private const int CodeGroup = 4;
    private const int NonceMaxChars = 64;
    /// <summary>L'écart accepté entre l'heure du téléphone et celle du PC, envoi d'un gros fichier compris.</summary>
    private static readonly long WindowMs = (long)TimeSpan.FromMinutes(5).TotalMilliseconds;

    private readonly string _deviceId;
    private readonly Lock _lock = new();
    private readonly HashSet<string> _trusted;
    /// <summary>Les nonces déjà vus, avec leur heure : oubliés quand l'heure seule suffit à refuser.</summary>
    private readonly Dictionary<string, long> _seen = new(StringComparer.Ordinal);
    // shortcut: les nonces ne survivent pas à un redémarrage de l'agent, remplacés par cette heure. Un téléphone
    // en avance de plus que la durée du redémarrage laisse une fenêtre de rejeu ; les écrire sur le disque si ça compte.
    private readonly long _startedAt = Now();

    public SignedCommands(AgentConfig config)
    {
        _deviceId = config.DeviceId;
        _trusted = new HashSet<string>(config.Phones.Keys, StringComparer.Ordinal);
    }

    /// <summary>Ouvre un message « command », ou lève l'erreur à répondre.</summary>
    public Opened Open(JsonElement message)
    {
        var payload = Text(message, "payload");
        var signature = Text(message, "signature");
        var key = Text(message, "key");
        if (payload is null || signature is null || key is null || !IsSignedBy(key, payload, signature))
            throw new CommandError("BAD_SIGNATURE", "This command is not signed by a phone.");

        string? agentId, cmdId, nonce;
        long at;
        JsonElement? parameters;
        try
        {
            using var document = JsonDocument.Parse(payload);
            var root = document.RootElement;
            agentId = Text(root, "agent_id");
            cmdId = Text(root, "cmd_id");
            nonce = Text(root, "nonce");
            at = root.GetProperty("at").GetInt64();
            parameters = root.TryGetProperty("parameters", out var value) ? value.Clone() : null;
        }
        catch (Exception error) when (error is JsonException or InvalidOperationException or KeyNotFoundException or FormatException)
        {
            throw CommandError.InvalidParameter("The signed command is not readable.");
        }
        if (cmdId is null || nonce is null || nonce.Length is 0 or > NonceMaxChars)
            throw CommandError.InvalidParameter("The signed command is not complete.");
        if (agentId != _deviceId) throw new CommandError("WRONG_PC", "This command was signed for another PC.");

        var now = Now();
        if (at < now - WindowMs || at > now + WindowMs) throw Expired();
        lock (_lock)
        {
            if (!_trusted.Contains(key))
            {
                if (cmdId != CommandIds.TrustPhone)
                    throw new CommandError("PHONE_NOT_APPROVED", "This phone is not approved on this PC. Unlock the PC again to ask.");
            }
            else
            {
                if (at < _startedAt) throw Expired();
                foreach (var old in _seen.Where(entry => entry.Value < now - WindowMs).Select(entry => entry.Key).ToList()) _seen.Remove(old);
                if (!_seen.TryAdd(nonce, at)) throw new CommandError("REPLAYED", "This command was already received.");
            }
        }
        return new Opened(cmdId, parameters, key);
    }

    public bool IsTrusted(string key)
    {
        lock (_lock) return _trusted.Contains(key);
    }

    /// <summary>Le nom sous lequel ce téléphone a été approuvé.</summary>
    public static string NameOf(string key) => AgentConfig.Load()?.Phones.GetValueOrDefault(key) ?? "phone";

    /// <summary>Approuve un téléphone, pour de bon : écrit dans config.json, puis accepté tout de suite.</summary>
    public void Trust(string key, string name)
    {
        // Relu : le fichier a pu être modifié à la main depuis le démarrage.
        var config = AgentConfig.Load() ?? throw new InvalidOperationException("config.json is missing.");
        (config with { Phones = new Dictionary<string, string>(config.Phones) { [key] = name } }).Save();
        lock (_lock) _trusted.Add(key);
    }

    /// <summary>Le code d'une clé, le même que sur le téléphone : 80 bits de son SHA-256, en quatre groupes de quatre.</summary>
    public static string CodeOf(string key)
    {
        var hash = SHA256.HashData(Convert.FromBase64String(key));
        var code = new StringBuilder();
        for (var i = 0; i < CodeLength; i++)
        {
            if (i > 0 && i % CodeGroup == 0) code.Append(' ');
            var bit = i * 5;
            var pair = hash[bit / 8] << 8 | hash[bit / 8 + 1];
            code.Append(CodeAlphabet[pair >> (11 - bit % 8) & 31]);
        }
        return code.ToString();
    }

    private static bool IsSignedBy(string key, string payload, string signature)
    {
        try
        {
            using var phone = ECDsa.Create();
            phone.ImportSubjectPublicKeyInfo(Convert.FromBase64String(key), out _);
            return phone.VerifyData(Encoding.UTF8.GetBytes(Prefix + payload), Convert.FromBase64String(signature),
                HashAlgorithmName.SHA256, DSASignatureFormat.Rfc3279DerSequence);
        }
        catch (Exception error) when (error is FormatException or CryptographicException)
        {
            return false;
        }
    }

    private static CommandError Expired() =>
        new("EXPIRED", "This command was signed too long ago. Check that the phone and the PC show the same time.");

    private static long Now() => DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();

    private static string? Text(JsonElement element, string name) =>
        element.ValueKind == JsonValueKind.Object && element.TryGetProperty(name, out var value) && value.ValueKind == JsonValueKind.String ? value.GetString() : null;
}
