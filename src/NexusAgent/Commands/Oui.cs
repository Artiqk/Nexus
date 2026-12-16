using System.IO.Compression;
using System.Reflection;

namespace Nexus.Agent.Commands;

/// <summary>
/// Fabricant d'une carte réseau d'après les trois premiers octets de son adresse MAC,
/// dans la liste publique de l'IEEE (Resources/oui.txt.gz, licence dans OUI-LICENSE.txt).
/// </summary>
internal static class Oui
{
    private static readonly Lazy<Dictionary<string, string>> Table = new(Load);

    public static string? Vendor(byte[] mac)
    {
        if (mac.Length < 3) return null;
        // Bit « administrée localement » : adresse aléatoire (téléphones récents), sans fabricant.
        if ((mac[0] & 0x02) != 0) return "Private address";
        return Table.Value.GetValueOrDefault($"{mac[0]:X2}{mac[1]:X2}{mac[2]:X2}");
    }

    private static Dictionary<string, string> Load()
    {
        var table = new Dictionary<string, string>(StringComparer.Ordinal);
        using var stream = Assembly.GetExecutingAssembly().GetManifestResourceStream("Nexus.Agent.oui.txt.gz");
        if (stream is null) return table;
        using var reader = new StreamReader(new GZipStream(stream, CompressionMode.Decompress));
        while (reader.ReadLine() is { } line)
        {
            var tab = line.IndexOf('\t');
            if (tab == 6) table[line[..6]] = line[7..];
        }
        return table;
    }
}
