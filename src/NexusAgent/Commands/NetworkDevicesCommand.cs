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
    /// <summary>
    /// Requêtes ARP en même temps. Une adresse vide bloque SendARP jusqu'à 3 s (trois essais
    /// d'une seconde) : 254 adresses / 64 ≈ 4 tours, soit une douzaine de secondes au pire.
    /// </summary>
    private const int Workers = 64;
    /// <summary>Temps de balayage au plus ; on rend ce qu'on a trouvé, bien avant les 30 s du serveur.</summary>
    private static readonly TimeSpan Budget = TimeSpan.FromSeconds(18);
    private static readonly TimeSpan NameTimeout = TimeSpan.FromSeconds(2);

    /// <summary>Cartes virtuelles ou VPN, à éviter si une vraie carte réseau est là.</summary>
    private static readonly string[] Virtual =
    {
        "virtual", "vethernet", "hyper-v", "vmware", "virtualbox", "vpn", "tap-", "tun", "wireguard",
        "tailscale", "zerotier", "hamachi", "loopback", "pseudo", "docker", "wsl",
    };

    public string Id => CommandIds.NetworkDevices;

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        var (own, network) = LocalNetwork() ?? throw new CommandError("NO_NETWORK", "No connected private network found.");

        // Threads dédiés : SendARP bloque, et le pool de threads .NET ne grossit que lentement.
        // Avec Task.Run, le balayage dépassait facilement le délai du serveur.
        var found = new List<(IPAddress Ip, byte[] Mac)>();
        var queue = new System.Collections.Concurrent.ConcurrentQueue<uint>(Enumerable.Range(1, 254).Select(h => network | (uint)h));
        var source = BitConverter.ToUInt32(own.GetAddressBytes(), 0);
        var deadline = DateTime.UtcNow + Budget;
        var workers = Enumerable.Range(0, Workers).Select(_ => Task.Factory.StartNew(() =>
        {
            while (!cancel.IsCancellationRequested && DateTime.UtcNow < deadline && queue.TryDequeue(out var value))
            {
                var ip = new IPAddress(BitConverter.GetBytes(BinaryPrimitives.ReverseEndianness(value)));
                var mac = ip.Equals(own) ? OwnMac(own) : Arp(ip, source);
                if (mac is not null) lock (found) found.Add((ip, mac));
            }
        }, cancel, TaskCreationOptions.LongRunning, TaskScheduler.Default)).ToArray();

        // Au-delà du budget, on n'attend pas les dernières requêtes encore bloquées
        var all = Task.WhenAll(workers);
        var left = deadline - DateTime.UtcNow + TimeSpan.FromSeconds(1);
        var finished = await Task.WhenAny(all, Task.Delay(left > TimeSpan.Zero ? left : TimeSpan.Zero, cancel)) == all;
        cancel.ThrowIfCancellationRequested();
        List<(IPAddress Ip, byte[] Mac)> seen;
        lock (found) seen = found.ToList();
        var partial = !finished || !queue.IsEmpty;

        var devices = await Task.WhenAll(seen.OrderBy(d => BinaryPrimitives.ReadUInt32BigEndian(d.Ip.GetAddressBytes())).Select(async d => new
        {
            ip = d.Ip.ToString(),
            mac = string.Join(":", d.Mac.Select(b => b.ToString("X2"))),
            name = await NameOf(d.Ip, cancel),
            vendor = Oui.Vendor(d.Mac),
            self = d.Ip.Equals(own),
        }));

        var subnet = new IPAddress(BitConverter.GetBytes(BinaryPrimitives.ReverseEndianness(network)));
        return new { subnet = $"{subnet}/24", devices, partial };
    }

    /// <summary>
    /// L'adresse du PC et son /24, sur la carte qui a une passerelle IPv4 et une adresse
    /// privée. Une vraie carte (Ethernet, Wi-Fi) passe avant une carte virtuelle ou un VPN.
    /// </summary>
    private static (IPAddress Own, uint Network)? LocalNetwork()
    {
        var candidates = new List<(IPAddress Own, uint Network, int Rank)>();
        foreach (var card in NetworkInterface.GetAllNetworkInterfaces())
        {
            if (card.OperationalStatus != OperationalStatus.Up) continue;
            if (card.NetworkInterfaceType is NetworkInterfaceType.Loopback or NetworkInterfaceType.Tunnel) continue;
            var ip = card.GetIPProperties();
            if (!ip.GatewayAddresses.Any(g => g.Address.AddressFamily == AddressFamily.InterNetwork && !g.Address.Equals(IPAddress.Any))) continue;
            var address = ip.UnicastAddresses.Select(a => a.Address)
                .FirstOrDefault(a => a.AddressFamily == AddressFamily.InterNetwork && IsPrivate(BinaryPrimitives.ReadUInt32BigEndian(a.GetAddressBytes())));
            if (address is null) continue;
            var label = (card.Name + " " + card.Description).ToLowerInvariant();
            var physical = card.NetworkInterfaceType is NetworkInterfaceType.Ethernet or NetworkInterfaceType.Wireless80211 or NetworkInterfaceType.GigabitEthernet;
            var rank = (Virtual.Any(label.Contains) ? 2 : 0) + (physical ? 0 : 1);
            candidates.Add((address, BinaryPrimitives.ReadUInt32BigEndian(address.GetAddressBytes()) & 0xFFFFFF00, rank));
        }
        if (candidates.Count == 0) return null;
        var best = candidates.OrderBy(c => c.Rank).First();
        return (best.Own, best.Network);
    }

    /// <summary>La MAC de la carte qui porte cette adresse (SendARP ne répond pas pour soi-même).</summary>
    private static byte[]? OwnMac(IPAddress own)
    {
        foreach (var card in NetworkInterface.GetAllNetworkInterfaces())
        {
            if (!card.GetIPProperties().UnicastAddresses.Any(a => a.Address.Equals(own))) continue;
            var mac = card.GetPhysicalAddress().GetAddressBytes();
            return mac.Length == 6 ? mac : null;
        }
        return null;
    }

    private static bool IsPrivate(uint ip) =>
        (ip & 0xFF000000) == 0x0A000000 || (ip & 0xFFF00000) == 0xAC100000 || (ip & 0xFFFF0000) == 0xC0A80000;

    /// <summary>Une requête ARP, envoyée depuis l'adresse de la carte choisie.</summary>
    private static byte[]? Arp(IPAddress ip, uint source)
    {
        var mac = new byte[6];
        var length = (uint)mac.Length;
        var destination = BitConverter.ToUInt32(ip.GetAddressBytes(), 0);
        return Native.SendARP(destination, source, mac, ref length) == 0 && length == 6 ? mac : null;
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
