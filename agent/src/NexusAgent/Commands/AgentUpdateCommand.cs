using System.Net;
using System.Net.Http.Headers;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// agent_update : installe la version approuvée sur le téléphone. Jamais de lui-même : sans cette
/// commande signée, l'agent ne demande rien au serveur.
///
/// Télécharge la version dans bin\&lt;version&gt; et la vérifie, répond, puis rend la main à la surveillance,
/// qui l'essaie (<see cref="Watchdog"/>). Chaque version a son dossier : l'exécutable en cours n'est
/// jamais renommé ni remplacé, donc une coupure de courant laisse toujours l'ancien intact.
/// config.json n'est jamais touché.
/// </summary>
internal sealed class AgentUpdateCommand(AgentConfig config, string token, CancellationTokenSource stop) : ICommand
{
    /// <summary>Avant la fin du délai de la commande (600 s), pour répondre la vraie raison.</summary>
    private static readonly TimeSpan DownloadTimeout = TimeSpan.FromMinutes(9);

    /// <summary>Une seule à la fois. Prise pour de bon quand l'agent s'arrête pour laisser la place.</summary>
    private readonly SemaphoreSlim _one = new(1, 1);

    public string Id => CommandIds.AgentUpdate;

    /// <summary>Vrai quand l'agent s'arrête pour laisser la place à une nouvelle version.</summary>
    public bool Ready { get; private set; }

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var version = Parameters.Read(parameters, "version").OptionalText("version", 20)
            ?? throw CommandError.InvalidParameter("version is required.");
        if (Watchdog.IsTrial() || !await _one.WaitAsync(0, cancel)) throw new CommandError("UPDATE_BUSY", "An update is already running on this PC.");
        try
        {
            await PrepareAsync(version, cancel);
        }
        catch (Exception error)
        {
            _one.Release();
            if (error is HttpRequestException or IOException or UnauthorizedAccessException || (error is OperationCanceledException && !cancel.IsCancellationRequested))
            {
                Log.Error($"Update {version}: {error.Message}");
                throw new CommandError("UPDATE_FAILED", "The PC could not download the update.");
            }
            throw;
        }
        return new AfterReply(new { version }, () =>
        {
            Ready = true;
            stop.Cancel();
        });
    }

    /// <summary>La version demandée, signée et vérifiée, attend ensuite sur le disque.</summary>
    private async Task PrepareAsync(string version, CancellationToken cancel)
    {
        using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(30), MaxResponseContentBufferSize = 16 * Limits.Kb };
        http.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", token);
        var address = new Uri(new Uri(config.Server), "/api/v1/agent-update");

        using var answer = await http.GetAsync(address, cancel);
        if (answer.StatusCode == HttpStatusCode.NotFound) throw new CommandError("UPDATE_NOT_FOUND", "There is no update on the server.");
        answer.EnsureSuccessStatusCode();

        UpdateManifest manifest;
        try
        {
            manifest = UpdateManifest.Parse(await answer.Content.ReadAsStringAsync(cancel));
        }
        catch (JsonException)
        {
            throw Refused("the manifest is not valid JSON");
        }
        if (manifest.Refusal(UpdateKey.Public, Watchdog.AgentVersion()) is { } refusal) throw Refused(refusal);
        if (manifest.Version != version) throw new CommandError("UPDATE_CHANGED", $"The server now has version {manifest.Version}, not {version}.");

        UpdateFiles.DeleteOlderThan(Watchdog.AgentVersion());
        if (!UpdateFiles.IsDownloaded(manifest))
        {
            Log.Info($"Downloading update {version} ({manifest.Size / Limits.Mb} MB).");
            if (!await DownloadAsync(http, new Uri(address, "/api/v1/agent-update/file"), manifest, cancel)) throw Refused("the file is not the one that was signed");
        }
        UpdateFiles.SavePending(manifest);
    }

    private static CommandError Refused(string reason) => new("UPDATE_REFUSED", $"Update refused by the PC: {reason}.");

    private static async Task<bool> DownloadAsync(HttpClient http, Uri address, UpdateManifest manifest, CancellationToken cancel)
    {
        using var limit = CancellationTokenSource.CreateLinkedTokenSource(cancel);
        limit.CancelAfter(DownloadTimeout);
        using var answer = await http.GetAsync(address, HttpCompletionOption.ResponseHeadersRead, limit.Token);
        answer.EnsureSuccessStatusCode();

        var target = UpdateFiles.Executable(manifest.Version);
        var partial = target + ".part";
        Directory.CreateDirectory(Path.GetDirectoryName(target)!);
        try
        {
            await using (var file = new FileStream(partial, FileMode.Create, FileAccess.ReadWrite, FileShare.None))
            {
                await using var body = await answer.Content.ReadAsStreamAsync(limit.Token);
                var buffer = new byte[128 * Limits.Kb];
                int read;
                while ((read = await body.ReadAsync(buffer, limit.Token)) > 0)
                {
                    if (file.Length + read > manifest.Size) return false; // Plus gros que prévu : inutile de continuer.
                    file.Write(buffer, 0, read);
                }
                file.Flush(flushToDisk: true);
                if (!manifest.Matches(file)) return false;
            }
            File.Move(partial, target, overwrite: true);
            return true;
        }
        finally
        {
            File.Delete(partial); // Sans effet après le déplacement.
        }
    }
}
