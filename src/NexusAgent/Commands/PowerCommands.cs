using System.Diagnostics;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// shutdown, restart et sleep. Chacune répond « done » d'abord, puis agit
/// (voir <see cref="AfterReply"/>).
/// </summary>
internal sealed class PowerCommand(string id, Action action) : ICommand
{
    public string Id => id;

    public static PowerCommand Shutdown() => new(CommandIds.Shutdown, () => RunShutdownExe("/s"));

    public static PowerCommand Restart() => new(CommandIds.Restart, () => RunShutdownExe("/r"));

    // SetSuspendState(false, …) : veille, et non hibernation.
    public static PowerCommand Sleep() => new(CommandIds.Sleep, () =>
    {
        if (!Native.SetSuspendState(hibernate: false, forceCritical: false, disableWakeEvent: false))
            throw new InvalidOperationException("Windows refused to go to sleep.");
    });

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        Log.Info($"{id}: answering the server, then acting.");
        return Task.FromResult<object>(new AfterReply(new { accepted = true }, action));
    }

    /// <summary>shutdown.exe /s ou /r, immédiatement. Les arguments sont passés un par un.</summary>
    private static void RunShutdownExe(string mode)
    {
        var start = new ProcessStartInfo("shutdown.exe") { UseShellExecute = false, CreateNoWindow = true };
        start.ArgumentList.Add(mode);
        start.ArgumentList.Add("/t");
        start.ArgumentList.Add("0");
        using var process = Process.Start(start) ?? throw new InvalidOperationException("Cannot start shutdown.exe.");
        process.WaitForExit(10_000);
        if (process.HasExited && process.ExitCode != 0)
            throw new InvalidOperationException($"shutdown.exe exited with code {process.ExitCode}.");
    }
}
