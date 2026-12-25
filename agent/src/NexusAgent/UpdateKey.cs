namespace Nexus.Agent;

/// <summary>
/// La clé publique qui vérifie les mises à jour, donnée par « NexusAgent.exe keygen ».
/// Publique : elle a sa place dans le dépôt. La clé privée, elle, ne va ni ici ni sur le serveur.
/// Vide : cet agent n'annonce pas agent_update, et se met à jour à la main.
/// </summary>
internal static class UpdateKey
{
    public static string Public { get; } = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE4Dt2Q2TDUSHfQWbcSbELwmndmZPY+XqW1/1OtaTBYpll29fN+HoNLQw8aS45KLr+kpYY/iJdECDF7Ux4bHNY5A==";

    public static bool IsSet => Public.Length > 0;
}
