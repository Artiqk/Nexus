using System.Text.Json;
using System.Text.RegularExpressions;

namespace Nexus.Agent.Commands;

/// <summary>
/// Lecture prudente des paramètres reçus. L'agent ne fait pas confiance au serveur
/// (règle 1 du protocole) : chaque commande déclare ce qu'elle accepte, tout le reste est refusé.
/// </summary>
internal sealed partial class Parameters
{
    private readonly JsonElement _values;

    private Parameters(JsonElement values) => _values = values;

    /// <summary>Vérifie que les paramètres forment un objet sans clé inattendue.</summary>
    public static Parameters Read(JsonElement? values, params string[] allowed)
    {
        if (values is not { } element || element.ValueKind is JsonValueKind.Undefined or JsonValueKind.Null)
            return new Parameters(default);
        if (element.ValueKind != JsonValueKind.Object)
            throw CommandError.InvalidParameter("Parameters must be an object.");
        foreach (var property in element.EnumerateObject())
        {
            if (!allowed.Contains(property.Name))
                throw CommandError.InvalidParameter($"Unexpected parameter: {property.Name}.");
        }
        return new Parameters(element);
    }

    /// <summary>Texte facultatif, non vide et de longueur bornée s'il est présent.</summary>
    public string? OptionalText(string name, int maxLength)
    {
        if (_values.ValueKind != JsonValueKind.Object || !_values.TryGetProperty(name, out var value) || value.ValueKind == JsonValueKind.Null)
            return null;
        if (value.ValueKind != JsonValueKind.String)
            throw CommandError.InvalidParameter($"{name} must be a string.");
        var text = value.GetString()!.Trim();
        if (text.Length == 0) return null;
        if (text.Length > maxLength)
            throw CommandError.InvalidParameter($"{name} is longer than {maxLength} characters.");
        return text;
    }

    /// <summary>
    /// Nom d'hôte ou adresse IP (v4 ou v6). Les caractères sont limités pour qu'aucune valeur
    /// ne puisse être prise pour une option ou une seconde commande.
    /// </summary>
    public string? OptionalHost(string name)
    {
        var host = OptionalText(name, 253);
        if (host is not null && (!HostPattern().IsMatch(host) || host.StartsWith('-')))
            throw CommandError.InvalidParameter($"{name} is not a valid host name or IP address.");
        return host;
    }

    [GeneratedRegex("^[A-Za-z0-9.:-]+$")]
    private static partial Regex HostPattern();
}
