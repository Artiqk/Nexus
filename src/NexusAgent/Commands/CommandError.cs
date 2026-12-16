namespace Nexus.Agent.Commands;

/// <summary>
/// Échec annoncé au serveur : <see cref="Code"/> est lu par les clients,
/// le message n'est qu'une explication pour l'humain.
/// </summary>
internal sealed class CommandError(string code, string message) : Exception(message)
{
    public string Code { get; } = code;

    public static CommandError InvalidParameter(string message) => new("INVALID_PARAMETER", message);
}
