using System.Net.Http.Json;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace Nexus.Agent;

/// <summary>
/// Échange un code d'appairage contre un jeton (PROTOCOLE.md, section 1).
/// Le serveur ne donne le jeton qu'une fois : il est chiffré et rangé aussitôt.
/// </summary>
internal static class Pairing
{
    private sealed record Response(
        [property: JsonPropertyName("device_id")] string DeviceId,
        [property: JsonPropertyName("type")] string Type,
        [property: JsonPropertyName("name")] string Name,
        [property: JsonPropertyName("token")] string Token);

    private sealed record ErrorBody([property: JsonPropertyName("error")] ErrorDetail? Error);

    private sealed record ErrorDetail(
        [property: JsonPropertyName("code")] string Code,
        [property: JsonPropertyName("message")] string Message);

    /// <returns>true si l'appairage a réussi.</returns>
    public static async Task<bool> RunAsync(string server, string code)
    {
        if (!Uri.TryCreate(server, UriKind.Absolute, out var uri) || (uri.Scheme != Uri.UriSchemeHttp && uri.Scheme != Uri.UriSchemeHttps))
        {
            Log.Error($"Invalid server address: {server}. Expected http://… or https://…");
            return false;
        }
        if (uri.Scheme == Uri.UriSchemeHttp && !uri.IsLoopback)
            Log.Info("Warning: plain http, the token will travel unencrypted. Use https outside of local tests.");

        using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(15) };
        HttpResponseMessage response;
        try
        {
            response = await http.PostAsJsonAsync(new Uri(uri, "/api/v1/pairing"), new { code = code.Trim().ToUpperInvariant() });
        }
        catch (Exception error) when (error is HttpRequestException or TaskCanceledException)
        {
            Log.Error($"Cannot reach the server: {error.Message}");
            return false;
        }

        if (!response.IsSuccessStatusCode)
        {
            var detail = await ReadError(response);
            Log.Error($"Pairing refused ({(int)response.StatusCode}): {detail}");
            return false;
        }

        var device = await response.Content.ReadFromJsonAsync<Response>();
        if (device is null || string.IsNullOrEmpty(device.Token))
        {
            Log.Error("Unexpected answer from the server.");
            return false;
        }
        if (device.Type != "agent")
        {
            // Un code créé pour une application donnerait un jeton inutilisable ici.
            Log.Error($"This code was created for a device of type \"{device.Type}\", not an agent.");
            return false;
        }

        TokenStore.Save(device.Token);
        // Un nouvel appairage garde les applications et le réglage du shell déjà configurés.
        AgentConfig? previous;
        try
        {
            previous = AgentConfig.Load();
        }
        catch (JsonException)
        {
            previous = null; // Fichier abîmé : on repart de zéro.
        }
        var config = new AgentConfig(uri.GetLeftPart(UriPartial.Authority), device.DeviceId, device.Name);
        if (previous is not null) config = config with { Apps = previous.Apps, Shell = previous.Shell };
        config.Save();
        Log.Info($"Paired as {device.DeviceId} ({device.Name}).");
        return true;
    }

    private static async Task<string> ReadError(HttpResponseMessage response)
    {
        try
        {
            var body = await response.Content.ReadFromJsonAsync<ErrorBody>();
            if (body?.Error is { } error) return $"{error.Code}: {error.Message}";
        }
        catch (JsonException)
        {
        }
        return response.ReasonPhrase ?? "unknown error";
    }
}
