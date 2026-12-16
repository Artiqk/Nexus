using Microsoft.Win32;

namespace Nexus.Agent;

/// <summary>
/// Démarrage à l'ouverture de session, par la clé « Run » de l'utilisateur.
/// Pas besoin de droits administrateur, et l'agent reste visible dans
/// Gestionnaire des tâches > Démarrage, où on peut le désactiver.
/// </summary>
internal static class Autostart
{
    private const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";
    private const string ValueName = "NexusAgent";

    public static void Enable()
    {
        var exe = Environment.ProcessPath ?? throw new InvalidOperationException("Cannot find the agent executable.");
        using var key = Registry.CurrentUser.CreateSubKey(RunKey);
        key.SetValue(ValueName, $"\"{exe}\"");
    }

    public static void Disable()
    {
        using var key = Registry.CurrentUser.OpenSubKey(RunKey, writable: true);
        key?.DeleteValue(ValueName, throwOnMissingValue: false);
    }

    public static bool IsEnabled()
    {
        using var key = Registry.CurrentUser.OpenSubKey(RunKey);
        return key?.GetValue(ValueName) is not null;
    }
}
