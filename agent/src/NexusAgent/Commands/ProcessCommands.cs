using System.ComponentModel;
using System.Diagnostics;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// Les programmes ouverts, regroupés par nom (« chrome.exe ×14 »). Ce que Windows fait tourner
/// pour lui-même ne peut pas être fermé : autre session, dossier Windows, ou l'agent lui-même.
/// </summary>
internal static class Programs
{
    private const string Executable = ".exe";
    /// <summary>Les « programmes » du noyau, sans fichier .exe : leur nom reste tel quel.</summary>
    private static readonly HashSet<string> Kernel = new(StringComparer.OrdinalIgnoreCase)
    {
        "Idle", "System", "Registry", "Secure System", "Memory Compression",
    };
    private static readonly int OwnId = Environment.ProcessId;
    private static readonly int OwnSession = Process.GetCurrentProcess().SessionId;
    private static readonly string WindowsFolder = Path.TrimEndingDirectorySeparator(
        Environment.GetFolderPath(Environment.SpecialFolder.Windows)) + Path.DirectorySeparatorChar;

    /// <summary>Un programme en cours : de quoi le regrouper, le mesurer et décider s'il peut être fermé.</summary>
    public sealed record Running(Process Process, string Name, string? Path, bool Killable);

    public static List<Running> List()
    {
        var running = new List<Running>();
        foreach (var process in Process.GetProcesses())
        {
            var path = ImagePath(process.Id);
            var name = path is not null ? System.IO.Path.GetFileName(path)
                : Kernel.Contains(process.ProcessName) ? process.ProcessName
                : process.ProcessName + Executable;
            running.Add(new Running(process, name, path, IsKillable(process, path)));
        }
        return running;
    }

    /// <summary>Le nom tel que l'affiche le téléphone : « chrome.exe ». Comparé sans tenir compte de la casse.</summary>
    public static bool SameName(Running program, string name) =>
        program.Name.Equals(name, StringComparison.OrdinalIgnoreCase) ||
        (program.Process.ProcessName + Executable).Equals(name, StringComparison.OrdinalIgnoreCase);

    public static void Release(IEnumerable<Running> programs)
    {
        foreach (var program in programs) program.Process.Dispose();
    }

    private static bool IsKillable(Process process, string? path)
    {
        if (process.Id == OwnId || path is null) return false;
        if (path.StartsWith(WindowsFolder, StringComparison.OrdinalIgnoreCase)) return false;
        try
        {
            return process.SessionId == OwnSession;
        }
        catch (InvalidOperationException)
        {
            return false; // déjà terminé
        }
    }

    /// <summary>Le chemin complet de l'exécutable, ou null si Windows le refuse (programme protégé).</summary>
    private static unsafe string? ImagePath(int processId)
    {
        const int MaxPath = 32_768; // chemins longs de Windows
        var handle = Native.OpenProcess(Native.ProcessQueryLimitedInformation, false, processId);
        if (handle == 0) return null;
        try
        {
            var buffer = new char[MaxPath];
            var size = (uint)buffer.Length;
            fixed (char* start = buffer)
            {
                return Native.QueryFullProcessImageName(handle, 0, start, ref size) ? new string(buffer, 0, (int)size) : null;
            }
        }
        finally
        {
            Native.CloseHandle(handle);
        }
    }

    /// <summary>Le temps processeur consommé jusqu'ici, ou zéro si Windows ne le dit pas.</summary>
    public static TimeSpan CpuTime(Process process)
    {
        try
        {
            return process.TotalProcessorTime;
        }
        catch (Exception error) when (error is Win32Exception or InvalidOperationException or NotSupportedException)
        {
            return TimeSpan.Zero;
        }
    }

    public static long Memory(Process process)
    {
        try
        {
            return process.WorkingSet64;
        }
        catch (InvalidOperationException)
        {
            return 0;
        }
    }
}

/// <summary>process_list : les programmes regroupés par nom, triés par processeur.</summary>
internal sealed class ProcessListCommand : ICommand
{
    /// <summary>Le processeur se mesure entre deux relevés : c'est l'écart entre eux.</summary>
    private static readonly TimeSpan Sample = TimeSpan.FromMilliseconds(500);
    private const double Percent = 100;
    private const int Decimals = 1;

    public string Id => CommandIds.ProcessList;

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        var programs = Programs.List();
        try
        {
            var before = programs.ToDictionary(program => program.Process.Id, program => Programs.CpuTime(program.Process));
            var clock = Stopwatch.StartNew();
            await Task.Delay(Sample, cancel);
            var elapsed = clock.Elapsed.TotalMilliseconds * Environment.ProcessorCount;

            var groups = programs
                .GroupBy(program => program.Name, StringComparer.OrdinalIgnoreCase)
                .Select(group => new
                {
                    name = group.First().Name,
                    count = group.Count(),
                    cpu_percent = Math.Round(group.Sum(program => (Programs.CpuTime(program.Process) - before[program.Process.Id]).TotalMilliseconds) / elapsed * Percent, Decimals),
                    ram_mb = Math.Round(group.Sum(program => Programs.Memory(program.Process)) / (double)Limits.Mb, Decimals),
                    path = group.Select(program => program.Path).FirstOrDefault(path => path is not null),
                    // Un seul exemplaire protégé suffit : on ne ferme jamais la moitié d'un programme.
                    killable = group.All(program => program.Killable),
                })
                .OrderByDescending(program => program.cpu_percent)
                .ThenByDescending(program => program.ram_mb)
                .ToList();
            return new { processes = groups };
        }
        finally
        {
            Programs.Release(programs);
        }
    }
}

/// <summary>process_kill : ferme toutes les copies d'un programme, si aucune n'est protégée.</summary>
internal sealed class ProcessKillCommand : ICommand
{
    /// <summary>Le temps laissé à Windows pour terminer chaque copie avant de compter les restantes.</summary>
    private static readonly TimeSpan ExitWait = TimeSpan.FromSeconds(2);

    public string Id => CommandIds.ProcessKill;

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var name = Parameters.Read(parameters, "name").OptionalText("name", Limits.ProcessNameMaxChars)
            ?? throw CommandError.InvalidParameter("name is required.");
        var programs = Programs.List();
        try
        {
            var targets = programs.Where(program => Programs.SameName(program, name)).ToList();
            if (targets.Count == 0) throw new CommandError("NO_SUCH_PROCESS", $"{name} is not running.");
            if (targets.Any(program => !program.Killable)) throw new CommandError("NOT_KILLABLE", $"{name} is part of Windows and cannot be closed.");

            foreach (var program in targets) Kill(program.Process);
            using var timeout = CancellationTokenSource.CreateLinkedTokenSource(cancel);
            timeout.CancelAfter(ExitWait);
            var remaining = 0;
            foreach (var program in targets)
            {
                try { await program.Process.WaitForExitAsync(timeout.Token); }
                catch (OperationCanceledException) { remaining++; }
            }
            Log.Info($"process_kill: {name}, {targets.Count - remaining} closed, {remaining} left");
            return new { name = targets[0].Name, killed = targets.Count - remaining, remaining };
        }
        finally
        {
            Programs.Release(programs);
        }
    }

    private static void Kill(Process process)
    {
        try
        {
            process.Kill();
        }
        catch (Exception error) when (error is Win32Exception or InvalidOperationException)
        {
            // Déjà terminé, ou refusé : il sera compté dans « remaining ».
        }
    }
}
