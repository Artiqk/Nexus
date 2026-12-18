using System.ComponentModel;
using System.Diagnostics;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// Lance une application de la liste « apps » de config.json. Le serveur n'envoie qu'un
/// identifiant : le chemin et les arguments ne quittent jamais le PC.
/// </summary>
internal sealed class LaunchAppCommand(IReadOnlyList<AppEntry> apps) : ICommand
{
    public string Id => CommandIds.LaunchApp;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var appId = Parameters.Read(parameters, "app_id").OptionalText("app_id", 60)
            ?? throw CommandError.InvalidParameter("app_id is required.");
        var app = apps.FirstOrDefault(a => a.Id == appId)
            ?? throw new CommandError("UNKNOWN_APP", $"No application \"{appId}\" on this PC.");

        // Arguments passés un par un, jamais concaténés (règle 2 du protocole).
        var start = new ProcessStartInfo(app.Path) { UseShellExecute = false };
        foreach (var argument in app.Arguments) start.ArgumentList.Add(argument);
        start.WorkingDirectory = Path.GetDirectoryName(app.Path) ?? "";

        try
        {
            using var process = Process.Start(start);
            return Task.FromResult<object>(new { app_id = app.Id, name = app.Name, pid = process?.Id });
        }
        catch (Win32Exception error)
        {
            throw new CommandError("LAUNCH_FAILED", $"{app.Name}: {error.Message}");
        }
    }
}
