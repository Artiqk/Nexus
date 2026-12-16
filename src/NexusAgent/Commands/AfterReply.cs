namespace Nexus.Agent.Commands;

/// <summary>
/// Résultat d'une commande qui doit agir seulement après avoir répondu.
/// Pour shutdown, restart et sleep, le PC coupe la connexion : sans réponse envoyée
/// avant, la commande finirait en AGENT_DISCONNECTED (règle 3 du protocole).
/// </summary>
internal sealed record AfterReply(object Result, Action Then);
