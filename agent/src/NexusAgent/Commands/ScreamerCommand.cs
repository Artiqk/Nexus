using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.Media;
using System.Reflection;
using System.Text.Json;
using System.Windows.Forms;

namespace Nexus.Agent.Commands;

/// <summary>
/// screamer : un visage (« face » : howler, par défaut, ou smiler) plein écran sur tous les
/// écrans, avec un cri, pendant 2,6 s. Se ferme
/// seul ; Échap ou Alt+F4 le ferment avant. Le son est rétabli et mis à 60 % pendant le cri,
/// puis remis comme avant. Répond dès que l'image est affichée.
/// </summary>
internal sealed class ScreamerCommand : ICommand
{
    /// <summary>Pas 100 % : avec un casque, le cri pourrait blesser.</summary>
    private const int VolumePercent = 60;
    private const int FrameMs = 15;
    private static int _running;

    public string Id => CommandIds.Screamer;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var name = Parameters.Read(parameters, "face").OptionalText("face", 10) ?? "howler";
        if (name is not ("howler" or "smiler")) throw CommandError.InvalidParameter("face must be howler or smiler.");
        if (SessionInfoCommand.IsLocked()) throw new CommandError("SESSION_LOCKED", "The PC is locked: nothing can be shown over the lock screen.");
        if (Interlocked.Exchange(ref _running, 1) == 1) throw new CommandError("SCREAMER_BUSY", "The screamer is already on the screen.");

        var shown = new TaskCompletionSource<object>(TaskCreationOptions.RunContinuationsAsynchronously);
        var thread = new Thread(() =>
        {
            try
            {
                Play(name, shown);
            }
            catch (Exception error)
            {
                // Une exception sur ce fil arrêterait tout l'agent.
                Log.Error($"screamer failed: {error.Message}");
                shown.TrySetException(new CommandError("SCREAMER_FAILED", error.Message));
            }
            finally
            {
                Interlocked.Exchange(ref _running, 0);
            }
        })
        {
            IsBackground = true,
            Name = "screamer",
        };
        thread.SetApartmentState(ApartmentState.STA);
        thread.Start();
        return shown.Task; // Sans « cancel » : une fois lancé, rien ne l'arrête.
    }

    private static void Play(string name, TaskCompletionSource<object> shown)
    {
        using var face = LoadFace(name);
        using var negative = Invert(face);
        using var wave = Resource("screamer.wav");
        using var player = new SoundPlayer(wave);
        player.Load();

        var clock = new Stopwatch();
        var forms = Screen.AllScreens.Select(screen => new ScreamerForm(screen.Bounds, face, negative, clock)).ToList();
        using var timer = new System.Windows.Forms.Timer { Interval = FrameMs };
        timer.Tick += (_, _) =>
        {
            if (clock.ElapsedMilliseconds >= ScreamerForm.DurationMs) Application.ExitThread();
            else foreach (var form in forms) form.Invalidate();
        };
        Action? restoreVolume = null;
        try
        {
            try
            {
                restoreVolume = AudioCommand.Force(VolumePercent);
            }
            catch (Exception error)
            {
                Log.Error($"screamer without sound: {error.Message}"); // Pas de sortie audio : l'image reste.
            }
            // Une fenêtre fermée (Échap, Alt+F4) termine tout.
            foreach (var form in forms) form.FormClosed += (_, _) => Application.ExitThread();
            clock.Start();
            foreach (var form in forms) form.Show();
            // Windows refuse le premier plan à un programme d'arrière-plan : un appui sur Alt le débloque.
            Native.keybd_event(0x12, 0, 0, 0);
            Native.keybd_event(0x12, 0, Native.KeyEventFKeyUp, 0);
            forms[0].Activate();
            Cursor.Hide();
            if (restoreVolume is not null) player.Play();
            timer.Start();
            Log.Info($"Screamer shown: {name}.");
            shown.TrySetResult(new { shown = true, screens = forms.Count, sound = restoreVolume is not null });
            Application.Run();
        }
        finally
        {
            player.Stop();
            restoreVolume?.Invoke();
            Cursor.Show();
            foreach (var form in forms) form.Dispose();
        }
    }

    private static Stream Resource(string name) =>
        Assembly.GetExecutingAssembly().GetManifestResourceStream($"Nexus.Agent.{name}")
        ?? throw new InvalidOperationException($"{name} is missing from the agent.");

    /// <summary>L'image en 32 bits prémultipliés, le format que GDI+ dessine le plus vite.</summary>
    private static Bitmap LoadFace(string name)
    {
        using var stream = Resource($"screamer-{name}.jpg");
        using var source = new Bitmap(stream);
        return source.Clone(new Rectangle(0, 0, source.Width, source.Height), PixelFormat.Format32bppPArgb);
    }

    private static Bitmap Invert(Bitmap face)
    {
        var result = new Bitmap(face.Width, face.Height, PixelFormat.Format32bppPArgb);
        using var g = Graphics.FromImage(result);
        using var attributes = new ImageAttributes();
        attributes.SetColorMatrix(new ColorMatrix(
        [
            [-1, 0, 0, 0, 0],
            [0, -1, 0, 0, 0],
            [0, 0, -1, 0, 0],
            [0, 0, 0, 1, 0],
            [1, 1, 1, 0, 1],
        ]));
        g.DrawImage(face, new Rectangle(0, 0, face.Width, face.Height), 0, 0, face.Width, face.Height, GraphicsUnit.Pixel, attributes);
        return result;
    }
}

/// <summary>Le visage sur un écran : il bondit, tremble, et passe en négatif par éclairs.</summary>
internal sealed class ScreamerForm : Form
{
    public const int DurationMs = 2600;
    /// <summary>450 ms d'écart : jamais plus de 3 éclairs par seconde (épilepsie photosensible). Ne pas les rapprocher.</summary>
    private static readonly int[] FlashesAtMs = [350, 800, 1250, 1700];
    private const int FlashMs = 70;

    private readonly Bitmap _face;
    private readonly Bitmap _negative;
    private readonly Stopwatch _clock;
    private readonly Random _random = new();

    public ScreamerForm(Rectangle bounds, Bitmap face, Bitmap negative, Stopwatch clock)
    {
        _face = face;
        _negative = negative;
        _clock = clock;
        FormBorderStyle = FormBorderStyle.None;
        StartPosition = FormStartPosition.Manual;
        Bounds = bounds;
        TopMost = true;
        ShowInTaskbar = false;
        BackColor = Color.Black;
        KeyPreview = true;
        DoubleBuffered = true;
    }

    protected override void OnKeyDown(KeyEventArgs e)
    {
        if (e.KeyCode == Keys.Escape) Close();
        base.OnKeyDown(e);
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var ms = _clock.ElapsedMilliseconds;
        var flash = FlashesAtMs.Any(at => ms >= at && ms < at + FlashMs);
        // Le visage saute aux yeux en 150 ms, puis avance encore un peu.
        var jump = Math.Min(ms / 150f, 1);
        var zoom = 1 + 0.75f * jump * jump + 0.22f * ms / DurationMs;
        var shake = ms < 1600 ? 32 : 18;

        // La part de l'image montrée : remplit l'écran sans déformer, et ne sort jamais de l'image.
        float w = ClientSize.Width, h = ClientSize.Height;
        var scale = Math.Max(w / _face.Width, h / _face.Height) * zoom;
        float sw = w / scale, sh = h / scale;
        var x = _face.Width * 0.5f - sw / 2 + _random.Next(-shake, shake + 1);
        var y = _face.Height * 0.478f - sh / 2 + _random.Next(-shake, shake + 1);
        var source = new RectangleF(Math.Clamp(x, 0, Math.Max(0, _face.Width - sw)), Math.Clamp(y, 0, Math.Max(0, _face.Height - sh)), sw, sh);

        var g = e.Graphics;
        g.CompositingMode = CompositingMode.SourceCopy;
        g.InterpolationMode = InterpolationMode.Bilinear;
        g.DrawImage(flash ? _negative : _face, new RectangleF(0, 0, w, h), source, GraphicsUnit.Pixel);
    }
}
