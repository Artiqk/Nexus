using System.Security.Cryptography;
using System.Text.Json;
using Nexus.Agent;
using Nexus.Agent.Commands;

// Point d'entrée de l'agent. C'est un programme console normal : sa fenêtre affiche
// le journal en direct, et la fermer (ou Ctrl+C) arrête l'agent.
//
//   NexusAgent.exe                          se connecte au serveur et attend les commandes
//   NexusAgent.exe pair <serveur> <code>    appaire ce PC avec le serveur
//   NexusAgent.exe autostart on|off         lance l'agent, ou non, à chaque ouverture de session

Console.Title = "Nexus Agent";

// Coordonnées en vrais pixels, même avec une mise à l'échelle à 125 % ou 150 % (captures d'écran).
Native.SetProcessDpiAwarenessContext(Native.DpiAwarenessPerMonitorV2);
// Rend disponibles les pages de code de la console (850…), pour la commande shell.
System.Text.Encoding.RegisterProvider(System.Text.CodePagesEncodingProvider.Instance);

return args switch
{
    [] => await Run(),
    ["pair", var server, var code] => await Pairing.RunAsync(server, code) ? 0 : 1,
    ["autostart", "on" or "off"] => SetAutostart(args[1] == "on"),
    _ => Usage(),
};

static int SetAutostart(bool enabled)
{
    if (enabled) Autostart.Enable(); else Autostart.Disable();
    Log.Info(enabled ? "The agent will start with each Windows session." : "The agent will no longer start with Windows.");
    return 0;
}

static int Usage()
{
    Console.WriteLine("""
        Usage:
          NexusAgent.exe                         connect to the server and wait for commands
          NexusAgent.exe pair <server> <code>    pair this PC, e.g. pair https://nexus.example.com K7QF-2M9X
          NexusAgent.exe autostart on|off        start the agent with each Windows session
        """);
    return 2;
}

static async Task<int> Run()
{
    // Un seul agent par session Windows : deux connexions du même appareil se remplaceraient sans fin.
    using var instance = new Mutex(initiallyOwned: true, @"Local\NexusAgent", out var isFirst);
    if (!isFirst) return Fail("The agent is already running in this session.");

    AgentConfig? config;
    try
    {
        config = AgentConfig.Load();
    }
    catch (JsonException error)
    {
        return Fail($"The configuration file is invalid ({AgentPaths.Config}): {error.Message}");
    }
    if (config is null) return Fail("This PC is not paired yet. Run: NexusAgent.exe pair <server> <code>");
    if (config.Shell) Log.Info("Warning: the shell command is enabled in config.json.");

    string? token;
    try
    {
        token = TokenStore.Load();
    }
    catch (CryptographicException)
    {
        // Le fichier vient d'un autre compte ou d'un autre PC : DPAPI refuse de le déchiffrer.
        return Fail("The saved token cannot be decrypted on this Windows account. Pair this PC again.");
    }
    if (token is null) return Fail("No token found. Pair this PC again.");

    using var stop = new CancellationTokenSource();
    Console.CancelKeyPress += (_, e) => { e.Cancel = true; stop.Cancel(); };

    Log.Info($"Nexus agent {config.DeviceId} started. Logs are also written to {AgentPaths.Log}");
    var connection = new AgentConnection(config, token, CommandRegistry.Create(config));
    // L'agent démarre avec la session (clé Run) : il arrive après l'ouverture et ne la voit
    // pas passer. Son démarrage tient lieu d'ouverture de session.
    connection.ReportSession("logon");
    SessionWatcher.Start(connection.ReportSession);
    await connection.RunAsync(stop.Token);
    Log.Info("Nexus agent stopped.");
    return Pause(0);
}

static int Fail(string message)
{
    Log.Error(message);
    return Pause(1);
}

/// <summary>
/// Lancé par double-clic ou au démarrage de Windows, la fenêtre se fermerait aussitôt :
/// on attend Entrée pour laisser le temps de lire pourquoi l'agent s'est arrêté.
/// </summary>
static int Pause(int exitCode)
{
    if (!Console.IsInputRedirected)
    {
        Console.WriteLine("Press Enter to close this window.");
        Console.ReadLine();
    }
    return exitCode;
}
