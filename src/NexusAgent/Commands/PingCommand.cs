using System.Net.NetworkInformation;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// Sans paramètre : répond « pong », pour vérifier que l'agent est vivant.
/// Avec <c>host</c> : envoie 4 pings ICMP depuis ce PC.
/// </summary>
internal sealed class PingCommand : ICommand
{
    private const int Count = 4;
    private const int TimeoutMs = 2000; // 4 × 2 s restent sous le délai de 15 s du serveur.

    public string Id => CommandIds.Ping;

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var host = Parameters.Read(parameters, "host").OptionalHost("host");
        if (host is null) return new { reply = "pong" };

        using var ping = new Ping();
        var times = new List<long>();
        for (var i = 0; i < Count; i++)
        {
            cancel.ThrowIfCancellationRequested();
            try
            {
                var reply = await ping.SendPingAsync(host, TimeSpan.FromMilliseconds(TimeoutMs), cancellationToken: cancel);
                if (reply.Status == IPStatus.Success) times.Add(reply.RoundtripTime);
            }
            catch (PingException error)
            {
                // Le plus souvent, un nom d'hôte qui ne se résout pas.
                throw new CommandError("HOST_UNREACHABLE", $"{host}: {error.InnerException?.Message ?? error.Message}");
            }
        }

        if (times.Count == 0) throw new CommandError("HOST_UNREACHABLE", $"{host} is not responding.");
        return new { host, sent = Count, received = times.Count, average_ms = (long)Math.Round(times.Average()) };
    }
}
