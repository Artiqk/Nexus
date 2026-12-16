using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// Les ports ouverts de ce PC, comme « netstat -ano » : TCP en écoute et UDP liés, IPv4 et IPv6,
/// avec le programme qui les tient. Aucune autre machine n'est sondée.
/// </summary>
internal sealed class PortScanCommand : ICommand
{
    public string Id => CommandIds.PortScan;

    private sealed record OpenPort(int Port, string Protocol, int Pid);

    // Position des champs dans chaque ligne des tables de Windows (MIB_*ROW_OWNER_PID).
    private sealed record Layout(int RowSize, int PortOffset, int PidOffset);

    private static readonly Layout Tcp4 = new(24, 8, 20);
    private static readonly Layout Tcp6 = new(56, 20, 52);
    private static readonly Layout Udp4 = new(12, 4, 8);
    private static readonly Layout Udp6 = new(28, 20, 24);

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);

        var ports = new List<OpenPort>();
        ports.AddRange(ReadTable("tcp", Native.AfInet, Tcp4));
        ports.AddRange(ReadTable("tcp", Native.AfInet6, Tcp6));
        ports.AddRange(ReadTable("udp", Native.AfInet, Udp4));
        ports.AddRange(ReadTable("udp", Native.AfInet6, Udp6));

        // Un même port ouvert en IPv4 et en IPv6 n'apparaît qu'une fois.
        var names = new Dictionary<int, string>();
        var open = ports
            .DistinctBy(port => (port.Port, port.Protocol, port.Pid))
            .Select(port => new { port = port.Port, protocol = port.Protocol, process = ProcessName(port.Pid, names) })
            .DistinctBy(entry => (entry.port, entry.protocol, entry.process))
            .OrderBy(entry => entry.protocol, StringComparer.Ordinal)
            .ThenBy(entry => entry.port)
            .ToList();

        return Task.FromResult<object>(new { open });
    }

    private static List<OpenPort> ReadTable(string protocol, int family, Layout layout)
    {
        uint Get(nint buffer, ref int size) => protocol == "tcp"
            ? Native.GetExtendedTcpTable(buffer, ref size, false, family, Native.TcpTableOwnerPidListener, 0)
            : Native.GetExtendedUdpTable(buffer, ref size, false, family, Native.UdpTableOwnerPid, 0);

        // Premier appel pour connaître la taille ; la table peut grandir entre deux appels, d'où la boucle.
        var size = 0;
        Get(0, ref size);
        for (var attempt = 0; attempt < 3; attempt++)
        {
            var buffer = Marshal.AllocHGlobal(size);
            try
            {
                var status = Get(buffer, ref size);
                if (status == Native.ErrorInsufficientBuffer) continue;
                if (status != 0) throw new CommandError("PORT_SCAN_FAILED", $"Windows could not list the {protocol} ports (error {status}).");

                var count = Marshal.ReadInt32(buffer);
                var ports = new List<OpenPort>(count);
                for (var i = 0; i < count; i++)
                {
                    var row = buffer + 4 + i * layout.RowSize;
                    // Le port est rangé dans l'ordre réseau (octets inversés) sur 16 bits.
                    var raw = (uint)Marshal.ReadInt32(row + layout.PortOffset);
                    var port = (int)(((raw & 0xFF) << 8) | ((raw >> 8) & 0xFF));
                    ports.Add(new OpenPort(port, protocol, Marshal.ReadInt32(row + layout.PidOffset)));
                }
                return ports;
            }
            finally
            {
                Marshal.FreeHGlobal(buffer);
            }
        }
        throw new CommandError("PORT_SCAN_FAILED", $"The {protocol} table kept changing size.");
    }

    private static string ProcessName(int pid, Dictionary<int, string> cache)
    {
        if (cache.TryGetValue(pid, out var known)) return known;
        var name = pid switch
        {
            0 => "System Idle Process",
            4 => "System",
            _ => TryGetName(pid),
        };
        cache[pid] = name;
        return name;
    }

    private static string TryGetName(int pid)
    {
        try
        {
            using var process = Process.GetProcessById(pid);
            return process.ProcessName + ".exe";
        }
        catch (Exception error) when (error is ArgumentException or InvalidOperationException)
        {
            return $"PID {pid}"; // Le programme s'est fermé entre-temps.
        }
    }
}
