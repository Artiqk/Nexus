using System.Diagnostics;
using System.Drawing;
using System.Drawing.Imaging;
using System.Text.Json;
using System.Windows.Forms;

namespace Nexus.Agent.Commands;

/// <summary>
/// WHISPER : le message prend tous les écrans (voir WhisperScene) et reste jusqu'à une touche ou un clic.
/// Les fenêtres vivent sur leur propre fil : la commande répond tout de suite, sans attendre.
/// </summary>
internal sealed class MessageBoxCommand : ICommand
{
    /// <summary>Un message à la fois : le suivant attend que quelqu'un ferme celui-ci.</summary>
    private static readonly object Turn = new();

    public string Id => CommandIds.MessageBox;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var text = Parameters.Read(parameters, "text").OptionalText("text", 500)
            ?? throw CommandError.InvalidParameter("text is required.");

        var thread = new Thread(() =>
        {
            try
            {
                lock (Turn)
                {
                    // Session verrouillée : le message attend le retour de la personne.
                    while (SessionInfoCommand.IsLocked()) Thread.Sleep(1000);
                    Play(text);
                }
            }
            catch (Exception error)
            {
                // Une exception sur ce fil arrêterait tout l'agent : on la garde pour le journal.
                Log.Error($"message_box failed: {error.Message}");
            }
        })
        {
            IsBackground = true, // La fenêtre ne doit pas empêcher l'agent de s'arrêter.
            Name = "message_box",
        };
        thread.SetApartmentState(ApartmentState.STA);
        thread.Start();
        return Task.FromResult<object>(new { shown = true, text });
    }

    private static void Play(string text)
    {
        using var pixel = ApprovalForm.LoadPixel();
        // Toutes les images avant la première fenêtre, pour ne pas la photographier.
        var shots = Screen.AllScreens.Select(screen => (screen.Bounds, Image: Capture(screen.Bounds))).ToList();
        var clock = new Stopwatch();
        var forms = shots.Select(shot => new WhisperForm(shot.Bounds, new WhisperScene(shot.Image, text, pixel.Families[0]), clock)).ToList();
        double? closing = null;
        using var timer = new System.Windows.Forms.Timer { Interval = 30 };
        timer.Tick += (_, _) =>
        {
            var t = clock.Elapsed.TotalSeconds;
            if (t - closing >= WhisperScene.ClosingSeconds) Application.ExitThread();
            else foreach (var form in forms) form.Next(t, t - closing);
        };
        try
        {
            foreach (var form in forms)
            {
                form.Dismissed += () => closing ??= clock.Elapsed.TotalSeconds;
                form.FormClosed += (_, _) => Application.ExitThread(); // Alt+F4
            }
            clock.Start();
            foreach (var form in forms) form.Show();
            // Windows refuse le premier plan à un programme d'arrière-plan : un appui sur Alt le débloque.
            Native.keybd_event(0x12, 0, 0, 0);
            Native.keybd_event(0x12, 0, Native.KeyEventFKeyUp, 0);
            forms[0].Activate();
            Cursor.Hide();
            timer.Start();
            Application.Run();
        }
        finally
        {
            Cursor.Show();
            foreach (var form in forms) form.Dispose();
        }
    }

    private static Bitmap Capture(Rectangle bounds)
    {
        var image = new Bitmap(bounds.Width, bounds.Height, PixelFormat.Format32bppPArgb);
        using var g = Graphics.FromImage(image);
        g.Clear(Color.Black);
        try { g.CopyFromScreen(bounds.Location, Point.Empty, bounds.Size); }
        catch (Exception error) { Log.Error($"message_box without the screen image: {error.Message}"); } // Le message passe avant l'effet.
        return image;
    }
}

/// <summary>La scène sur un écran. Une touche ou un clic ferme, une fois le message lisible ; Échap à tout moment.</summary>
internal sealed class WhisperForm : Form
{
    private readonly WhisperScene _scene;
    private readonly Stopwatch _clock;
    private double _t;
    private double? _closing;

    public event Action? Dismissed;

    public WhisperForm(Rectangle bounds, WhisperScene scene, Stopwatch clock)
    {
        _scene = scene;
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

    public void Next(double t, double? closing)
    {
        (_t, _closing) = (t, closing);
        if (closing is null && _scene.OnlyFooter(t)) Invalidate(_scene.Footer);
        else Invalidate();
    }

    protected override void OnKeyDown(KeyEventArgs e)
    {
        // La personne était peut-être en train d'écrire : ses touches ne ferment pas un message pas encore affiché.
        if (e.KeyCode == Keys.Escape || Readable) Dismissed?.Invoke();
        base.OnKeyDown(e);
    }

    protected override void OnMouseDown(MouseEventArgs e)
    {
        if (Readable) Dismissed?.Invoke();
        base.OnMouseDown(e);
    }

    private bool Readable => _clock.Elapsed.TotalSeconds > _scene.ReadableAt;

    protected override void OnPaintBackground(PaintEventArgs e) { } // La scène couvre tout.

    protected override void OnPaint(PaintEventArgs e) => _scene.Draw(e.Graphics, e.ClipRectangle, _t, _closing);

    protected override void Dispose(bool disposing)
    {
        if (disposing) _scene.Dispose();
        base.Dispose(disposing);
    }
}
