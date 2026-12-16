using System.Drawing;
using System.Drawing.Imaging;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// Capture tout le bureau, tous écrans compris, en JPEG. Elle reste en mémoire :
/// rien n'est écrit sur le disque.
/// </summary>
internal sealed class ScreenshotCommand : ICommand
{
    private const long Quality = 70; // Bon compromis lisibilité / taille, loin de la limite de 8 Mo.

    public string Id => "screenshot";

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);

        // Le « bureau virtuel » englobe tous les écrans ; il peut commencer en négatif
        // quand un écran est placé à gauche ou au-dessus du principal.
        var left = Native.GetSystemMetrics(Native.SmXVirtualScreen);
        var top = Native.GetSystemMetrics(Native.SmYVirtualScreen);
        var width = Native.GetSystemMetrics(Native.SmCxVirtualScreen);
        var height = Native.GetSystemMetrics(Native.SmCyVirtualScreen);

        using var image = new Bitmap(width, height);
        try
        {
            using var graphics = Graphics.FromImage(image);
            graphics.CopyFromScreen(left, top, 0, 0, new Size(width, height));
        }
        catch (System.ComponentModel.Win32Exception)
        {
            // Session verrouillée, ou écran de sécurité (UAC) affiché.
            throw new CommandError("SCREEN_UNAVAILABLE", "The desktop cannot be captured right now (locked session?).");
        }

        using var stream = new MemoryStream();
        var jpeg = ImageCodecInfo.GetImageEncoders().First(codec => codec.FormatID == ImageFormat.Jpeg.Guid);
        using var settings = new EncoderParameters(1);
        settings.Param[0] = new EncoderParameter(Encoder.Quality, Quality);
        image.Save(stream, jpeg, settings);

        return Task.FromResult<object>(new { mime = "image/jpeg", data = Convert.ToBase64String(stream.ToArray()), width, height });
    }
}
