using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.Windows.Forms;

namespace Nexus.Agent.Commands;

/// <summary>
/// La fenêtre de SEC_CHAT sur le PC (maquette 3-pc-v2). Elle s'ouvre devant les autres sans prendre le
/// clavier : ce que la personne tapait ailleurs n'arrive pas ici. On la déplace en la tirant, on clique
/// dedans pour répondre. Elle ne garde rien : la ligne coupée, les messages deviennent du bruit et elle
/// se ferme seule.
/// </summary>
internal sealed class CipherForm : Form
{
    private const float BaseDpi = 96f;
    private const int FrameMs = 33;
    private const int StepsPerSecond = 12;
    private const double DecodeSeconds = 0.5;
    private const double ClosingSeconds = 3;
    private const int WmNcHitTest = 0x84;
    private const int HtClient = 1;
    private const int HtCaption = 2;

    private static readonly Color Ink = Color.FromArgb(0xf1, 0xf3, 0xf4);
    private static readonly Color Mist = Color.FromArgb(0xa3, 0xac, 0xb2);
    private static readonly Color Steel = Color.FromArgb(0x34, 0x3a, 0x3f);
    private static readonly Color Edge = Color.FromArgb(0x4c, 0x52, 0x57);
    private static readonly Color Lines = Color.FromArgb(0x1b, 0x1e, 0x21);
    private static readonly Color Cyan = Color.FromArgb(0x00, 0xe5, 0xff);

    /// <summary>Un message affiché. At : son arrivée, en secondes depuis l'ouverture.</summary>
    private sealed record Message(string Text, bool Mine, string Time, double At);

    private readonly CipherChat _chat;
    private readonly PrivateFontCollection _pixel;
    private readonly float _scale;
    private readonly Bitmap _back;
    private readonly TextBox _input;
    private readonly System.Windows.Forms.Timer _timer = new() { Interval = FrameMs };
    private readonly Stopwatch _clock = Stopwatch.StartNew();
    private readonly List<Message> _messages = [];
    /// <summary>Le nom du téléphone ne s'affiche jamais.</summary>
    private const string Them = "Anonymous";
    private readonly string _me = TagOf(Environment.MachineName);
    /// <summary>Quand la ligne a été coupée, ou null.</summary>
    private double? _cut;
    private int _second = -1;
    private float _scroll;

    /// <summary>L'ouverture, puis la fenêtre, sur leur propre fil : la commande a déjà répondu.</summary>
    public static void Show(CipherChat chat)
    {
        var thread = new Thread(() =>
        {
            try
            {
                using var pixel = ApprovalForm.LoadPixel();
                var screen = Screen.FromPoint(Cursor.Position);
                using (var opening = new CipherOpening(screen.Bounds, chat, pixel.Families[0])) Application.Run(opening);
                if (chat.Closed) return; // Coupée pendant l'ouverture : pas de fenêtre à montrer.
                using var form = new CipherForm(chat, pixel, screen);
                Application.Run(form);
            }
            catch (Exception error)
            {
                // Une exception sur ce fil arrêterait tout l'agent : on la garde pour le journal.
                Log.Error($"cipher failed: {error.Message}");
            }
            finally
            {
                chat.Close(); // Sans fenêtre, personne ne peut répondre.
            }
        })
        {
            IsBackground = true, // La fenêtre ne doit pas empêcher l'agent de s'arrêter.
            Name = "cipher",
        };
        thread.SetApartmentState(ApartmentState.STA);
        thread.Start();
    }

    private CipherForm(CipherChat chat, PrivateFontCollection pixel, Screen screen)
    {
        _chat = chat;
        _pixel = pixel;
        _scale = DeviceDpi / BaseDpi;
        Text = "Nexus";
        AccessibleDescription = "Chat with " + Them;
        AutoScaleMode = AutoScaleMode.None;
        FormBorderStyle = FormBorderStyle.None;
        StartPosition = FormStartPosition.Manual;
        // Un petit écran, ou un grand réglage de taille : la fenêtre tient toujours.
        _scale = Math.Min(_scale, Math.Min(screen.WorkingArea.Width / 960f, screen.WorkingArea.Height / 590f));
        var size = new Size(Px(940), Px(570));
        Bounds = new Rectangle(screen.WorkingArea.X + (screen.WorkingArea.Width - size.Width) / 2, screen.WorkingArea.Y + (screen.WorkingArea.Height - size.Height) / 2, size.Width, size.Height);
        BackColor = Color.Black;
        TopMost = true;
        DoubleBuffered = true;
        _back = Backdrop();

        _input = new TextBox
        {
            Bounds = new Rectangle(Px(384), Px(517), Px(420), Px(26)),
            BorderStyle = BorderStyle.None,
            BackColor = Steel,
            ForeColor = Ink,
            Font = new Font("Segoe UI Semibold", 16 * _scale, GraphicsUnit.Pixel),
            PlaceholderText = "click to answer",
            MaxLength = CipherChat.TextMaxChars,
            AccessibleName = "Message",
        };
        _input.KeyDown += (_, e) =>
        {
            if (e.KeyCode != Keys.Enter) return;
            e.SuppressKeyPress = true; // Sinon Windows sonne.
            Send();
        };
        Controls.Add(_input);
        _timer.Tick += (_, _) => Next();
        Shown += (_, _) =>
        {
            // Sans le clavier, pas de curseur : « click to answer » se voit jusqu'au premier clic.
            if (ActiveForm != this) ActiveControl = null;
            _timer.Start();
        };
        Activated += (_, _) => _input.Focus();
    }

    protected override bool ShowWithoutActivation => true;

    protected override CreateParams CreateParams
    {
        get
        {
            var values = base.CreateParams;
            values.ExStyle |= Native.WsExTopMost;
            return values;
        }
    }

    private double Now => _clock.Elapsed.TotalSeconds;
    private int Px(float value) => (int)Math.Round(value * _scale);

    private static string TagOf(string name) => @"\\" + string.Join('_', name.ToUpperInvariant().Split((char[]?)null, StringSplitOptions.RemoveEmptyEntries));

    // --- Ce qui se passe ---

    private void Send()
    {
        var text = _input.Text.Trim();
        if (text.Length == 0 || !_chat.Send(text)) return;
        _input.Clear();
        Add(text, true);
    }

    private void Add(string text, bool mine)
    {
        _messages.Add(new(text, mine, DateTime.Now.ToString("HH:mm", System.Globalization.CultureInfo.InvariantCulture), Now));
        _scroll = 0;
        Invalidate();
    }

    private void Next()
    {
        if (_chat.Replaced)
        {
            Close();
            return;
        }
        while (_chat.Incoming.TryDequeue(out var text)) Add(text, false);
        if (_cut is null && _chat.PhoneLost) _chat.Close();
        if (_cut is null && _chat.Closed)
        {
            _cut = Now;
            _input.Visible = false;
        }
        if (Now - _cut > ClosingSeconds)
        {
            Close();
            return;
        }
        // Redessinée quand quelque chose bouge, sinon une fois par seconde pour le temps écoulé.
        if (_cut is not null || _messages.Count > 0 && Now - _messages[^1].At < DecodeSeconds + 0.1 || (int)Now != _second)
        {
            _second = (int)Now;
            Invalidate();
        }
    }

    /// <summary>Alt+F4 : la ligne est coupée aussi pour le téléphone.</summary>
    protected override void OnFormClosed(FormClosedEventArgs e)
    {
        _chat.Close();
        base.OnFormClosed(e);
    }

    protected override void OnMouseWheel(MouseEventArgs e)
    {
        _scroll = Math.Max(0, _scroll + e.Delta / 3f);
        Invalidate();
        base.OnMouseWheel(e);
    }

    protected override void OnMouseDown(MouseEventArgs e)
    {
        if (OnCross(e.Location))
        {
            // Une fois la ligne coupée, la croix n'attend pas la fin du décompte.
            if (_cut is not null)
            {
                Close();
                return;
            }
            _chat.Close();
        }
        base.OnMouseDown(e);
        _input.Focus();
    }

    /// <summary>Tout ce qui n'est ni la croix ni les messages déplace la fenêtre.</summary>
    protected override void WndProc(ref System.Windows.Forms.Message m)
    {
        base.WndProc(ref m);
        if (m.Msg != WmNcHitTest || m.Result != HtClient) return;
        var at = PointToClient(new Point((short)(m.LParam & 0xFFFF), (short)((m.LParam >> 16) & 0xFFFF)));
        if (!OnCross(at) && (at.X < Px(320) || at.Y < Px(66))) m.Result = HtCaption;
    }

    private bool OnCross(Point at) => Math.Abs(at.X - Px(908)) <= Px(22) && Math.Abs(at.Y - Px(37)) <= Px(22);

    // --- Le dessin, aux mesures de la maquette (940 × 570) ---

    protected override void OnPaintBackground(PaintEventArgs e) { } // Le fond est dans OnPaint.

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.DrawImageUnscaled(_back, 0, 0);
        g.ScaleTransform(_scale, _scale);
        g.SmoothingMode = SmoothingMode.AntiAlias;
        g.TextRenderingHint = TextRenderingHint.AntiAlias;
        using var ink = new SolidBrush(Ink);
        using var mist = new SolidBrush(Mist);
        using var cyan = new SolidBrush(Cyan);
        using var mono = new Font("Consolas", 14, GraphicsUnit.Pixel);
        using var small = new Font("Consolas", 12, GraphicsUnit.Pixel);
        var t = Now;
        var step = (int)(t * StepsPerSecond);

        // La tête se brouille quand un message arrive, et se défait davantage une fois la ligne coupée.
        var hit = _messages.Count > 0 && !_messages[^1].Mine && t - _messages[^1].At < 0.4;
        CipherSkull.Draw(g, ink, 34, 96, 15.8f, hit ? step : 3, _cut is null ? hit ? 1.5f : 1 : 1.6f);

        var pixel = _pixel.Families[0];
        g.FillRectangle(ink, 24, 22, 272, 40);
        WhisperScene.DrawText(g, @"\\SEC_CHAT", pixel, false, 34, Brushes.Black, 30, 53);
        var open = TimeSpan.FromSeconds(_cut ?? t);
        Fact(g, small, mono, 400, "L I N E  T O", Them, mist, ink);
        Fact(g, small, mono, 450, _cut is null ? "O P E N  F O R" : "W A S  O P E N  F O R", open.TotalHours >= 1 ? open.ToString(@"h\:mm\:ss") : open.ToString(@"m\:ss"), mist, _cut is null ? cyan : ink);

        g.FillRectangle(ink, 344, 33, 7, 7);
        g.DrawString(Them.ToUpperInvariant(), mono, ink, new RectangleF(358, 28, 400, 20), OneLine);
        if (_cut is null) g.DrawString("line open", mono, cyan, 796, 28);
        DrawCross(g);

        DrawMessages(g, pixel, small, t, step);
        if (_cut is { } since) DrawCut(g, pixel, mono, mist, ink, since, t);
        else DrawInput(g, pixel, small, ink, mist, cyan);
        g.ResetTransform();
        using var frame = new Pen(Edge, 2 * _scale);
        g.DrawRectangle(frame, 1, 1, ClientSize.Width - 2, ClientSize.Height - 2);
    }

    private static readonly StringFormat OneLine = new(StringFormat.GenericDefault) { FormatFlags = StringFormatFlags.NoWrap, Trimming = StringTrimming.EllipsisCharacter };

    /// <summary>Le bruit peut être plus large que le texte : pas de moitié de ligne en trop.</summary>
    private static readonly StringFormat WholeLines = new(StringFormat.GenericDefault) { FormatFlags = StringFormatFlags.LineLimit };

    private static void Fact(Graphics g, Font key, Font value, float y, string name, string text, Brush mist, Brush color)
    {
        g.DrawString(name, key, mist, 21, y);
        g.DrawString(text, value, color, new RectangleF(21, y + 17, 285, 20), OneLine);
    }

    private static void DrawCross(Graphics g)
    {
        var center = new PointF(908, 37);
        g.FillPolygon(Brushes.Red, Enumerable.Range(0, 6).Select(side => WhisperScene.Corner(center, 17, side)).ToArray());
        using var pen = new Pen(Color.Black, 2.5f);
        g.DrawLine(pen, 902, 31, 914, 43);
        g.DrawLine(pen, 914, 31, 902, 43);
    }

    private static void DrawInput(Graphics g, FontFamily pixel, Font small, Brush ink, Brush mist, Brush cyan)
    {
        using var steel = new SolidBrush(Steel);
        g.FillRectangle(steel, 344, 506, 572, 44);
        g.FillRectangle(ink, 344, 548, 572, 2);
        WhisperScene.DrawText(g, ">", pixel, false, 28, cyan, 358, 537);
        g.DrawString("ENTER to send", small, mist, 818, 520);
    }

    /// <summary>Du dernier message vers le premier, en remontant depuis le champ.</summary>
    private void DrawMessages(Graphics g, FontFamily pixel, Font small, double t, int step)
    {
        const float left = 344, right = 916, top = 66, bottom = 490, most = 470, size = 26, pad = 11;
        using var bold = new FontFamily("Segoe UI");
        using var ink = new SolidBrush(Ink);
        using var mist = new SolidBrush(Mist);
        using var bar = new SolidBrush(Edge);
        using var tag = new Font(pixel, 17, GraphicsUnit.Pixel);
        using var outline = new Pen(Ink, 2);
        var state = g.Save();
        g.SetClip(new RectangleF(left - 2, top, right - left + 4, bottom - top + 2), CombineMode.Intersect);

        var gone = _cut is { } since ? WhisperScene.Part(t, since, since + 0.6) : 0;
        var y = bottom + _scroll;
        for (var i = _messages.Count - 1; i >= 0; i--)
        {
            var message = _messages[i];
            // Jersey 10 n'a que l'alphabet latin et ses capitales : le reste s'écrit en Segoe UI, tel quel.
            var latin = message.Text.All(WhisperScene.InPixelFont);
            using var font = latin ? new Font(pixel, size, GraphicsUnit.Pixel) : new Font(bold, 18, FontStyle.Bold, GraphicsUnit.Pixel);
            var text = latin ? message.Text.ToUpperInvariant() : message.Text;
            var box = g.MeasureString(text, font, (int)(most - 2 * pad));
            var decoded = _cut is not null ? 1 - gone : message.Mine ? 1 : WhisperScene.Part(t, message.At, message.At + DecodeSeconds);
            if (decoded < 1) text = Noise(text, decoded, step + i);

            float width = box.Width + 2 * pad - 6, height = box.Height + 6;
            y -= height;
            var x = message.Mine ? right - width : left + 1;
            if (_cut is not null) x += (float)((WhisperScene.Random(i, 1, 1) - 0.5) * 90 * gone);
            var fade = (int)(255 * (1 - gone * 0.75));
            if (y < bottom && y + height > top)
            {
                using var white = new SolidBrush(Color.FromArgb(fade, Ink));
                using var letters = new SolidBrush(Color.FromArgb(fade, message.Mine ? Color.Black : Ink));
                var corner = message.Mine ? new PointF[] { new(x, y), new(x + width, y), new(x + width, y + height - 10), new(x + width - 10, y + height), new(x, y + height) } : null;
                if (corner is not null) g.FillPolygon(white, corner);
                else
                {
                    g.FillRectangle(Brushes.Black, x, y, width, height);
                    outline.Color = Color.FromArgb(fade, Ink);
                    g.DrawRectangle(outline, x, y + 1, width, height - 2);
                }
                g.DrawString(text, font, letters, new RectangleF(x + pad - 3, y + 4, box.Width + 2, box.Height + 4), WholeLines);
                // Les deux barres, du côté de l'autre.
                g.FillRectangle(bar, message.Mine ? x - 10 : x + width + 6, y, 5, height);
                g.FillRectangle(bar, message.Mine ? x - 17 : x + width + 16, y, 2, height);
            }
            y -= 7;

            // Le nom et l'heure, au-dessus du premier message de chaque suite.
            if (i > 0 && _messages[i - 1].Mine == message.Mine && _messages[i - 1].Time == message.Time) continue;
            var name = message.Mine ? _me : TagOf(Them);
            var wide = g.MeasureString(name, tag, PointF.Empty, OneLine).Width + 4;
            y -= 19;
            if (_cut is null && y < bottom && y + 19 > top)
            {
                var at = message.Mine ? right - wide - 46 : left;
                g.FillRectangle(ink, at, y, wide, 17);
                g.DrawString(name, tag, Brushes.Black, at + 2, y - 1);
                g.DrawString(message.Time, small, mist, at + wide + 5, y + 1);
            }
            y -= 7;
        }
        // Pas plus haut que le premier message.
        var above = top - (y - _scroll);
        _scroll = Math.Min(_scroll, Math.Max(0, above));
        g.Restore(state);
    }

    /// <summary>Le bruit, de gauche à droite : ce qui est déjà déchiffré se lit.</summary>
    private static string Noise(string text, double shown, int step)
    {
        // Les retours à la ligne restent, pour que le bloc garde sa taille.
        return string.Join('\n', text.Split('\n').Select(line => WhisperScene.Scramble(line, shown, step)));
    }

    private static void DrawCut(Graphics g, FontFamily pixel, Font mono, Brush mist, Brush ink, double since, double t)
    {
        if (t - since < 0.25) return;
        g.FillRectangle(ink, 420, 220, 280, 84);
        WhisperScene.DrawText(g, "LINE CUT.", pixel, false, 84, Brushes.Black, 436, 289);
        g.FillRectangle(Brushes.Black, 470, 308, 318, 50);
        using var pen = new Pen(Ink, 2);
        g.DrawRectangle(pen, 471, 309, 316, 48);
        WhisperScene.DrawText(g, "NOTHING WAS KEPT.", pixel, false, 44, ink, 486, 348);
        g.FillRectangle(Brushes.Black, 470, 368, 108, 20);
        g.DrawString($"closes in {Math.Max(1, Math.Ceiling(ClosingSeconds - (t - since)))} s", mono, mist, 472, 369);
    }

    /// <summary>Le pavage de Nexus et ses lignes de balayage, dessinés une fois.</summary>
    private Bitmap Backdrop()
    {
        var image = new Bitmap(ClientSize.Width, ClientSize.Height);
        using var g = Graphics.FromImage(image);
        g.Clear(Color.Black);
        g.ScaleTransform(_scale, _scale);
        g.SmoothingMode = SmoothingMode.AntiAlias;
        using var lines = new Pen(Lines, 2);
        const float radius = 130;
        var width = radius * MathF.Sqrt(3);
        for (var row = -3; row <= 3; row++)
            for (var column = -4; column <= 4; column++)
            {
                var center = new PointF(470 + column * width + ((row & 1) != 0 ? width / 2 : 0), 285 + row * 1.5f * radius);
                for (var side = 0; side < 6; side++)
                {
                    PointF a = WhisperScene.Corner(center, radius, side), b = WhisperScene.Corner(center, radius, side + 1);
                    var shade = WhisperScene.Random(row, column, side + 9);
                    using var fill = new SolidBrush(shade > 0.86 ? Color.FromArgb(14, 16, 18) : shade > 0.55 ? Color.FromArgb(7, 8, 10) : Color.Black);
                    g.FillPolygon(fill, [center, a, b]);
                    g.DrawPolygon(lines, [center, a, b]);
                }
            }
        using var edge = new Pen(Edge, 1);
        g.DrawLine(edge, 320, 0, 320, 570);
        using var scan = new SolidBrush(Color.FromArgb(12, 255, 255, 255));
        for (var y = 0; y < 570; y += 4) g.FillRectangle(scan, 0, y, 940, 1);
        return image;
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _timer.Dispose();
            _back.Dispose();
            _input.Font.Dispose();
        }
        base.Dispose(disposing);
    }
}

/// <summary>L'ouverture : l'écran se déchire, les triangles arrivent, INCOMING LINE. Elle ne prend ni le clavier ni la souris.</summary>
internal sealed class CipherOpening : Form
{
    private const double Length = 1.7;
    private const int WsExTransparent = 0x20;
    private const int WsExToolWindow = 0x80;
    private const int WsExLayered = 0x80000;
    private const int WsExNoActivate = 0x08000000;

    private readonly WhisperScene _scene;
    private readonly FontFamily _pixel;
    private readonly Stopwatch _clock = Stopwatch.StartNew();
    private readonly System.Windows.Forms.Timer _timer = new() { Interval = 30 };

    public CipherOpening(Rectangle bounds, CipherChat chat, FontFamily pixel)
    {
        _scene = new WhisperScene(MessageBoxCommand.Capture(bounds), "", pixel);
        _pixel = pixel;
        FormBorderStyle = FormBorderStyle.None;
        StartPosition = FormStartPosition.Manual;
        Bounds = bounds;
        TopMost = true;
        ShowInTaskbar = false;
        BackColor = Color.Black;
        DoubleBuffered = true;
        _timer.Tick += (_, _) =>
        {
            if (chat.Closed || _clock.Elapsed.TotalSeconds > Length) Close();
            else Invalidate();
        };
        Shown += (_, _) =>
        {
            _clock.Restart(); // Préparer les images a pris du temps.
            _timer.Start();
        };
    }

    protected override bool ShowWithoutActivation => true;

    /// <summary>Les clics passent au travers.</summary>
    protected override CreateParams CreateParams
    {
        get
        {
            var values = base.CreateParams;
            values.ExStyle |= Native.WsExTopMost | WsExTransparent | WsExToolWindow | WsExLayered | WsExNoActivate;
            return values;
        }
    }

    protected override void OnHandleCreated(EventArgs e)
    {
        base.OnHandleCreated(e);
        Native.SetLayeredWindowAttributes(Handle, 0, 255, 2); // Opaque : sans cet appel, Windows ne montre rien.
    }

    protected override void OnPaintBackground(PaintEventArgs e) { } // La scène couvre tout.

    protected override void OnPaint(PaintEventArgs e) => _scene.DrawCenter(e.Graphics, _clock.Elapsed.TotalSeconds, Length, DrawLine);

    private void DrawLine(Graphics g, float u)
    {
        var state = g.Save();
        g.TranslateTransform(Width / 2f, Height / 2f);
        g.ScaleTransform(u * 1.5f, u * 1.5f); // La maquette est en 1280 × 720.
        g.SmoothingMode = SmoothingMode.AntiAlias;
        g.TextRenderingHint = TextRenderingHint.AntiAlias;
        using var ink = new SolidBrush(Color.FromArgb(0xf1, 0xf3, 0xf4));
        using var mist = new SolidBrush(Color.FromArgb(0xa3, 0xac, 0xb2));
        using var bar = new SolidBrush(Color.FromArgb(0x4c, 0x52, 0x57));
        using var mono = new Font("Consolas", 16, GraphicsUnit.Pixel);
        using var middle = new StringFormat { Alignment = StringAlignment.Center };
        var t = _clock.Elapsed.TotalSeconds;
        var step = (int)(t * 12);
        CipherSkull.Draw(g, ink, -124, -250, 15.5f, step, 1.1f);
        g.FillRectangle(ink, -177, 32, 340, 69);
        WhisperScene.DrawText(g, WhisperScene.Scramble("INCOMING LINE", WhisperScene.Part(t, 0.4, 0.75), step), _pixel, false, 66, Brushes.Black, -161, 87);
        g.FillRectangle(bar, 172, 32, 9, 69);
        g.FillRectangle(bar, 187, 32, 3, 69);
        g.DrawString("from Anonymous", mono, mist, 0, 114, middle);
        g.Restore(state);
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _timer.Dispose();
            _scene.Dispose();
        }
        base.Dispose(disposing);
    }
}

/// <summary>La tête de SEC_CHAT, en gros pixels : des lignes décalées, et la moitié droite qui se défait.</summary>
internal static class CipherSkull
{
    private static readonly string[] Rows =
    [
        "..############..", ".##############.", "################", "################",
        "##....####....##", "##....####....##", "##....####....##", "###..##..##..###",
        "#######..#######", ".##############.", "..############..", "..##.##..##.##..",
        "..##.##..##.##..", "..##............", "..#.............", "................",
    ];

    /// <param name="p">Le côté d'un pixel de la tête.</param>
    /// <param name="seed">Un autre nombre, un autre désordre.</param>
    /// <param name="broken">0 : entière ; plus haut, plus défaite.</param>
    public static void Draw(Graphics g, SolidBrush ink, float x, float y, float p, int seed, float broken)
    {
        using var brush = new SolidBrush(ink.Color);
        for (var row = 0; row < Rows.Length; row++)
        {
            var shift = row switch { 4 or 5 => -1.6f, 8 => 2.2f, 11 => -0.9f, _ => 0 } * broken;
            for (var i = 0; i < 64; i++) // Chaque pixel est fait de quatre petits carrés.
            {
                float column = i / 2 * 0.5f, half = i % 2 * 0.5f;
                if (Rows[row][(int)column] != '#') continue;
                var loose = Math.Max(0, (column - 8.5f) / 8) * broken;
                double Roll(int n) => WhisperScene.Random(seed * 64 + row, i, n);
                if (Roll(1) < loose * 0.75) continue;
                var dx = shift + (Roll(2) < loose ? (float)Roll(3) * 2.2f * loose : 0);
                brush.Color = Color.FromArgb((int)(255 * Math.Clamp(1 - 0.62 * loose * Roll(4), 0.2, 1)), ink.Color);
                g.FillRectangle(brush, x + (column + dx) * p, y + (row + half) * p, p * 0.42f, p * 0.42f);
            }
        }
    }
}
