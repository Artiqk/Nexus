using System.Runtime.InteropServices;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// drop_file : enregistre un fichier envoyé par le téléphone dans Téléchargements\NEXUS.
/// Le téléphone ne choisit que le nom, jamais le dossier : on garde seulement le nom du
/// fichier, nettoyé, et on n'écrase jamais un fichier existant (« nom (2).ext »).
/// </summary>
internal sealed class DropFileCommand : ICommand
{
    /// <summary>25 Mo, comme le catalogue du serveur.</summary>
    public const int MaxBytes = 25 * 1024 * 1024;
    private const string Folder = "NEXUS";

    // Noms réservés par Windows, interdits même avec une extension.
    private static readonly HashSet<string> Reserved = new(StringComparer.OrdinalIgnoreCase)
    {
        "CON", "PRN", "AUX", "NUL",
        "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
        "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
    };

    public string Id => "drop_file";

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var read = Parameters.Read(parameters, "name", "data");
        var name = CleanName(read.OptionalText("name", 200) ?? throw CommandError.InvalidParameter("name is required."));
        var bytes = read.RequiredBase64("data", MaxBytes);

        var folder = Path.Combine(Downloads(), Folder);
        Directory.CreateDirectory(folder);
        var path = FreePath(folder, name);
        // CreateNew : si un fichier apparaît entre-temps sous ce nom, on échoue plutôt que d'écraser.
        await using (var file = new FileStream(path, FileMode.CreateNew, FileAccess.Write, FileShare.None))
        {
            await file.WriteAsync(bytes, cancel);
        }
        Log.Info($"drop_file: {bytes.Length} bytes saved as {path}");
        return new { name = Path.GetFileName(path), folder = $"Downloads\\{Folder}", size = bytes.Length };
    }

    /// <summary>Le nom seul, sans dossier, sans caractère interdit, jamais vide ni réservé.</summary>
    internal static string CleanName(string raw)
    {
        // Les deux séparateurs : un nom venu d'un téléphone peut contenir « / ».
        var name = raw.Replace('\\', '/');
        name = name[(name.LastIndexOf('/') + 1)..];
        var invalid = Path.GetInvalidFileNameChars();
        var clean = new string(name.Select(c => invalid.Contains(c) || char.IsControl(c) ? '_' : c).ToArray()).Trim().TrimEnd('.', ' ');
        if (clean.Length == 0 || clean.All(c => c == '.')) clean = "file";
        if (Reserved.Contains(Path.GetFileNameWithoutExtension(clean))) clean = "_" + clean;
        return clean.Length > 150 ? clean[..120] + Path.GetExtension(clean)[..Math.Min(Path.GetExtension(clean).Length, 30)] : clean;
    }

    private static string FreePath(string folder, string name)
    {
        var path = Path.Combine(folder, name);
        var stem = Path.GetFileNameWithoutExtension(name);
        var extension = Path.GetExtension(name);
        for (var i = 2; File.Exists(path); i++) path = Path.Combine(folder, $"{stem} ({i}){extension}");
        return path;
    }

    /// <summary>Le vrai dossier Téléchargements de l'utilisateur (il peut avoir été déplacé).</summary>
    private static string Downloads()
    {
        var id = new Guid("374DE290-123F-4565-9164-39C4925E467B"); // FOLDERID_Downloads
        if (SHGetKnownFolderPath(ref id, 0, 0, out var pointer) == 0)
        {
            try
            {
                var path = Marshal.PtrToStringUni(pointer);
                if (!string.IsNullOrEmpty(path)) return path;
            }
            finally
            {
                Marshal.FreeCoTaskMem(pointer);
            }
        }
        return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Downloads");
    }

    [DllImport("shell32.dll")]
    private static extern int SHGetKnownFolderPath(ref Guid id, uint flags, nint token, out nint path);
}
