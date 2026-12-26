using System.Collections.Concurrent;
using System.Security.Cryptography;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// Une discussion SEC_CHAT : ce qui arrive du téléphone, ce que le PC a écrit et que le téléphone n'a pas
/// encore reçu. La fenêtre (CipherForm) lit et écrit ici. Rien ne va sur le disque ni dans le journal.
/// </summary>
internal sealed class CipherChat
{
    public const int TextMaxChars = 2000;
    private const int BatchMax = 20;
    private static readonly TimeSpan WaitFor = TimeSpan.FromSeconds(20);
    /// <summary>Sans nouvelle du téléphone, il ne reviendra pas : la ligne est coupée.</summary>
    private static readonly TimeSpan PhoneLimit = TimeSpan.FromMinutes(2);

    private static readonly Lock Gate = new();
    /// <summary>La dernière discussion, même fermée : le téléphone doit encore recevoir la fin.</summary>
    private static CipherChat? _current;

    private readonly string _phoneKey;
    private readonly CipherLine _line;
    private readonly List<(long N, string Sealed)> _outgoing = [];
    private TaskCompletionSource _news = new(TaskCreationOptions.RunContinuationsAsynchronously);
    private DateTime _seen = DateTime.UtcNow;

    public string Id { get; } = Guid.NewGuid().ToString();
    public string PhoneName { get; }
    /// <summary>Les messages du téléphone que la fenêtre n'a pas encore montrés.</summary>
    public ConcurrentQueue<string> Incoming { get; } = new();
    public volatile bool Closed;
    /// <summary>Le même téléphone a rouvert une ligne : cette fenêtre laisse sa place à l'autre.</summary>
    public volatile bool Replaced;

    private CipherChat(string deviceId, string phoneKey, string phoneName, string offer)
    {
        using var identity = CipherIdentity.Load();
        _phoneKey = phoneKey;
        PhoneName = phoneName;
        _line = new CipherLine(identity, deviceId, phoneKey, offer, Id);
    }

    public static object Open(string deviceId, string phoneKey, string phoneName, string offer)
    {
        if (SessionInfoCommand.IsLocked()) throw new CommandError("SESSION_LOCKED", "The PC is locked: nobody can answer.");
        CipherChat chat;
        lock (Gate)
        {
            if (_current is { Closed: false } busy)
            {
                if (busy._phoneKey != phoneKey) throw new CommandError("CHAT_BUSY", "Another phone is already talking to this PC.");
                busy.Replaced = true;
                busy.Close();
            }
            try
            {
                chat = new CipherChat(deviceId, phoneKey, phoneName, offer);
            }
            catch (CryptographicException)
            {
                throw CommandError.InvalidParameter("offer is not a valid key.");
            }
            _current = chat;
        }
        CipherForm.Show(chat);
        return new { chat = chat.Id, key = chat._line.Key, ephemeral = chat._line.Ephemeral, signature = chat._line.Signature };
    }

    /// <summary>La discussion de ce téléphone, ouverte ou tout juste fermée.</summary>
    public static CipherChat Of(string id, string phoneKey)
    {
        lock (Gate)
        {
            if (_current is not { } chat || chat.Id != id || chat._phoneKey != phoneKey) throw Gone();
            chat._seen = DateTime.UtcNow;
            return chat;
        }
    }

    /// <summary>Ce que le PC a écrit après le message « after » ; attend un peu s'il n'y a rien.</summary>
    public async Task<object> WaitAsync(long after, CancellationToken cancel)
    {
        var until = DateTime.UtcNow + WaitFor;
        while (true)
        {
            Task news;
            lock (Gate)
            {
                _seen = DateTime.UtcNow;
                // « after » : le téléphone a bien reçu tout ce qui précède
                _outgoing.RemoveAll(message => message.N <= after);
                if (_outgoing.Count > 0 || Closed || _seen >= until)
                    return new { messages = _outgoing.Take(BatchMax).Select(message => new { n = message.N, @sealed = message.Sealed }).ToArray(), closed = Closed };
                news = _news.Task;
            }
            await Task.WhenAny(news, Task.Delay(until - DateTime.UtcNow is { Ticks: > 0 } left ? left : TimeSpan.Zero, cancel));
            cancel.ThrowIfCancellationRequested();
        }
    }

    /// <summary>Un message du téléphone.</summary>
    public object Receive(long n, string @sealed)
    {
        lock (Gate)
        {
            if (Closed) throw Gone();
            try
            {
                if (_line.Open(n, @sealed) is { } text) Incoming.Enqueue(text.Length > TextMaxChars ? text[..TextMaxChars] : text);
            }
            catch (CryptographicException)
            {
                Log.Error("cipher: a message was changed or lost on the way, the line is cut.");
                Close();
                throw Gone();
            }
            return new { n };
        }
    }

    /// <summary>Un message de la personne au PC. Faux si la ligne est coupée.</summary>
    public bool Send(string text)
    {
        lock (Gate)
        {
            if (Closed) return false;
            _outgoing.Add(_line.Seal(text));
            Wake();
            return true;
        }
    }

    /// <summary>Coupe la ligne : les clés sont effacées, le téléphone l'apprend à sa prochaine lecture.</summary>
    public void Close()
    {
        lock (Gate)
        {
            if (Closed) return;
            Closed = true;
            _line.Dispose();
            Wake();
        }
    }

    /// <summary>Le téléphone est parti depuis trop longtemps.</summary>
    public bool PhoneLost
    {
        get { lock (Gate) return DateTime.UtcNow - _seen > PhoneLimit; }
    }

    private void Wake()
    {
        _news.TrySetResult();
        _news = new(TaskCreationOptions.RunContinuationsAsynchronously);
    }

    private static CommandError Gone() => new("CHAT_CLOSED", "This chat is closed.");
}

/// <summary>Les quatre commandes de SEC_CHAT. Elles ont besoin de savoir quel téléphone les a signées.</summary>
internal sealed class CipherCommand(string id) : ICommand
{
    private string _deviceId = "", _phoneKey = "", _phoneName = "";

    public string Id => id;

    public static IEnumerable<CipherCommand> All() =>
        new[] { CommandIds.Cipher, CommandIds.CipherWait, CommandIds.CipherSend, CommandIds.CipherClose }.Select(id => new CipherCommand(id));

    /// <summary>La même commande, pour ce téléphone.</summary>
    public CipherCommand For(string deviceId, string phoneKey, string phoneName) =>
        new(id) { _deviceId = deviceId, _phoneKey = phoneKey, _phoneName = phoneName };

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        switch (id)
        {
            case CommandIds.Cipher:
                return CipherChat.Open(_deviceId, _phoneKey, _phoneName, Need(Parameters.Read(parameters, "offer"), "offer", 200));
            case CommandIds.CipherWait:
                var wait = Parameters.Read(parameters, "chat", "after");
                return await Chat(wait).WaitAsync(Number(wait, "after"), cancel);
            case CommandIds.CipherSend:
                var send = Parameters.Read(parameters, "chat", "n", "sealed");
                return Chat(send).Receive(Number(send, "n"), Need(send, "sealed", 8100));
            default:
                Chat(Parameters.Read(parameters, "chat")).Close();
                return new { closed = true };
        }
    }

    private CipherChat Chat(Parameters read) => CipherChat.Of(Need(read, "chat", 40), _phoneKey);

    private static string Need(Parameters read, string name, int max) =>
        read.OptionalText(name, max) ?? throw CommandError.InvalidParameter($"{name} is required.");

    private static long Number(Parameters read, string name) =>
        long.TryParse(Need(read, name, 9), System.Globalization.NumberStyles.None, System.Globalization.CultureInfo.InvariantCulture, out var value)
            ? value : throw CommandError.InvalidParameter($"{name} must be a whole number.");
}
