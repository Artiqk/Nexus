using System.Collections.Concurrent;
using System.Net;
using System.Net.Http.Headers;
using System.Text.Json;
using Nexus.Agent.Commands;

namespace Nexus.Agent;

/// <summary>
/// Les gros fichiers vers le téléphone (PROTOCOLE.md, « Gros fichiers »). file_get ne fait que
/// décrire le fichier ; quand le serveur demande les octets, ils partent tels quels, par morceaux,
/// sur une connexion à part. Le serveur ne peut demander que ce qu'un file_get signé a déjà ouvert.
/// </summary>
internal sealed class FileUploads(AgentConfig config, string token)
{
    /// <summary>Un fichier que le téléphone a demandé : sa taille et sa date ne doivent plus bouger.</summary>
    private sealed record Offer(JsonElement? Parameters, long Size, DateTime Modified, DateTime Until);

    private const int ChunkBytes = 128 * Limits.Kb;
    /// <summary>Un peu plus que les 5 minutes pendant lesquelles le serveur accepte une reprise.</summary>
    private static readonly TimeSpan OfferLife = TimeSpan.FromMinutes(10);
    /// <summary>Sans un octet de plus. Le serveur coupe le premier, à 60 s.</summary>
    private static readonly TimeSpan StallMax = TimeSpan.FromSeconds(90);

    // Jamais de redirection : elle emporterait le jeton. Pas de durée totale : StallMax suffit.
    private static readonly HttpClient Http = new(new SocketsHttpHandler
    {
        AllowAutoRedirect = false,
        ConnectTimeout = TimeSpan.FromSeconds(20),
        PooledConnectionLifetime = TimeSpan.FromMinutes(5),
    })
    { Timeout = Timeout.InfiniteTimeSpan };

    private readonly ConcurrentDictionary<string, Offer> _offers = new(StringComparer.Ordinal);

    /// <summary>La réponse de file_get : le fichier est décrit, et reste ici jusqu'à « upload ».</summary>
    public object Describe(string requestId, JsonElement? parameters)
    {
        var file = FileReader.Find(Parameters.Read(parameters, "path"));
        if (file.Length > Limits.StreamMaxBytes) throw new CommandError("FILE_TOO_BIG", $"{file.Name} is larger than 1 GB.");
        FileReader.Open(file).Dispose(); // illisible : autant le dire tout de suite

        foreach (var (id, old) in _offers) if (old.Until < DateTime.UtcNow) _offers.TryRemove(id, out _);
        _offers[requestId] = new Offer(parameters, file.Length, file.LastWriteTimeUtc, DateTime.UtcNow + OfferLife);
        return new
        {
            name = file.Name,
            size = file.Length,
            mime = FileKinds.Mime(file.Extension),
            modified = FileReader.UnixMs(file.LastWriteTimeUtc),
            stream = true,
        };
    }

    /// <summary>Envoie le fichier depuis <paramref name="offset"/>. Une <see cref="CommandError"/> dit pourquoi il ne peut pas partir.</summary>
    public async Task SendAsync(string requestId, string transferId, long offset, CancellationToken stop)
    {
        if (!_offers.TryGetValue(requestId, out var offer) || offer.Until < DateTime.UtcNow || offset < 0 || offset > offer.Size)
            throw new CommandError("FILE_NOT_AVAILABLE", "This file is no longer available. Ask for it again.");
        // Tout est revérifié : le dossier de l'utilisateur, les liens, puis le fichier lui-même.
        var file = FileReader.Find(Parameters.Read(offer.Parameters, "path"));
        await using var stream = FileReader.Open(file);
        if (stream.Length != offer.Size || file.LastWriteTimeUtc != offer.Modified)
            throw new CommandError("FILE_CHANGED", $"{file.Name} has changed on the PC. Ask for it again.");
        stream.Position = offset;

        using var idle = CancellationTokenSource.CreateLinkedTokenSource(stop);
        using var request = new HttpRequestMessage(HttpMethod.Put, new Uri(new Uri(config.Server), "/api/v1/uploads/" + Uri.EscapeDataString(transferId)));
        request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", token);
        request.Content = new Body(stream, offer.Size - offset, () =>
        {
            idle.CancelAfter(StallMax);
            Native.SetThreadExecutionState(Native.ExecutionSystemRequired); // le PC ne se met pas en veille en route
        });
        idle.CancelAfter(StallMax);
        try
        {
            using var response = await Http.SendAsync(request, idle.Token);
            Log.Info(response.StatusCode == HttpStatusCode.NoContent
                ? $"file_get: sent {offer.Size - offset} bytes of {UserFolder.Relative(file.FullName)}"
                : $"file_get: the server refused the file ({(int)response.StatusCode})");
        }
        catch (Exception error) when (error is HttpRequestException or IOException || error is OperationCanceledException && !stop.IsCancellationRequested)
        {
            // Le téléphone est parti, ou le réseau a coupé : il redemandera la suite.
            Log.Info($"file_get: stopped before the end ({error.InnerException?.Message ?? error.Message})");
        }
        finally
        {
            _offers.TryUpdate(requestId, offer with { Until = DateTime.UtcNow + OfferLife }, offer);
        }
    }

    /// <summary>Exactement <paramref name="length"/> octets de <paramref name="source"/>, un morceau à la fois.</summary>
    private sealed class Body(Stream source, long length, Action moved) : HttpContent
    {
        protected override Task SerializeToStreamAsync(Stream target, TransportContext? context) => SerializeToStreamAsync(target, context, CancellationToken.None);

        protected override async Task SerializeToStreamAsync(Stream target, TransportContext? context, CancellationToken cancel)
        {
            var buffer = new byte[ChunkBytes];
            for (var left = length; left > 0;)
            {
                var read = await source.ReadAsync(buffer.AsMemory(0, (int)Math.Min(buffer.Length, left)), cancel);
                if (read == 0) throw new IOException("The file became shorter.");
                await target.WriteAsync(buffer.AsMemory(0, read), cancel);
                left -= read;
                moved();
            }
        }

        protected override bool TryComputeLength(out long size)
        {
            size = length;
            return true;
        }
    }
}
