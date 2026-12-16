using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// file_list : le contenu d'un dossier du dossier de l'utilisateur, dossiers d'abord.
/// Ni éléments cachés ou système, ni liens vers ailleurs.
/// </summary>
internal sealed class FileListCommand : ICommand
{
    /// <summary>Au-delà, la liste est coupée (truncated) : le téléphone n'a pas à en afficher plus.</summary>
    private const int MaxEntries = 500;
    /// <summary>Le nombre d'éléments d'un sous-dossier s'arrête là (« 1000+ »).</summary>
    private const int MaxItemsCounted = 1000;

    public string Id => CommandIds.FileList;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var relative = Parameters.Read(parameters, "path").OptionalText("path", Limits.PathMaxChars);
        var full = UserFolder.Resolve(relative);
        var folder = new DirectoryInfo(full);
        if (!folder.Exists)
        {
            if (File.Exists(full)) throw new CommandError("NOT_A_FOLDER", $"{folder.Name} is a file.");
            throw UserFolder.NotFound(relative ?? "");
        }

        List<FileSystemInfo> all;
        try
        {
            all = folder.EnumerateFileSystemInfos("*", UserFolder.Visible).Where(entry => !UserFolder.IsLink(entry)).ToList();
        }
        catch (UnauthorizedAccessException)
        {
            throw new CommandError("ACCESS_DENIED", $"Windows does not allow reading {folder.Name}.");
        }

        var entries = all
            .OrderBy(entry => entry is DirectoryInfo ? 0 : 1)
            .ThenBy(entry => entry.Name, StringComparer.CurrentCultureIgnoreCase)
            .Take(MaxEntries)
            .Select(Describe)
            .ToList();
        return Task.FromResult<object>(new { path = UserFolder.Relative(full), entries, truncated = all.Count > MaxEntries });
    }

    private static object Describe(FileSystemInfo entry)
    {
        var modified = new DateTimeOffset(entry.LastWriteTimeUtc).ToUnixTimeMilliseconds();
        var created = new DateTimeOffset(entry.CreationTimeUtc).ToUnixTimeMilliseconds();
        return entry is FileInfo file
            ? new { name = entry.Name, kind = FileKinds.Of(entry), size = (long?)file.Length, items = (int?)null, modified, created }
            : new { name = entry.Name, kind = FileKinds.Folder, size = (long?)null, items = CountItems((DirectoryInfo)entry), modified, created };
    }

    /// <summary>Le nombre d'éléments visibles, plafonné ; null si le dossier est illisible.</summary>
    private static int? CountItems(DirectoryInfo folder)
    {
        try
        {
            return folder.EnumerateFileSystemInfos("*", UserFolder.Visible).Take(MaxItemsCounted).Count();
        }
        catch (Exception error) when (error is UnauthorizedAccessException or IOException)
        {
            return null;
        }
    }
}
