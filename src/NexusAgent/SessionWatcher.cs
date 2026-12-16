using Microsoft.Win32;

namespace Nexus.Agent;

/// <summary>
/// Signale au serveur les ouvertures, verrouillages et déverrouillages de session Windows
/// (PROTOCOLE.md, « L'agent signale les sessions Windows »), pour l'alerte d'intrusion du
/// téléphone. Seulement sur ce PC, appairé par son propriétaire.
/// </summary>
internal static class SessionWatcher
{
    /// <summary>
    /// Appelle <paramref name="report"/> avec le nom de l'événement à chaque changement.
    /// SystemEvents crée lui-même une fenêtre cachée sur son propre thread : rien à faire
    /// tourner ici.
    /// </summary>
    public static void Start(Action<string> report)
    {
        SystemEvents.SessionSwitch += (_, e) =>
        {
            var name = e.Reason switch
            {
                SessionSwitchReason.SessionLogon => "logon",
                SessionSwitchReason.SessionLogoff => "logoff",
                SessionSwitchReason.SessionLock => "lock",
                SessionSwitchReason.SessionUnlock => "unlock",
                SessionSwitchReason.RemoteConnect => "remote_connect",
                SessionSwitchReason.RemoteDisconnect => "remote_disconnect",
                _ => null,
            };
            if (name is not null) report(name);
        };
    }
}
