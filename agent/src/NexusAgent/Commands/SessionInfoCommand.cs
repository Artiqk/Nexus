using System.Runtime.InteropServices;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>Qui est connecté, si la session est verrouillée, et depuis quand personne n'a touché au PC.</summary>
internal sealed class SessionInfoCommand : ICommand
{
    public string Id => CommandIds.SessionInfo;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        return Task.FromResult<object>(new
        {
            user = Environment.UserName,
            domain = Environment.UserDomainName,
            locked = IsLocked(),
            idle_seconds = IdleSeconds(),
            uptime_seconds = Environment.TickCount64 / 1000,
        });
    }

    /// <summary>
    /// Quand la session est verrouillée, le bureau actif est celui de l'écran de connexion :
    /// le programme ne peut plus basculer dessus.
    /// </summary>
    internal static bool IsLocked()
    {
        var desktop = Native.OpenInputDesktop(0, false, Native.DesktopSwitchDesktop);
        if (desktop == 0) return true;
        try
        {
            return !Native.SwitchDesktop(desktop);
        }
        finally
        {
            Native.CloseDesktop(desktop);
        }
    }

    private static long? IdleSeconds()
    {
        var info = new Native.LastInputInfo { Size = (uint)Marshal.SizeOf<Native.LastInputInfo>() };
        if (!Native.GetLastInputInfo(ref info)) return null;
        // GetLastInputInfo compte sur 32 bits : la soustraction en uint reste juste après un tour de compteur.
        return ((uint)Environment.TickCount - info.Time) / 1000;
    }
}
