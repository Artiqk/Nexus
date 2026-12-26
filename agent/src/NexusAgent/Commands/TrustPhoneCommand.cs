using System.Drawing;
using System.Drawing.Text;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Text.Json;
using System.Windows.Forms;

namespace Nexus.Agent.Commands;

/// <summary>
/// trust_phone : ce PC connaît-il ce téléphone ? Avec « name », et s'il est inconnu, ouvre la
/// fenêtre d'approbation et attend le choix. C'est ici que naît la confiance : seul quelqu'un
/// devant le PC peut approuver, en comparant le code avec celui du téléphone.
/// </summary>
internal sealed class TrustPhoneCommand(SignedCommands phones, string key) : ICommand
{
    /// <summary>Au-delà, sans aucune approbation : un serveur piraté ne doit pas pouvoir couvrir l'écran de fenêtres.</summary>
    private const int MaxRefusals = 3;
    private static readonly TimeSpan RefusalsWindow = TimeSpan.FromMinutes(10);
    private static readonly SemaphoreSlim OneWindow = new(1, 1);
    private static readonly Queue<DateTime> Refusals = new(); // protégé par OneWindow

    public string Id => CommandIds.TrustPhone;

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var name = Parameters.Read(parameters, "name").OptionalText("name", 60);
        if (name is null || phones.IsTrusted(key)) return new { approved = phones.IsTrusted(key) };
        name = string.Concat(name.Where(c => !char.IsControl(c)));

        if (!await OneWindow.WaitAsync(0, cancel)) throw new CommandError("APPROVAL_BUSY", "This PC is already asking about a phone.");
        try
        {
            while (Refusals.TryPeek(out var oldest) && DateTime.UtcNow - oldest > RefusalsWindow) Refusals.Dequeue();
            if (Refusals.Count >= MaxRefusals) throw new CommandError("APPROVAL_BLOCKED", "Too many requests refused. Try again in 10 minutes.");

            Log.Info($"A phone asks for approval: {name}, code {SignedCommands.CodeOf(key)}.");
            var choice = await ApprovalForm.AskAsync(name, SignedCommands.CodeOf(key));
            if (choice != ApprovalChoice.Approved)
            {
                Refusals.Enqueue(DateTime.UtcNow);
                Log.Info($"Phone not approved ({choice}).");
                throw choice == ApprovalChoice.NoAnswer
                    ? new CommandError("APPROVAL_TIMEOUT", "Nobody answered on the PC.")
                    : new CommandError("PHONE_REFUSED", "The phone was refused on the PC.");
            }
            phones.Trust(key, name);
            Refusals.Clear();
            Log.Info($"Phone approved: {name}.");
            return new { approved = true };
        }
        finally
        {
            OneWindow.Release();
        }
    }
}

internal enum ApprovalChoice { Refused, Approved, NoAnswer }

/// <summary>
/// La fenêtre d'approbation (maquette signed-v1). Elle ne prend pas le clavier, et rien n'est
/// présélectionné : Entrée n'approuve jamais. Les boutons s'activent après une seconde, pour
/// qu'un clic déjà parti ne choisisse pas à la place de l'utilisateur.
/// </summary>
internal sealed class ApprovalForm : Form
{
    private const int AnswerMs = 120_000;
    private const int ButtonsDelayMs = 1000;
    private const float BaseDpi = 96f;
    private static readonly Color White = Color.FromArgb(0xf1, 0xf3, 0xf4);
    private static readonly Color Grey = Color.FromArgb(0xa3, 0xac, 0xb2);
    private static readonly Color Edge = Color.FromArgb(0x54, 0x5c, 0x62);

    private readonly string _name;
    private readonly string _code;
    private readonly float _scale;
    private readonly PrivateFontCollection _pixel = LoadPixel();
    private readonly System.Windows.Forms.Timer _answer = new() { Interval = AnswerMs };
    private readonly System.Windows.Forms.Timer _enable = new() { Interval = ButtonsDelayMs };
    private readonly Font _text;
    private ApprovalChoice _choice = ApprovalChoice.Refused;

    /// <summary>Montre la fenêtre sur son propre fil (STA) et rend le choix une fois fermée.</summary>
    public static Task<ApprovalChoice> AskAsync(string name, string code)
    {
        var done = new TaskCompletionSource<ApprovalChoice>(TaskCreationOptions.RunContinuationsAsynchronously);
        var thread = new Thread(() =>
        {
            try
            {
                using var form = new ApprovalForm(name, code);
                Application.Run(form);
                done.SetResult(form._choice);
            }
            catch (Exception error)
            {
                // Une exception sur ce fil arrêterait tout l'agent : elle devient l'échec de la commande.
                done.TrySetException(error);
            }
        })
        {
            IsBackground = true, // La fenêtre ne doit pas empêcher l'agent de s'arrêter.
            Name = "approval",
        };
        thread.SetApartmentState(ApartmentState.STA);
        thread.Start();
        return done.Task;
    }

    private ApprovalForm(string name, string code)
    {
        _name = name;
        _code = code;
        _scale = DeviceDpi / BaseDpi;
        _text = new Font("Segoe UI Semibold", 16 * _scale, GraphicsUnit.Pixel);
        Text = "Nexus";
        AccessibleDescription = $"{name} asks to control this PC. Code of the phone: {code}";
        AutoScaleMode = AutoScaleMode.None;
        FormBorderStyle = FormBorderStyle.FixedDialog;
        MaximizeBox = MinimizeBox = false;
        StartPosition = FormStartPosition.CenterScreen;
        ClientSize = new Size(Px(560), Px(372));
        BackColor = Color.Black;
        TopMost = true;
        DoubleBuffered = true;

        var refuse = Choice("Refuse", 28, Color.Black, White, ApprovalChoice.Refused);
        var approve = Choice("Approve", 286, White, Color.Black, ApprovalChoice.Approved);
        _enable.Tick += (_, _) =>
        {
            _enable.Stop();
            refuse.Enabled = approve.Enabled = true;
        };
        _answer.Tick += (_, _) =>
        {
            _choice = ApprovalChoice.NoAnswer;
            Close();
        };
        Shown += (_, _) =>
        {
            _enable.Start();
            _answer.Start();
        };
    }

    /// <summary>S'ouvre sans prendre le clavier à la fenêtre en cours.</summary>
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

    private int Px(float value) => (int)Math.Round(value * _scale);

    private Button Choice(string label, int x, Color back, Color ink, ApprovalChoice choice)
    {
        var button = new Button
        {
            Text = label,
            Font = _text,
            Bounds = new Rectangle(Px(x), Px(302), Px(246), Px(44)),
            BackColor = back,
            ForeColor = ink,
            FlatStyle = FlatStyle.Flat,
            Enabled = false,
        };
        button.FlatAppearance.BorderColor = back == White ? White : Edge;
        button.Click += (_, _) =>
        {
            _choice = choice;
            Close();
        };
        Controls.Add(button);
        return button;
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.TextRenderingHint = TextRenderingHint.AntiAliasGridFit;
        using var white = new SolidBrush(White);
        using var grey = new SolidBrush(Grey);
        using var edge = new Pen(Edge, 1.5f * _scale);
        using var tag = new Font(_pixel.Families[0], 26 * _scale, GraphicsUnit.Pixel);
        using var big = new Font(_pixel.Families[0], 56 * _scale, GraphicsUnit.Pixel);
        using var small = new Font("Segoe UI", 13 * _scale, GraphicsUnit.Pixel);
        using var caption = new Font("Consolas", 11 * _scale, GraphicsUnit.Pixel);
        using var middle = new StringFormat { Alignment = StringAlignment.Center, LineAlignment = StringAlignment.Center, FormatFlags = StringFormatFlags.NoWrap };
        using var cut = new StringFormat { FormatFlags = StringFormatFlags.NoWrap, Trimming = StringTrimming.EllipsisCharacter };

        var label = new RectangleF(Px(28), Px(24), Px(138), Px(30));
        g.FillRectangle(white, label);
        g.DrawString(@"\\NEW_PHONE", tag, Brushes.Black, label, middle);
        g.DrawString($"“{_name}” asks to control this PC.", _text, white, new RectangleF(Px(25), Px(68), Px(510), Px(24)), cut);
        g.DrawString("Approve only if your phone shows this same code:", _text, white, Px(25), Px(92));

        g.DrawRectangle(edge, Px(28), Px(130), Px(504), Px(108));
        g.DrawString("C O D E   O F   T H E   P H O N E", caption, grey, new RectangleF(Px(28), Px(140), Px(504), Px(20)), middle);
        g.DrawString(_code, big, white, new RectangleF(Px(28), Px(164), Px(504), Px(64)), middle);
        g.DrawString("A hacked server can fake the name, but not the code. Check all four groups.", small, grey, Px(25), Px(256));
    }

    /// <summary>La police des titres de Nexus, embarquée dans l'agent.</summary>
    internal static PrivateFontCollection LoadPixel()
    {
        using var stream = Assembly.GetExecutingAssembly().GetManifestResourceStream("Nexus.Agent.jersey10.ttf")!;
        var bytes = new byte[stream.Length];
        stream.ReadExactly(bytes);
        // Windows lit la police à cet endroit tant qu'elle sert : la mémoire n'est rendue qu'à l'arrêt de l'agent.
        var memory = Marshal.AllocCoTaskMem(bytes.Length);
        Marshal.Copy(bytes, 0, memory, bytes.Length);
        var fonts = new PrivateFontCollection();
        fonts.AddMemoryFont(memory, bytes.Length);
        return fonts;
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _answer.Dispose();
            _enable.Dispose();
            _text.Dispose();
            _pixel.Dispose();
        }
        base.Dispose(disposing);
    }
}
