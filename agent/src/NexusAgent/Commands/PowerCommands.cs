using System.Diagnostics;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// shutdown, restart et sleep. Sans « delay », chacune répond « done » d'abord, puis agit
/// (voir <see cref="AfterReply"/>). Avec « delay » (minutes), elle pose une minuterie
/// (<see cref="PowerTimer"/>) et répond tout de suite avec l'heure prévue.
/// </summary>
internal sealed class PowerCommand(string id) : ICommand
{
    public string Id => id;

    public static PowerCommand Shutdown() => new(CommandIds.Shutdown);

    public static PowerCommand Restart() => new(CommandIds.Restart);

    public static PowerCommand Sleep() => new(CommandIds.Sleep);

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var delay = Parameters.Read(parameters, "delay").OptionalMinutes("delay");
        if (delay is { } minutes)
        {
            return Task.FromResult<object>(new { timer = PowerTimer.Start(id, minutes) });
        }
        // Une action immédiate remplace la minuterie : shutdown.exe refuse sinon (erreur 1190).
        PowerTimer.Clear();
        Log.Info($"{id}: answering the server, then acting.");
        return Task.FromResult<object>(new AfterReply(new { accepted = true }, () => Act(id, 0)));
    }

    /// <summary>Agit maintenant (seconds = 0) ou, pour shutdown et restart, confie le délai à Windows.</summary>
    public static void Act(string action, int seconds)
    {
        switch (action)
        {
            case CommandIds.Shutdown: RunShutdownExe("/s", "/t", seconds.ToString(System.Globalization.CultureInfo.InvariantCulture)); break;
            // /g et non /r : Windows rouvre la session puis la verrouille, sinon l'agent ne revient qu'à
            // la prochaine ouverture de session. Si Windows ne le permet pas, c'est un redémarrage ordinaire.
            case CommandIds.Restart: RunShutdownExe("/g", "/t", seconds.ToString(System.Globalization.CultureInfo.InvariantCulture)); break;
            // SetSuspendState(false, …) : veille, et non hibernation.
            case CommandIds.Sleep:
                if (!Native.SetSuspendState(hibernate: false, forceCritical: false, disableWakeEvent: false))
                    throw new InvalidOperationException("Windows refused to go to sleep.");
                break;
            default: throw new InvalidOperationException($"Unknown power action {action}.");
        }
    }

    /// <summary>shutdown.exe avec ses arguments passés un par un. ignoreFailure : pour /a sans arrêt prévu.</summary>
    public static void RunShutdownExe(params string[] arguments) => RunShutdownExe(false, arguments);

    public static void RunShutdownExe(bool ignoreFailure, params string[] arguments)
    {
        var start = new ProcessStartInfo("shutdown.exe") { UseShellExecute = false, CreateNoWindow = true };
        foreach (var argument in arguments) start.ArgumentList.Add(argument);
        using var process = Process.Start(start) ?? throw new InvalidOperationException("Cannot start shutdown.exe.");
        process.WaitForExit(10_000);
        if (!ignoreFailure && process.HasExited && process.ExitCode != 0)
            throw new InvalidOperationException($"shutdown.exe exited with code {process.ExitCode}.");
    }
}

/// <summary>timer_status : la minuterie en cours, ou action nulle.</summary>
internal sealed class TimerStatusCommand : ICommand
{
    public string Id => CommandIds.TimerStatus;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        return Task.FromResult(PowerTimer.Describe());
    }
}

/// <summary>timer_abort : annule la minuterie. NO_TIMER s'il n'y en a pas.</summary>
internal sealed class TimerAbortCommand : ICommand
{
    public string Id => CommandIds.TimerAbort;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        var aborted = PowerTimer.Abort() ?? throw new CommandError("NO_TIMER", "No power timer is set.");
        return Task.FromResult<object>(new { aborted });
    }
}
