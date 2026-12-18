namespace Nexus.Agent;

/// <summary>
/// Journal minimal : chaque ligne s'affiche dans la console et s'ajoute au fichier agent.log,
/// qui garde une trace après la fermeture de la fenêtre.
/// Quand le fichier dépasse 1 Mo, il devient agent.log.old et un nouveau commence.
/// </summary>
internal static class Log
{
    private const long MaxSize = 1024 * 1024;
    private static readonly Lock Sync = new();

    public static void Info(string message) => Write("INFO ", message);

    public static void Error(string message) => Write("ERROR", message);

    private static void Write(string level, string message)
    {
        var line = $"{DateTime.Now:yyyy-MM-dd HH:mm:ss} {level} {message}";
        lock (Sync)
        {
            Console.WriteLine(line);
            try
            {
                AgentPaths.EnsureFolder();
                var file = new FileInfo(AgentPaths.Log);
                if (file.Exists && file.Length > MaxSize) File.Move(file.FullName, file.FullName + ".old", overwrite: true);
                File.AppendAllText(AgentPaths.Log, line + Environment.NewLine);
            }
            catch (IOException)
            {
                // Un journal illisible ne doit jamais arrêter l'agent.
            }
        }
    }
}
