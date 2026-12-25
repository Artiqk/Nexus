using System.Security.Cryptography;
using System.Text.Json;
using Nexus.Agent;
using Nexus.Agent.Commands;

// Point d'entrée de l'agent. Depuis 0.8.0 c'est une application sans fenêtre :
//
//   NexusAgent.exe                          démarre l'agent en arrière-plan, sous surveillance (relancé s'il plante) ;
//                                           installe d'abord si besoin (exécutable téléchargé, PC pas appairé)
//   NexusAgent.exe setup                    appaire, copie dans %LOCALAPPDATA%\Nexus\bin et installe
//   NexusAgent.exe install                  démarrage à chaque ouverture de session + lancement tout de suite
//   NexusAgent.exe uninstall                arrête l'agent et retire le démarrage automatique
//   NexusAgent.exe start | stop | status    démarrer, arrêter, voir l'état
//   NexusAgent.exe console                  lance l'agent dans une fenêtre avec le journal en direct
//   NexusAgent.exe pair <serveur> <code>    appaire ce PC avec le serveur
//   NexusAgent.exe keygen <fichier>         crée la clé qui signe les mises à jour (une seule fois)
//   NexusAgent.exe sign <fichier>           signe cet exécutable avec cette clé
//
// Interne : « --logon » (clé Run) et « worker » (l'agent lui-même, lancé par la surveillance).

// Coordonnées en vrais pixels, même avec une mise à l'échelle à 125 % ou 150 % (captures d'écran).
Native.SetProcessDpiAwarenessContext(Native.DpiAwarenessPerMonitorV2);
// Rend disponibles les pages de code de la console (850…), pour la commande shell.
System.Text.Encoding.RegisterProvider(System.Text.CodePagesEncodingProvider.Instance);

switch (args)
{
    case [] when Setup.IsNeeded():
        // Double-clic sur l'exécutable téléchargé : installation dans une fenêtre.
        Terminal.Open(ownWindow: true);
        return Terminal.Close(await Setup.RunAsync());
    case []:
        return Watchdog.Run(logon: false);
    case [Watchdog.LogonArgument]:
        return Watchdog.Run(logon: true);
    case [Watchdog.WorkerArgument]:
        return await RunAgent(reportLogon: false, console: false);
    case [Watchdog.WorkerArgument, Watchdog.LogonArgument]:
        return await RunAgent(reportLogon: true, console: false);
}

// Sous-commandes : la sortie va dans la console qui les a lancées (Terminal.cs) ;
// le mode console ouvre toujours sa propre fenêtre.
Terminal.Open(ownWindow: args is ["console"] or ["setup"] or ["keygen", _] or ["sign", _]);
return Terminal.Close(args switch
{
    ["console"] => await RunAgent(reportLogon: false, console: true),
    ["pair", var server, var code] => await Pairing.RunAsync(server, code) ? 0 : 1,
    ["setup"] => await Setup.RunAsync(),
    ["keygen", var file] => UpdateSigning.CreateKey(file),
    ["sign", var file] => UpdateSigning.Sign(file),
    ["install"] => Install(),
    ["uninstall"] => Uninstall(),
    ["start"] => Start(),
    ["stop"] => Stop(),
    ["status"] => Status(),
    // Gardé pour les habitudes d'avant 0.8.0.
    ["autostart", "on"] => Install(),
    ["autostart", "off"] => Uninstall(),
    _ => Usage(),
});

static int Usage()
{
    Console.WriteLine("""
        Usage:
          NexusAgent.exe setup                   pair if needed, copy to %LOCALAPPDATA%\Nexus\bin and install
          NexusAgent.exe pair <server> <code>    pair this PC, e.g. pair https://nexus.example.com K7QF-2M9X
          NexusAgent.exe install                 run silently at each Windows logon, and start now
          NexusAgent.exe uninstall               stop the agent and remove it from Windows startup
          NexusAgent.exe start                   start the agent in the background
          NexusAgent.exe stop                    stop the agent
          NexusAgent.exe status                  show whether the agent is running
          NexusAgent.exe console                 run the agent in this window, with the live log
          NexusAgent.exe keygen <key file>       create the key that signs agent updates (once)
          NexusAgent.exe sign <key file>         sign this executable as an update
        """);
    return 2;
}

static int Install()
{
    if (!IsPaired()) return 1;
    // Une ancienne version peut tourner : on l'arrête pour lancer celle-ci.
    if (Watchdog.IsRunning() && !Watchdog.Stop()) return Error("The running agent did not stop. Close it from Task Manager, then try again.");
    Autostart.Enable();
    Watchdog.StartDetached();
    Log.Info($"Installed: the agent now runs silently at each Windows logon, from {AgentPaths.Executable}");
    Log.Info("Started in the background. Keep this folder where it is: Windows starts the agent from here.");
    return 0;
}

static int Uninstall()
{
    var stopped = Watchdog.Stop();
    Autostart.Disable();
    Log.Info("The agent no longer starts with Windows.");
    if (!stopped) return Error("The agent did not stop. Close NexusAgent.exe from Task Manager.");
    Log.Info($"Agent stopped. Pairing and settings are kept in {AgentPaths.Folder}");
    return 0;
}

static int Start()
{
    if (!IsPaired()) return 1;
    if (Watchdog.IsRunning())
    {
        Log.Info("The agent is already running.");
        return 0;
    }
    Watchdog.StartDetached();
    Log.Info($"Agent started in the background. Log: {AgentPaths.Log}");
    return 0;
}

static int Stop()
{
    if (!Watchdog.IsRunning())
    {
        Log.Info("The agent is not running.");
        return 0;
    }
    if (!Watchdog.Stop()) return Error("The agent did not stop. Close NexusAgent.exe from Task Manager.");
    Log.Info("Agent stopped.");
    return 0;
}

static int Status()
{
    AgentConfig? config = null;
    try
    {
        config = AgentConfig.Load();
    }
    catch (JsonException)
    {
    }
    var autostart = Autostart.Command();
    Console.WriteLine($"Nexus agent {Watchdog.AgentVersion()}");
    Console.WriteLine($"  Paired:   {(config is null ? "no" : $"{config.DeviceId} ({config.Name}) on {config.Server}")}");
    Console.WriteLine($"  Running:  {(Watchdog.IsAgentRunning() ? "yes" : Watchdog.IsRunning() ? "restarting" : "no")}");
    Console.WriteLine($"  Startup:  {(autostart is null ? "off" : autostart.Contains(AgentPaths.Executable, StringComparison.OrdinalIgnoreCase) ? "on" : $"on, but from another copy: {autostart}")}");
    Console.WriteLine($"  Log:      {AgentPaths.Log}");
    if (File.Exists(AgentPaths.Log))
    {
        Console.WriteLine();
        try
        {
            using var stream = new FileStream(AgentPaths.Log, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete);
            using var reader = new StreamReader(stream);
            foreach (var line in reader.ReadToEnd().Split('\n', StringSplitOptions.RemoveEmptyEntries).TakeLast(8))
                Console.WriteLine("  " + line.TrimEnd('\r'));
        }
        catch (IOException)
        {
        }
    }
    return 0;
}

static bool IsPaired()
{
    if (File.Exists(AgentPaths.Config)) return true;
    Log.Error("This PC is not paired yet. Run: NexusAgent.exe pair <server> <code>");
    return false;
}

static int Error(string message)
{
    Log.Error(message);
    return 1;
}

static async Task<int> RunAgent(bool reportLogon, bool console)
{
    // Un seul agent par session Windows : deux connexions du même appareil se remplaceraient sans fin.
    using var instance = new Mutex(initiallyOwned: true, Watchdog.AgentMutexName, out var isFirst);
    if (!isFirst)
    {
        Log.Error(console
            ? "The agent is already running in the background. Run NexusAgent.exe stop first."
            : "The agent is already running in this session.");
        return Watchdog.ExitAlreadyRunning;
    }

    // Sans console, un plantage ne laisserait aucune trace : on l'écrit dans le journal avant de tomber.
    AppDomain.CurrentDomain.UnhandledException += (_, e) => Log.Error($"Crash: {e.ExceptionObject}");
    TaskScheduler.UnobservedTaskException += (_, e) =>
    {
        Log.Error($"Unobserved task error: {e.Exception.GetBaseException().Message}");
        e.SetObserved();
    };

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
    if (Uri.TryCreate(config.Server, UriKind.Absolute, out var server) && ServerAddress.IsExposed(server)) return Fail(ServerAddress.Refusal);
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
    if (console)
    {
        Console.Title = "Nexus Agent";
        Console.CancelKeyPress += (_, e) => { e.Cancel = true; stop.Cancel(); };
    }
    // « stop » et « uninstall » passent par ce signal, en arrière-plan comme en mode console.
    using var stopSignal = Watchdog.OpenStopSignal();
    var stopWait = ThreadPool.RegisterWaitForSingleObject(stopSignal, (_, _) => stop.Cancel(), null, Timeout.Infinite, executeOnlyOnce: true);

    Log.Info($"Nexus agent {Watchdog.AgentVersion()} ({config.DeviceId}) started{(console ? "" : " in the background")}. Logs: {AgentPaths.Log}");
    // En mode console il n'y a pas de surveillance pour lancer la nouvelle version.
    var update = console || !UpdateKey.IsSet ? null : new AgentUpdateCommand(config, token, stop);
    var connection = new AgentConnection(config, token, CommandRegistry.Create(config, update));
    PowerTimer.Resume();
    // Lancé par la clé Run, l'agent arrive après l'ouverture de session et ne la voit pas passer :
    // son démarrage en tient lieu. Une relance après plantage ou un « start » ne compte pas.
    if (reportLogon) connection.ReportSession("logon");
    SessionWatcher.Start(connection.ReportSession);
    await connection.RunAsync(stop.Token);
    stopWait.Unregister(null);
    if (update is { Ready: true })
    {
        Log.Info("Nexus agent stopped to update.");
        return Watchdog.ExitUpdate;
    }
    Log.Info("Nexus agent stopped.");
    return Watchdog.ExitStopped;
}

static int Fail(string message)
{
    Log.Error(message);
    return Watchdog.ExitFailed;
}
