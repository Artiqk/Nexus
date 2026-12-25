using System.Globalization;
using System.Text;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// file_get (TRANSFER vers le téléphone) et file_preview (FILES) : lisent un fichier du dossier
/// de l'utilisateur. Un petit contenu part en base64 dans « data » ; un gros fichier, par FileUploads.
/// </summary>
internal static class FileReader
{
    /// <summary>Le fichier désigné, s'il existe et reste dans le dossier de l'utilisateur.</summary>
    public static FileInfo Find(Parameters read)
    {
        var relative = read.OptionalText("path", Limits.PathMaxChars) ?? throw CommandError.InvalidParameter("path is required.");
        var full = UserFolder.Resolve(relative);
        if (Directory.Exists(full)) throw new CommandError("NOT_A_FILE", $"{Path.GetFileName(full)} is a folder.");
        var file = new FileInfo(full);
        if (!file.Exists) throw UserFolder.NotFound(relative);
        return file;
    }

    public static CommandError TooBig(FileInfo file, int maxBytes) =>
        new("FILE_TOO_BIG", $"{file.Name} is larger than {maxBytes / Limits.Mb} MB.");

    /// <summary>Ouvre le fichier, même s'il est ouvert par un autre programme.</summary>
    public static FileStream Open(FileInfo file)
    {
        try
        {
            return new FileStream(file.FullName, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete, 1, FileOptions.Asynchronous | FileOptions.SequentialScan);
        }
        catch (UnauthorizedAccessException)
        {
            throw new CommandError("ACCESS_DENIED", $"Windows does not allow reading {file.Name}.");
        }
        catch (IOException error)
        {
            throw Unreadable(file, error);
        }
    }

    /// <summary>Les premiers octets du fichier.</summary>
    public static async Task<byte[]> ReadAsync(FileInfo file, int maxBytes, CancellationToken cancel)
    {
        await using var stream = Open(file);
        try
        {
            var buffer = new byte[(int)Math.Min(stream.Length, maxBytes)];
            await stream.ReadExactlyAsync(buffer, cancel);
            return buffer;
        }
        catch (IOException error)
        {
            throw Unreadable(file, error);
        }
    }

    private static CommandError Unreadable(FileInfo file, IOException error) =>
        new("FILE_UNREADABLE", $"{file.Name} could not be read: {error.Message}");

    public static long UnixMs(DateTime utc) => new DateTimeOffset(utc).ToUnixTimeMilliseconds();
}

/// <summary>file_get vers un serveur d'avant 1.2.0 : le fichier entier en base64, 100 Mo au plus. Sinon, voir <see cref="FileUploads"/>.</summary>
internal sealed class FileGetCommand : ICommand
{
    public string Id => CommandIds.FileGet;

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var file = FileReader.Find(Parameters.Read(parameters, "path"));
        if (file.Length > Limits.DownloadMaxBytes) throw FileReader.TooBig(file, Limits.DownloadMaxBytes);
        var bytes = await FileReader.ReadAsync(file, Limits.DownloadMaxBytes, cancel);
        Log.Info($"file_get: {bytes.Length} bytes from {UserFolder.Relative(file.FullName)}");
        return new
        {
            name = file.Name,
            size = bytes.Length,
            mime = FileKinds.Mime(file.Extension),
            modified = FileReader.UnixMs(file.LastWriteTimeUtc),
            data = Convert.ToBase64String(bytes),
        };
    }
}

/// <summary>
/// file_preview : de quoi lire un fichier sur le téléphone sans l'enregistrer. Le début d'un
/// texte (1 Mo), ou une image entière (10 Mo au plus). Les autres types sont refusés.
/// </summary>
internal sealed class FilePreviewCommand : ICommand
{
    static FilePreviewCommand() => Encoding.RegisterProvider(CodePagesEncodingProvider.Instance);

    public string Id => CommandIds.FilePreview;

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var file = FileReader.Find(Parameters.Read(parameters, "path"));
        var kind = FileKinds.Of(file);
        var mime = FileKinds.Mime(file.Extension);
        if (kind == FileKinds.Other)
        {
            // Le nom ne dit rien (.env, sans extension…) : on regarde le contenu
            var head = await FileReader.ReadAsync(file, ContentSniffer.HeadBytes, cancel);
            var image = ContentSniffer.ImageMime(head);
            if (image is not null) (kind, mime) = (FileKinds.Image, image);
            else if (ContentSniffer.LooksLikeText(head)) kind = FileKinds.Text;
        }
        if (kind == FileKinds.Image)
        {
            if (file.Length > Limits.ImagePreviewMaxBytes) throw FileReader.TooBig(file, Limits.ImagePreviewMaxBytes);
            var image = await FileReader.ReadAsync(file, Limits.ImagePreviewMaxBytes, cancel);
            return new { kind, name = file.Name, size = file.Length, mime, data = Convert.ToBase64String(image) };
        }
        if (kind != FileKinds.Text) throw new CommandError("NOT_PREVIEWABLE", $"{file.Name} is neither text nor an image.");

        var bytes = await FileReader.ReadAsync(file, Limits.TextPreviewMaxBytes, cancel);
        return new { kind, name = file.Name, size = file.Length, text = Decode(bytes), truncated = file.Length > bytes.Length };
    }

    /// <summary>UTF-8 ou UTF-16 selon le BOM ; sans BOM, UTF-8 s'il est valide, sinon la page de code de Windows.</summary>
    internal static string Decode(byte[] bytes)
    {
        var withBom = DetectBom(bytes);
        if (withBom is not null) return withBom;
        var length = CompleteUtf8Length(bytes);
        try
        {
            return new UTF8Encoding(false, throwOnInvalidBytes: true).GetString(bytes, 0, length);
        }
        catch (DecoderFallbackException)
        {
            return Encoding.GetEncoding(CultureInfo.CurrentCulture.TextInfo.ANSICodePage).GetString(bytes);
        }
    }

    private static string? DetectBom(byte[] bytes)
    {
        ReadOnlySpan<byte> utf8 = [0xEF, 0xBB, 0xBF];
        ReadOnlySpan<byte> utf16Le = [0xFF, 0xFE];
        ReadOnlySpan<byte> utf16Be = [0xFE, 0xFF];
        if (bytes.AsSpan().StartsWith(utf8)) return Encoding.UTF8.GetString(bytes, utf8.Length, bytes.Length - utf8.Length);
        if (bytes.AsSpan().StartsWith(utf16Le)) return Encoding.Unicode.GetString(bytes, utf16Le.Length, (bytes.Length - utf16Le.Length) & ~1);
        if (bytes.AsSpan().StartsWith(utf16Be)) return Encoding.BigEndianUnicode.GetString(bytes, utf16Be.Length, (bytes.Length - utf16Be.Length) & ~1);
        return null;
    }

    /// <summary>
    /// Coupé à 1 Mo, un texte peut finir au milieu d'un caractère UTF-8 : on retire cette fin
    /// incomplète pour ne pas le prendre pour un texte invalide.
    /// </summary>
    private static int CompleteUtf8Length(byte[] bytes)
    {
        const byte ContinuationMask = 0b1100_0000;
        const byte Continuation = 0b1000_0000;
        const int MaxSequence = 4;
        var start = bytes.Length;
        // On remonte au premier octet du dernier caractère.
        while (start > 0 && bytes.Length - start < MaxSequence && (bytes[start - 1] & ContinuationMask) == Continuation) start--;
        if (start == 0) return bytes.Length;
        var lead = bytes[start - 1];
        var needed = lead >= 0b1111_0000 ? 4 : lead >= 0b1110_0000 ? 3 : lead >= 0b1100_0000 ? 2 : 1;
        return bytes.Length - (start - 1) < needed ? start - 1 : bytes.Length;
    }
}

/// <summary>Reconnaît une image ou un texte à ses premiers octets, quel que soit le nom du fichier.</summary>
internal static class ContentSniffer
{
    /// <summary>Assez pour juger : les signatures d'images et un bon échantillon de texte.</summary>
    public const int HeadBytes = 8 * 1024;

    /// <summary>Au-delà de cette part d'octets de contrôle, ce n'est pas du texte.</summary>
    private const double MaxControlShare = 0.02;
    private const byte Tab = 0x09, LineFeed = 0x0A, CarriageReturn = 0x0D, FormFeed = 0x0C, Escape = 0x1B, Space = 0x20, Delete = 0x7F;

    public static string? ImageMime(byte[] head)
    {
        var bytes = head.AsSpan();
        if (bytes.StartsWith((ReadOnlySpan<byte>)[0x89, 0x50, 0x4E, 0x47])) return "image/png";
        if (bytes.StartsWith((ReadOnlySpan<byte>)[0xFF, 0xD8, 0xFF])) return "image/jpeg";
        if (bytes.StartsWith("GIF8"u8)) return "image/gif";
        if (bytes.StartsWith("BM"u8)) return "image/bmp";
        if (bytes.Length >= 12 && bytes.StartsWith("RIFF"u8) && bytes.Slice(8, 4).SequenceEqual("WEBP"u8)) return "image/webp";
        return null;
    }

    /// <summary>Texte : un BOM, ou aucun octet nul et presque pas de caractères de contrôle.</summary>
    public static bool LooksLikeText(byte[] head)
    {
        if (head.Length == 0) return true;
        if (head.AsSpan().StartsWith((ReadOnlySpan<byte>)[0xEF, 0xBB, 0xBF]) || head.AsSpan().StartsWith((ReadOnlySpan<byte>)[0xFF, 0xFE])
            || head.AsSpan().StartsWith((ReadOnlySpan<byte>)[0xFE, 0xFF])) return true;
        var control = 0;
        foreach (var b in head)
        {
            if (b == 0) return false;
            var allowed = b is Tab or LineFeed or CarriageReturn or FormFeed or Escape;
            if ((b < Space && !allowed) || b == Delete) control++;
        }
        return control <= head.Length * MaxControlShare;
    }
}
