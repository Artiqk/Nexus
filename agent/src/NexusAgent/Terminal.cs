namespace Nexus.Agent;

/// <summary>
/// L'agent est une application fenêtrée (WinExe) : en arrière-plan il n'a aucune console.
/// Les sous-commandes tapées dans cmd ou PowerShell se rattachent à la console qui les a lancées ;
/// lancées par double-clic (mode console), elles ouvrent leur propre fenêtre.
/// À appeler avant la toute première écriture sur Console, qui fige sa destination.
/// </summary>
internal static class Terminal
{
    /// <summary>Vrai si l'agent a ouvert sa propre fenêtre : il faudra attendre Entrée avant de la fermer.</summary>
    public static bool OwnWindow { get; private set; }

    /// <param name="ownWindow">
    /// Vrai pour le mode console : il lit Ctrl+C et écrit sans arrêt, ce qui se mélangerait à
    /// l'invite du terminal parent (qui n'attend pas une application fenêtrée).
    /// </param>
    public static void Open(bool ownWindow = false)
    {
        // Sortie redirigée (| Out-Host, > fichier) : elle marche déjà, rien à rattacher.
        // (Console.IsOutputRedirected répond « oui » quand il n'y a aucune sortie, et garde sa réponse.)
        var output = Native.GetStdHandle(Native.StdOutputHandle);
        if (output != 0 && output != -1 && Native.GetFileType(output) is Native.FileTypeDisk or Native.FileTypePipe) return;
        if (!ownWindow && Native.AttachConsole(Native.AttachParentProcess))
        {
            // Windows ne bloque pas l'invite pour une application fenêtrée : l'invite s'affiche
            // souvent avant nos lignes. Une ligne vide les sépare.
            Console.WriteLine();
            return;
        }
        OwnWindow = Native.AllocConsole();
    }

    /// <summary>Dans une fenêtre ouverte par l'agent, attend Entrée pour laisser lire la fin.</summary>
    public static int Close(int exitCode)
    {
        if (OwnWindow)
        {
            Console.WriteLine("Press Enter to close this window.");
            Console.ReadLine();
        }
        return exitCode;
    }
}
