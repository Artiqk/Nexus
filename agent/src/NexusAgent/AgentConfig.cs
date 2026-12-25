using System.Text.Json;
using System.Text.Json.Serialization;

namespace Nexus.Agent;

/// <summary>
/// Configuration locale, dans %LOCALAPPDATA%\Nexus\config.json. « pair » remplit les trois
/// premiers champs ; les applications et le shell se règlent à la main, sur le PC seulement ;
/// les téléphones s'ajoutent en les approuvant sur le PC.
/// Le jeton n'y est pas : il est rangé à part, chiffré (voir <see cref="TokenStore"/>).
/// </summary>
internal sealed record AgentConfig(
    [property: JsonPropertyName("server")] string Server,
    [property: JsonPropertyName("device_id")] string DeviceId,
    [property: JsonPropertyName("name")] string Name)
{
    private static readonly JsonSerializerOptions Options = new()
    {
        WriteIndented = true,
        AllowTrailingCommas = true, // Retirer la dernière ligne de « phones » laisse une virgule.
    };

    /// <summary>Applications que launch_app lance en plus du menu Démarrer. Le serveur n'en connaît que l'id et le nom.</summary>
    [JsonPropertyName("apps")]
    public IReadOnlyList<AppEntry> Apps { get; init; } = [];

    /// <summary>
    /// Active la commande shell. Faux par défaut, et seulement modifiable dans ce fichier :
    /// celui qui prendrait le contrôle du serveur ne doit pas pouvoir l'activer.
    /// </summary>
    [JsonPropertyName("shell")]
    public bool Shell { get; init; }

    /// <summary>
    /// Les téléphones approuvés sur ce PC : clé publique → nom. Eux seuls peuvent envoyer des
    /// commandes. Effacer la ligne d'un téléphone, puis relancer l'agent, lui retire ce droit.
    /// </summary>
    [JsonPropertyName("phones")]
    public IReadOnlyDictionary<string, string> Phones { get; init; } = new Dictionary<string, string>();

    public static AgentConfig? Load()
    {
        if (!File.Exists(AgentPaths.Config)) return null;
        return JsonSerializer.Deserialize<AgentConfig>(File.ReadAllText(AgentPaths.Config), Options);
    }

    public void Save()
    {
        AgentPaths.EnsureFolder();
        File.WriteAllText(AgentPaths.Config, JsonSerializer.Serialize(this, Options));
    }

    /// <summary>http://… devient ws://…/ws/agent, https://… devient wss://…/ws/agent.</summary>
    public Uri WebSocketUri()
    {
        var builder = new UriBuilder(new Uri(Server));
        builder.Scheme = builder.Scheme == Uri.UriSchemeHttps ? "wss" : "ws";
        builder.Path = builder.Path.TrimEnd('/') + "/ws/agent";
        return builder.Uri;
    }
}

/// <summary>Une application lançable. Exemple : { "id": "firefox", "name": "Firefox", "path": "C:\\Program Files\\Mozilla Firefox\\firefox.exe" }</summary>
internal sealed record AppEntry(
    [property: JsonPropertyName("id")] string Id,
    [property: JsonPropertyName("name")] string Name,
    [property: JsonPropertyName("path")] string Path)
{
    /// <summary>Arguments facultatifs, passés un par un, jamais concaténés.</summary>
    [JsonPropertyName("arguments")]
    public IReadOnlyList<string> Arguments { get; init; } = [];
}
