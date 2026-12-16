using System.Diagnostics;
using System.Net.NetworkInformation;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// Mesures instantanées pour les jauges de l'application : processeur, mémoire, débit réseau
/// et température. L'application l'appelle environ toutes les secondes : chaque appel compare
/// avec le précédent, sans thread de fond.
/// </summary>
internal sealed class LiveStatsCommand : ICommand
{
    // Premier appel (ou dernier trop ancien) : on mesure sur ce court intervalle.
    private static readonly TimeSpan FirstSample = TimeSpan.FromMilliseconds(250);
    private static readonly TimeSpan Stale = TimeSpan.FromSeconds(10);

    private readonly Lock _lock = new();
    private Sample? _previous;

    public string Id => CommandIds.LiveStats;

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);

        Sample? before;
        lock (_lock) before = _previous;
        if (before is null || Stopwatch.GetElapsedTime(before.Ticks) > Stale)
        {
            before = Sample.Take();
            await Task.Delay(FirstSample, cancel);
        }
        var now = Sample.Take();
        lock (_lock) _previous = now;

        var seconds = Math.Max(0.05, Stopwatch.GetElapsedTime(before.Ticks, now.Ticks).TotalSeconds);
        var busy = (now.Kernel - before.Kernel) + (now.User - before.User) - (now.Idle - before.Idle);
        var total = (now.Kernel - before.Kernel) + (now.User - before.User);

        var memory = new Native.MemoryStatusEx();
        var hasMemory = Native.GlobalMemoryStatusEx(memory);

        return new
        {
            cpu_percent = total > 0 ? Math.Round(Math.Clamp(busy * 100.0 / total, 0, 100), 1) : (double?)null,
            ram_used_mb = hasMemory ? (long?)((memory.TotalPhys - memory.AvailPhys) / 1024 / 1024) : null,
            ram_total_mb = hasMemory ? (long?)(memory.TotalPhys / 1024 / 1024) : null,
            net_rx_kbps = Math.Round(Math.Max(0, now.Received - before.Received) * 8 / 1000.0 / seconds, 1),
            net_tx_kbps = Math.Round(Math.Max(0, now.Sent - before.Sent) * 8 / 1000.0 / seconds, 1),
            cpu_temp_c = Temperature.Read(),
        };
    }

    private sealed record Sample(long Ticks, ulong Idle, ulong Kernel, ulong User, long Received, long Sent)
    {
        public static Sample Take()
        {
            Native.GetSystemTimes(out var idle, out var kernel, out var user);
            long received = 0, sent = 0;
            foreach (var card in NetworkInterface.GetAllNetworkInterfaces())
            {
                if (card.OperationalStatus != OperationalStatus.Up || card.NetworkInterfaceType == NetworkInterfaceType.Loopback) continue;
                try
                {
                    var stats = card.GetIPStatistics();
                    received += stats.BytesReceived;
                    sent += stats.BytesSent;
                }
                catch (NetworkInformationException)
                {
                    // Carte qui disparaît pendant la lecture (VPN, Wi-Fi) : on l'ignore.
                }
            }
            return new Sample(Stopwatch.GetTimestamp(), idle, kernel, user, received, sent);
        }
    }

    /// <summary>
    /// Windows n'expose pas toujours la température : le compteur « Thermal Zone Information »
    /// existe sur beaucoup de PC, pas tous. Sans lui, null, et on ne réessaie pas.
    /// </summary>
    private static class Temperature
    {
        private static PerformanceCounter[]? _counters;
        private static bool _unavailable;

        public static double? Read()
        {
            if (_unavailable) return null;
            try
            {
                _counters ??= new PerformanceCounterCategory("Thermal Zone Information")
                    .GetInstanceNames()
                    .Select(name => new PerformanceCounter("Thermal Zone Information", "Temperature", name, readOnly: true))
                    .ToArray();
                if (_counters.Length == 0) throw new InvalidOperationException("no thermal zone");
                // En kelvins ; la zone la plus chaude est en général celle du processeur.
                var kelvin = _counters.Max(counter => counter.NextValue());
                return kelvin > 200 ? Math.Round(kelvin - 273.15) : null;
            }
            catch (Exception error) when (error is InvalidOperationException or UnauthorizedAccessException or System.ComponentModel.Win32Exception)
            {
                _unavailable = true;
                return null;
            }
        }
    }
}
