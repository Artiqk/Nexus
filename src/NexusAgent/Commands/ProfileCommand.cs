using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// Tout le profil du PC d'un coup : système, session et réseau. Les trois parties sont
/// lues en même temps ; une partie qui échoue vaut null sans empêcher les autres.
/// </summary>
internal sealed class ProfileCommand : ICommand
{
    private readonly ICommand _system = new SystemInfoCommand();
    private readonly ICommand _session = new SessionInfoCommand();
    private readonly ICommand _network = new NetworkInfoCommand();

    public string Id => CommandIds.Profile;

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        var system = Part(_system, cancel);
        var session = Part(_session, cancel);
        var network = Part(_network, cancel);
        await Task.WhenAll(system, session, network);
        return new { system = system.Result, session = session.Result, network = network.Result };
    }

    private static async Task<object?> Part(ICommand command, CancellationToken cancel)
    {
        try
        {
            return await Task.Run(() => command.RunAsync(null, cancel), cancel);
        }
        catch (CommandError)
        {
            return null;
        }
    }
}
