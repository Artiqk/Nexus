using System.Drawing;
using System.Drawing.Imaging;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// Capture les écrans en JPEG : tous, ou seulement ceux de « screens » (« 1,2 »), mis côte à
/// côte en une seule image. Elle reste en mémoire : rien n'est écrit sur le disque.
/// </summary>
internal sealed class ScreenshotCommand : ICommand
{
    private const long Quality = 70; // Bon compromis lisibilité / taille, loin de la limite du serveur.

    public string Id => CommandIds.Screenshot;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var chosen = Screens.Parse(Parameters.Read(parameters, "screens").OptionalText("screens", 17));

        // Les écrans choisis, de gauche à droite. Sans choix : tous.
        var all = Screens.List();
        List<Screens.Screen> parts;
        if (chosen is null || all.Count == 0)
        {
            parts = all;
        }
        else
        {
            var missing = chosen.FirstOrDefault(number => number > all.Count);
            if (missing > 0) throw new CommandError("NO_SUCH_SCREEN", $"This PC has {all.Count} screen{(all.Count > 1 ? "s" : "")}, not {missing}.");
            parts = all.Where(screen => chosen.Contains(screen.Number)).ToList();
        }

        using var image = parts.Count == 0 ? CaptureVirtualDesktop() : Stitch(parts);
        var width = image.Width;
        var height = image.Height;
        var screens = string.Join(',', parts.Select(screen => screen.Number));

        using var stream = new MemoryStream();
        var jpeg = ImageCodecInfo.GetImageEncoders().First(codec => codec.FormatID == ImageFormat.Jpeg.Guid);
        using var settings = new EncoderParameters(1);
        settings.Param[0] = new EncoderParameter(Encoder.Quality, Quality);
        image.Save(stream, jpeg, settings);

        return Task.FromResult<object>(new { mime = "image/jpeg", data = Convert.ToBase64String(stream.ToArray()), screens, width, height });
    }

    /// <summary>Les écrans choisis côte à côte, alignés en haut, dans une seule image.</summary>
    private static Bitmap Stitch(List<Screens.Screen> parts)
    {
        var image = new Bitmap(parts.Sum(screen => screen.Width), parts.Max(screen => screen.Height));
        try
        {
            using var graphics = Graphics.FromImage(image);
            graphics.Clear(Color.Black);
            var x = 0;
            foreach (var screen in parts)
            {
                graphics.CopyFromScreen(screen.Left, screen.Top, x, 0, new Size(screen.Width, screen.Height));
                x += screen.Width;
            }
            return image;
        }
        catch (System.ComponentModel.Win32Exception)
        {
            image.Dispose();
            throw Unavailable();
        }
    }

    /// <summary>Repli si Windows ne liste aucun écran : tout le bureau virtuel, comme avant.</summary>
    private static Bitmap CaptureVirtualDesktop()
    {
        // Le « bureau virtuel » englobe tous les écrans ; il peut commencer en négatif
        // quand un écran est placé à gauche ou au-dessus du principal.
        var left = Native.GetSystemMetrics(Native.SmXVirtualScreen);
        var top = Native.GetSystemMetrics(Native.SmYVirtualScreen);
        var width = Native.GetSystemMetrics(Native.SmCxVirtualScreen);
        var height = Native.GetSystemMetrics(Native.SmCyVirtualScreen);
        var image = new Bitmap(width, height);
        try
        {
            using var graphics = Graphics.FromImage(image);
            graphics.CopyFromScreen(left, top, 0, 0, new Size(width, height));
            return image;
        }
        catch (System.ComponentModel.Win32Exception)
        {
            image.Dispose();
            throw Unavailable();
        }
    }

    // Session verrouillée, ou écran de sécurité (UAC) affiché.
    private static CommandError Unavailable() =>
        new("SCREEN_UNAVAILABLE", "The desktop cannot be captured right now (locked session?).");
}
