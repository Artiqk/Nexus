using System.Text;
using System.Text.RegularExpressions;

namespace Nexus.Agent.Commands;

/// <summary>
/// La fin de ce qu'un programme écrit. Une commande peut tourner 10 minutes sans s'arrêter d'écrire :
/// le début s'oublie au fur et à mesure, comme dans une vraie console.
/// </summary>
internal sealed class OutputTail(int max)
{
    private const string Cut = "[earlier output cut]\n";
    private readonly Lock _lock = new();
    private readonly StringBuilder _text = new();
    private bool _cut;

    public void Append(ReadOnlySpan<char> text)
    {
        lock (_lock)
        {
            _text.Append(text);
            if (_text.Length <= 2 * max) return; // Par gros morceaux : retirer du début coûte cher.
            _text.Remove(0, _text.Length - max);
            _cut = true;
        }
    }

    /// <summary>Les derniers caractères, à partir d'un début de ligne.</summary>
    public string Read(int most)
    {
        string text;
        lock (_lock)
        {
            most = Math.Min(most, max);
            if (!_cut && _text.Length <= most) return _text.ToString();
            var from = Math.Max(0, _text.Length - most);
            text = _text.ToString(from, _text.Length - from);
        }
        var line = text.IndexOf('\n') + 1;
        return Cut + (line < text.Length ? text[line..] : text); // Une seule ligne, énorme : gardée telle quelle.
    }
}

/// <summary>Ce que l'agent ajoute à la ligne tapée, et retire de la sortie.</summary>
internal static partial class ShellText
{
    /// <summary>Ligne ajoutée par l'agent en fin de sortie : le dossier après la commande.</summary>
    public const string CwdMarker = "::NEXUS-CWD::";

    /// <summary>
    /// !CD! et !ERRORLEVEL! se lisent après la commande (expansion retardée, « /v:on »), pas à la lecture de la ligne.
    /// Après « for » ou « if », la suite de la ligne ferait partie de la boucle : des parenthèses la gardent dehors.
    /// Pas toujours : une « ) » tapée seule (« echo :) ») les fermerait.
    /// </summary>
    public static string Cmd(string command) =>
        $"{(Block().IsMatch(command) ? $"({command})" : command)} & set NEXUS_EXIT=!ERRORLEVEL! & echo.{CwdMarker}!CD! & exit !NEXUS_EXIT!";

    [GeneratedRegex(@"(^|[&|(])[\s@]*(for|if)\s", RegexOptions.IgnoreCase)]
    private static partial Regex Block();

    /// <summary>
    /// La commande est seule sur ses lignes : un commentaire à la fin n'avale pas la suite. Out-Default finit
    /// d'écrire avant la ligne du dossier, sinon un tableau encore en attente arriverait après elle.
    /// Le code de sortie : celui du dernier programme s'il a échoué, 1 pour une commande PowerShell.
    /// </summary>
    public static string PowerShell(string command) =>
        "$nexusOk = $true; . {\n"
        + command
        + "\n; $nexusOk = $? } | Out-Default\n"
        + $"[Console]::Out.WriteLine('{CwdMarker}' + (Get-Location -PSProvider FileSystem).ProviderPath)\n"
        + "if ($nexusOk) { exit 0 }; if ($LASTEXITCODE) { exit $LASTEXITCODE }; exit 1";

    /// <summary>Sépare la sortie du dossier. Sans la ligne de l'agent (la commande a fini par « exit ») : null.</summary>
    public static (string Output, string? Cwd) Split(string output)
    {
        var at = output.LastIndexOf(CwdMarker, StringComparison.Ordinal);
        if (at < 0) return (output, null);
        // Un programme laissé en arrière-plan peut encore écrire après : le dossier tient sur une ligne.
        return (output[..at], output[(at + CwdMarker.Length)..].Split('\n', 2)[0].Trim());
    }

    /// <summary>La sortie d'une commande encore en cours : la ligne de l'agent n'y paraît pas, même à moitié arrivée.</summary>
    public static string Visible(string output)
    {
        var (text, cwd) = Split(output);
        if (cwd is not null) return text;
        for (var length = Math.Min(CwdMarker.Length - 1, text.Length); length >= 2; length--)
        {
            if (text.EndsWith(CwdMarker[..length], StringComparison.Ordinal)) return text[..^length];
        }
        return text;
    }
}
