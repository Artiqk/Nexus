using Microsoft.Win32;

namespace Nexus.Agent;

/// <summary>
/// Démarrage à l'ouverture de session, par la clé « Run » de l'utilisateur.
/// Pas besoin de droits administrateur, l'agent tourne dans la session (captures, verrouillage,
/// presse-papiers…), et il reste visible dans Gestionnaire des tâches > Applications de démarrage.
/// La clé lance la surveillance silencieuse (<see cref="Watchdog"/>) avec « --logon ».
/// </summary>
internal static class Autostart
{
    private const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";
    private const string ValueName = "NexusAgent";

    public static void Enable()
    {
        using var key = Registry.CurrentUser.CreateSubKey(RunKey);
        key.SetValue(ValueName, $"\"{AgentPaths.Executable}\" {Watchdog.LogonArgument}");
    }

    public static void Disable()
    {
        using var key = Registry.CurrentUser.OpenSubKey(RunKey, writable: true);
        key?.DeleteValue(ValueName, throwOnMissingValue: false);
    }

    /// <summary>La commande enregistrée, ou null si le démarrage automatique est désactivé.</summary>
    public static string? Command()
    {
        using var key = Registry.CurrentUser.OpenSubKey(RunKey);
        return key?.GetValue(ValueName) as string;
    }
}
