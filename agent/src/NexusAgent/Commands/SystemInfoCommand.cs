using System.Text.Json;
using Microsoft.Win32;

namespace Nexus.Agent.Commands;

/// <summary>Nom du PC, version de Windows, processeur et mémoire.</summary>
internal sealed class SystemInfoCommand : ICommand
{
    public string Id => CommandIds.SystemInfo;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);

        var memory = new Native.MemoryStatusEx();
        var hasMemory = Native.GlobalMemoryStatusEx(memory);

        return Task.FromResult<object>(new
        {
            hostname = Environment.MachineName,
            os = SystemDescription.WindowsVersion(),
            cpu = SystemDescription.ProcessorName(),
            cores = Environment.ProcessorCount,
            memory_gb = hasMemory ? Math.Round(memory.TotalPhys / 1024.0 / 1024 / 1024, 1) : (double?)null,
            memory_used_percent = hasMemory ? (int?)memory.MemoryLoad : null,
        });
    }
}

/// <summary>Descriptions lisibles du PC, partagées par « hello » et system_info.</summary>
internal static class SystemDescription
{
    private const string WindowsKey = @"SOFTWARE\Microsoft\Windows NT\CurrentVersion";

    /// <summary>Par exemple « Windows 11 Pro 24H2 ».</summary>
    public static string WindowsVersion()
    {
        using var key = Registry.LocalMachine.OpenSubKey(WindowsKey);
        var product = key?.GetValue("ProductName") as string ?? "Windows";
        var release = key?.GetValue("DisplayVersion") as string;

        // Windows 11 annonce encore « Windows 10 » dans ProductName : seul le numéro de build le distingue.
        if (Environment.OSVersion.Version.Build >= 22000)
            product = product.Replace("Windows 10", "Windows 11", StringComparison.Ordinal);

        return release is null ? product : $"{product} {release}";
    }

    public static string ProcessorName()
    {
        using var key = Registry.LocalMachine.OpenSubKey(@"HARDWARE\DESCRIPTION\System\CentralProcessor\0");
        return (key?.GetValue("ProcessorNameString") as string)?.Trim() ?? "Unknown processor";
    }
}
