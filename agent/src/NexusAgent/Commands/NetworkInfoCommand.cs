using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>La carte réseau qui mène à Internet : celle qui a une passerelle IPv4.</summary>
internal sealed class NetworkInfoCommand : ICommand
{
    public string Id => CommandIds.NetworkInfo;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);

        foreach (var card in NetworkInterface.GetAllNetworkInterfaces())
        {
            if (card.OperationalStatus != OperationalStatus.Up || card.NetworkInterfaceType == NetworkInterfaceType.Loopback) continue;
            var ip = card.GetIPProperties();
            var gateway = ip.GatewayAddresses.FirstOrDefault(g => g.Address.AddressFamily == AddressFamily.InterNetwork);
            if (gateway is null) continue;

            return Task.FromResult<object>(new
            {
                @interface = card.Name,
                description = card.Description,
                ipv4 = ip.UnicastAddresses.FirstOrDefault(a => a.Address.AddressFamily == AddressFamily.InterNetwork)?.Address.ToString(),
                gateway = gateway.Address.ToString(),
                dns = string.Join(", ", ip.DnsAddresses.Where(a => a.AddressFamily == AddressFamily.InterNetwork)),
                mac = string.Join(":", card.GetPhysicalAddress().GetAddressBytes().Select(b => b.ToString("X2"))),
                speed_mbps = card.Speed > 0 ? card.Speed / 1_000_000 : (long?)null,
            });
        }

        throw new CommandError("NO_NETWORK", "No connected network card with a gateway.");
    }
}
