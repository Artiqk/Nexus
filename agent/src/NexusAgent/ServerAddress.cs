using System.Net;
using System.Net.Sockets;

namespace Nexus.Agent;

/// <summary>
/// http:// n'est accepté que sur le réseau local : ailleurs, le jeton serait lisible en chemin.
/// L'application Android applique la même règle.
/// </summary>
internal static class ServerAddress
{
    public const string Refusal =
        "Refused: http:// outside your local network, anyone on the way could read the token. Give the server https://, then pair this PC again.";

    private static readonly string[] LocalSuffixes = [".local", ".lan", ".home.arpa"];

    /// <summary>Vrai si l'adresse circulerait en clair hors du réseau local.</summary>
    public static bool IsExposed(Uri server) =>
        server.Scheme != Uri.UriSchemeHttps && !IsLocal(server.IdnHost);

    private static bool IsLocal(string host)
    {
        // Un nom sans point (« desktop », « localhost ») ne se résout que sur le réseau local.
        if (!IPAddress.TryParse(host, out var ip))
            return !host.Contains('.') || LocalSuffixes.Any(suffix => host.EndsWith(suffix, StringComparison.OrdinalIgnoreCase));

        if (ip.IsIPv4MappedToIPv6) ip = ip.MapToIPv4();
        if (IPAddress.IsLoopback(ip)) return true;
        if (ip.AddressFamily == AddressFamily.InterNetworkV6) return ip.IsIPv6LinkLocal || ip.IsIPv6UniqueLocal;
        var bytes = ip.GetAddressBytes();
        return bytes[0] == 10 || (bytes[0] == 172 && bytes[1] is >= 16 and <= 31) || (bytes[0] == 192 && bytes[1] == 168);
    }
}
