using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// file_search : les noms qui contiennent « query » dans un dossier et ses sous-dossiers,
/// sans sortir du dossier de l'utilisateur, ni passer par un lien. Bornée en nombre et en temps.
/// </summary>
internal sealed class FileSearchCommand : ICommand
{
    private const int MaxResults = 50;
    private static readonly TimeSpan MaxTime = TimeSpan.FromSeconds(8);

    public string Id => CommandIds.FileSearch;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var read = Parameters.Read(parameters, "path", "query");
        var relative = read.OptionalText("path", Limits.PathMaxChars);
        var query = read.OptionalText("query", 100) ?? throw CommandError.InvalidParameter("query is required.");
        var root = UserFolder.Resolve(relative);
        if (!Directory.Exists(root)) throw UserFolder.NotFound(relative ?? "");

        var clock = Stopwatch.StartNew();
        var results = new List<object>();
        var truncated = false;
        // Parcours en largeur : les résultats proches du dossier courant d'abord.
        var queue = new Queue<DirectoryInfo>();
        queue.Enqueue(new DirectoryInfo(root));
        while (queue.Count > 0 && !truncated)
        {
            cancel.ThrowIfCancellationRequested();
            var folder = queue.Dequeue();
            IEnumerable<FileSystemInfo> entries;
            try
            {
                entries = folder.EnumerateFileSystemInfos("*", UserFolder.Visible).ToList();
            }
            catch (Exception error) when (error is UnauthorizedAccessException or IOException)
            {
                continue;
            }
            foreach (var entry in entries.OrderBy(e => e.Name, StringComparer.CurrentCultureIgnoreCase))
            {
                if (UserFolder.IsLink(entry)) continue;
                if (entry is DirectoryInfo sub) queue.Enqueue(sub);
                if (!entry.Name.Contains(query, StringComparison.CurrentCultureIgnoreCase)) continue;
                if (results.Count == MaxResults)
                {
                    truncated = true;
                    break;
                }
                results.Add(new
                {
                    path = UserFolder.Relative(entry.FullName),
                    name = entry.Name,
                    kind = entry is DirectoryInfo ? FileKinds.Folder : FileKinds.Of(entry),
                    size = entry is FileInfo file ? (long?)file.Length : null,
                });
            }
            if (clock.Elapsed > MaxTime) truncated = true;
        }
        return Task.FromResult<object>(new { path = UserFolder.Relative(root), query, results, truncated, elapsed_ms = clock.ElapsedMilliseconds });
    }
}

/// <summary>file_rename : renomme un fichier ou un dossier, sans le déplacer ni écraser.</summary>
internal sealed class FileRenameCommand : ICommand
{
    public string Id => CommandIds.FileRename;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var read = Parameters.Read(parameters, "path", "name");
        var relative = read.OptionalText("path", Limits.PathMaxChars) ?? throw CommandError.InvalidParameter("path is required.");
        var raw = read.OptionalText("name", Limits.FileNameMaxChars) ?? throw CommandError.InvalidParameter("name is required.");
        if (raw.IndexOfAny(['\\', '/']) >= 0) throw CommandError.InvalidParameter("name must not contain a folder.");
        var name = DropFileCommand.CleanName(raw);
        var full = FileManage.Existing(relative);
        var target = Path.Combine(Path.GetDirectoryName(full)!, name);
        if (target.Equals(full, StringComparison.Ordinal)) return Task.FromResult<object>(new { path = UserFolder.Relative(full), name });
        UserFolder.CheckWritable(full);
        UserFolder.CheckWritable(target);
        // Un simple changement de casse est permis ; sinon, jamais d'écrasement.
        if ((File.Exists(target) || Directory.Exists(target)) && !target.Equals(full, StringComparison.OrdinalIgnoreCase))
            throw new CommandError("ALREADY_EXISTS", $"{name} already exists here.");
        try
        {
            if (Directory.Exists(full)) Directory.Move(full, target);
            else File.Move(full, target);
        }
        catch (Exception error) when (error is IOException or UnauthorizedAccessException)
        {
            throw new CommandError("RENAME_FAILED", $"Windows refused: {error.Message}");
        }
        Log.Info($"file_rename: {relative} -> {name}");
        return Task.FromResult<object>(new { path = UserFolder.Relative(target), name });
    }
}

/// <summary>file_delete : envoie un fichier ou un dossier à la Corbeille (récupérable), jamais d'effacement définitif.</summary>
internal sealed class FileDeleteCommand : ICommand
{
    public string Id => CommandIds.FileDelete;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var relative = Parameters.Read(parameters, "path").OptionalText("path", Limits.PathMaxChars)
            ?? throw CommandError.InvalidParameter("path is required.");
        var full = FileManage.Existing(relative);
        var operation = new ShFileOperation
        {
            Function = 3, // FO_DELETE
            From = full + "\0\0",
            // FOF_ALLOWUNDO (Corbeille) | FOF_NOCONFIRMATION | FOF_SILENT | FOF_NOERRORUI | FOF_NOCONFIRMMKDIR
            Flags = 0x0040 | 0x0010 | 0x0004 | 0x0400 | 0x0200,
        };
        var result = SHFileOperation(ref operation);
        if (result != 0 || operation.Aborted || File.Exists(full) || Directory.Exists(full))
            throw new CommandError("DELETE_FAILED", $"Windows could not move {Path.GetFileName(full)} to the Recycle Bin (code {result}).");
        Log.Info($"file_delete: {relative} sent to the Recycle Bin");
        return Task.FromResult<object>(new { path = UserFolder.Relative(full), recycled = true });
    }

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    private struct ShFileOperation
    {
        public nint Window;
        public uint Function;
        public string From;
        public string? To;
        public ushort Flags;
        [MarshalAs(UnmanagedType.Bool)] public bool Aborted;
        public nint NameMappings;
        public string? ProgressTitle;
    }

    [DllImport("shell32.dll", CharSet = CharSet.Unicode)]
    private static extern int SHFileOperation(ref ShFileOperation operation);
}

internal static class FileManage
{
    /// <summary>Un fichier ou un dossier existant du dossier de l'utilisateur, jamais ce dossier lui-même.</summary>
    public static string Existing(string relative)
    {
        var full = UserFolder.Resolve(relative);
        if (full.Length <= UserFolder.Root.Length) throw new CommandError("OUTSIDE_USER_FOLDER", "Your user folder itself cannot be changed.");
        if (!File.Exists(full) && !Directory.Exists(full)) throw UserFolder.NotFound(relative);
        FileSystemInfo entry = Directory.Exists(full) ? new DirectoryInfo(full) : new FileInfo(full);
        if (entry.Attributes.HasFlag(FileAttributes.Hidden) || entry.Attributes.HasFlag(FileAttributes.System))
            throw UserFolder.NotFound(relative);
        return full;
    }
}
