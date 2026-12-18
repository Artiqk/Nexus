using System.Diagnostics;
using Microsoft.Win32.SafeHandles;

namespace Nexus.Agent;

/// <summary>
/// La surveillance : un petit processus silencieux qui lance l'agent (« worker ») et le relance
/// s'il plante. Elle ne fait rien d'autre, pour ne jamais planter elle-même.
///
/// L'agent ne revient pas quand il s'arrête pour de bon : jeton révoqué ou refusé, PC non appairé,
/// autre connexion, protocole différent (code 0 ou 1), ou déjà lancé (code 3).
/// Tout autre code est un plantage : relance après 5 s, puis 10, 20… jusqu'à 5 min.
/// </summary>
internal static class Watchdog
{
    /// <summary>Ajouté par la clé Run : seul ce lancement-là compte comme ouverture de session.</summary>
    public const string LogonArgument = "--logon";
    public const string WorkerArgument = "worker";

    // Codes de sortie de l'agent.
    public const int ExitStopped = 0;
    public const int ExitFailed = 1;
    public const int ExitAlreadyRunning = 3;

    // Objets nommés de la session Windows (« Local\ ») : chaque utilisateur a les siens.
    public const string AgentMutexName = @"Local\NexusAgent";
    private const string WatchdogMutexName = @"Local\NexusAgentWatchdog";
    private const string StopEventName = @"Local\NexusAgentStop";

    private static readonly TimeSpan FirstRestart = TimeSpan.FromSeconds(5);
    private static readonly TimeSpan MaxRestart = TimeSpan.FromMinutes(5);
    /// <summary>Un agent qui a tenu 10 min n'est pas en boucle de plantages : on repart de 5 s.</summary>
    private static readonly TimeSpan StableRun = TimeSpan.FromMinutes(10);

    public static int Run(bool logon)
    {
        using var instance = new Mutex(initiallyOwned: true, WatchdogMutexName, out var isFirst);
        if (!isFirst) return ExitAlreadyRunning; // Déjà en route dans cette session : rien à faire.

        using var stopSignal = OpenStopSignal();
        stopSignal.Reset(); // Un arrêt resté en suspens ne doit pas arrêter ce nouveau lancement.
        Log.Info($"Watchdog started (agent {AgentVersion()}).");

        var delay = FirstRestart;
        var reportLogon = logon;
        while (true)
        {
            var start = new ProcessStartInfo(AgentPaths.Executable) { UseShellExecute = false };
            start.ArgumentList.Add(WorkerArgument);
            if (reportLogon) start.ArgumentList.Add(LogonArgument);
            // Une relance après plantage n'est pas une ouverture de session : pas de fausse alerte sur le téléphone.
            reportLogon = false;

            Process? worker;
            try
            {
                worker = Process.Start(start);
            }
            catch (Exception error)
            {
                Log.Error($"Watchdog: cannot start the agent: {error.Message}");
                return ExitFailed;
            }
            if (worker is null) return ExitFailed;

            using (worker)
            {
                var startedAt = DateTime.UtcNow;
                using var exited = new ManualResetEvent(false) { SafeWaitHandle = new SafeWaitHandle(worker.Handle, ownsHandle: false) };
                if (WaitHandle.WaitAny([stopSignal, exited]) == 0)
                {
                    // Arrêt demandé (« stop », « uninstall ») : l'agent le voit aussi et se ferme proprement.
                    if (!worker.WaitForExit(TimeSpan.FromSeconds(10))) worker.Kill();
                    Log.Info("Watchdog stopped.");
                    return ExitStopped;
                }

                var code = worker.ExitCode;
                switch (code)
                {
                    case ExitStopped:
                        Log.Info("Watchdog: the agent stopped for good, not restarting it.");
                        return code;
                    case ExitAlreadyRunning:
                        Log.Info("Watchdog: an agent is already running in this session (console mode?).");
                        return code;
                    case ExitFailed:
                        // Sans fenêtre, personne ne verrait l'erreur : un message la signale.
                        Notify("The Nexus agent could not start. Details in " + AgentPaths.Log);
                        return code;
                }

                if (DateTime.UtcNow - startedAt >= StableRun) delay = FirstRestart;
                Log.Error($"Watchdog: the agent crashed (exit code 0x{code:X8}), restarting in {delay.TotalSeconds:0} s.");
            }

            if (stopSignal.WaitOne(delay))
            {
                Log.Info("Watchdog stopped.");
                return ExitStopped;
            }
            delay = TimeSpan.FromTicks(Math.Min(delay.Ticks * 2, MaxRestart.Ticks));
        }
    }

    /// <summary>Le signal d'arrêt, partagé par la surveillance, l'agent et la commande « stop ».</summary>
    public static EventWaitHandle OpenStopSignal() =>
        new(initialState: false, EventResetMode.ManualReset, StopEventName);

    /// <summary>Vrai si la surveillance ou un agent tourne dans cette session.</summary>
    public static bool IsRunning() => Exists(WatchdogMutexName) || Exists(AgentMutexName);

    public static bool IsAgentRunning() => Exists(AgentMutexName);

    private static bool Exists(string mutexName)
    {
        if (!Mutex.TryOpenExisting(mutexName, out var mutex)) return false;
        mutex.Dispose();
        return true;
    }

    /// <summary>Demande l'arrêt et attend jusqu'à 15 s que tout soit fermé.</summary>
    public static bool Stop()
    {
        if (!EventWaitHandle.TryOpenExisting(StopEventName, out var signal)) return !IsRunning();
        using (signal)
        {
            signal.Set();
            var deadline = DateTime.UtcNow.AddSeconds(15);
            while (IsRunning() && DateTime.UtcNow < deadline) Thread.Sleep(200);
            signal.Reset();
        }
        return !IsRunning();
    }

    /// <summary>Lance la surveillance, détachée : elle survit à la fermeture du terminal.</summary>
    public static void StartDetached(string? executable = null)
    {
        using var _ = Process.Start(new ProcessStartInfo(executable ?? AgentPaths.Executable) { UseShellExecute = false });
    }

    public static string AgentVersion() =>
        typeof(Watchdog).Assembly.GetName().Version?.ToString(3) ?? "0.0.0";

    private static void Notify(string text) =>
        Native.MessageBoxW(0, text, "Nexus", Native.MbOk | Native.MbIconWarning | Native.MbSetForeground);
}
