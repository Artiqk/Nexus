using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>Une commande que ce PC accepte.</summary>
internal interface ICommand
{
    /// <summary>Le cmd_id du catalogue du serveur.</summary>
    string Id { get; }

    /// <summary>
    /// Vérifie les paramètres, puis exécute. Le résultat est un objet libre, envoyé tel quel
    /// au serveur. Un échec se signale par une <see cref="CommandError"/>.
    /// <paramref name="cancel"/> : l'agent s'arrête, ou le téléphone a demandé ABORT. Ne le suivre que si
    /// la commande s'arrête vraiment : sinon la finir, et rendre son vrai résultat.
    /// </summary>
    Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel);
}
