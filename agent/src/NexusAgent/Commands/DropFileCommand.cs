using System.Runtime.InteropServices;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// drop_file : enregistre un fichier envoyé par le téléphone dans Téléchargements\NEXUS, ou,
/// depuis FILES (« path »), dans un dossier du dossier de l'utilisateur. On garde seulement le nom du
/// fichier, nettoyé, et on n'écrase jamais un fichier existant (« nom (2).ext »).
/// </summary>
internal sealed class DropFileCommand : ICommand
{
    private const string Folder = "NEXUS";

    // Noms réservés par Windows, interdits même avec une extension.
    private static readonly HashSet<string> Reserved = new(StringComparer.OrdinalIgnoreCase)
    {
        "CON", "PRN", "AUX", "NUL",
        "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
        "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
    };

    public string Id => CommandIds.DropFile;

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var read = Parameters.Read(parameters, "name", "data", "path");
        var name = CleanName(read.OptionalText("name", Limits.FileNameMaxChars) ?? throw CommandError.InvalidParameter("name is required."));
        var bytes = read.RequiredBase64("data", Limits.FileMaxBytes);

        var relative = read.OptionalText("path", Limits.PathMaxChars);
        string folder;
        if (relative is null)
        {
            folder = Path.Combine(Downloads(), Folder);
            Directory.CreateDirectory(folder);
        }
        else
        {
            folder = UserFolder.Resolve(relative);
            if (!Directory.Exists(folder)) throw UserFolder.NotFound(relative);
        }
        var path = FreePath(folder, name);
        if (relative is not null) UserFolder.CheckWritable(path);
        // CreateNew : si un fichier apparaît entre-temps sous ce nom, on échoue plutôt que d'écraser.
        await using (var file = new FileStream(path, FileMode.CreateNew, FileAccess.Write, FileShare.None))
        {
            await file.WriteAsync(bytes, CancellationToken.None); // Interrompu, il laisserait un fichier coupé.
        }
        Log.Info($"drop_file: {bytes.Length} bytes saved as {path}");
        var shown = relative is null ? $"Downloads\\{Folder}" : UserFolder.Relative(folder);
        return new { name = Path.GetFileName(path), folder = shown, size = bytes.Length };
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
