using System.Diagnostics.Eventing.Reader;
using System.Globalization;
using System.Text.Json;
using Microsoft.Win32;

namespace Nexus.Agent.Commands;

/// <summary>
/// event_log : les 7 derniers jours du PC en clair, pour la page \\LOGS du Profiler.
/// Démarrages, arrêts, veilles, plantages (programmes, écrans bleus, coupures) et mises à jour,
/// lus dans les journaux « System » et « Application » de Windows, que la session de
/// l'utilisateur peut lire sans droits d'administrateur. Pas le journal « Security »
/// (échecs de connexion) : il en demande.
///
/// Rien de brut ne sort : chaque événement devient un titre court et quelques champs nommés.
/// </summary>
internal sealed class EventLogCommand : ICommand
{
    private const int Days = 7;
    private const int MaxEvents = 200;
    private const int MaxText = 160;

    public string Id => CommandIds.EventLog;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        var since = DateTime.UtcNow.AddDays(-Days);
        var events = new List<Entry>();
        Read("System", SystemQuery(since), events, cancel);
        Read("Application", ApplicationQuery(since), events, cancel);
        events.Sort((a, b) => b.At.CompareTo(a.At));
        if (events.Count > MaxEvents) events.RemoveRange(MaxEvents, events.Count - MaxEvents);

        var up = DateTimeOffset.UtcNow - TimeSpan.FromMilliseconds(Environment.TickCount64);
        var pending = PendingRestart();
        return Task.FromResult<object>(new
        {
            up_since = up.ToUnixTimeMilliseconds(),
            crashes_7d = events.Count(e => e.Kind == "crash"),
            pending_restart = pending is not null,
            pending_reason = pending,
            events = events.Select(e => new
            {
                at = new DateTimeOffset(e.At).ToUnixTimeMilliseconds(),
                kind = e.Kind,
                title = e.Title,
                details = e.Details,
            }),
        });
    }

    private sealed record Entry(DateTime At, string Kind, string Title, Dictionary<string, string> Details);

    // Kernel-General 12/13 : démarrage et arrêt ; User32 1074 : qui a demandé l'arrêt ;
    // Kernel-Power 41 et EventLog 6008 : arrêt inattendu ; Kernel-Power 42 : mise en veille ;
    // Power-Troubleshooter 1 : sortie de veille ; BugCheck 1001 : écran bleu ;
    // WindowsUpdateClient 19/20 : mise à jour installée ou en échec.
    private static string SystemQuery(DateTime since) =>
        "*[System[(" +
        "(Provider[@Name='Microsoft-Windows-Kernel-General'] and (EventID=12 or EventID=13)) or " +
        "(Provider[@Name='User32'] and EventID=1074) or " +
        "(Provider[@Name='Microsoft-Windows-Kernel-Power'] and (EventID=41 or EventID=42)) or " +
        "(Provider[@Name='EventLog'] and EventID=6008) or " +
        "(Provider[@Name='Microsoft-Windows-Power-Troubleshooter'] and EventID=1) or " +
        "(Provider[@Name='Microsoft-Windows-WER-SystemErrorReporting'] and EventID=1001) or " +
        "(Provider[@Name='Microsoft-Windows-WindowsUpdateClient'] and (EventID=19 or EventID=20))" +
        $") and TimeCreated[@SystemTime>='{Stamp(since)}']]]";

    // Application Error 1000 : un programme s'est arrêté ; Application Hang 1002 : il ne répondait plus.
    private static string ApplicationQuery(DateTime since) =>
        "*[System[(" +
        "(Provider[@Name='Application Error'] and EventID=1000) or " +
        "(Provider[@Name='Application Hang'] and EventID=1002)" +
        $") and TimeCreated[@SystemTime>='{Stamp(since)}']]]";

    private static string Stamp(DateTime utc) => utc.ToString("yyyy-MM-ddTHH:mm:ss.000Z", CultureInfo.InvariantCulture);

    private static void Read(string log, string query, List<Entry> into, CancellationToken cancel)
    {
        try
        {
            using var reader = new EventLogReader(new EventLogQuery(log, PathType.LogName, query) { ReverseDirection = true });
            for (var record = reader.ReadEvent(); record is not null && into.Count < MaxEvents * 2; record = reader.ReadEvent())
            {
                cancel.ThrowIfCancellationRequested();
                using (record)
                {
                    var entry = Describe(record);
                    if (entry is not null) into.Add(entry);
                }
            }
        }
        catch (EventLogException error)
        {
            Log.Info($"event_log: cannot read {log} ({error.Message}).");
        }
        catch (UnauthorizedAccessException)
        {
            Log.Info($"event_log: {log} needs more rights.");
        }
    }

    private static Entry? Describe(EventRecord record)
    {
        if (record.TimeCreated is not DateTime local) return null;
        var at = local.ToUniversalTime();
        var data = Properties(record);
        var details = new Dictionary<string, string>
        {
            ["SOURCE"] = $"{Short(record.ProviderName)} · {record.Id}",
        };
        string? Get(int i) => i < data.Count ? data[i] : null;

        switch (record.ProviderName, record.Id)
        {
            case ("Microsoft-Windows-Kernel-General", 12):
                return new Entry(at, "boot", "Windows started", details);
            case ("Microsoft-Windows-Kernel-General", 13):
                return new Entry(at, "shutdown", "Windows shut down", details);
            case ("User32", 1074):
            {
                // 0 : programme, 2 : raison, 4 : type (redémarrage, arrêt), 6 : utilisateur
                var user = Get(6)?.Split('\\')[^1];
                var kind = Get(4) ?? "shutdown";
                if (!string.IsNullOrEmpty(Get(0))) details["BY"] = Clip(Path.GetFileName(Get(0)!.Split(' ')[0]));
                if (!string.IsNullOrEmpty(Get(2))) details["REASON"] = Clip(Get(2)!);
                return new Entry(at, "shutdown", Clip($"{kind}{(string.IsNullOrEmpty(user) ? "" : " · by " + user)}"), details);
            }
            case ("Microsoft-Windows-Kernel-Power", 41):
            case ("EventLog", 6008):
                return new Entry(at, "crash", "unexpected shutdown", details);
            case ("Microsoft-Windows-Kernel-Power", 42):
                return new Entry(at, "sleep", "went to sleep", details);
            case ("Microsoft-Windows-Power-Troubleshooter", 1):
            {
                // 0 : heure d'entrée en veille, 1 : heure de réveil (UTC)
                if (DateTime.TryParse(Get(1), CultureInfo.InvariantCulture, DateTimeStyles.AdjustToUniversal | DateTimeStyles.AssumeUniversal, out var woke))
                    details["WOKE"] = woke.ToLocalTime().ToString("HH:mm", CultureInfo.InvariantCulture);
                return new Entry(at, "sleep", "woke up", details);
            }
            case ("Microsoft-Windows-WER-SystemErrorReporting", 1001):
                if (!string.IsNullOrEmpty(Get(0))) details["CODE"] = Clip(Get(0)!);
                return new Entry(at, "crash", "blue screen", details);
            case ("Microsoft-Windows-WindowsUpdateClient", 19):
            case ("Microsoft-Windows-WindowsUpdateClient", 20):
            {
                var update = Clip(Get(0) ?? "an update");
                details["UPDATE"] = update;
                var ok = record.Id == 19;
                return new Entry(at, "update", ok ? Clip(Kb(update)) : "update failed · " + Clip(Kb(update)), details);
            }
            case ("Application Error", 1000):
            case ("Application Hang", 1002):
            {
                // 1000 : 0 appli, 1 version, 3 module, 6 code ; 1002 : 0 appli, 1 version
                var app = Get(0) ?? "a program";
                details["APP"] = Clip($"{app} {Get(1)}".Trim());
                if (record.Id == 1000)
                {
                    if (!string.IsNullOrEmpty(Get(3))) details["MODULE"] = Clip(Get(3)!);
                    if (!string.IsNullOrEmpty(Get(6))) details["CODE"] = Clip(Get(6)!);
                }
                return new Entry(at, "crash", Clip(record.Id == 1000 ? $"{app} stopped" : $"{app} stopped responding"), details);
            }
            default:
                return null;
        }
    }

    /// <summary>« … (KB5048685) » → « KB5048685 », sinon le titre entier.</summary>
    internal static string Kb(string title)
    {
        var start = title.IndexOf("KB", StringComparison.Ordinal);
        if (start < 0) return title;
        var end = start + 2;
        while (end < title.Length && char.IsDigit(title[end])) end++;
        return end > start + 2 ? title[start..end] : title;
    }

    private static List<string> Properties(EventRecord record)
    {
        try
        {
            return record.Properties.Select(p => Convert.ToString(p.Value, CultureInfo.InvariantCulture) ?? "").ToList();
        }
        catch (EventLogException)
        {
            return [];
        }
    }

    private static string Short(string? provider) =>
        string.IsNullOrEmpty(provider) ? "Windows" : provider.Replace("Microsoft-Windows-", "", StringComparison.Ordinal);

    private static string Clip(string text)
    {
        var clean = new string(text.Select(c => char.IsControl(c) ? ' ' : c).ToArray()).Trim();
        return clean.Length > MaxText ? clean[..MaxText] : clean;
    }

    /// <summary>
    /// Un redémarrage attendu par Windows Update ou par l'installation d'un composant, ou null.
    /// Ces clés se lisent sans droits d'administrateur.
    /// </summary>
    private static string? PendingRestart()
    {
        if (KeyExists(@"SOFTWARE\Microsoft\Windows\CurrentVersion\WindowsUpdate\Auto Update\RebootRequired")) return "Windows Update";
        if (KeyExists(@"SOFTWARE\Microsoft\Windows\CurrentVersion\Component Based Servicing\RebootPending")) return "Windows components";
        return null;
    }

    private static bool KeyExists(string path)
    {
        try
        {
            using var key = Registry.LocalMachine.OpenSubKey(path);
            return key is not null;
        }
        catch (Exception error) when (error is System.Security.SecurityException or UnauthorizedAccessException)
        {
            return false;
        }
    }
}
