using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.Runtime.InteropServices;
using System.Text.Json;
using System.Windows.Forms;

namespace Nexus.Agent.Commands;

/// <summary>
/// JAMMER : une fenêtre de l'agent couvre chaque écran, au premier plan, curseur caché. Trois modes :
/// blackout (tout noir), bsod (faux écran bleu), update (fausse mise à jour). Rien ne plante, rien ne
/// s'installe. Échap et Alt+F4 ne font rien : ça s'arrête depuis le téléphone, à la fin de la durée
/// choisie, ou après 2 minutes sans le serveur, car le téléphone ne pourrait plus l'arrêter.
/// Ctrl+Alt+Suppr reste à Windows. Les fenêtres vivent sur leur propre fil (STA), comme message_box.
/// </summary>
internal static class Jammer
{
    public const string Blackout = "blackout";
    public const string Bsod = "bsod";
    public const string Update = "update";
    public const string Off = "off";

    private static readonly TimeSpan OfflineLimit = TimeSpan.FromMinutes(2);

    /// <summary>Ce qui est affiché. Due : fin prévue, ou null.</summary>
    private sealed class Session(string mode, int? minutes)
    {
        public string Mode { get; } = mode;
        public DateTimeOffset Since { get; } = DateTimeOffset.UtcNow;
        public DateTimeOffset? Due { get; } = minutes is { } m ? DateTimeOffset.UtcNow.AddMinutes(m) : null;
        public int Total { get; } = (minutes ?? 0) * 60;
        public List<JammerForm> Forms { get; } = [];
        public ManualResetEventSlim Ended { get; } = new();
        public volatile bool Stop;
    }

    /// <summary>Un seul démarrage ou arrêt à la fois ; Gate reste libre pour le fil des fenêtres.</summary>
    private static readonly object Starting = new();
    private static readonly object Gate = new();
    private static Session? _session;
    /// <summary>Depuis quand le serveur est perdu, ou null s'il est là.</summary>
    private static DateTimeOffset? _offlineSince;

    /// <summary>L'agent vient de joindre le serveur, ou de le perdre.</summary>
    public static void ServerSeen(bool connected)
    {
        lock (Gate) _offlineSince = connected ? null : _offlineSince ?? DateTimeOffset.UtcNow;
    }

    /// <summary>Affiche un mode, à la place de celui qui l'était.</summary>
    public static object Show(string mode, int? minutes)
    {
        lock (Starting)
        {
            if (SessionInfoCommand.IsLocked()) throw new CommandError("SESSION_LOCKED", "The PC is locked: nothing can be shown over the lock screen.");
            Close();
            var session = new Session(mode, minutes);
            using var ready = new ManualResetEventSlim();
            Exception? failure = null;
            var thread = new Thread(() =>
            {
                try
                {
                    Run(session, ready);
                }
                catch (Exception error)
                {
                    // Une exception sur ce fil arrêterait tout l'agent : on la garde pour le journal.
                    failure = error;
                    Log.Error($"jammer failed: {error.Message}");
                }
                finally
                {
                    lock (Gate) if (_session == session) _session = null;
                    session.Ended.Set();
                    try { ready.Set(); } catch (ObjectDisposedException) { }
                }
            })
            {
                IsBackground = true, // Les fenêtres ne doivent pas empêcher l'agent de s'arrêter.
                Name = "jammer",
            };
            thread.SetApartmentState(ApartmentState.STA);
            thread.Start();
            ready.Wait(TimeSpan.FromSeconds(5));
            lock (Gate)
            {
                if (_session != session)
                {
                    session.Stop = true; // Trop lent : ne pas s'afficher après avoir répondu « échec ».
                    throw new CommandError("JAMMER_FAILED", failure?.Message ?? "The jammer did not show.");
                }
            }
            Log.Info($"Jammer on: {mode}{(minutes is null ? "" : $", {minutes} min")}.");
            return Describe();
        }
    }

    /// <summary>Retire les fenêtres et attend leur départ ; sans effet si rien n'est affiché.</summary>
    public static object Hide()
    {
        lock (Starting)
        {
            Close();
            return Describe();
        }
    }

    public static object Describe()
    {
        lock (Gate)
        {
            if (_session is not { } session) return new { up = false, mode = (string?)null };
            var now = DateTimeOffset.UtcNow;
            return new
            {
                up = true,
                mode = session.Mode,
                elapsed_s = (int)(now - session.Since).TotalSeconds,
                remaining_s = session.Due is { } due ? (int?)Math.Max(0, Math.Ceiling((due - now).TotalSeconds)) : null,
                total_s = session.Due is null ? (int?)null : session.Total,
                screens = session.Forms.Count,
            };
        }
    }

    public static bool IsUp
    {
        get { lock (Gate) return _session is not null; }
    }

    private static void Close()
    {
        Session? session;
        lock (Gate) session = _session;
        if (session is null) return;
        session.Stop = true;
        if (!session.Ended.Wait(TimeSpan.FromSeconds(5))) throw new CommandError("JAMMER_FAILED", "The jammer did not close.");
    }

    /// <summary>Le fil des fenêtres : les pose, les garde devant, puis les retire.</summary>
    private static void Run(Session session, ManualResetEventSlim ready)
    {
        Cover(session);
        TakeFront(session);
        Cursor.Hide();
        lock (Gate)
        {
            if (session.Stop) return;
            _session = session;
        }
        ready.Set();

        var ticks = 0;
        using var timer = new System.Windows.Forms.Timer { Interval = 250 };
        timer.Tick += (_, _) =>
        {
            if (Finished(session) is { } reason)
            {
                Log.Info($"Jammer off: {reason}.");
                timer.Stop();
                Application.ExitThread();
                return;
            }
            // Une seule fois : si l'écran se rallume, il montre la fenêtre noire. Pas de signal répété,
            // qui l'éteindrait et le rallumerait sans fin. Après l'appui sur Alt de TakeFront, qui réveille.
            if (++ticks == 4 && session.Mode == Blackout) Power(2);
            Cover(session);
            if (LostFront()) TakeFront(session);
        };
        timer.Start();
        try
        {
            Application.Run();
        }
        finally
        {
            foreach (var form in session.Forms) form.Dispose();
            Cursor.Show();
            if (session.Mode == Blackout)
            {
                // -1 rallume sur certains PC ; un mouvement nul de la souris les rallume partout
                Power(-1);
                Native.mouse_event(Native.MouseEventFMove, 0, 0, 0, 0);
            }
        }
    }

    private static string? Finished(Session session)
    {
        var now = DateTimeOffset.UtcNow;
        if (session.Stop) return "stopped from the phone";
        if (session.Due <= now) return "time is up";
        lock (Gate) return now - _offlineSince >= OfflineLimit ? "server lost" : null;
    }

    /// <summary>
    /// Une fenêtre par écran, à sa place. Un écran DisplayPort éteint peut disparaître puis revenir :
    /// Windows déplace alors les fenêtres, et l'écran revenu montrerait le bureau.
    /// </summary>
    private static void Cover(Session session)
    {
        var screens = Screen.AllScreens;
        lock (Gate)
        {
            while (session.Forms.Count > screens.Length)
            {
                session.Forms[^1].Dispose();
                session.Forms.RemoveAt(session.Forms.Count - 1);
            }
            for (var i = 0; i < screens.Length; i++)
            {
                if (i == session.Forms.Count)
                {
                    var form = new JammerForm(session.Mode, session.Since, screens[i].Bounds);
                    session.Forms.Add(form);
                    form.Show();
                }
                else if (session.Forms[i].Bounds != screens[i].Bounds)
                {
                    session.Forms[i].Bounds = screens[i].Bounds;
                }
            }
        }
    }

    /// <summary>
    /// Vrai si un autre programme est passé devant. Les fenêtres de l'agent (whisper, screamer,
    /// approbation d'un téléphone) restent permises ; 0 : le bureau sécurisé de Windows.
    /// </summary>
    private static bool LostFront()
    {
        var front = Native.GetForegroundWindow();
        if (front == 0) return false;
        _ = Native.GetWindowThreadProcessId(front, out var process);
        return process != Environment.ProcessId;
    }

    private static void TakeFront(Session session)
    {
        if (session.Forms.Count == 0) return;
        // Windows refuse le premier plan à un programme d'arrière-plan : un appui sur Alt le débloque.
        Native.keybd_event(0x12, 0, 0, 0);
        Native.keybd_event(0x12, 0, Native.KeyEventFKeyUp, 0);
        foreach (var form in session.Forms) form.BringToFront();
        session.Forms[0].Activate();
    }

    /// <summary>
    /// Demande l'état des écrans (2 éteints, -1 allumés) par une fenêtre cachée de l'agent. Surtout pas
    /// à toutes les fenêtres (HWND_BROADCAST) : une seule qui réagit mal rallume les écrans aussitôt.
    /// </summary>
    private static void Power(nint state)
    {
        var window = Native.CreateWindowEx(0, "STATIC", null, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        if (window == 0)
        {
            // Les fenêtres noires suffisent.
            Log.Error($"Jammer: Windows refused to change the screens (error {Marshal.GetLastPInvokeError()}).");
            return;
        }
        try { Native.SendMessage(window, Native.WmSysCommand, Native.ScMonitorPower, state); }
        finally { Native.DestroyWindow(window); }
    }
}

/// <summary>Ce qui couvre un écran : du noir, l'écran bleu de Windows 10/11, ou une mise à jour.</summary>
internal sealed class JammerForm : Form
{
    private static readonly Color Blue = Color.FromArgb(0, 120, 215);
    private readonly System.Windows.Forms.Timer _timer = new();
    private readonly string _mode;
    private readonly DateTimeOffset _since;
    private readonly Random _random = new();
    private int _percent;

    public JammerForm(string mode, DateTimeOffset since, Rectangle bounds)
    {
        _mode = mode;
        _since = since;
        FormBorderStyle = FormBorderStyle.None;
        StartPosition = FormStartPosition.Manual;
        Bounds = bounds;
        TopMost = true;
        ShowInTaskbar = false;
        BackColor = mode == Jammer.Bsod ? Blue : Color.Black;
        DoubleBuffered = true;
        ResizeRedraw = true;
        _timer.Interval = mode == Jammer.Update ? 33 : 1400;
        _timer.Tick += (_, _) =>
        {
            // Le % de l'écran bleu monte par à-coups et reste bloqué à 100.
            _percent = Math.Min(100, _percent + _random.Next(0, 12));
            Invalidate();
        };
        if (mode != Jammer.Blackout) _timer.Start();
    }

    /// <summary>Alt+F4 ne ferme rien. Un arrêt de Windows ou le Gestionnaire des tâches, si.</summary>
    protected override void OnFormClosing(FormClosingEventArgs e)
    {
        if (e.CloseReason == CloseReason.UserClosing) e.Cancel = true;
        base.OnFormClosing(e);
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing) _timer.Dispose();
        base.Dispose(disposing);
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        if (_mode == Jammer.Bsod) PaintCrash(e.Graphics);
        if (_mode == Jammer.Update) PaintUpdate(e.Graphics, (DateTimeOffset.UtcNow - _since).TotalSeconds);
    }

    private void PaintCrash(Graphics g)
    {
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

    /// <summary>Le % ralentit sans cesse et n'arrive jamais au bout : 10 % en 1 min, 63 % en 10, 95 % en 30.</summary>
    private void PaintUpdate(Graphics g, double seconds)
    {
        g.TextRenderingHint = TextRenderingHint.AntiAliasGridFit;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        float h = ClientSize.Height, w = ClientSize.Width;
        // Six points qui se suivent en cercle, plus lents en bas qu'en haut, comme ceux de Windows.
        var radius = h * 0.028f;
        for (var i = 0; i < 6; i++)
        {
            var turn = seconds / 1.6 - i * 0.045;
            var angle = 2 * Math.PI * turn + 0.6 * Math.Sin(2 * Math.PI * turn);
            var dot = h * 0.0065f;
            g.FillEllipse(Brushes.White, w / 2 + radius * (float)Math.Sin(angle) - dot / 2, h * 0.4f - radius * (float)Math.Cos(angle) - dot / 2, dot, dot);
        }
        using var body = new Font("Segoe UI", h * 0.026f, GraphicsUnit.Pixel);
        using var small = new Font("Segoe UI", h * 0.02f, GraphicsUnit.Pixel);
        using var center = new StringFormat { Alignment = StringAlignment.Center };
        var percent = Math.Min(99, (int)(100 * (1 - Math.Exp(-seconds / 600))));
        g.DrawString($"Working on updates  {percent}% complete\nPlease keep your computer on.", body, Brushes.White, w / 2, h * 0.5f, center);
        g.DrawString("Your computer may restart a few times.", small, Brushes.White, w / 2, h * 0.88f, center);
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

/// <summary>
/// jammer : « mode » affiche blackout, bsod ou update (« duration » : minutes, sans : jusqu'à l'arrêt) ;
/// off arrête. Sans mode, c'est une bascule. Répond l'état, comme jammer_status.
/// </summary>
internal sealed class JammerCommand : ICommand
{
    public string Id => CommandIds.Jammer;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var read = Parameters.Read(parameters, "mode", "duration");
        var mode = read.OptionalText("mode", 10) ?? (Jammer.IsUp ? Jammer.Off : Jammer.Blackout);
        var minutes = read.OptionalMinutes("duration");
        return Task.FromResult(mode switch
        {
            Jammer.Off => Jammer.Hide(),
            Jammer.Blackout or Jammer.Bsod or Jammer.Update => Jammer.Show(mode, minutes),
            _ => throw CommandError.InvalidParameter("mode must be blackout, bsod, update or off."),
        });
    }
}

/// <summary>jammer_status : { up, mode, elapsed_s, remaining_s, total_s, screens }.</summary>
internal sealed class JammerStatusCommand : ICommand
{
    public string Id => CommandIds.JammerStatus;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        return Task.FromResult(Jammer.Describe());
    }
}
