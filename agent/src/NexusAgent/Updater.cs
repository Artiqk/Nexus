using System.Net;
using System.Net.Http.Headers;
using System.Text.Json;
using Nexus.Agent.Commands;

namespace Nexus.Agent;

/// <summary>
/// La mise à jour, côté agent : au démarrage puis une fois par jour, demande la dernière version
/// signée, la télécharge dans bin\&lt;version&gt;, attend que rien ne tourne, puis rend la main à la
/// surveillance, qui l'essaie (<see cref="Watchdog"/>).
/// Chaque version a son dossier : l'exécutable en cours n'est jamais renommé ni remplacé, donc une
/// coupure de courant laisse toujours l'ancien intact. config.json n'est jamais touché.
/// </summary>
internal sealed class Updater(AgentConfig config, string token, AgentConnection connection, CancellationTokenSource stop)
{
    private static readonly TimeSpan CheckEvery = TimeSpan.FromDays(1);
    /// <summary>Après un échec réseau : à l'ouverture de session, le Wi-Fi n'est souvent pas encore là.</summary>
    private static readonly TimeSpan RetryAfter = TimeSpan.FromMinutes(15);
    private static readonly TimeSpan PollIdle = TimeSpan.FromSeconds(5);
    private static readonly TimeSpan DownloadTimeout = TimeSpan.FromMinutes(30);

    /// <summary>Vrai quand l'agent s'arrête pour laisser la place à une nouvelle version.</summary>
    public bool Ready { get; private set; }

    public async Task RunAsync()
    {
        if (!UpdateKey.IsSet)
        {
            Log.Info("Updates are off: this build has no update key.");
            return;
        }
        try
        {
            // À l'essai, cette version doit d'abord faire ses preuves.
            while (Watchdog.IsTrial()) await Task.Delay(PollIdle, stop.Token);
            UpdateFiles.DeleteOlderThan(Watchdog.AgentVersion());

            while (true)
            {
                var wait = CheckEvery;
                try
                {
                    if (await PrepareAsync())
                    {
                        while (PowerTimer.IsSet || Bsod.IsUp || !connection.TryClose()) await Task.Delay(PollIdle, stop.Token);
                        Ready = true;
                        stop.Cancel();
                        return;
                    }
                }
                catch (Exception error) when (!stop.IsCancellationRequested)
                {
                    Log.Error($"Update check failed, trying again in {RetryAfter.TotalMinutes:0} min: {error.Message}");
                    wait = RetryAfter;
                }
                await Task.Delay(wait, stop.Token);
            }
        }
        catch (OperationCanceledException)
        {
            // L'agent s'arrête.
        }
    }

    /// <summary>Vrai si une version plus récente, signée et vérifiée, attend sur le disque.</summary>
    private async Task<bool> PrepareAsync()
    {
        using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(30), MaxResponseContentBufferSize = 16 * Limits.Kb };
        http.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", token);
        var address = new Uri(new Uri(config.Server), "/api/v1/agent-update");

        using var answer = await http.GetAsync(address, stop.Token);
        if (answer.StatusCode == HttpStatusCode.NotFound) return false; // Rien sur ce serveur, ou serveur d'avant 0.20.0.
        answer.EnsureSuccessStatusCode();

        UpdateManifest manifest;
        try
        {
            manifest = UpdateManifest.Parse(await answer.Content.ReadAsStringAsync(stop.Token));
        }
        catch (JsonException)
        {
            Log.Error("Update refused: the manifest is not valid JSON.");
            return false;
        }
        if (manifest.Version == Watchdog.AgentVersion()) return false; // À jour.
        if (manifest.Refusal(UpdateKey.Public, Watchdog.AgentVersion()) is { } refusal)
        {
            Log.Error($"Update refused: {refusal}.");
            return false;
        }
        if (manifest.Version == UpdateFiles.FailedVersion())
        {
            Log.Info($"Update {manifest.Version} skipped: it already failed on this PC.");
            return false;
        }

        if (!UpdateFiles.IsDownloaded(manifest))
        {
            Log.Info($"Downloading update {manifest.Version} ({manifest.Size / Limits.Mb} MB).");
            if (!await DownloadAsync(http, new Uri(address, "/api/v1/agent-update/file"), manifest))
            {
                Log.Error("Update refused: the file is not the one that was signed.");
                return false;
            }
        }
        UpdateFiles.SavePending(manifest);
        Log.Info($"Update {manifest.Version} is ready, waiting for commands and timers to finish.");
        return true;
    }

    private async Task<bool> DownloadAsync(HttpClient http, Uri address, UpdateManifest manifest)
    {
        using var limit = CancellationTokenSource.CreateLinkedTokenSource(stop.Token);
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
