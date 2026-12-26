using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.Drawing.Text;
using System.Text.RegularExpressions;

namespace Nexus.Agent.Commands;

/// <summary>
/// Le dessin de WHISPER sur un écran, sans fenêtre : l'image de l'écran se déchire, les triangles de
/// Nexus la mangent depuis le centre, et le message arrive en gros blocs, le dernier en rouge.
/// Aucun éclair plein écran répété (épilepsie photosensible) : ne pas en ajouter.
/// </summary>
internal sealed class WhisperScene : IDisposable
{
    /// <summary>Durée de la fermeture : l'écran d'origine revient en se recollant.</summary>
    public const double ClosingSeconds = 0.55;
    private const double TextAt = 1.45;
    /// <summary>Les tranches et les lettres brouillées changent 12 fois par seconde.</summary>
    private const int StepsPerSecond = 12;
    private const string Noise = "#/\\<>[]{}=+*%01XN";

    private static readonly Color Ink = Color.FromArgb(241, 243, 244);
    private static readonly Color Edge = Color.FromArgb(34, 39, 43);
    private static readonly Color Steel = Color.FromArgb(52, 58, 63);
    private static readonly Color Mist = Color.FromArgb(163, 172, 178);

    private readonly record struct Triangle(PointF[] Points, double Distance, Color Fill);
    private readonly record struct Line(string Text, int Sentence, float Width);

    private readonly int _w, _h;
    /// <summary>1 sur un écran 1920 × 1080 : toutes les mesures en dépendent.</summary>
    private readonly float _u;
    private readonly Bitmap _desk, _grey, _grid, _frame;
    private readonly TextureBrush _scan;
    private readonly List<Triangle> _triangles;
    private readonly FontFamily _family;
    private readonly bool _bold;
    private readonly List<Line> _lines;
    private readonly float _size;
    private readonly double _step;

    /// <param name="desk">L'image de l'écran ; la scène la libère.</param>
    /// <param name="pixel">La police Jersey 10.</param>
    public WhisperScene(Bitmap desk, string text, FontFamily pixel)
    {
        _desk = desk;
        (_w, _h) = (desk.Width, desk.Height);
        _u = Math.Min(_w / 1920f, _h / 1080f);
        text = text.ToUpperInvariant().Replace("Œ", "OE").Replace('\u202F', ' ');
        // Jersey 10 n'a que l'alphabet latin : tout le message passe en Segoe UI s'il lui manque une lettre.
        _bold = !text.All(InPixelFont);
        _family = _bold ? new FontFamily("Segoe UI") : pixel;
        (_lines, _size) = Layout(text);
        _step = Math.Min(0.75, 3.0 / Math.Max(1, _lines.Count));

        _grey = Grey(desk);
        _frame = new Bitmap(_w, _h, PixelFormat.Format32bppPArgb);
        _scan = Scan();
        _triangles = Triangles();
        _grid = new Bitmap(_w, _h, PixelFormat.Format32bppPArgb);
        using var g = Graphics.FromImage(_grid);
        DrawGrid(g, 1);
    }

    /// <summary>Le message est affiché en entier : une touche peut fermer.</summary>
    public double ReadableAt => TextAt + _lines.Count * _step + 0.6;

    /// <summary>La bande du bas, la seule qui bouge une fois le message affiché.</summary>
    public Rectangle Footer => Rectangle.FromLTRB(0, (int)(_h - 130 * _u), _w, _h);

    /// <summary>Vrai si seule la bande du bas a changé depuis l'image précédente.</summary>
    public bool OnlyFooter(double t) => t > ReadableAt + 0.1 && !Glitch(t) && !Glitch(t - 0.15);

    /// <param name="closing">Secondes depuis le début de la fermeture, ou null.</param>
    public void Draw(Graphics screen, Rectangle clip, double t, double? closing)
    {
        var step = (int)(t * StepsPerSecond);
        using (var g = Graphics.FromImage(_frame))
        {
            g.SetClip(clip);
            g.InterpolationMode = InterpolationMode.NearestNeighbor;
            g.PixelOffsetMode = PixelOffsetMode.Half;
            if (closing is { } since) Tear(g, _desk, step, 0.6 * (1 - since / ClosingSeconds));
            else if (t < TextAt) DrawOpening(g, t, step);
            else
            {
                g.DrawImage(_grid, new Rectangle(0, 0, _w, _h), 0, 0, _w, _h, GraphicsUnit.Pixel);
                DrawMessage(g, t, step);
            }
            g.FillRectangle(_scan, clip);
        }
        screen.InterpolationMode = InterpolationMode.NearestNeighbor;
        screen.PixelOffsetMode = PixelOffsetMode.Half;
        screen.CompositingMode = CompositingMode.SourceCopy;
        screen.DrawImage(_frame, clip, clip.X, clip.Y, clip.Width, clip.Height, GraphicsUnit.Pixel);
        if (closing is null && Glitch(t)) Shift(screen, step);
    }

    /// <summary>
    /// L'ouverture de SEC_CHAT : la même déchirure, et des triangles qui ne prennent que le centre, puis
    /// se referment. <paramref name="center"/> dessine par-dessus, avec l'échelle de l'écran.
    /// </summary>
    public void DrawCenter(Graphics screen, double t, double length, Action<Graphics, float> center)
    {
        var step = (int)(t * StepsPerSecond);
        var leaving = Part(t, length - 0.35, length);
        using (var g = Graphics.FromImage(_frame))
        {
            g.InterpolationMode = InterpolationMode.NearestNeighbor;
            g.PixelOffsetMode = PixelOffsetMode.Half;
            Tear(g, leaving > 0 ? _desk : _grey, step, 0.6 * (1 - leaving));
            DrawGrid(g, 0.42 * Part(t, 0.05, 0.6) * (1 - leaving));
            if (t > 0.35 && leaving < 0.3) center(g, _u);
            g.FillRectangle(_scan, 0, 0, _w, _h);
        }
        screen.CompositingMode = CompositingMode.SourceCopy;
        screen.DrawImageUnscaled(_frame, 0, 0);
    }

    private void DrawOpening(Graphics g, double t, int step)
    {
        var p = Part(t, 0, 1.1);
        if (p < 0.3) Tear(g, _desk, step, 0.25 + p);
        else Tear(g, _grey, step, 0.35 + p * 0.5);
        using var shade = new SolidBrush(Color.FromArgb((int)(p * 115), 0, 0, 0));
        g.FillRectangle(shade, 0, 0, _w, _h);
        DrawGrid(g, Part(t, 0.55, 1.4));
    }

    private void DrawMessage(Graphics g, double t, int step)
    {
        using var ink = new SolidBrush(Ink);
        using var steel = new SolidBrush(Steel);
        g.SmoothingMode = SmoothingMode.AntiAlias;
        float height = _size * 0.9f, gap = _size * 0.1f, pad = _size * 0.175f;
        var y = (_h - _lines.Count * (height + gap) + gap) / 2;
        var last = _lines.Count > 0 ? _lines[^1].Sentence : 0;
        for (var i = 0; i < _lines.Count; i++, y += height + gap)
        {
            var at = TextAt + i * _step;
            if (t < at) break;
            var line = _lines[i];
            var x = (line.Sentence % 2 == 0 ? 150 : 250) * _u;
            if (t < at + 0.35) x += (float)(Random(step, i, 8) - 0.5) * 60 * _u; // Le bloc tremble en arrivant.
            var width = (float)((line.Width + 2 * pad) * (1 - Math.Pow(1 - Part(t, at, at + 0.22), 3)));
            g.FillRectangle(last > 0 && line.Sentence == last ? Brushes.Red : ink, x, y, width, height);
            g.FillRectangle(steel, x + width + 14 * _u, y, 10 * _u, height);
            g.FillRectangle(steel, x + width + 34 * _u, y, 4 * _u, height);

            var clip = g.Save();
            g.IntersectClip(new RectangleF(x, y, width, height));
            DrawText(g, Scramble(line.Text, Part(t, at + 0.1, at + 0.55), step), _family, _bold, _size, Brushes.Black, x + pad, y + height / 2 + _size * 0.31f);
            g.Restore(clip);
        }

        for (var i = 0; i < 7; i++)
        {
            float s = 38 * _u, x = _w - 420 * _u + i * s, top = _h - 120 * _u;
            g.FillPolygon((int)(t * 10) % 7 == i ? ink : steel, new PointF[] { new(x, top + s), new(x + s * 0.45f, top), new(x + s * 0.75f, top), new(x + s * 0.3f, top + s) });
        }
        if (t < ReadableAt) return;
        using var mist = new SolidBrush(Mist);
        using var mono = new FontFamily(GenericFontFamilies.Monospace);
        DrawText(g, t % 1 < 0.5 ? "press any key _" : "press any key", mono, false, 24 * _u, mist, 150 * _u, _h - 90 * _u);
    }

    /// <summary>Un bloc vient d'arriver, puis un rappel toutes les 5 s.</summary>
    private bool Glitch(double t)
    {
        if (t < TextAt) return false;
        var line = (int)((t - TextAt) / _step);
        return line < _lines.Count ? t - TextAt - line * _step < 0.25 : t > ReadableAt && (t - ReadableAt) % 5 > 4.75;
    }

    /// <summary>Quelques tranches de l'image, décalées.</summary>
    private void Shift(Graphics g, int step)
    {
        for (var i = 0; i < 9; i++)
        {
            var y = (int)(Random(step, i, 31) * _h);
            var height = Math.Min(_h - y, (int)((6 + Random(step, i, 32) * 46) * _u) + 1);
            var dx = (int)((Random(step, i, 33) - 0.5) * 340 * _u);
            g.DrawImage(_frame, new Rectangle(dx, y, _w, height), 0, y, _w, height, GraphicsUnit.Pixel);
        }
    }

    /// <summary>L'image coupée en tranches ; <paramref name="amount"/> (0 à 1) : combien bougent, et de combien.</summary>
    private void Tear(Graphics g, Bitmap image, int step, double amount)
    {
        for (int y = 0, i = 0; y < _h; i++)
        {
            var height = Math.Min(_h - y, (int)((8 + Math.Pow(Random(step, i, 0), 2) * 130) * _u) + 1);
            var dx = Random(step, i, 1) < amount ? (int)((Random(step, i, 2) - 0.5) * 900 * amount * _u) : 0;
            g.DrawImage(image, new Rectangle(dx, y, _w, height), 0, y, _w, height, GraphicsUnit.Pixel);
            // Ce qui sort d'un côté rentre de l'autre.
            if (dx != 0) g.DrawImage(image, new Rectangle(dx > 0 ? dx - _w : dx + _w, y, _w, height), 0, y, _w, height, GraphicsUnit.Pixel);
            y += height;
        }
    }

    /// <summary>La trame de Nexus : chaque triangle passe au blanc puis au noir, du centre vers les bords.</summary>
    private void DrawGrid(Graphics g, double progress)
    {
        using var brush = new SolidBrush(Ink);
        using var pen = new Pen(Edge, 3 * _u);
        foreach (var triangle in _triangles)
        {
            var v = (progress * 1.3 - triangle.Distance) / 0.09;
            if (v <= 0 && progress < 1) continue;
            var white = v < 1 && progress < 1;
            brush.Color = white ? Ink : triangle.Fill;
            g.FillPolygon(brush, triangle.Points);
            if (!white) g.DrawPolygon(pen, triangle.Points);
        }
    }

    private List<Triangle> Triangles()
    {
        var radius = 250 * _u;
        var reach = Math.Sqrt((double)_w * _w + (double)_h * _h) / 2 + radius;
        var width = radius * MathF.Sqrt(3);
        int rows = (int)(_h / radius / 3) + 2, columns = (int)(_w / width / 2) + 2;
        var found = new List<Triangle>();
        for (var row = -rows; row <= rows; row++)
            for (var column = -columns; column <= columns; column++)
            {
                var center = new PointF(_w / 2f + column * width + ((row & 1) != 0 ? width / 2 : 0), _h / 2f + row * 1.5f * radius);
                for (var side = 0; side < 6; side++)
                {
                    PointF a = Corner(center, radius, side), b = Corner(center, radius, side + 1);
                    double dx = (center.X + a.X + b.X) / 3 - _w / 2f, dy = (center.Y + a.Y + b.Y) / 3 - _h / 2f;
                    var shade = Random(row, column, side + 9);
                    var fill = shade > 0.86 ? Color.FromArgb(14, 16, 18) : shade > 0.55 ? Color.FromArgb(7, 8, 10) : Color.Black;
                    found.Add(new([center, a, b], Math.Sqrt(dx * dx + dy * dy) / reach + Random(row, column, side) * 0.2, fill));
                }
            }
        return found;
    }

    internal static PointF Corner(PointF center, float radius, int side)
    {
        var angle = (-90 + 60 * side) * MathF.PI / 180;
        return new(center.X + radius * MathF.Cos(angle), center.Y + radius * MathF.Sin(angle));
    }

    /// <summary>La plus grande taille où tout le message tient, une phrase par bloc.</summary>
    private (List<Line> Lines, float Size) Layout(string text)
    {
        var sentences = Regex.Split(text, @"(?<=[.!?…])\s+|[\r\n]+").Where(part => !string.IsNullOrWhiteSpace(part)).Select(part => part.Trim()).ToArray();
        var smallest = 36 * _u;
        for (var size = 256 * _u; size >= smallest; size *= 0.95f)
            if (Wrap(sentences, size) is { } lines) return (lines, size);
        // Trop de phrases très courtes : à la suite, le message tient toujours.
        for (var size = smallest; ; size *= 0.9f)
            if (Wrap([string.Join(' ', sentences)], size) is { } lines) return (lines, size);
    }

    /// <summary>Le message coupé en lignes à cette taille, ou null s'il dépasse en hauteur ou coupe un mot trop tôt.</summary>
    private List<Line>? Wrap(string[] sentences, float size)
    {
        var room = _w - 440 * _u - size * 0.35f;
        var most = (int)((_h - 300 * _u) / size);
        var small = size < 80 * _u; // Un mot plus long que la ligne (un lien) n'est coupé qu'en petit.
        var lines = new List<Line>();
        for (var i = 0; i < sentences.Length; i++)
        {
            var current = "";
            foreach (var word in sentences[i].Split((char[]?)null, StringSplitOptions.RemoveEmptyEntries))
            {
                var rest = word;
                if (current != "" && Width($"{current} {rest}", size) <= room) { current += $" {rest}"; continue; }
                if (current != "") lines.Add(new(current, i, Width(current, size)));
                while (Width(rest, size) > room)
                {
                    if (!small) return null;
                    var cut = rest.Length - 1;
                    while (cut > 1 && Width(rest[..cut], size) > room) cut--;
                    lines.Add(new(rest[..cut], i, Width(rest[..cut], size)));
                    rest = rest[cut..];
                }
                current = rest;
            }
            if (current != "") lines.Add(new(current, i, Width(current, size)));
            if (lines.Count > most) return null;
        }
        return lines;
    }

    private float Width(string text, float size)
    {
        using var path = new GraphicsPath();
        path.AddString(text, _family, (int)(_bold ? FontStyle.Bold : FontStyle.Regular), size, PointF.Empty, StringFormat.GenericTypographic);
        return path.GetBounds().Right;
    }

    /// <summary>Le texte posé sur sa ligne de base, comme dans la maquette.</summary>
    internal static void DrawText(Graphics g, string text, FontFamily family, bool bold, float size, Brush brush, float x, float baseline)
    {
        var style = bold ? FontStyle.Bold : FontStyle.Regular;
        var ascent = size * family.GetCellAscent(style) / family.GetEmHeight(style);
        using var path = new GraphicsPath();
        path.AddString(text, family, (int)style, size, new PointF(x, baseline - ascent), StringFormat.GenericTypographic);
        g.FillPath(brush, path);
    }

    internal static string Scramble(string text, double shown, int step) =>
        shown >= 1 ? text : string.Concat(text.Select((letter, i) => letter == ' ' || i < shown * text.Length ? letter : Noise[(int)(Random(step, i, 5) * Noise.Length)]));

    internal static bool InPixelFont(char letter) =>
        letter is >= ' ' and <= '~' or >= '\u00A0' and <= '\u00FF' or '\r' or '\n' or '\t' ? !"¤¦¬\u00AD±²³µ¹¼½¾".Contains(letter) : "’‘“”…–—•".Contains(letter);

    private static Bitmap Grey(Bitmap desk)
    {
        var result = new Bitmap(desk.Width, desk.Height, PixelFormat.Format32bppPArgb);
        using var g = Graphics.FromImage(result);
        using var attributes = new ImageAttributes();
        // Gris, contrasté et assombri.
        const float r = 0.146f, v = 0.492f, b = 0.05f, dark = -0.069f;
        attributes.SetColorMatrix(new ColorMatrix([[r, r, r, 0, 0], [v, v, v, 0, 0], [b, b, b, 0, 0], [0, 0, 0, 1, 0], [dark, dark, dark, 0, 1]]));
        g.DrawImage(desk, new Rectangle(0, 0, desk.Width, desk.Height), 0, 0, desk.Width, desk.Height, GraphicsUnit.Pixel, attributes);
        return result;
    }

    /// <summary>Les lignes de balayage : une ligne sombre sur quatre pixels (plus sur un grand écran).</summary>
    private TextureBrush Scan()
    {
        var pitch = Math.Max(3, (int)Math.Round(4 * _u));
        using var tile = new Bitmap(8, pitch, PixelFormat.Format32bppPArgb);
        using (var g = Graphics.FromImage(tile))
        using (var dark = new SolidBrush(Color.FromArgb(50, 0, 0, 0)))
            g.FillRectangle(dark, 0, 0, 8, Math.Max(1, (int)(pitch * 0.4f)));
        return new TextureBrush(tile);
    }

    internal static double Part(double t, double from, double to) => Math.Clamp((t - from) / (to - from), 0, 1);

    /// <summary>Un hasard fixe entre 0 et 1 : la même image pour le même instant, quel que soit l'écran.</summary>
    internal static double Random(int a, int b, int c)
    {
        unchecked
        {
            var hash = (uint)(a * 73856093 ^ b * 19349663 ^ (c + 1) * 83492791);
            hash = (hash ^ hash >> 13) * 0x5bd1e995;
            return (hash ^ hash >> 15) % 10007 / 10007.0;
        }
    }

    public void Dispose()
    {
        foreach (var image in new[] { _desk, _grey, _grid, _frame }) image.Dispose();
        _scan.Dispose();
        if (_bold) _family.Dispose();
    }
}
