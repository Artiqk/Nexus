using System.Runtime.InteropServices;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// mute, volume_up et volume_down, sur la sortie audio par défaut. Passer par l'API audio
/// de Windows, plutôt que simuler les touches du clavier, permet de renvoyer le niveau réel.
/// </summary>
internal sealed class AudioCommand(string id, Action<IAudioEndpointVolume> change) : ICommand
{
    private const float Step = 0.05f; // 5 % par appui.

    public string Id => id;

    public static AudioCommand Mute() => new("mute", volume =>
    {
        Check(volume.GetMute(out var muted));
        Check(volume.SetMute(!muted, 0));
    });

    public static AudioCommand VolumeUp() => new("volume_up", volume => Shift(volume, +Step));

    public static AudioCommand VolumeDown() => new("volume_down", volume => Shift(volume, -Step));

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        var volume = DefaultOutput();
        try
        {
            change(volume);
            Check(volume.GetMasterVolumeLevelScalar(out var level));
            Check(volume.GetMute(out var muted));
            return Task.FromResult<object>(new { volume = (int)Math.Round(level * 100), muted });
        }
        finally
        {
            Marshal.ReleaseComObject(volume);
        }
    }

    private static void Shift(IAudioEndpointVolume volume, float delta)
    {
        Check(volume.GetMasterVolumeLevelScalar(out var level));
        Check(volume.SetMasterVolumeLevelScalar(Math.Clamp(level + delta, 0f, 1f), 0));
    }

    private static IAudioEndpointVolume DefaultOutput()
    {
        var enumerator = (IMMDeviceEnumerator)new MMDeviceEnumerator();
        try
        {
            // eRender = 0 (sortie), eMultimedia = 1.
            if (enumerator.GetDefaultAudioEndpoint(0, 1, out var device) != 0)
                throw new CommandError("NO_AUDIO_DEVICE", "No default audio output.");
            try
            {
                var iid = typeof(IAudioEndpointVolume).GUID;
                Check(device.Activate(ref iid, 1 /* CLSCTX_INPROC_SERVER */, 0, out var volume));
                return (IAudioEndpointVolume)volume;
            }
            finally
            {
                Marshal.ReleaseComObject(device);
            }
        }
        finally
        {
            Marshal.ReleaseComObject(enumerator);
        }
    }

    private static void Check(int hresult)
    {
        if (hresult != 0) throw new CommandError("AUDIO_FAILED", $"The Windows audio API failed (0x{hresult:X8}).");
    }
}

// Interfaces COM de l'API audio de Windows (mmdeviceapi.h, endpointvolume.h).
// L'ordre des méthodes doit suivre exactement celui des en-têtes ; celles qui ne servent
// pas sont déclarées quand même, pour garder les bonnes positions.

[ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
internal class MMDeviceEnumerator;

[ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
internal interface IMMDeviceEnumerator
{
    [PreserveSig] int EnumAudioEndpoints(int dataFlow, int stateMask, out nint devices);
    [PreserveSig] int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice device);
}

[ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
internal interface IMMDevice
{
    [PreserveSig] int Activate(ref Guid iid, int clsCtx, nint activationParams, [MarshalAs(UnmanagedType.IUnknown)] out object instance);
}

[ComImport, Guid("5CDF2C82-841E-4546-9722-0CF74078229A"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
internal interface IAudioEndpointVolume
{
    [PreserveSig] int RegisterControlChangeNotify(nint notify);
    [PreserveSig] int UnregisterControlChangeNotify(nint notify);
    [PreserveSig] int GetChannelCount(out uint count);
    [PreserveSig] int SetMasterVolumeLevel(float levelDb, nint eventContext);
    [PreserveSig] int SetMasterVolumeLevelScalar(float level, nint eventContext);
    [PreserveSig] int GetMasterVolumeLevel(out float levelDb);
    [PreserveSig] int GetMasterVolumeLevelScalar(out float level);
    [PreserveSig] int SetChannelVolumeLevel(uint channel, float levelDb, nint eventContext);
    [PreserveSig] int SetChannelVolumeLevelScalar(uint channel, float level, nint eventContext);
    [PreserveSig] int GetChannelVolumeLevel(uint channel, out float levelDb);
    [PreserveSig] int GetChannelVolumeLevelScalar(uint channel, out float level);
    [PreserveSig] int SetMute([MarshalAs(UnmanagedType.Bool)] bool mute, nint eventContext);
    [PreserveSig] int GetMute([MarshalAs(UnmanagedType.Bool)] out bool mute);
}
