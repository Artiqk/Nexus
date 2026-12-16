using System.Buffers.Binary;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// Les appareils du réseau local de ce PC, pour la carte de l'application.
///
/// Limites voulues : seulement le sous-réseau de la carte qui mène à Internet, seulement s'il
/// est privé (10/8, 172.16/12, 192.168/16), et 254 adresses au plus. Une simple requête ARP
/// par adresse, comme le fait Windows avant tout envoi : aucun port n'est sondé.
/// </summary>
internal sealed class NetworkDevicesCommand : ICommand
{
    private const int Parallel = 32;
    private static readonly TimeSpan NameTimeout = TimeSpan.FromSeconds(2);

    public string Id => "network_devices";

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        var (own, network) = LocalNetwork() ?? throw new CommandError("NO_NETWORK", "No connected private network found.");

        var found = new List<(IPAddress Ip, byte[] Mac)>();
        using var gate = new SemaphoreSlim(Parallel);
        var probes = Enumerable.Range(1, 254).Select(async host =>
        {
            var ip = new IPAddress(BitConverter.GetBytes(BinaryPrimitives.ReverseEndianness(network | (uint)host)));
            await gate.WaitAsync(cancel);
            try
            {
                // SendARP bloque jusqu'à une seconde pour une adresse vide : sur un thread du pool.
                var mac = await Task.Run(() => Arp(ip), cancel);
                if (mac is not null) lock (found) found.Add((ip, mac));
            }
            finally
            {
                gate.Release();
            }
        });
        await Task.WhenAll(probes);

        var devices = await Task.WhenAll(found.OrderBy(d => BinaryPrimitives.ReadUInt32BigEndian(d.Ip.GetAddressBytes())).Select(async d => new
        {
            ip = d.Ip.ToString(),
            mac = string.Join(":", d.Mac.Select(b => b.ToString("X2"))),
            name = await NameOf(d.Ip, cancel),
            vendor = Oui.Vendor(d.Mac),
            self = d.Ip.Equals(own),
        }));

        var subnet = new IPAddress(BitConverter.GetBytes(BinaryPrimitives.ReverseEndianness(network)));
        return new { subnet = $"{subnet}/24", devices };
    }

    /// <summary>L'adresse du PC et son /24, sur la carte qui a une passerelle IPv4.</summary>
    private static (IPAddress Own, uint Network)? LocalNetwork()
    {
        foreach (var card in NetworkInterface.GetAllNetworkInterfaces())
        {
            if (card.OperationalStatus != OperationalStatus.Up || card.NetworkInterfaceType == NetworkInterfaceType.Loopback) continue;
            var ip = card.GetIPProperties();
            if (!ip.GatewayAddresses.Any(g => g.Address.AddressFamily == AddressFamily.InterNetwork)) continue;
            var address = ip.UnicastAddresses.FirstOrDefault(a => a.Address.AddressFamily == AddressFamily.InterNetwork)?.Address;
            if (address is null) continue;
            var value = BinaryPrimitives.ReadUInt32BigEndian(address.GetAddressBytes());
            if (!IsPrivate(value)) continue;
            return (address, value & 0xFFFFFF00);
        }
        return null;
    }

    private static bool IsPrivate(uint ip) =>
        (ip & 0xFF000000) == 0x0A000000 || (ip & 0xFFF00000) == 0xAC100000 || (ip & 0xFFFF0000) == 0xC0A80000;

    private static byte[]? Arp(IPAddress ip)
    {
        var mac = new byte[6];
        var length = (uint)mac.Length;
        var destination = BitConverter.ToUInt32(ip.GetAddressBytes(), 0);
        return Native.SendARP(destination, 0, mac, ref length) == 0 && length == 6 ? mac : null;
    }

    /// <summary>Le nom donné par la box (DNS inverse), s'il arrive à temps.</summary>
    private static async Task<string?> NameOf(IPAddress ip, CancellationToken cancel)
    {
        try
        {
            using var timeout = CancellationTokenSource.CreateLinkedTokenSource(cancel);
            timeout.CancelAfter(NameTimeout);
            var entry = await Dns.GetHostEntryAsync(ip.ToString(), timeout.Token);
            return entry.HostName == ip.ToString() ? null : entry.HostName;
        }
        catch (Exception error) when (error is SocketException or OperationCanceledException or ArgumentException)
        {
            return null;
        }
    }
}
