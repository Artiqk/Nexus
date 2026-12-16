using System.Runtime.InteropServices;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// clipboard_set et clipboard_get : le texte du presse-papiers de Windows, dans les deux sens.
/// Le texte n'est jamais écrit dans le journal, seulement sa longueur.
/// </summary>
internal sealed class ClipboardCommand(string id, string[] allowed, Func<Parameters, object> run) : ICommand
{
    public string Id => id;

    public static ClipboardCommand Set() => new(CommandIds.ClipboardSet, ["text"], read =>
    {
        var text = read.OptionalText("text", Limits.ClipboardMaxChars) ?? throw CommandError.InvalidParameter("text is required.");
        // Le téléphone sépare les lignes par « \n » ; les anciens programmes Windows attendent « \r\n ».
        var windowsText = text.ReplaceLineEndings("\r\n");
        Clipboard.Use(() => Clipboard.Write(windowsText));
        Log.Info($"clipboard_set: {text.Length} characters");
        return new { length = text.Length };
    });

    public static ClipboardCommand Get() => new(CommandIds.ClipboardGet, [], _ =>
    {
        var text = Clipboard.Use(Clipboard.Read) ?? throw new CommandError("CLIPBOARD_EMPTY", "The PC clipboard holds no text.");
        var truncated = text.Length > Limits.ClipboardMaxChars;
        var kept = (truncated ? text[..Limits.ClipboardMaxChars] : text).ReplaceLineEndings("\n");
        return new { text = kept, length = text.Length, truncated };
    });

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel) =>
        Task.FromResult(run(Parameters.Read(parameters, allowed)));
}

/// <summary>
/// Accès brut au presse-papiers. Windows exige une fenêtre propriétaire pour y écrire : on en crée
/// une invisible (« message seulement »), sur un fil à part, le temps d'une opération.
/// </summary>
internal static class Clipboard
{
    /// <summary>Un autre programme peut tenir le presse-papiers ouvert un court instant : on réessaie.</summary>
    private const int OpenAttempts = 10;
    private static readonly TimeSpan OpenRetryDelay = TimeSpan.FromMilliseconds(50);
    /// <summary>Classe de fenêtre fournie par Windows : rien à enregistrer.</summary>
    private const string WindowClass = "STATIC";

    /// <summary>Ouvre le presse-papiers, exécute l'opération, le referme. Tout se passe sur un même fil.</summary>
    public static T Use<T>(Func<T> operation)
    {
        T result = default!;
        Exception? failure = null;
        var thread = new Thread(() =>
        {
            var window = Native.CreateWindowEx(0, WindowClass, null, 0, 0, 0, 0, 0, Native.HwndMessage, 0, 0, 0);
            try
            {
                if (window == 0) throw Failed("no window");
                Open(window);
                try { result = operation(); }
                finally { Native.CloseClipboard(); }
            }
            catch (Exception error) { failure = error; }
            finally { if (window != 0) Native.DestroyWindow(window); }
        }) { IsBackground = true, Name = "clipboard" };
        thread.Start();
        thread.Join();
        if (failure is not null) throw failure as CommandError ?? Failed(failure.Message);
        return result;
    }

    public static void Use(Action operation) => Use(() => { operation(); return true; });

    /// <summary>Remplace le contenu du presse-papiers (déjà ouvert) par ce texte.</summary>
    public static void Write(string text)
    {
        if (!Native.EmptyClipboard()) throw Failed("could not empty it");
        var memory = Native.GlobalAlloc(Native.GmemMoveable, (nuint)((text.Length + 1) * sizeof(char)));
        if (memory == 0) throw Failed("out of memory");
        var pointer = Native.GlobalLock(memory);
        if (pointer == 0)
        {
            Native.GlobalFree(memory);
            throw Failed("out of memory");
        }
        try
        {
            Marshal.Copy(text.ToCharArray(), 0, pointer, text.Length);
            Marshal.WriteInt16(pointer, text.Length * sizeof(char), 0); // le caractère nul final
        }
        finally
        {
            Native.GlobalUnlock(memory);
        }
        // Une fois accepté, le bloc appartient à Windows : on ne le libère que s'il est refusé.
        if (Native.SetClipboardData(Native.CfUnicodeText, memory) == 0)
        {
            Native.GlobalFree(memory);
            throw Failed("Windows refused the text");
        }
    }

    /// <summary>Le texte du presse-papiers (déjà ouvert), ou null s'il n'en contient pas.</summary>
    public static string? Read()
    {
        if (!Native.IsClipboardFormatAvailable(Native.CfUnicodeText)) return null;
        var memory = Native.GetClipboardData(Native.CfUnicodeText);
        if (memory == 0) return null;
        var pointer = Native.GlobalLock(memory);
        if (pointer == 0) return null;
        try
        {
            // Le texte finit par un caractère nul, mais on ne lit jamais au-delà du bloc.
            var maxChars = (int)Math.Min((long)Native.GlobalSize(memory) / sizeof(char), int.MaxValue);
            var text = Marshal.PtrToStringUni(pointer, maxChars);
            var end = text.IndexOf('\0');
            return end >= 0 ? text[..end] : text;
        }
        finally
        {
            Native.GlobalUnlock(memory);
        }
    }

    private static void Open(nint window)
    {
        for (var attempt = 1; ; attempt++)
        {
            if (Native.OpenClipboard(window)) return;
            if (attempt == OpenAttempts) throw new CommandError("CLIPBOARD_BUSY", "Another program is using the PC clipboard.");
            Thread.Sleep(OpenRetryDelay);
        }
    }

    private static CommandError Failed(string reason) => new("CLIPBOARD_FAILED", $"The PC clipboard could not be used: {reason}.");
}
