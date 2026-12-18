using System.ComponentModel;
using System.Diagnostics;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// Ouvre un lien dans le navigateur par défaut. Seulement http et https : un lien
/// « file: » ou « ms-settings: » lancerait un programme ou ouvrirait un fichier, et l'agent
/// ne fait pas confiance au serveur (règle 1 du protocole), même s'il vérifie déjà.
/// </summary>
internal sealed class OpenUrlCommand : ICommand
{
    private const int MaxLength = 2048;

    public string Id => CommandIds.OpenUrl;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var text = Parameters.Read(parameters, "url").OptionalText("url", MaxLength)
            ?? throw CommandError.InvalidParameter("url is required.");
        if (text.Any(c => char.IsWhiteSpace(c) || char.IsControl(c))
            || !Uri.TryCreate(text, UriKind.Absolute, out var uri)
            || (uri.Scheme != Uri.UriSchemeHttp && uri.Scheme != Uri.UriSchemeHttps))
            throw CommandError.InvalidParameter("url must be an http or https link.");

        try
        {
            // UseShellExecute : Windows choisit le navigateur par défaut de l'utilisateur.
            using var process = Process.Start(new ProcessStartInfo(uri.AbsoluteUri) { UseShellExecute = true });
            return Task.FromResult<object>(new { url = uri.AbsoluteUri });
        }
        catch (Win32Exception error)
        {
            throw new CommandError("OPEN_FAILED", error.Message);
        }
    }
}
