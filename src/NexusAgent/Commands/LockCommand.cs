using System.Runtime.InteropServices;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>Verrouille la session, comme Windows + L. Ne marche que dans la session de l'utilisateur.</summary>
internal sealed class LockCommand : ICommand
{
    public string Id => CommandIds.Lock;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        if (!Native.LockWorkStation())
            throw new CommandError("LOCK_FAILED", $"Windows refused to lock the session (error {Marshal.GetLastPInvokeError()}).");
        return Task.FromResult<object>(new { locked = true });
    }
}
