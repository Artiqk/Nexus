namespace Nexus.Agent;

/// <summary>
/// Les tailles partagées par les commandes et la connexion. Ce sont les mêmes que celles
/// du serveur (src/shared/limits.js) : en changer une, c'est changer les deux.
/// </summary>
internal static class Limits
{
    public const int Kb = 1024;
    public const int Mb = 1024 * Kb;

    /// <summary>Un fichier reçu du téléphone (drop_file).</summary>
    public const int FileMaxBytes = 25 * Mb;
    /// <summary>Un fichier envoyé au téléphone (file_get), lu et envoyé par morceaux.</summary>
    public const long StreamMaxBytes = 1024L * Mb;
    /// <summary>Le même vers un serveur d'avant 1.2.0 : en base64, tout en mémoire.</summary>
    public const int DownloadMaxBytes = 100 * Mb;
    /// <summary>Une image ouverte sur le téléphone (FILES).</summary>
    public const int ImagePreviewMaxBytes = 10 * Mb;
    /// <summary>Le début d'un fichier texte ouvert sur le téléphone (FILES).</summary>
    public const int TextPreviewMaxBytes = Mb;

    /// <summary>Un message reçu du serveur : un fichier de 25 Mo en base64 (drop_file) tient dedans.</summary>
    public const int MessageMaxBytes = 40 * Mb;

    public const int ClipboardMaxChars = 100_000;
    public const int PathMaxChars = 1024;
    public const int ProcessNameMaxChars = 260;
    public const int FileNameMaxChars = 200;
}
