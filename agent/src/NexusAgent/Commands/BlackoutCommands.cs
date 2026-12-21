using System.Runtime.InteropServices;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// Blackout : met tous les écrans en veille (SC_MONITORPOWER), comme après le délai d'inactivité.
/// Le PC continue de tourner. Windows rallume les écrans dès qu'on touche la souris ou le clavier :
/// une entrée plus récente que l'extinction veut dire « rallumés sur le PC ».
/// </summary>
internal static class Blackout
{
    private static readonly object Gate = new();
    /// <summary>Extinction en cours : son heure et le compteur de GetLastInputInfo à ce moment.</summary>
    private static DateTimeOffset? _since;
    private static uint _tick;
    /// <summary>Quand quelqu'un a rallumé les écrans sur le PC après le dernier blackout, ou null.</summary>
    private static DateTimeOffset? _woken;

    /// <summary>Éteint si les écrans sont allumés, rallume s'ils sont éteints par l'agent.</summary>
    public static object Toggle()
    {
        lock (Gate)
        {
            Refresh();
            if (_since is null)
            {
                _tick = LastInput() ?? (uint)Environment.TickCount;
                Power(2);
                _since = DateTimeOffset.UtcNow;
                _woken = null;
                Log.Info("Blackout: screens off.");
            }
            else
            {
                // -1 rallume sur certains PC ; un mouvement nul de la souris les rallume partout
                Power(-1);
                Native.mouse_event(Native.MouseEventFMove, 0, 0, 0, 0);
                _since = null;
                Log.Info("Blackout: screens on.");
            }
            return Describe();
        }
    }

    public static object Status()
    {
        lock (Gate)
        {
            Refresh();
            return Describe();
        }
    }

    /// <summary>Une entrée sur le PC depuis l'extinction : Windows a rallumé les écrans.</summary>
    private static void Refresh()
    {
        if (_since is null || LastInput() is not { } last || last == _tick) return;
        // Compteur sur 32 bits : la différence en uint reste juste après un tour
        _woken = DateTimeOffset.UtcNow.AddMilliseconds(-(double)((uint)Environment.TickCount - last));
        _since = null;
        Log.Info("Blackout: screens woken on the PC.");
    }

    private static object Describe() => _since is { } since
        ? new { screens = "off", since = since.ToString("o"), elapsed_s = (long)(DateTimeOffset.UtcNow - since).TotalSeconds }
        : new { screens = "on", woken_s = _woken is { } woken ? (long?)(DateTimeOffset.UtcNow - woken).TotalSeconds : null };

    /// <summary>
    /// Demande l'état des écrans (2 éteints, -1 allumés) par une fenêtre cachée de l'agent. Surtout pas
    /// à toutes les fenêtres (HWND_BROADCAST) : une seule qui réagit mal rallume les écrans aussitôt.
    /// </summary>
    private static void Power(nint state)
    {
        var window = Native.CreateWindowEx(0, "STATIC", null, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        if (window == 0)
            throw new CommandError("BLACKOUT_FAILED", $"Windows refused to change the screens (error {Marshal.GetLastPInvokeError()}).");
        try { Native.SendMessage(window, Native.WmSysCommand, Native.ScMonitorPower, state); }
        finally { Native.DestroyWindow(window); }
    }

    private static uint? LastInput()
    {
        var info = new Native.LastInputInfo { Size = (uint)Marshal.SizeOf<Native.LastInputInfo>() };
        return Native.GetLastInputInfo(ref info) ? info.Time : null;
    }
}

/// <summary>blackout : la bascule des écrans. Répond l'état, comme blackout_status.</summary>
internal sealed class BlackoutCommand : ICommand
{
    public string Id => CommandIds.Blackout;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        return Task.FromResult(Blackout.Toggle());
    }
}

/// <summary>blackout_status : { screens: "off", since, elapsed_s } ou { screens: "on", woken_s }.</summary>
internal sealed class BlackoutStatusCommand : ICommand
{
    public string Id => CommandIds.BlackoutStatus;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        return Task.FromResult(Blackout.Status());
    }
}
