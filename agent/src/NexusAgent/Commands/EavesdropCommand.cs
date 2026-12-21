using System.Runtime.InteropServices;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// eavesdrop : écoute en direct le micro par défaut du PC. L'application interroge cette
/// commande en continu (comme live_stats) ; chaque appel rend l'audio capté depuis le
/// précédent, en PCM 16 kHz mono 16 bits (base64), avec le niveau de chaque barre de l'oscillogramme.
///
/// Rien n'est discret : l'agent affiche lui-même un avis sur le PC quand l'écoute commence.
/// L'avis ne peut pas être évité par le serveur.
/// </summary>
internal sealed class EavesdropCommand : ICommand
{
    public const int SampleRate = 16_000;
    public const int Channels = 1;
    public const int Bits = 16;

    public string Id => CommandIds.Eavesdrop;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
        => Task.FromResult<object>(EavesdropSession.Shared.Poll());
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
    private nint _device;
    private readonly nint[] _headers = new nint[BufferCount];
    private readonly nint[] _data = new nint[BufferCount];
    private readonly MemoryStream _pending = new();
    private long _lastPollTicks;
    private Thread? _capture;

    /// <summary>
    /// Démarre l'écoute si besoin, puis rend l'audio capté depuis le dernier appel.
    /// </summary>
    public object Poll()
    {
        lock (_lock)
        {
            _lastPollTicks = Environment.TickCount64;
            EnsureRunning();

            var pcm = _pending.ToArray();
            _pending.SetLength(0);

            return new
            {
                sample_rate = SampleRate,
                channels = EavesdropCommand.Channels,
                bits = EavesdropCommand.Bits,
                pcm = Convert.ToBase64String(pcm),
                levels = Bars(pcm),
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
        if (_pending.Length + chunk.Length > MaxPendingBytes) _pending.SetLength(0);
        _pending.Write(chunk);
    }

    // Pleine échelle de l'oscillogramme : un micro de bureau dépasse rarement ~−12 dBFS, donc
    // caler 100 sur ce niveau plutôt que sur 32767 rend l'affichage bien plus vivant.
    private const int LevelFullScale = 8192;
    // Nombre de barres de l'oscillogramme, le même que côté application.
    private const int BarCount = 29;

    /// <summary>
    /// Le niveau de chaque barre, de 0 à 100 : le pic de sa tranche de l'extrait courant. Les
    /// barres sautent ainsi sur place avec le son du moment, sans défiler.
    /// </summary>
    private static int[] Bars(byte[] pcm)
    {
        var bars = new int[BarCount];
        var samples = pcm.Length / 2;
        if (samples == 0) return bars;
        for (var b = 0; b < BarCount; b++)
        {
            var start = (int)((long)b * samples / BarCount);
            var end = (int)((long)(b + 1) * samples / BarCount);
            var peak = 0;
            for (var i = start; i < end; i++)
            {
                var sample = Math.Abs((short)(pcm[2 * i] | (pcm[2 * i + 1] << 8)));
                if (sample > peak) peak = sample;
            }
            bars[b] = Math.Min(100, peak * 100 / LevelFullScale);
        }
        return bars;
    }

    /// <summary>Referme tout et rend le micro. Appelée sur abandon (plus d'appel) ou à l'arrêt.</summary>
    private void Stop()
    {
        if (!_running) return;
        _running = false;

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
