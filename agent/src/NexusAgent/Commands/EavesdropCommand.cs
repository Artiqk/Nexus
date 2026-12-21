using System.Runtime.InteropServices;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// eavesdrop : écoute en direct le micro par défaut du PC. L'application interroge cette
/// commande en continu (comme live_stats) ; chaque appel rend l'audio capté depuis le
/// précédent, en PCM 16 kHz mono 16 bits (base64), avec son niveau pour l'oscillogramme.
///
/// Avec « save=1 », l'audio est aussi écrit dans un fichier WAV sous Téléchargements\NEXUS ;
/// l'appel qui repasse sans « save » referme le fichier et rend son chemin.
///
/// Rien n'est discret : l'agent affiche lui-même un avis sur le PC quand l'écoute commence,
/// et un autre quand l'enregistrement commence. L'avis ne peut pas être évité par le serveur.
/// </summary>
internal sealed class EavesdropCommand : ICommand
{
    public const int SampleRate = 16_000;
    public const int Channels = 1;
    public const int Bits = 16;

    public string Id => CommandIds.Eavesdrop;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var save = Parameters.Read(parameters, "save").OptionalText("save", 1) == "1";
        return Task.FromResult<object>(EavesdropSession.Shared.Poll(save));
    }
}

/// <summary>
/// La session d'écoute, unique pour le PC : un seul fil capte le micro en continu tant que
/// l'application interroge ; faute d'appel pendant quelques secondes, elle se referme et rend
/// le micro. Un appel la démarre si besoin, vide l'audio accumulé et le rend.
/// </summary>
internal sealed class EavesdropSession
{
    public static readonly EavesdropSession Shared = new();

    // Capté par morceaux ; au-delà, on jette le plus vieux (l'application a cessé d'écouter).
    private static readonly TimeSpan Stale = TimeSpan.FromSeconds(3);
    private const int BufferCount = 4;
    private const int BufferMs = 200;
    private const int MaxPendingBytes = SampleRateBytes * 2; // 2 s d'audio au plus en attente
    private const int SampleRate = EavesdropCommand.SampleRate;
    private const int SampleRateBytes = SampleRate * 2; // 16 bits mono : 2 octets par échantillon

    private readonly Lock _lock = new();
    private bool _running;
    private bool _recording;
    private nint _device;
    private readonly nint[] _headers = new nint[BufferCount];
    private readonly nint[] _data = new nint[BufferCount];
    private readonly MemoryStream _pending = new();
    private int _lastLevel;
    private long _lastPollTicks;
    private Thread? _capture;

    // Enregistrement en cours vers un WAV ; rempli quand il se referme.
    private FileStream? _wav;
    private long _wavDataBytes;
    private string? _justSaved;

    /// <summary>
    /// Démarre l'écoute si besoin, ouvre ou ferme l'enregistrement selon <paramref name="save"/>,
    /// puis rend l'audio capté depuis le dernier appel.
    /// </summary>
    public object Poll(bool save)
    {
        lock (_lock)
        {
            _lastPollTicks = Environment.TickCount64;
            EnsureRunning();
            SetRecording(save);

            var pcm = _pending.ToArray();
            _pending.SetLength(0);
            var saved = _justSaved;
            _justSaved = null;

            return new
            {
                sample_rate = SampleRate,
                channels = EavesdropCommand.Channels,
                bits = EavesdropCommand.Bits,
                pcm = Convert.ToBase64String(pcm),
                level = _lastLevel,
                recording = _recording,
                saved,
            };
        }
    }

    private void EnsureRunning()
    {
        if (_running) return;

        var format = new WaveFormat(SampleRate, EavesdropCommand.Channels, EavesdropCommand.Bits);
        // WAVE_MAPPER (-1) : le périphérique d'enregistrement par défaut, converti au format demandé.
        var result = WaveInOpen(out _device, unchecked((uint)-1), format, 0, 0, 0);
        if (result != 0) throw new CommandError("NO_MICROPHONE", "This PC has no microphone, or it is blocked.");

        var bufferBytes = SampleRateBytes * BufferMs / 1000;
        var headerSize = Marshal.SizeOf<WaveHeader>();
        for (var i = 0; i < BufferCount; i++)
        {
            _data[i] = Marshal.AllocHGlobal(bufferBytes);
            _headers[i] = Marshal.AllocHGlobal(headerSize);
            var header = new WaveHeader { Data = _data[i], BufferLength = (uint)bufferBytes };
            Marshal.StructureToPtr(header, _headers[i], false);
            WaveInPrepareHeader(_device, _headers[i], (uint)headerSize);
            WaveInAddBuffer(_device, _headers[i], (uint)headerSize);
        }

        WaveInStart(_device);
        _running = true;
        Notify("Nexus is listening to this microphone.");

        _capture = new Thread(CaptureLoop) { IsBackground = true, Name = "eavesdrop" };
        _capture.Start();
    }

    /// <summary>Capte en continu : copie chaque tampon rempli, le remet en file, et s'arrête à l'abandon.</summary>
    private void CaptureLoop()
    {
        var headerSize = Marshal.SizeOf<WaveHeader>();
        while (true)
        {
            lock (_lock)
            {
                if (!_running) return;
                if (Environment.TickCount64 - _lastPollTicks > Stale.TotalMilliseconds)
                {
                    Stop();
                    return;
                }

                for (var i = 0; i < BufferCount; i++)
                {
                    var header = Marshal.PtrToStructure<WaveHeader>(_headers[i]);
                    if ((header.Flags & WhdrDone) == 0) continue;

                    var count = (int)header.BytesRecorded;
                    if (count > 0)
                    {
                        var chunk = new byte[count];
                        Marshal.Copy(header.Data, chunk, 0, count);
                        Append(chunk);
                    }
                    // Remettre le tampon en file efface WHDR_DONE : le pilote peut le remplir à nouveau.
                    WaveInAddBuffer(_device, _headers[i], (uint)headerSize);
                }
            }
            Thread.Sleep(10);
        }
    }

    private void Append(byte[] chunk)
    {
        _lastLevel = Level(chunk);
        if (_pending.Length + chunk.Length > MaxPendingBytes) _pending.SetLength(0);
        _pending.Write(chunk);
        if (_wav is not null)
        {
            _wav.Write(chunk);
            _wavDataBytes += chunk.Length;
        }
    }

    /// <summary>Niveau du morceau, de 0 à 100 : le plus fort échantillon, pour l'oscillogramme.</summary>
    private static int Level(byte[] pcm)
    {
        var peak = 0;
        for (var i = 0; i + 1 < pcm.Length; i += 2)
        {
            var sample = Math.Abs((short)(pcm[i] | (pcm[i + 1] << 8)));
            if (sample > peak) peak = sample;
        }
        return peak * 100 / short.MaxValue;
    }

    private void SetRecording(bool save)
    {
        if (save == _recording) return;
        if (save) StartRecording();
        else StopRecording();
    }

    private void StartRecording()
    {
        var folder = Path.Combine(DropFileCommand.Downloads(), "NEXUS");
        Directory.CreateDirectory(folder);
        var name = $"eavesdrop-{DateTime.Now:yyyyMMdd-HHmmss}.wav";
        var path = Path.Combine(folder, name);
        for (var i = 2; File.Exists(path); i++) path = Path.Combine(folder, $"eavesdrop-{DateTime.Now:yyyyMMdd-HHmmss} ({i}).wav");

        _wav = new FileStream(path, FileMode.CreateNew, FileAccess.Write, FileShare.Read);
        WriteWavHeader(_wav, 0);
        _wavDataBytes = 0;
        _recording = true;
        Notify("Nexus is recording this microphone.");
        Log.Info($"eavesdrop: recording to {path}");
    }

    private void StopRecording()
    {
        _recording = false;
        var wav = _wav;
        if (wav is null) return;
        _wav = null;
        try
        {
            wav.Seek(0, SeekOrigin.Begin);
            WriteWavHeader(wav, (uint)_wavDataBytes);
            var path = wav.Name;
            wav.Dispose();
            _justSaved = $"Downloads\\NEXUS\\{Path.GetFileName(path)}";
            Log.Info($"eavesdrop: saved {_wavDataBytes} bytes to {path}");
        }
        catch (Exception error)
        {
            wav.Dispose();
            Log.Error($"eavesdrop: could not finish the clip: {error.Message}");
        }
    }

    /// <summary>Referme tout et rend le micro. Appelée sur abandon (plus d'appel) ou à l'arrêt.</summary>
    private void Stop()
    {
        if (!_running) return;
        _running = false;
        if (_recording) StopRecording();

        var headerSize = Marshal.SizeOf<WaveHeader>();
        WaveInReset(_device);
        for (var i = 0; i < BufferCount; i++)
        {
            if (_headers[i] != 0)
            {
                WaveInUnprepareHeader(_device, _headers[i], (uint)headerSize);
                Marshal.FreeHGlobal(_headers[i]);
                _headers[i] = 0;
            }
            if (_data[i] != 0)
            {
                Marshal.FreeHGlobal(_data[i]);
                _data[i] = 0;
            }
        }
        WaveInClose(_device);
        _device = 0;
        _pending.SetLength(0);
        Log.Info("eavesdrop: listening stopped.");
    }

    /// <summary>En-tête WAV (44 octets) : PCM mono 16 bits. dataBytes = 0 à l'ouverture, patché à la fin.</summary>
    private static void WriteWavHeader(Stream stream, uint dataBytes)
    {
        const int sampleRate = SampleRate;
        const int channels = EavesdropCommand.Channels;
        const int bits = EavesdropCommand.Bits;
        var blockAlign = channels * bits / 8;
        var byteRate = sampleRate * blockAlign;
        using var writer = new BinaryWriter(stream, System.Text.Encoding.ASCII, leaveOpen: true);
        writer.Write("RIFF"u8.ToArray());
        writer.Write(36u + dataBytes);
        writer.Write("WAVE"u8.ToArray());
        writer.Write("fmt "u8.ToArray());
        writer.Write(16u); // taille du bloc fmt
        writer.Write((ushort)1); // PCM
        writer.Write((ushort)channels);
        writer.Write((uint)sampleRate);
        writer.Write((uint)byteRate);
        writer.Write((ushort)blockAlign);
        writer.Write((ushort)bits);
        writer.Write("data"u8.ToArray());
        writer.Write(dataBytes);
    }

    /// <summary>L'avis affiché sur le PC. Sur son propre fil : il ne retarde jamais la capture.</summary>
    private static void Notify(string text)
    {
        var thread = new Thread(() =>
        {
            try
            {
                Native.MessageBoxW(0, text, "Nexus", Native.MbOk | Native.MbIconInformation | Native.MbSetForeground);
            }
            catch (Exception error)
            {
                Log.Error($"eavesdrop notice failed: {error.Message}");
            }
        })
        { IsBackground = true, Name = "eavesdrop-notice" };
        thread.Start();
    }

    // --- API Windows winmm : capture audio par tampons (waveIn) ---

    private const uint WhdrDone = 0x00000001;

    [StructLayout(LayoutKind.Sequential)]
    private struct WaveFormat(int sampleRate, int channels, int bits)
    {
        public ushort FormatTag = 1; // WAVE_FORMAT_PCM
        public ushort Channels = (ushort)channels;
        public uint SamplesPerSec = (uint)sampleRate;
        public uint AvgBytesPerSec = (uint)(sampleRate * channels * bits / 8);
        public ushort BlockAlign = (ushort)(channels * bits / 8);
        public ushort BitsPerSample = (ushort)bits;
        public ushort Size = 0;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct WaveHeader
    {
        public nint Data;
        public uint BufferLength;
        public uint BytesRecorded;
        public nint User;
        public uint Flags;
        public uint Loops;
        public nint Next;
        public nint Reserved;
    }

    [DllImport("winmm.dll")]
    private static extern uint waveInOpen(out nint device, uint deviceId, in WaveFormat format, nint callback, nint instance, uint flags);
    private static uint WaveInOpen(out nint device, uint deviceId, in WaveFormat format, nint callback, nint instance, uint flags)
        => waveInOpen(out device, deviceId, in format, callback, instance, flags);

    [DllImport("winmm.dll")]
    private static extern uint waveInPrepareHeader(nint device, nint header, uint size);
    private static uint WaveInPrepareHeader(nint device, nint header, uint size) => waveInPrepareHeader(device, header, size);

    [DllImport("winmm.dll")]
    private static extern uint waveInUnprepareHeader(nint device, nint header, uint size);
    private static uint WaveInUnprepareHeader(nint device, nint header, uint size) => waveInUnprepareHeader(device, header, size);

    [DllImport("winmm.dll")]
    private static extern uint waveInAddBuffer(nint device, nint header, uint size);
    private static uint WaveInAddBuffer(nint device, nint header, uint size) => waveInAddBuffer(device, header, size);

    [DllImport("winmm.dll")]
    private static extern uint waveInStart(nint device);
    private static uint WaveInStart(nint device) => waveInStart(device);

    [DllImport("winmm.dll")]
    private static extern uint waveInReset(nint device);
    private static uint WaveInReset(nint device) => waveInReset(device);

    [DllImport("winmm.dll")]
    private static extern uint waveInClose(nint device);
    private static uint WaveInClose(nint device) => waveInClose(device);
}
