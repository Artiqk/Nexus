using System.ComponentModel;
using System.Diagnostics;
using System.Text.Json;
using System.Text.RegularExpressions;
using Microsoft.Win32;

namespace Nexus.Agent.Commands;

/// <summary>app_list : ce que launch_app peut lancer, les applications de config.json puis celles du menu Démarrer.</summary>
internal sealed class AppListCommand(IReadOnlyList<AppEntry> apps) : ICommand
{
    public string Id => CommandIds.AppList;

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        var installed = await StartMenu.ListAsync(cancel);
        return new
        {
            apps = apps.Select(app => new { id = app.Id, name = app.Name })
                .Concat(installed.Select(app => new { id = app.Id, name = app.Name }))
                .DistinctBy(app => app.name, StringComparer.CurrentCultureIgnoreCase)
                .OrderBy(app => app.name, StringComparer.CurrentCultureIgnoreCase),
        };
    }
}

/// <summary>
/// Lance une application de la liste « apps » de config.json, une du menu Démarrer (« start: » et son
/// empreinte), ou un programme de Windows par son seul nom (« run:calc.exe »). Le téléphone n'envoie
/// jamais ni chemin ni argument.
/// </summary>
internal sealed partial class LaunchAppCommand(IReadOnlyList<AppEntry> apps) : ICommand
{
    private const string Program = "run:";

    /// <summary>Ferme la session dès son ouverture, sans rien demander : le travail en cours serait perdu.</summary>
    private static readonly HashSet<string> Blocked = new(StringComparer.OrdinalIgnoreCase) { "logoff.exe" };

    public string Id => CommandIds.LaunchApp;

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var appId = Parameters.Read(parameters, "app_id").OptionalText("app_id", 70)
            ?? throw CommandError.InvalidParameter("app_id is required.");

        if (apps.FirstOrDefault(a => a.Id == appId) is { } app)
        {
            // Arguments passés un par un, jamais concaténés (règle 2 du protocole).
            var start = new ProcessStartInfo(app.Path) { UseShellExecute = false };
            foreach (var argument in app.Arguments) start.ArgumentList.Add(argument);
            start.WorkingDirectory = Path.GetDirectoryName(app.Path) ?? "";
            return await StartAsync(start, app.Id, app.Name, cancel);
        }

        if (appId.StartsWith(Program, StringComparison.Ordinal))
        {
            var name = appId[Program.Length..];
            if (!ProgramPattern().IsMatch(name)) throw CommandError.InvalidParameter("A program is a name like calc.exe, without a folder or options.");
            if (Blocked.Contains(name)) throw new CommandError("PROGRAM_BLOCKED", $"{name} would close the session at once.");
            var path = Find(name) ?? throw new CommandError("UNKNOWN_PROGRAM", $"{name} was not found on this PC.");
            // UseShellExecute : Windows demande lui-même l'accord d'un administrateur, sur le PC, s'il le faut.
            return await StartAsync(new ProcessStartInfo(path) { UseShellExecute = true, WorkingDirectory = Path.GetDirectoryName(path) }, appId, name, cancel);
        }

        var installed = (await StartMenu.ListAsync(cancel)).FirstOrDefault(a => a.Id == appId)
            ?? throw new CommandError("UNKNOWN_APP", "This app is not on this PC any more.");
        return await StartAsync(new ProcessStartInfo(installed.Path) { UseShellExecute = true }, appId, installed.Name, cancel);
    }

    private static async Task<object> StartAsync(ProcessStartInfo start, string id, string name, CancellationToken cancel)
    {
        try
        {
            // À part : Windows ne rend la main qu'après sa demande d'accord. Sans « cancel » : une fois
            // demandé, le programme peut encore s'ouvrir.
            cancel.ThrowIfCancellationRequested();
            using var process = await Task.Run(() => Process.Start(start), CancellationToken.None);
            Log.Info($"launch_app: {name}");
            return new { app_id = id, name, pid = process?.Id };
        }
        catch (Exception error) when (error is Win32Exception or IOException)
        {
            throw new CommandError("LAUNCH_FAILED", $"{name}: {error.Message}");
        }
    }

    /// <summary>
    /// Les dossiers de Windows, puis les programmes qui s'y sont enregistrés (« App Paths »). Pas le
    /// PATH : il contient souvent des dossiers où n'importe qui peut écrire.
    /// </summary>
    private static string? Find(string name)
    {
        foreach (var folder in new[] { Environment.SystemDirectory, Environment.GetFolderPath(Environment.SpecialFolder.Windows) })
        {
            var path = Path.Combine(folder, name);
            if (File.Exists(path)) return path;
        }
        foreach (var root in new[] { Registry.LocalMachine, Registry.CurrentUser })
        {
            using var key = root.OpenSubKey($@"Software\Microsoft\Windows\CurrentVersion\App Paths\{name}");
            if (key?.GetValue("") is not string value) continue;
            var path = Environment.ExpandEnvironmentVariables(value).Trim().Trim('"');
            if (Path.IsPathFullyQualified(path) && path.EndsWith(".exe", StringComparison.OrdinalIgnoreCase) && File.Exists(path)
                && !Blocked.Contains(Path.GetFileName(path))) return path;
        }
        return null;
    }

    [GeneratedRegex(@"^[A-Za-z0-9][A-Za-z0-9._+-]{0,58}\.exe\z", RegexOptions.IgnoreCase | RegexOptions.CultureInvariant)]
    private static partial Regex ProgramPattern();
}
