using System.Diagnostics;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// Le chemin vers un hôte, routeur par routeur : un ping par saut, avec une durée de vie (TTL)
/// qui augmente de 1 à chaque fois. Chaque routeur qui jette le paquet se fait ainsi connaître.
/// </summary>
internal sealed class TracerouteCommand : ICommand
{
    private const int MaxHops = 30;
    private const int TimeoutMs = 1500; // 30 sauts × 1,5 s restent sous le délai de 90 s du serveur.

    public string Id => CommandIds.Traceroute;

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var host = Parameters.Read(parameters, "host").OptionalHost("host")
            ?? throw CommandError.InvalidParameter("host is required.");

        IPAddress target;
        try
        {
            var addresses = await Dns.GetHostAddressesAsync(host, cancel);
            target = addresses.FirstOrDefault(a => a.AddressFamily == AddressFamily.InterNetwork) ?? addresses.First();
        }
        catch (SocketException error)
        {
            throw new CommandError("HOST_UNREACHABLE", $"{host}: {error.Message}");
        }

        using var ping = new Ping();
        var hops = new List<object>();
        var reached = false;
        var buffer = new byte[32];
        for (var ttl = 1; ttl <= MaxHops && !reached; ttl++)
        {
            cancel.ThrowIfCancellationRequested();
            // RoundtripTime vaut 0 pour une réponse « TTL expiré » : on mesure soi-même.
            var clock = Stopwatch.StartNew();
            var reply = await ping.SendPingAsync(target, TimeSpan.FromMilliseconds(TimeoutMs), buffer, new PingOptions(ttl, dontFragment: true), cancel);
            clock.Stop();

            var answered = reply.Status is IPStatus.Success or IPStatus.TtlExpired;
            reached = reply.Status == IPStatus.Success;
            hops.Add(new
            {
                hop = ttl,
                address = answered ? reply.Address.ToString() : null,
                ms = answered ? clock.ElapsedMilliseconds : (long?)null,
            });
        }

        return new { host, address = target.ToString(), reached, hops };
    }
}
