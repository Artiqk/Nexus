using System.Runtime.InteropServices;

namespace Nexus.Agent.Commands;

/// <summary>
/// Les écrans du PC, numérotés de gauche à droite (puis de haut en bas), en pixels réels.
/// Sert à screen_list et à screenshot quand on ne capture que certains écrans.
/// </summary>
internal static class Screens
{
    internal sealed record Screen(int Number, int Left, int Top, int Width, int Height, bool Primary);

    public static unsafe List<Screen> List()
    {
        var handles = new List<nint>();
        var pin = GCHandle.Alloc(handles);
        try
        {
            Native.EnumDisplayMonitors(0, 0, &Collect, GCHandle.ToIntPtr(pin));
        }
        finally
        {
            pin.Free();
        }

        var found = new List<(Native.Rect Bounds, bool Primary)>();
        foreach (var handle in handles)
        {
            var info = new Native.MonitorInfo { Size = (uint)Marshal.SizeOf<Native.MonitorInfo>() };
            if (Native.GetMonitorInfo(handle, ref info)) found.Add((info.Monitor, (info.Flags & Native.MonitorInfoPrimary) != 0));
        }
        return found
            .OrderBy(screen => screen.Bounds.Left).ThenBy(screen => screen.Bounds.Top)
            .Select((screen, i) => new Screen(i + 1, screen.Bounds.Left, screen.Bounds.Top,
                screen.Bounds.Right - screen.Bounds.Left, screen.Bounds.Bottom - screen.Bounds.Top, screen.Primary))
            .ToList();
    }

    [UnmanagedCallersOnly]
    private static unsafe int Collect(nint monitor, nint hdc, Native.Rect* bounds, nint data)
    {
        ((List<nint>)GCHandle.FromIntPtr(data).Target!).Add(monitor);
        return 1; // continuer
    }

    /// <summary>« 1,2 » → les numéros, vérifiés (1 à 9, sans doublon). null : tous les écrans.</summary>
    public static int[]? Parse(string? text)
    {
        if (text is null) return null;
        var parts = text.Split(',');
        if (parts.Any(part => part.Length != 1 || part[0] is < '1' or > '9'))
            throw CommandError.InvalidParameter("screens must list screen numbers, like 1,2.");
        var numbers = parts.Select(part => part[0] - '0').ToArray();
        if (numbers.Distinct().Count() != numbers.Length)
            throw CommandError.InvalidParameter("screens lists the same screen twice.");
        return numbers;
    }
}

/// <summary>screen_list (cachée) : les écrans, pour que l'application propose de les choisir.</summary>
internal sealed class ScreenListCommand : ICommand
{
    public string Id => CommandIds.ScreenList;

    public Task<object> RunAsync(System.Text.Json.JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        var screens = Screens.List().Select(screen => new { number = screen.Number, x = screen.Left, y = screen.Top, width = screen.Width, height = screen.Height, primary = screen.Primary });
        return Task.FromResult<object>(new { screens });
    }
}
