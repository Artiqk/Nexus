using System.Diagnostics;
using Microsoft.Win32.SafeHandles;

namespace Nexus.Agent;

/// <summary>
/// La surveillance : un petit processus silencieux qui lance l'agent (« worker ») et le relance
/// s'il plante. Elle en fait le moins possible, pour ne jamais planter elle-même.
///
/// L'agent ne revient pas quand il s'arrête pour de bon : jeton révoqué ou refusé, PC non appairé,
/// autre connexion, protocole différent (code 0 ou 1), ou déjà lancé (code 3).
/// Tout autre code est un plantage : relance après 5 s, puis 10, 20… jusqu'à 5 min.
///
/// Code 4 : une mise à jour attend (<see cref="Commands.AgentUpdateCommand"/>). La surveillance la revérifie et la met à
/// l'essai. Dès qu'elle tient sa connexion au serveur, elle est adoptée : c'est elle que Windows
/// lancera. Si elle s'arrête avant, ou n'y arrive pas alors que le serveur répond, l'ancienne revient.
/// Cette surveillance-ci reste en place jusqu'à la prochaine ouverture de session.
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
    public const int ExitUpdate = 4;

    // Objets nommés de la session Windows (« Local\ ») : chaque utilisateur a les siens.
    public const string AgentMutexName = @"Local\NexusAgent";
    private const string WatchdogMutexName = @"Local\NexusAgentWatchdog";
    private const string StopEventName = @"Local\NexusAgentStop";
    /// <summary>N'existe que pendant l'essai d'une version ; l'agent essayé le signale quand il va bien.</summary>
    private const string TrialEventName = @"Local\NexusAgentTrial";

    private static readonly TimeSpan FirstRestart = TimeSpan.FromSeconds(5);
    private static readonly TimeSpan MaxRestart = TimeSpan.FromMinutes(5);
    /// <summary>Un agent qui a tenu 10 min n'est pas en boucle de plantages : on repart de 5 s.</summary>
    private static readonly TimeSpan StableRun = TimeSpan.FromMinutes(10);
    private static readonly TimeSpan TrialCheck = TimeSpan.FromMinutes(1);
    /// <summary>Contrôles de suite où le serveur répond alors que la version à l'essai n'est toujours pas connectée.</summary>
    private const int TrialChecks = 5;

    private sealed record Build(string Executable, string Version);

    private enum Trial { Passed, Failed, StopRequested }

    public static int Run(bool logon)
    {
        using var instance = new Mutex(initiallyOwned: true, WatchdogMutexName, out var isFirst);
        if (!isFirst) return ExitAlreadyRunning; // Déjà en route dans cette session : rien à faire.

        using var stopSignal = OpenStopSignal();
        stopSignal.Reset(); // Un arrêt resté en suspens ne doit pas arrêter ce nouveau lancement.
        Log.Info($"Watchdog started (agent {AgentVersion()}).");

        var delay = FirstRestart;
        var reportLogon = logon;
        var current = new Build(AgentPaths.Executable, AgentVersion());
        Process? adopted = null; // Une mise à jour qui vient de réussir son essai, déjà lancée.
        while (true)
        {
            var worker = adopted;
            adopted = null;
            try
            {
                // Une relance après plantage n'est pas une ouverture de session : pas de fausse alerte sur le téléphone.
                worker ??= StartWorker(current, reportLogon);
                reportLogon = false;
            }
            catch (Exception error)
            {
                Log.Error($"Watchdog: cannot start the agent: {error.Message}");
                return ExitFailed;
            }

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
                    case ExitUpdate:
                        switch (TryUpdate(ref current, stopSignal, out adopted))
                        {
                            case Trial.Passed:
                                delay = FirstRestart;
                                continue;
                            case Trial.StopRequested:
                                Log.Info("Watchdog stopped.");
                                return ExitStopped;
                        }
                        break;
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
                Log.Error($"Watchdog: {(code == ExitUpdate ? "the update was not installed" : $"the agent crashed (exit code 0x{code:X8})")}, restarting {current.Version} in {delay.TotalSeconds:0} s.");
            }

            if (stopSignal.WaitOne(delay))
            {
                Log.Info("Watchdog stopped.");
                return ExitStopped;
            }
            delay = TimeSpan.FromTicks(Math.Min(delay.Ticks * 2, MaxRestart.Ticks));
        }
    }

    /// <summary>
    /// Revérifie la mise à jour en attente, la lance et attend son verdict. Réussie : <paramref name="current"/>
    /// devient la nouvelle version, et <paramref name="worker"/> est déjà en route. Sinon rien n'a changé.
    /// </summary>
    private static Trial TryUpdate(ref Build current, WaitHandle stopSignal, out Process? worker)
    {
        worker = null;
        if (UpdateFiles.OpenPending(current.Version) is not { } update) return Trial.Failed;
        var next = new Build(UpdateFiles.Executable(update.Version), update.Version);

        using var passed = new EventWaitHandle(initialState: false, EventResetMode.ManualReset, TrialEventName);
        Process process;
        using (update.File)
        {
            try
            {
                process = StartWorker(next, reportLogon: false);
            }
            catch (Exception error)
            {
                Log.Error($"Watchdog: update {next.Version} does not start: {error.Message}");
                UpdateFiles.Delete(next.Version);
                return Trial.Failed;
            }
        }
        Log.Info($"Watchdog: trying update {next.Version} (was {current.Version}).");

        var result = WaitTrial(process, passed, stopSignal);
        if (result == Trial.Passed)
        {
            Log.Info($"Watchdog: update {next.Version} works, keeping it.");
            current = next;
            worker = process;
            try
            {
                // Démarrage automatique coupé par l'utilisateur : il le reste.
                if (Autostart.Command() is not null) Autostart.Enable(next.Executable);
            }
            catch (Exception error)
            {
                Log.Error($"Watchdog: Windows startup still points to the old version: {error.Message}");
            }
            return result;
        }

        using (process)
        {
            // Sur un arrêt demandé, l'agent voit le même signal et se ferme seul.
            if (!process.WaitForExit(result == Trial.StopRequested ? TimeSpan.FromSeconds(10) : TimeSpan.Zero))
            {
                process.Kill();
                process.WaitForExit();
            }
        }
        if (result == Trial.Failed) UpdateFiles.Delete(next.Version);
        return result;
    }

    private static Trial WaitTrial(Process worker, WaitHandle passed, WaitHandle stopSignal)
    {
        using var exited = new ManualResetEvent(false) { SafeWaitHandle = new SafeWaitHandle(worker.Handle, ownsHandle: false) };
        var checks = 0;
        while (true)
        {
            switch (WaitHandle.WaitAny([stopSignal, exited, passed], TrialCheck))
            {
                case 0:
                    return Trial.StopRequested;
                case 1:
                    Log.Error($"Watchdog: the update stopped during its trial (exit code 0x{worker.ExitCode:X8}).");
                    return Trial.Failed;
                case 2:
                    return Trial.Passed;
            }
            // Serveur en panne ou Wi-Fi coupé : la nouvelle version n'y est pour rien, on attend.
            checks = ServerAnswers() ? checks + 1 : 0;
            if (checks < TrialChecks) continue;
            Log.Error("Watchdog: the server answers but the update cannot stay connected.");
            return Trial.Failed;
        }
    }

    private static bool ServerAnswers()
    {
        try
        {
            using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(10) };
            using var answer = http.GetAsync(new Uri(new Uri(AgentConfig.Load()!.Server), "/health")).GetAwaiter().GetResult();
            return answer.IsSuccessStatusCode;
        }
        catch (Exception)
        {
            return false;
        }
    }

    private static Process StartWorker(Build build, bool reportLogon)
    {
        var start = new ProcessStartInfo(build.Executable) { UseShellExecute = false };
        start.ArgumentList.Add(WorkerArgument);
        if (reportLogon) start.ArgumentList.Add(LogonArgument);
        return Process.Start(start) ?? throw new InvalidOperationException("Windows did not start it.");
    }

    /// <summary>Vrai tant que la surveillance attend le verdict de cet agent.</summary>
    public static bool IsTrial()
    {
        if (!EventWaitHandle.TryOpenExisting(TrialEventName, out var trial)) return false;
        trial.Dispose();
        return true;
    }

    /// <summary>L'agent va bien. Sans effet hors d'un essai.</summary>
    public static void EndTrial()
    {
        if (!EventWaitHandle.TryOpenExisting(TrialEventName, out var trial)) return;
        using (trial) trial.Set();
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
