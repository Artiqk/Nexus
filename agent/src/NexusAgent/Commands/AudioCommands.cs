using System.Runtime.InteropServices;
using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// mute, volume_set et volume_get, sur la sortie audio par défaut. Passer par l'API audio
/// de Windows, plutôt que simuler les touches du clavier, permet de régler un niveau exact
/// et de renvoyer le niveau réel.
/// </summary>
internal sealed class AudioCommand(string id, string[] allowed, Action<IAudioEndpointVolume, Parameters> change) : ICommand
{
    public string Id => id;

    public static AudioCommand Mute() => new(CommandIds.Mute, [], (volume, _) =>
    {
        Check(volume.GetMute(out var muted));
        Check(volume.SetMute(!muted, 0));
    });

    /// <summary>Règle le volume à un niveau exact, de 0 à 100 (« level »), et rétablit le son.</summary>
    public static AudioCommand VolumeSet() => new(CommandIds.VolumeSet, ["level"], (volume, read) =>
    {
        var level = read.RequiredPercent("level");
        Check(volume.SetMasterVolumeLevelScalar(level / 100f, 0));
        if (level > 0) Check(volume.SetMute(false, 0));
    });

    /// <summary>Lit seulement le niveau actuel (pour placer le curseur de l'application).</summary>
    public static AudioCommand VolumeGet() => new(CommandIds.VolumeGet, [], (_, _) => { });

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var read = Parameters.Read(parameters, allowed);
        var volume = DefaultOutput();
        try
        {
            change(volume, read);
            Check(volume.GetMasterVolumeLevelScalar(out var level));
            Check(volume.GetMute(out var muted));
            return Task.FromResult<object>(new { volume = (int)Math.Round(level * 100), muted });
        }
        finally
        {
            Marshal.ReleaseComObject(volume);
        }
    }

    /// <summary>
    /// Met la sortie par défaut à ce niveau, son rétabli, et rend de quoi tout remettre comme
    /// avant. Si quelqu'un a touché au son entre-temps, son choix est gardé.
    /// </summary>
    public static Action Force(int percent)
    {
        var volume = DefaultOutput();
        try
        {
            Check(volume.GetMasterVolumeLevelScalar(out var level));
            Check(volume.GetMute(out var muted));
            Check(volume.SetMasterVolumeLevelScalar(percent / 100f, 0));
            Check(volume.SetMute(false, 0));
            return () =>
            {
                try
                {
                    Check(volume.GetMasterVolumeLevelScalar(out var now));
                    Check(volume.GetMute(out var mutedNow));
                    if (mutedNow || Math.Abs(now - percent / 100f) > 0.01f) return;
                    Check(volume.SetMute(muted, 0));
                    Check(volume.SetMasterVolumeLevelScalar(level, 0));
                }
                catch (Exception error)
                {
                    Log.Error($"volume not restored: {error.Message}"); // Sortie débranchée pendant le cri.
                }
                finally
                {
                    Marshal.ReleaseComObject(volume);
                }
            };
        }
        catch
        {
            Marshal.ReleaseComObject(volume);
            throw;
        }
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

    // S_FALSE (1) n'est pas une erreur : Windows dit seulement qu'il n'y avait rien à changer
    // (par exemple rétablir le son alors qu'il n'est pas coupé). Seul un code négatif échoue.
    private static void Check(int hresult)
    {
        if (hresult < 0) throw new CommandError("AUDIO_FAILED", $"The Windows audio API failed (0x{hresult:X8}).");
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
    [PreserveSig] int EnumAudioEndpoints(int dataFlow, int stateMask, out IMMDeviceCollection devices);
    [PreserveSig] int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice device);
}

[ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
internal interface IMMDevice
{
    [PreserveSig] int Activate(ref Guid iid, int clsCtx, nint activationParams, [MarshalAs(UnmanagedType.IUnknown)] out object instance);
    [PreserveSig] int OpenPropertyStore(int access, out IPropertyStore store);
    [PreserveSig] int GetId([MarshalAs(UnmanagedType.LPWStr)] out string id);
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
