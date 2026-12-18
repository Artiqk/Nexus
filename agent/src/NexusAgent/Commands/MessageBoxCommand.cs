using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// Affiche un message au premier plan. La fenêtre vit sur son propre fil d'exécution :
/// la commande répond tout de suite, sans attendre que quelqu'un clique sur OK.
/// </summary>
internal sealed class MessageBoxCommand : ICommand
{
    public string Id => CommandIds.MessageBox;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var text = Parameters.Read(parameters, "text").OptionalText("text", 500)
            ?? throw CommandError.InvalidParameter("text is required.");

        var thread = new Thread(() =>
        {
            try
            {
                Native.MessageBoxW(0, text, "Nexus", Native.MbOk | Native.MbIconInformation | Native.MbSystemModal | Native.MbSetForeground);
            }
            catch (Exception error)
            {
                // Une exception sur ce fil arrêterait tout l'agent : on la garde pour le journal.
                Log.Error($"message_box failed: {error.Message}");
            }
        })
        {
            IsBackground = true, // La fenêtre ne doit pas empêcher l'agent de s'arrêter.
            Name = "message_box",
        };
        thread.Start();
        return Task.FromResult<object>(new { shown = true, text });
    }
}
