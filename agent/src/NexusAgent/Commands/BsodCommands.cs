using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.Text.Json;
using System.Windows.Forms;

namespace Nexus.Agent.Commands;

/// <summary>
/// Faux écran bleu : une fenêtre de l'agent sur chaque écran, au premier plan, curseur caché.
/// Rien ne plante et rien ne se ferme. Échap ou Alt+F4 la ferment sur le PC, bsod_close depuis
/// le téléphone. Les fenêtres vivent sur leur propre fil (STA), comme message_box.
/// </summary>
internal static class Bsod
{
    private static readonly object Gate = new();
    private static readonly object Starting = new();
    private static List<BsodForm>? _forms;
    private static DateTimeOffset _since;

    public static object Show()
    {
        // Starting : un seul affichage à la fois ; Gate reste libre pour le fil des fenêtres.
        lock (Starting)
        {
            lock (Gate) if (_forms is not null) return Describe();
            using var ready = new ManualResetEventSlim();
            Exception? failure = null;
            var thread = new Thread(() =>
            {
                try
                {
                    var forms = Screen.AllScreens.Select(screen => new BsodForm(screen.Bounds)).ToList();
                    // Une fenêtre fermée (Échap, Alt+F4, téléphone) ferme les autres et termine le fil.
                    foreach (var form in forms) form.FormClosed += (_, _) => CloseAll(forms);
                    foreach (var form in forms) form.Show();
                    // Windows refuse le premier plan à un programme d'arrière-plan : un appui sur Alt le débloque.
                    Native.keybd_event(0x12, 0, 0, 0);
                    Native.keybd_event(0x12, 0, Native.KeyEventFKeyUp, 0);
                    forms[0].Activate();
                    Cursor.Hide();
                    lock (Gate)
                    {
                        _forms = forms;
                        _since = DateTimeOffset.UtcNow;
                    }
                    ready.Set();
                    Application.Run();
                }
                catch (Exception error)
                {
                    // Une exception sur ce fil arrêterait tout l'agent : on la garde pour le journal.
                    failure = error;
                    Log.Error($"bsod failed: {error.Message}");
                }
                finally
                {
                    lock (Gate) _forms = null;
                    try { ready.Set(); } catch (ObjectDisposedException) { }
                }
            })
            {
                IsBackground = true, // Les fenêtres ne doivent pas empêcher l'agent de s'arrêter.
                Name = "bsod",
            };
            thread.SetApartmentState(ApartmentState.STA);
            thread.Start();
            ready.Wait(TimeSpan.FromSeconds(5));
            lock (Gate)
            {
                if (_forms is null) throw new CommandError("BSOD_FAILED", failure?.Message ?? "The fake blue screen did not show.");
            }
            Log.Info("BSOD shown.");
            return Describe();
        }
    }

    /// <summary>Ferme le faux écran ; faux s'il n'était pas affiché.</summary>
    public static bool Close()
    {
        List<BsodForm>? forms;
        lock (Gate) forms = _forms;
        if (forms is null) return false;
        try { forms[0].BeginInvoke(() => CloseAll(forms)); }
        catch (InvalidOperationException) { return false; } // Déjà en train de se fermer.
        Log.Info("BSOD closed from the phone.");
        return true;
    }

    public static bool IsUp { get { lock (Gate) return _forms is not null; } }

    public static object Describe()
    {
        lock (Gate)
        {
            var up = _forms is not null;
            var elapsed = up ? (int)(DateTimeOffset.UtcNow - _since).TotalSeconds : 0;
            return new { up, elapsed_s = elapsed, screens = _forms?.Count ?? 0 };
        }
    }

    private static void CloseAll(List<BsodForm> forms)
    {
        lock (Gate)
        {
            if (_forms != forms) return;
            _forms = null;
        }
        foreach (var form in forms) if (!form.IsDisposed) form.Close();
        Cursor.Show();
        Application.ExitThread();
    }
}

/// <summary>L'écran bleu de Windows 10/11, dessiné à la taille de l'écran.</summary>
internal sealed class BsodForm : Form
{
    private static readonly Color Blue = Color.FromArgb(0, 120, 215);
    private readonly System.Windows.Forms.Timer _timer = new() { Interval = 1400 };
    private readonly Random _random = new();
    private int _percent;

    public BsodForm(Rectangle bounds)
    {
        FormBorderStyle = FormBorderStyle.None;
        StartPosition = FormStartPosition.Manual;
        Bounds = bounds;
        TopMost = true;
        ShowInTaskbar = false;
        BackColor = Blue;
        KeyPreview = true;
        DoubleBuffered = true;
        // Le % monte par à-coups et reste bloqué à 100.
        _timer.Tick += (_, _) =>
        {
            _percent = Math.Min(100, _percent + _random.Next(0, 12));
            if (_percent == 100) _timer.Stop();
            Invalidate();
        };
        _timer.Start();
    }

    protected override void OnKeyDown(KeyEventArgs e)
    {
        if (e.KeyCode == Keys.Escape) Close();
        base.OnKeyDown(e);
    }

    protected override void OnFormClosed(FormClosedEventArgs e)
    {
        _timer.Dispose();
        base.OnFormClosed(e);
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.TextRenderingHint = TextRenderingHint.AntiAliasGridFit;
        float h = ClientSize.Height, w = ClientSize.Width;
        float x = w * 0.1f, y = h * 0.12f, width = w * 0.65f;
        using var face = new Font("Segoe UI Light", h * 0.12f, GraphicsUnit.Pixel);
        using var body = new Font("Segoe UI", h * 0.028f, GraphicsUnit.Pixel);
        using var small = new Font("Segoe UI", h * 0.014f, GraphicsUnit.Pixel);
        var white = Brushes.White;

        g.DrawString(":(", face, white, x - h * 0.01f, y);
        y += h * 0.2f;
        const string message = "Your PC ran into a problem and needs to restart. We're just collecting some error info, and then we'll restart for you.";
        var size = g.MeasureString(message, body, (int)width);
        g.DrawString(message, body, white, new RectangleF(x, y, width, size.Height));
        y += size.Height + h * 0.03f;
        g.DrawString($"{_percent}% complete", body, white, x, y);
        y += h * 0.07f;

        var qr = h * 0.1f;
        DrawFakeQr(g, x, y, qr);
        const string details = "For more information about this issue and possible fixes, visit https://www.windows.com/stopcode\n\nIf you call a support person, give them this info:\nStop code: CRITICAL_PROCESS_DIED";
        g.DrawString(details, small, white, new RectangleF(x + qr + h * 0.02f, y, width - qr, qr * 1.5f));
    }

    /// <summary>Un faux code QR : carré blanc, trois repères, des modules fixes.</summary>
    private static void DrawFakeQr(Graphics g, float x, float y, float size)
    {
        const int cells = 25;
        var cell = size / cells;
        g.SmoothingMode = SmoothingMode.None;
        g.FillRectangle(Brushes.White, x, y, size, size);
        using var ink = new SolidBrush(Blue);
        var random = new Random(7);
        for (var row = 1; row < cells - 1; row++)
            for (var col = 1; col < cells - 1; col++)
                if (random.Next(2) == 0) g.FillRectangle(ink, x + col * cell, y + row * cell, cell, cell);
        foreach (var (col, row) in new[] { (1, 1), (cells - 8, 1), (1, cells - 8) })
        {
            g.FillRectangle(Brushes.White, x + (col - 1) * cell, y + (row - 1) * cell, cell * 9, cell * 9);
            g.FillRectangle(ink, x + col * cell, y + row * cell, cell * 7, cell * 7);
            g.FillRectangle(Brushes.White, x + (col + 1) * cell, y + (row + 1) * cell, cell * 5, cell * 5);
            g.FillRectangle(ink, x + (col + 2) * cell, y + (row + 2) * cell, cell * 3, cell * 3);
        }
    }
}

/// <summary>bsod : affiche le faux écran bleu (déjà affiché : ne change rien).</summary>
internal sealed class BsodCommand : ICommand
{
    public string Id => CommandIds.Bsod;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        return Task.FromResult(Bsod.Show());
    }
}

/// <summary>bsod_close : ferme le faux écran bleu.</summary>
internal sealed class BsodCloseCommand : ICommand
{
    public string Id => CommandIds.BsodClose;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        return Task.FromResult<object>(new { closed = Bsod.Close() });
    }
}

/// <summary>bsod_status : affiché ou non, et depuis combien de secondes.</summary>
internal sealed class BsodStatusCommand : ICommand
{
    public string Id => CommandIds.BsodStatus;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        return Task.FromResult(Bsod.Describe());
    }
}
