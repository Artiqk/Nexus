using System.Runtime.InteropServices;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace Nexus.Agent.Commands;

/// <summary>
/// audio_outputs : les sorties audio actives, celle par défaut marquée.
/// audio_output_set : en fait la sortie par défaut (les trois rôles de Windows).
/// </summary>
internal sealed partial class AudioOutputsCommand : ICommand
{
    public string Id => CommandIds.AudioOutputs;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        return Task.FromResult<object>(new { outputs = AudioOutputs.ListJson() });
    }
}

internal sealed partial class AudioOutputSetCommand : ICommand
{
    public string Id => CommandIds.AudioOutputSet;

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        var id = Parameters.Read(parameters, "id").OptionalText("id", 200) ?? throw CommandError.InvalidParameter("id is required.");
        if (!IdPattern().IsMatch(id)) throw CommandError.InvalidParameter("id is not an audio output.");
        var output = AudioOutputs.List().FirstOrDefault(o => o.Id.Equals(id, StringComparison.OrdinalIgnoreCase))
            ?? throw new CommandError("NO_SUCH_OUTPUT", "This audio output is not connected any more.");
        AudioOutputs.SetDefault(output.Id);
        Log.Info($"audio_output_set: {output.Name}");
        return Task.FromResult<object>(new { id = output.Id, name = output.Name });
    }

    [GeneratedRegex(@"^\{[0-9.]+\}\.\{[0-9a-fA-F-]{36}\}$")]
    private static partial Regex IdPattern();
}

internal static class AudioOutputs
{
    internal sealed record Output(string Id, string Name, string? Adapter, string Kind, bool Default)
    {
        // Les noms du protocole, en minuscules.
        public object Json => new { id = Id, name = Name, adapter = Adapter, kind = Kind, @default = Default };
    }

    private static readonly Guid DeviceKeys = new("a45c254e-df1c-4efd-8020-67d146a850e0");
    private static readonly Guid InterfaceKeys = new("026e516e-b814-414b-83cd-856d6fef4822");

    public static List<object> ListJson() => List().Select(o => o.Json).ToList();

    public static List<Output> List()
    {
        var enumerator = (IMMDeviceEnumerator)new MMDeviceEnumerator();
        var outputs = new List<Output>();
        try
        {
            string? current = null;
            if (enumerator.GetDefaultAudioEndpoint(0, 1, out var standard) == 0)
            {
                standard.GetId(out current);
                Marshal.ReleaseComObject(standard);
            }
            // eRender = 0, DEVICE_STATE_ACTIVE = 1
            Check(enumerator.EnumAudioEndpoints(0, 1, out var devices));
            try
            {
                Check(devices.GetCount(out var count));
                for (uint i = 0; i < count; i++)
                {
                    if (devices.Item(i, out var device) != 0) continue;
                    try
                    {
                        device.GetId(out var id);
                        Check(device.OpenPropertyStore(0 /* STGM_READ */, out var store));
                        try
                        {
                            var name = Text(store, DeviceKeys, 2) ?? Text(store, DeviceKeys, 14) ?? "Audio output";
                            var adapter = Text(store, InterfaceKeys, 2);
                            outputs.Add(new Output(id, name, adapter, KindOf(name, adapter), id == current));
                        }
                        finally
                        {
                            Marshal.ReleaseComObject(store);
                        }
                    }
                    finally
                    {
                        Marshal.ReleaseComObject(device);
                    }
                }
            }
            finally
            {
                Marshal.ReleaseComObject(devices);
            }
        }
        finally
        {
            Marshal.ReleaseComObject(enumerator);
        }
        return outputs.OrderByDescending(o => o.Default).ThenBy(o => o.Name, StringComparer.CurrentCultureIgnoreCase).ToList();
    }

    /// <summary>Pour l'icône du téléphone : headphones, display (HDMI, DisplayPort) ou speakers.</summary>
    internal static string KindOf(string name, string? adapter)
    {
        var all = (name + " " + adapter).ToLowerInvariant();
        if (all.Contains("headphone") || all.Contains("headset") || all.Contains("casque") || all.Contains("earbud") || all.Contains("airpods")) return "headphones";
        if (all.Contains("hdmi") || all.Contains("displayport") || all.Contains("display audio") || all.Contains("nvidia high definition") || all.Contains("amd high definition")) return "display";
        return "speakers";
    }

    public static void SetDefault(string id)
    {
        var config = (IPolicyConfig)new CPolicyConfigClient();
        try
        {
            // eConsole, eMultimedia, eCommunications : comme le fait Windows quand on choisit une sortie.
            for (var role = 0; role < 3; role++) Check(config.SetDefaultEndpoint(id, role));
        }
        finally
        {
            Marshal.ReleaseComObject(config);
        }
    }

    private static string? Text(IPropertyStore store, Guid format, int id)
    {
        var key = new PropertyKey { Format = format, Id = id };
        if (store.GetValue(ref key, out var value) != 0) return null;
        try
        {
            // VT_LPWSTR = 31
            return value.Type == 31 && value.Pointer != 0 ? Marshal.PtrToStringUni(value.Pointer)?.Trim() : null;
        }
        finally
        {
            PropVariantClear(ref value);
        }
    }

    private static void Check(int hresult)
    {
        if (hresult < 0) throw new CommandError("AUDIO_FAILED", $"The Windows audio API failed (0x{hresult:X8}).");
    }

    [DllImport("ole32.dll")]
    private static extern int PropVariantClear(ref PropVariant value);
}

[StructLayout(LayoutKind.Sequential)]
internal struct PropertyKey
{
    public Guid Format;
    public int Id;
}

/// <summary>PROPVARIANT réduit à ce qui sert : le type et le pointeur (24 octets en 64 bits).</summary>
[StructLayout(LayoutKind.Explicit, Size = 24)]
internal struct PropVariant
{
    [FieldOffset(0)] public ushort Type;
    [FieldOffset(8)] public nint Pointer;
}

[ComImport, Guid("0BD7A1BE-7A1A-44DB-8397-CC5392387B5E"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
internal interface IMMDeviceCollection
{
    [PreserveSig] int GetCount(out uint count);
    [PreserveSig] int Item(uint index, out IMMDevice device);
}

[ComImport, Guid("886d8eeb-8cf2-4446-8d02-cdba1dbdcf99"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
internal interface IPropertyStore
{
    [PreserveSig] int GetCount(out uint count);
    [PreserveSig] int GetAt(uint index, out PropertyKey key);
    [PreserveSig] int GetValue(ref PropertyKey key, out PropVariant value);
}

// IPolicyConfig : interface non documentée mais stable depuis Windows 7, celle qu'utilisent
// les Paramètres de Windows pour choisir la sortie par défaut. Ordre des méthodes à respecter.
[ComImport, Guid("870af99c-171d-4f9e-af0d-e63df40c2bc9")]
internal class CPolicyConfigClient;

[ComImport, Guid("f8679f50-850a-41cf-9c72-430f290290c8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
internal interface IPolicyConfig
{
    [PreserveSig] int GetMixFormat(nint a, nint b);
    [PreserveSig] int GetDeviceFormat(nint a, int b, nint c);
    [PreserveSig] int ResetDeviceFormat(nint a);
    [PreserveSig] int SetDeviceFormat(nint a, nint b, nint c);
    [PreserveSig] int GetProcessingPeriod(nint a, int b, nint c, nint d);
    [PreserveSig] int SetProcessingPeriod(nint a, nint b);
    [PreserveSig] int GetShareMode(nint a, nint b);
    [PreserveSig] int SetShareMode(nint a, nint b);
    [PreserveSig] int GetPropertyValue(nint a, nint b, nint c);
    [PreserveSig] int SetPropertyValue(nint a, nint b, nint c);
    [PreserveSig] int SetDefaultEndpoint([MarshalAs(UnmanagedType.LPWStr)] string id, int role);
    [PreserveSig] int SetEndpointVisibility(nint a, int b);
}
