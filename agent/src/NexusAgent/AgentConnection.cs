using System.Collections.Concurrent;
using System.Net;
using System.Net.WebSockets;
using System.Reflection;
using System.Text;
using System.Text.Json;
using Nexus.Agent.Commands;

namespace Nexus.Agent;

/// <summary>
/// Garde le WebSocket ouvert vers le serveur (PROTOCOLE.md, section 3) :
/// se présente avec « hello », exécute les commandes reçues, et se reconnecte après une coupure.
/// </summary>
internal sealed class AgentConnection(AgentConfig config, string token, CommandRegistry commands)
{
    private const int ProtocolVersion = 1;

    // Codes de fermeture envoyés par le serveur.
    private const int CloseReplaced = 4000;
    private const int CloseRevoked = 4001;
    private const int CloseNoHello = 4002;
    private const int CloseBadVersion = 4003;

    private static readonly TimeSpan FirstRetry = TimeSpan.FromSeconds(1);
    private static readonly TimeSpan MaxRetry = TimeSpan.FromSeconds(30);

    private static readonly string AgentVersion =
        Assembly.GetExecutingAssembly().GetName().Version?.ToString(3) ?? "0.0.0";

    // Plusieurs commandes peuvent finir en même temps : un seul envoi à la fois sur le socket.
    private readonly SemaphoreSlim _sendLock = new(1, 1);

    private readonly SignedCommands _signed = new(config);
    private readonly FileUploads _uploads = new(config, token);

    /// <summary>Les commandes en cours, par request_id : « abort » en arrête une.</summary>
    private readonly ConcurrentDictionary<string, CancellationTokenSource> _running = new(StringComparer.Ordinal);

    // Événements de session survenus hors connexion : envoyés après le prochain « hello ».
    private const int MaxPendingEvents = 20;
    private readonly Lock _eventsLock = new();
    private readonly Queue<object> _pendingEvents = new();
    private ClientWebSocket? _ready;
    /// <summary>Une connexion qui tient ce temps-là a passé « hello » : la version à l'essai marche.</summary>
    private static readonly TimeSpan HealthyAfter = TimeSpan.FromSeconds(30);
    private static readonly int SessionId = System.Diagnostics.Process.GetCurrentProcess().SessionId;

    /// <summary>
    /// Signale un événement de session (logon, lock, unlock…). Tout de suite si la connexion
    /// est prête, sinon dès le retour du serveur.
    /// </summary>
    public void ReportSession(string name)
    {
        var message = new { type = "session_event", @event = name, user = Environment.UserName, session_id = SessionId };
        ClientWebSocket? socket;
        lock (_eventsLock)
        {
            socket = _ready;
            if (socket is null)
            {
                if (_pendingEvents.Count >= MaxPendingEvents) _pendingEvents.Dequeue();
                _pendingEvents.Enqueue(message);
                return;
            }
        }
        Log.Info($"Session event: {name}.");
        _ = TrySendAsync(socket, message);
    }

    /// <summary>Tourne jusqu'à un arrêt demandé par le serveur, ou jusqu'à <paramref name="stop"/>.</summary>
    public async Task RunAsync(CancellationToken stop)
    {
        var retry = FirstRetry;
        while (!stop.IsCancellationRequested)
        {
            var outcome = await ConnectOnceAsync(stop);
            switch (outcome)
            {
                case Outcome.Stop:
                    return;
                case Outcome.Connected:
                    retry = FirstRetry; // La connexion a tenu : on repart de 1 s.
                    break;
            }

            Log.Info($"Disconnected, retrying in {retry.TotalSeconds:0} s.");
            try
            {
                await Task.Delay(retry, stop);
            }
            catch (OperationCanceledException)
            {
                return;
            }
            // Attente doublée à chaque échec, jusqu'à 30 s, pour ne pas harceler un serveur en panne.
            retry = TimeSpan.FromTicks(Math.Min(retry.Ticks * 2, MaxRetry.Ticks));
        }
    }

    private enum Outcome { Failed, Connected, Stop }

    private async Task<Outcome> ConnectOnceAsync(CancellationToken stop)
    {
        using var socket = new ClientWebSocket();
        // Le jeton voyage dans l'en-tête, jamais dans l'URL : les URL finissent dans les logs.
        socket.Options.SetRequestHeader("Authorization", $"Bearer {token}");
        socket.Options.CollectHttpResponseDetails = true; // Pour distinguer un refus 401.
        // Ping toutes les 20 s, sans réponse en 20 s la connexion est considérée morte
        // (Wi-Fi coupé, sortie de veille) et l'agent se reconnecte.
        socket.Options.KeepAliveInterval = TimeSpan.FromSeconds(20);
        socket.Options.KeepAliveTimeout = TimeSpan.FromSeconds(20);

        try
        {
            await socket.ConnectAsync(config.WebSocketUri(), stop);
        }
        catch (WebSocketException error)
        {
            if (socket.HttpStatusCode == HttpStatusCode.Unauthorized)
            {
                Log.Error("Token rejected: this device was revoked or no longer exists on the server. Pair it again.");
                return Outcome.Stop;
            }
            Log.Error($"Cannot connect to {config.Server}: {error.Message}");
            return Outcome.Failed;
        }
        catch (OperationCanceledException)
        {
            return Outcome.Stop;
        }

        Log.Info($"Connected to {config.Server} as {config.DeviceId}.");
        try
        {
            await SendAsync(socket, new
            {
                type = "hello",
                protocol_version = ProtocolVersion,
                agent_version = AgentVersion,
                hostname = Environment.MachineName,
                os = SystemDescription.WindowsVersion(),
                commands = commands.Ids.Prepend(CommandIds.TrustPhone),
                apps = config.Apps.Select(app => new { id = app.Id, name = app.Name }),
                can_abort = true,
                can_powershell = true,
            });
            object[] pending;
            lock (_eventsLock)
            {
                pending = [.. _pendingEvents];
                _pendingEvents.Clear();
                _ready = socket;
            }
            Jammer.ServerSeen(true);
            foreach (var message in pending) await SendAsync(socket, message);
            _ = ConfirmAsync(socket);
            await ReceiveLoopAsync(socket, stop);
        }
        catch (OperationCanceledException)
        {
            return Outcome.Stop;
        }
        catch (WebSocketException error)
        {
            Log.Error($"Connection lost: {error.Message}");
            return Outcome.Connected;
        }
        finally
        {
            lock (_eventsLock) _ready = null;
            Jammer.ServerSeen(false);
        }

        return HandleClose(socket.CloseStatus, socket.CloseStatusDescription);
    }

    private async Task ConfirmAsync(ClientWebSocket socket)
    {
        await Task.Delay(HealthyAfter);
        lock (_eventsLock) if (_ready != socket) return;
        Watchdog.EndTrial();
    }

    private static Outcome HandleClose(WebSocketCloseStatus? status, string? reason)
    {
        switch ((int?)status)
        {
            case CloseReplaced:
                Log.Error("Another connection of this same agent took over. Stopping.");
                return Outcome.Stop;
            case CloseRevoked:
                Log.Error("This device was revoked on the server. Deleting the token and stopping.");
                TokenStore.Delete();
                return Outcome.Stop;
            case CloseNoHello:
                Log.Error("The server did not receive hello in time. Stopping: the agent needs fixing.");
                return Outcome.Stop;
            case CloseBadVersion:
                Log.Error("The server does not support this protocol version. Stopping: update the agent.");
                return Outcome.Stop;
            default:
                Log.Info($"Connection closed by the server ({(int?)status} {reason}).");
                return Outcome.Connected;
        }
    }

    private async Task ReceiveLoopAsync(ClientWebSocket socket, CancellationToken stop)
    {
        var buffer = new byte[16 * 1024];
        using var message = new MemoryStream();
        while (socket.State == WebSocketState.Open)
        {
            var part = await socket.ReceiveAsync(buffer, stop);
            if (part.MessageType == WebSocketMessageType.Close)
            {
                // Répondre à la fermeture pour la terminer proprement.
                if (socket.State == WebSocketState.CloseReceived)
                    await socket.CloseOutputAsync(WebSocketCloseStatus.NormalClosure, null, CancellationToken.None);
                return;
            }

            message.Write(buffer, 0, part.Count);
            if (message.Length > Limits.MessageMaxBytes)
            {
                await socket.CloseAsync(WebSocketCloseStatus.MessageTooBig, "message too big", CancellationToken.None);
                return;
            }
            if (!part.EndOfMessage) continue;

            var bytes = message.ToArray();
            message.SetLength(0);
            if (part.MessageType == WebSocketMessageType.Text) Dispatch(socket, bytes, stop);
        }
    }

    /// <summary>Lance la commande sans attendre sa fin : d'autres peuvent arriver pendant ce temps.</summary>
    private void Dispatch(ClientWebSocket socket, byte[] bytes, CancellationToken stop)
    {
        string? requestId;
        JsonElement message;
        try
        {
            using var document = JsonDocument.Parse(bytes);
            var root = document.RootElement;
            if (root.ValueKind != JsonValueKind.Object || Text(root, "type") is not ("command" or "upload" or "abort")) return; // Rien d'autre n'est attendu.
            requestId = Text(root, "request_id");
            message = root.Clone();
        }
        catch (JsonException)
        {
            Log.Error("Ignored a message that is not valid JSON.");
            return;
        }
        if (requestId is null) return;
        if (Text(message, "type") == "abort")
        {
            Abort(requestId);
            return;
        }

        _ = Task.Run(() => Text(message, "type") == "upload" ? UploadAsync(socket, requestId, message, stop) : ExecuteAsync(socket, requestId, message, stop), stop);
    }

    /// <summary>Non signé : il ne peut qu'arrêter une commande, jamais en lancer une. Déjà finie : sans effet.</summary>
    private void Abort(string requestId)
    {
        if (!_running.TryGetValue(requestId, out var running)) return;
        Log.Info($"Abort asked ({requestId}).");
        // À part : l'annulation peut faire tourner la suite de la commande sur ce fil, celui de la réception.
        _ = running.CancelAsync();
    }

    /// <summary>
    /// Le serveur demande les octets d'un fichier déjà accordé à un file_get signé. L'envoi a sa propre
    /// connexion : il continue même si celle-ci tombe.
    /// </summary>
    private async Task UploadAsync(ClientWebSocket socket, string requestId, JsonElement message, CancellationToken stop)
    {
        if (Text(message, "transfer_id") is not { } transferId || !message.TryGetProperty("offset", out var value) || !value.TryGetInt64(out var offset)) return;
        try
        {
            await _uploads.SendAsync(requestId, transferId, offset, stop);
        }
        catch (OperationCanceledException)
        {
            // L'agent s'arrête.
        }
        catch (Exception error)
        {
            Log.Error($"file_get: cannot send the file: {(error is CommandError ? error.Message : error)}");
            await TrySendAsync(socket, new
            {
                type = "upload_failed", request_id = requestId, transfer_id = transferId,
                message = error is CommandError ? error.Message : "The PC could not read this file.",
            });
        }
    }

    private async Task ExecuteAsync(ClientWebSocket socket, string requestId, JsonElement message, CancellationToken stop)
    {
        SignedCommands.Opened signed;
        try
        {
            signed = _signed.Open(message);
        }
        catch (CommandError error)
        {
            Log.Info($"Refused a command: {error.Code}.");
            await TrySendAsync(socket, Failed(requestId, error.Code, error.Message));
            return;
        }
        var (cmdId, parameters, key) = signed;
        // Sans hôte, la route vers le téléphone : son adresse vient du serveur, seule valeur non signée utilisée.
        if (cmdId == CommandIds.Traceroute && !(parameters is { ValueKind: JsonValueKind.Object } given && given.TryGetProperty("host", out _)))
            parameters = JsonSerializer.SerializeToElement(new { host = Text(message, "sender") });

        // L'agent garde sa propre liste : même un téléphone approuvé ne peut pas la contourner.
        var command = cmdId == CommandIds.TrustPhone ? new TrustPhoneCommand(_signed, key) : commands.Find(cmdId);
        if (command is CipherCommand cipher) command = cipher.For(config.DeviceId, key);
        // Coupé, le direct se tait : l'erreur de chaque envoi remplirait le journal.
        if (command is ShellCommand shell)
            command = shell.For((stdout, stderr) => socket.State == WebSocketState.Open ? TrySendAsync(socket, new { type = "output", request_id = requestId, stdout, stderr }) : Task.CompletedTask);
        if (command is null)
        {
            Log.Info($"Refused {cmdId}: not accepted by this agent.");
            await TrySendAsync(socket, Failed(requestId, "NOT_ALLOWED", "Command refused by the agent."));
            return;
        }

        Log.Info($"Received {cmdId} ({requestId}).");
        // Pas de Dispose : Abort peut encore la tenir, et sans minuteur elle ne garde rien.
        var abort = CancellationTokenSource.CreateLinkedTokenSource(stop);
        _running[requestId] = abort;
        await TrySendAsync(socket, new { type = "running", request_id = requestId });
        try
        {
            // stream : ce serveur viendra chercher le fichier lui-même. Non signé, il ne change que le chemin des octets.
            var streamed = cmdId == CommandIds.FileGet && message.TryGetProperty("stream", out var stream) && stream.ValueKind == JsonValueKind.True;
            var outcome = streamed ? _uploads.Describe(requestId, parameters) : await command.RunAsync(parameters, abort.Token);
            var result = outcome is AfterReply deferred ? deferred.Result : outcome;
            await TrySendAsync(socket, new { type = "result", request_id = requestId, status = "done", result });
            Log.Info($"Done {cmdId}.");
            if (outcome is AfterReply after)
            {
                await Task.Delay(500, CancellationToken.None); // Le temps que la réponse quitte le PC.
                try
                {
                    after.Then();
                }
                catch (Exception error)
                {
                    // « done » est déjà parti : on ne peut plus que le noter dans le journal.
                    Log.Error($"{cmdId} answered done but then failed: {error.Message}");
                }
            }
        }
        catch (CommandError error)
        {
            await TrySendAsync(socket, Failed(requestId, error.Code, error.Message));
            Log.Info($"Failed {cmdId}: {error.Code} {error.Message}");
        }
        catch (OperationCanceledException) when (abort.IsCancellationRequested)
        {
            // Sinon l'agent s'arrête : le serveur marquera la commande AGENT_DISCONNECTED.
            if (stop.IsCancellationRequested) return;
            await TrySendAsync(socket, Failed(requestId, "ABORTED", "Stopped from the phone."));
            Log.Info($"Aborted {cmdId}.");
        }
        catch (Exception error)
        {
            // Une erreur imprévue ne doit jamais faire tomber l'agent.
            await TrySendAsync(socket, Failed(requestId, "AGENT_ERROR", "Unexpected error in the agent."));
            Log.Error($"Unexpected error in {cmdId}: {error}");
        }
        finally
        {
            _running.TryRemove(requestId, out _);
        }
    }

    private static object Failed(string requestId, string code, string message) =>
        new { type = "result", request_id = requestId, status = "failed", error = new { code, message } };

    private static string? Text(JsonElement element, string name) =>
        element.TryGetProperty(name, out var value) && value.ValueKind == JsonValueKind.String ? value.GetString() : null;

    /// <summary>Si la connexion est tombée entre-temps, le résultat est perdu : le serveur le sait déjà.</summary>
    private async Task TrySendAsync(ClientWebSocket socket, object message)
    {
        try
        {
            await SendAsync(socket, message);
        }
        catch (Exception error) when (error is WebSocketException or ObjectDisposedException or InvalidOperationException)
        {
            Log.Error($"Could not send a message: {error.Message}");
        }
    }

    private async Task SendAsync(ClientWebSocket socket, object message)
    {
        var bytes = JsonSerializer.SerializeToUtf8Bytes(message);
        await _sendLock.WaitAsync();
        try
        {
            await socket.SendAsync(bytes, WebSocketMessageType.Text, endOfMessage: true, CancellationToken.None);
        }
        finally
        {
            _sendLock.Release();
        }
    }
}
