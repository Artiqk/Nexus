using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// La minuterie d'alimentation : une seule à la fois, la dernière remplace la précédente.
/// shutdown et restart sont confiés à Windows (shutdown.exe /t), qui tient même si l'agent
/// s'arrête ; sleep est compté par l'agent. L'état est gardé dans timer.json pour être
/// relu après un redémarrage de l'agent.
/// </summary>
internal static class PowerTimer
{
    /// <summary>Total : la durée choisie, en secondes, pour que l'application vide le bord cyan.</summary>
    private sealed record State(string Action, DateTimeOffset Due, int Total);

    private static readonly object Gate = new();
    private static string File => Path.Combine(AgentPaths.Folder, "timer.json");
    private static State? _state;
    private static CancellationTokenSource? _sleep;
    private static bool _loaded;

    /// <summary>Au démarrage de l'agent : reprend une mise en veille encore à venir.</summary>
    public static void Resume()
    {
        lock (Gate)
        {
            var state = Current();
            if (state is { Action: CommandIds.Sleep }) ScheduleSleep(state.Due);
        }
    }

    /// <summary>Pose la minuterie et la décrit comme timer_status.</summary>
    public static object Start(string action, int minutes)
    {
        lock (Gate)
        {
            CancelLocked();
            var due = DateTimeOffset.UtcNow.AddMinutes(minutes);
            if (action == CommandIds.Sleep) ScheduleSleep(due);
            else PowerCommand.Act(action, minutes * 60);
            Save(new State(action, due, minutes * 60));
            Log.Info($"Power timer: {action} in {minutes} min.");
            return Describe();
        }
    }

    /// <summary>Annule la minuterie ; renvoie son action, ou null s'il n'y en avait pas.</summary>
    public static string? Abort()
    {
        lock (Gate)
        {
            var action = Current()?.Action;
            if (action is null) return null;
            CancelLocked();
            Log.Info($"Power timer: {action} aborted.");
            return action;
        }
    }

    /// <summary>Avant une action immédiate : retire la minuterie sans bruit.</summary>
    public static void Clear()
    {
        lock (Gate) CancelLocked();
    }

    public static bool IsSet { get { lock (Gate) return Current() is not null; } }

    public static object Describe()
    {
        lock (Gate)
        {
            var state = Current();
            if (state is null) return new { action = (string?)null };
            var remaining = (int)Math.Max(0, Math.Ceiling((state.Due - DateTimeOffset.UtcNow).TotalSeconds));
            return new { action = state.Action, due = state.Due.ToString("o"), remaining_s = remaining, total_s = state.Total };
        }
    }

    // --- Interne (sous Gate) -----------------------------------------------------------------

    /// <summary>L'état en cours ; une échéance passée ne compte plus (le PC s'est arrêté depuis).</summary>
    private static State? Current()
    {
        if (!_loaded)
        {
            _loaded = true;
            _state = Load();
        }
        if (_state is not null && _state.Due <= DateTimeOffset.UtcNow)
        {
            Save(null);
        }
        return _state;
    }

    private static void CancelLocked()
    {
        var state = Current();
        _sleep?.Cancel();
        _sleep = null;
        // /a annule l'arrêt prévu par Windows ; sans arrêt prévu, il échoue sans conséquence.
        if (state is not null && state.Action != CommandIds.Sleep)
        {
            try { PowerCommand.RunShutdownExe(true, "/a"); }
            catch (Exception e) { Log.Error($"Power timer: cannot abort shutdown.exe: {e.Message}"); }
        }
        Save(null);
    }

    private static void ScheduleSleep(DateTimeOffset due)
    {
        var cancel = new CancellationTokenSource();
        _sleep = cancel;
        var wait = due - DateTimeOffset.UtcNow;
        if (wait < TimeSpan.Zero) wait = TimeSpan.Zero;
        _ = Task.Delay(wait, cancel.Token).ContinueWith(t =>
        {
            if (t.IsCanceled) return;
            lock (Gate)
            {
                if (cancel.IsCancellationRequested) return;
                _sleep = null;
                Save(null);
            }
            try { PowerCommand.Act(CommandIds.Sleep, 0); }
            catch (Exception e) { Log.Error($"Power timer: sleep failed: {e.Message}"); }
        }, TaskScheduler.Default);
    }

    private static State? Load()
    {
        try
        {
            if (!System.IO.File.Exists(File)) return null;
            using var doc = JsonDocument.Parse(System.IO.File.ReadAllText(File));
            var action = doc.RootElement.GetProperty("action").GetString();
            var due = DateTimeOffset.Parse(doc.RootElement.GetProperty("due").GetString()!, System.Globalization.CultureInfo.InvariantCulture);
            var total = doc.RootElement.TryGetProperty("total_s", out var t) && t.TryGetInt32(out var seconds) ? seconds : 0;
            if (action is not (CommandIds.Shutdown or CommandIds.Restart or CommandIds.Sleep)) return null;
            return new State(action, due, total);
        }
        catch (Exception e)
        {
            Log.Error($"Power timer: ignoring {File}: {e.Message}");
            return null;
        }
    }

    private static void Save(State? state)
    {
        _state = state;
        try
        {
            if (state is null)
            {
                if (System.IO.File.Exists(File)) System.IO.File.Delete(File);
                return;
            }
            AgentPaths.EnsureFolder();
            System.IO.File.WriteAllText(File, JsonSerializer.Serialize(new { action = state.Action, due = state.Due.ToString("o"), total_s = state.Total }));
        }
        catch (Exception e)
        {
            Log.Error($"Power timer: cannot write {File}: {e.Message}");
        }
    }
}
