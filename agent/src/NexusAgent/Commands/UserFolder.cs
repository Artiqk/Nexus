namespace Nexus.Agent.Commands;

/// <summary>
/// Le dossier de l'utilisateur Windows (C:\Users\nom), seul endroit que FILES et TRANSFER
/// peuvent lire. Tout chemin reçu est relatif à lui, et vérifié ici une seconde fois après le
/// serveur : rien ne doit en sortir, ni par « .. », ni par un raccourci ou une jonction.
/// </summary>
internal static class UserFolder
{
    public static string Root { get; } = Path.TrimEndingDirectorySeparator(
        Path.GetFullPath(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile)));

    /// <summary>Ce que le navigateur montre : ni fichiers cachés ou système, ni dossiers inaccessibles.</summary>
    public static EnumerationOptions Visible { get; } = new()
    {
        IgnoreInaccessible = true,
        AttributesToSkip = FileAttributes.Hidden | FileAttributes.System,
        RecurseSubdirectories = false,
    };

    private static readonly char[] Separators = ['\\', '/'];

    /// <summary>Le chemin complet d'un chemin relatif, ou une erreur s'il sort du dossier de l'utilisateur.</summary>
    public static string Resolve(string? relative)
    {
        var parts = (relative ?? "").Split(Separators, StringSplitOptions.RemoveEmptyEntries);
        foreach (var part in parts)
        {
            if (part is "." or ".." || part.Contains(':') || part.IndexOfAny(Path.GetInvalidFileNameChars()) >= 0)
                throw Outside();
        }

        var full = Path.GetFullPath(Path.Combine([Root, .. parts]));
        if (!full.Equals(Root, StringComparison.OrdinalIgnoreCase) &&
            !full.StartsWith(Root + Path.DirectorySeparatorChar, StringComparison.OrdinalIgnoreCase))
            throw Outside();

        // Chaque étape doit être un vrai dossier, pas un lien vers ailleurs.
        var current = Root;
        foreach (var part in parts)
        {
            current = Path.Combine(current, part);
            if (IsLink(current)) throw Outside();
        }
        return full;
    }

    /// <summary>Le chemin relatif affiché au téléphone, avec « \ », vide pour le dossier lui-même.</summary>
    public static string Relative(string full) =>
        full.Length <= Root.Length ? "" : full[(Root.Length + 1)..];

    /// <summary>
    /// Raccourci symbolique ou jonction. Les fichiers OneDrive à la demande sont aussi des
    /// « points d'analyse », mais pas des liens : eux restent lisibles.
    /// </summary>
    public static bool IsLink(FileSystemInfo entry) =>
        entry.Attributes.HasFlag(FileAttributes.ReparsePoint) && entry.LinkTarget is not null;

    private static bool IsLink(string path)
    {
        FileSystemInfo entry = Directory.Exists(path) ? new DirectoryInfo(path) : new FileInfo(path);
        return entry.Exists && IsLink(entry);
    }

    /// <summary>
    /// Refuse d'ajouter ou de renommer là où un fichier s'exécuterait tout seul : AppData (menu
    /// Démarrer, démarrage), les profils de PowerShell, et les noms en « . » (.bashrc). Avec
    /// launch_app, un téléphone pourrait sinon lancer ce qu'il vient de déposer.
    /// </summary>
    public static void CheckWritable(string path)
    {
        // Le vrai nom du dossier : « APPDAT~1 » désigne aussi AppData.
        var full = Path.Combine(LongPath(Path.GetDirectoryName(path)!), Path.GetFileName(path));
        if (File.Exists(path) || Directory.Exists(path)) full = LongPath(path);
        var inside = full.StartsWith(LongPath(Root), StringComparison.OrdinalIgnoreCase) ? full[LongPath(Root).Length..] : full;
        if (inside.Split(Path.DirectorySeparatorChar).Any(part => part.StartsWith('.')) || Protected().Any(folder =>
                full.Equals(folder, StringComparison.OrdinalIgnoreCase) || full.StartsWith(folder + Path.DirectorySeparatorChar, StringComparison.OrdinalIgnoreCase)))
            throw new CommandError("PROTECTED_FOLDER", "Files cannot be added or renamed here: Windows runs programs from this place by itself.");
    }

    private static IEnumerable<string> Protected()
    {
        string[] folders =
        [
            Path.Combine(Root, "AppData"),
            Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData),
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            Environment.GetFolderPath(Environment.SpecialFolder.StartMenu),
            .. new[] { Path.Combine(Root, "Documents"), Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments) }
                .Where(documents => documents.Length > 0)
                .SelectMany(documents => new[] { Path.Combine(documents, "PowerShell"), Path.Combine(documents, "WindowsPowerShell") }),
        ];
        return folders.Where(folder => folder.Length > 0).Select(LongPath);
    }

    /// <summary>Le chemin avec ses noms longs, ou tel quel s'il n'existe pas.</summary>
    private static string LongPath(string path)
    {
        var buffer = new char[32768];
        var length = Native.GetLongPathName(path, buffer, buffer.Length);
        return length > 0 && length < buffer.Length ? new string(buffer, 0, length) : path;
    }

    public static CommandError NotFound(string relative) =>
        new("FILE_NOT_FOUND", $"{(relative.Length == 0 ? "This folder" : relative)} does not exist.");

    private static CommandError Outside() =>
        new("OUTSIDE_USER_FOLDER", "Only files inside your user folder can be opened.");
}

/// <summary>Ce que le téléphone sait ouvrir, d'après l'extension, et le type MIME à annoncer.</summary>
internal static class FileKinds
{
    public const string Folder = "folder";
    public const string Text = "text";
    public const string Image = "image";
    public const string Other = "other";

    private const string Binary = "application/octet-stream";

    private static readonly Dictionary<string, string> Images = new(StringComparer.OrdinalIgnoreCase)
    {
        [".png"] = "image/png", [".jpg"] = "image/jpeg", [".jpeg"] = "image/jpeg",
        [".gif"] = "image/gif", [".bmp"] = "image/bmp", [".webp"] = "image/webp",
    };

    private static readonly HashSet<string> Texts = new(StringComparer.OrdinalIgnoreCase)
    {
        ".txt", ".md", ".log", ".csv", ".json", ".xml", ".ini", ".cfg", ".conf", ".yml", ".yaml", ".toml",
        ".js", ".ts", ".java", ".py", ".cs", ".c", ".cpp", ".h", ".html", ".css", ".bat", ".cmd", ".ps1", ".sh", ".sql",
    };

    private static readonly Dictionary<string, string> Others = new(StringComparer.OrdinalIgnoreCase)
    {
        [".pdf"] = "application/pdf", [".zip"] = "application/zip", [".mp3"] = "audio/mpeg",
        [".mp4"] = "video/mp4", [".docx"] = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        [".xlsx"] = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    };

    public static string Of(FileSystemInfo entry) =>
        entry is DirectoryInfo ? Folder : Images.ContainsKey(entry.Extension) ? Image : Texts.Contains(entry.Extension) ? Text : Other;

    public static string Mime(string extension) =>
        Images.TryGetValue(extension, out var image) ? image
        : Texts.Contains(extension) ? "text/plain"
        : Others.GetValueOrDefault(extension, Binary);
}
