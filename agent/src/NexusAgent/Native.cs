using System.Runtime.InteropServices;

namespace Nexus.Agent;

/// <summary>Les fonctions Windows appelées directement, regroupées ici.</summary>
internal static partial class Native
{
    [LibraryImport("user32.dll", SetLastError = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static partial bool LockWorkStation();

    /// <summary>Remplace les noms courts d'un chemin (« APPDAT~1 ») par les vrais ; 0 s'il n'existe pas.</summary>
    [LibraryImport("kernel32.dll", EntryPoint = "GetLongPathNameW", StringMarshalling = StringMarshalling.Utf16)]
    public static partial int GetLongPathName(string path, [Out] char[] buffer, int length);

    [StructLayout(LayoutKind.Sequential)]
    public sealed class MemoryStatusEx
    {
        public uint Length = (uint)Marshal.SizeOf<MemoryStatusEx>();
        public uint MemoryLoad;
        public ulong TotalPhys;
        public ulong AvailPhys;
        public ulong TotalPageFile;
        public ulong AvailPageFile;
        public ulong TotalVirtual;
        public ulong AvailVirtual;
        public ulong AvailExtendedVirtual;
    }

    [DllImport("kernel32.dll", SetLastError = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static extern bool GlobalMemoryStatusEx([In, Out] MemoryStatusEx buffer);

    // --- Mesures en direct ---

    [LibraryImport("kernel32.dll", SetLastError = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static partial bool GetSystemTimes(out ulong idle, out ulong kernel, out ulong user);

    // --- Réseau local ---

    /// <summary>Requête ARP : l'adresse MAC d'une adresse IPv4 du réseau local, 0 si trouvée.</summary>
    [LibraryImport("iphlpapi.dll")]
    public static partial int SendARP(uint destination, uint source, [Out] byte[] mac, ref uint length);

    // --- Alimentation ---

    [LibraryImport("powrprof.dll")]
    [return: MarshalAs(UnmanagedType.U1)]
    public static partial bool SetSuspendState(
        [MarshalAs(UnmanagedType.U1)] bool hibernate,
        [MarshalAs(UnmanagedType.U1)] bool forceCritical,
        [MarshalAs(UnmanagedType.U1)] bool disableWakeEvent);

    // --- Ports ouverts ---

    public const int AfInet = 2;
    public const int AfInet6 = 23;
    public const int TcpTableOwnerPidListener = 3;
    public const int UdpTableOwnerPid = 1;
    public const uint ErrorInsufficientBuffer = 122;

    [LibraryImport("iphlpapi.dll")]
    public static partial uint GetExtendedTcpTable(nint table, ref int size, [MarshalAs(UnmanagedType.Bool)] bool sort, int addressFamily, int tableClass, uint reserved);

    [LibraryImport("iphlpapi.dll")]
    public static partial uint GetExtendedUdpTable(nint table, ref int size, [MarshalAs(UnmanagedType.Bool)] bool sort, int addressFamily, int tableClass, uint reserved);

    // --- Écrans ---

    [StructLayout(LayoutKind.Sequential)]
    public struct Rect
    {
        public int Left;
        public int Top;
        public int Right;
        public int Bottom;
    }

    [StructLayout(LayoutKind.Sequential)]
    public struct MonitorInfo
    {
        public uint Size;
        public Rect Monitor;
        public Rect Work;
        public uint Flags;
    }

    public const uint MonitorInfoPrimary = 1;

    [LibraryImport("user32.dll")]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static unsafe partial bool EnumDisplayMonitors(nint hdc, nint clip, delegate* unmanaged<nint, nint, Rect*, nint, int> callback, nint data);

    [LibraryImport("user32.dll", EntryPoint = "GetMonitorInfoW")]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static partial bool GetMonitorInfo(nint monitor, ref MonitorInfo info);

    // --- Clavier : touches multimédia ---

    public const byte VkMediaNextTrack = 0xB0;
    public const byte VkMediaPrevTrack = 0xB1;
    public const byte VkMediaPlayPause = 0xB3;
    public const uint KeyEventFKeyUp = 0x0002;

    [LibraryImport("user32.dll")]
    public static partial void keybd_event(byte key, byte scan, uint flags, nuint extraInfo);

    // --- Écrans : veille des moniteurs (jammer) ---

    public const uint WmSysCommand = 0x0112;
    public const nint ScMonitorPower = 0xF170;
    public const uint MouseEventFMove = 0x0001;

    [LibraryImport("user32.dll", EntryPoint = "SendMessageW")]
    public static partial nint SendMessage(nint window, uint message, nint wParam, nint lParam);

    [LibraryImport("user32.dll")]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static partial bool SetLayeredWindowAttributes(nint window, uint key, byte alpha, uint flags);

    [LibraryImport("user32.dll")]
    public static partial void mouse_event(uint flags, int dx, int dy, uint data, nuint extraInfo);

    [LibraryImport("user32.dll")]
    public static partial nint GetForegroundWindow();

    [LibraryImport("user32.dll")]
    public static partial uint GetWindowThreadProcessId(nint window, out int process);

    // --- Session ---

    [StructLayout(LayoutKind.Sequential)]
    public struct LastInputInfo
    {
        public uint Size;
        public uint Time;
    }

    [LibraryImport("user32.dll")]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static partial bool GetLastInputInfo(ref LastInputInfo info);

    public const uint DesktopSwitchDesktop = 0x0100;

    [LibraryImport("user32.dll")]
    public static partial nint OpenInputDesktop(uint flags, [MarshalAs(UnmanagedType.Bool)] bool inherit, uint access);

    [LibraryImport("user32.dll")]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static partial bool SwitchDesktop(nint desktop);

    [LibraryImport("user32.dll")]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static partial bool CloseDesktop(nint desktop);

    // --- Fenêtres ---

    public const uint MbOk = 0x0;
    public const uint MbIconInformation = 0x40;
    public const uint MbSetForeground = 0x10000;

    [LibraryImport("user32.dll", StringMarshalling = StringMarshalling.Utf16)]
    public static partial int MessageBoxW(nint window, string text, string caption, uint type);

    /// <summary>Sans ça, sur un écran à 150 %, la capture ne couvrirait qu'une partie du bureau.</summary>
    public static readonly nint DpiAwarenessPerMonitorV2 = -4;

    [LibraryImport("user32.dll")]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static partial bool SetProcessDpiAwarenessContext(nint context);

    // --- Écrans ---

    public const int SmXVirtualScreen = 76;
    public const int SmYVirtualScreen = 77;
    public const int SmCxVirtualScreen = 78;
    public const int SmCyVirtualScreen = 79;

    [LibraryImport("user32.dll")]
    public static partial int GetSystemMetrics(int index);

    // --- Presse-papiers ---

    public const uint CfUnicodeText = 13;
    public const uint GmemMoveable = 0x0002;
    /// <summary>Parent d'une fenêtre « message seulement », invisible, juste pour posséder le presse-papiers.</summary>
    public static readonly nint HwndMessage = -3;

    [LibraryImport("user32.dll", EntryPoint = "CreateWindowExW", StringMarshalling = StringMarshalling.Utf16, SetLastError = true)]
    public static partial nint CreateWindowEx(uint exStyle, string className, string? windowName, uint style,
        int x, int y, int width, int height, nint parent, nint menu, nint instance, nint param);

    [LibraryImport("user32.dll")]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static partial bool DestroyWindow(nint window);

    [LibraryImport("user32.dll", SetLastError = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static partial bool OpenClipboard(nint owner);

    [LibraryImport("user32.dll")]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static partial bool CloseClipboard();

    [LibraryImport("user32.dll")]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static partial bool EmptyClipboard();

    [LibraryImport("user32.dll")]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static partial bool IsClipboardFormatAvailable(uint format);

    [LibraryImport("user32.dll")]
    public static partial nint GetClipboardData(uint format);

    [LibraryImport("user32.dll", SetLastError = true)]
    public static partial nint SetClipboardData(uint format, nint memory);

    [LibraryImport("kernel32.dll", SetLastError = true)]
    public static partial nint GlobalAlloc(uint flags, nuint bytes);

    [LibraryImport("kernel32.dll")]
    public static partial nint GlobalFree(nint memory);

    [LibraryImport("kernel32.dll")]
    public static partial nint GlobalLock(nint memory);

    [LibraryImport("kernel32.dll")]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static partial bool GlobalUnlock(nint memory);

    [LibraryImport("kernel32.dll")]
    public static partial nuint GlobalSize(nint memory);

    // --- Programmes ---

    /// <summary>Le droit le plus faible : suffit pour lire le chemin d'un programme, même d'un autre utilisateur.</summary>
    public const uint ProcessQueryLimitedInformation = 0x1000;

    [LibraryImport("kernel32.dll", SetLastError = true)]
    public static partial nint OpenProcess(uint access, [MarshalAs(UnmanagedType.Bool)] bool inherit, int processId);

    [LibraryImport("kernel32.dll", EntryPoint = "QueryFullProcessImageNameW", SetLastError = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static unsafe partial bool QueryFullProcessImageName(nint process, uint flags, char* path, ref uint size);

    [LibraryImport("kernel32.dll")]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static partial bool CloseHandle(nint handle);

    // --- Console ---

    /// <summary>Page de code « OEM » utilisée par cmd.exe pour sa sortie (850 en français).</summary>
    [LibraryImport("kernel32.dll")]
    public static partial uint GetOEMCP();

    // --- Console (l'agent est une application fenêtrée sans console, voir Terminal.cs) ---

    /// <summary>Se rattache à la console du programme parent (cmd, PowerShell).</summary>
    public const int AttachParentProcess = -1;

    [LibraryImport("kernel32.dll", SetLastError = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static partial bool AttachConsole(int processId);

    [LibraryImport("kernel32.dll", SetLastError = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static partial bool AllocConsole();

    public const int StdOutputHandle = -11;
    public const uint FileTypeDisk = 1;
    public const uint FileTypePipe = 3;

    [LibraryImport("kernel32.dll")]
    public static partial nint GetStdHandle(int which);

    [LibraryImport("kernel32.dll")]
    public static partial uint GetFileType(nint file);

    [LibraryImport("user32.dll", SetLastError = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static partial bool SetWindowPos(nint window, nint after, int x, int y, int width, int height, uint flags);

    /// <summary>
    /// Met une fenêtre déjà affichée devant toutes les autres, même celles qui restent au premier plan,
    /// sans lui donner le clavier. TopMost seul ne suffit pas quand elle s'ouvre sans le prendre.
    /// </summary>
    public static void PutOnTop(nint window)
    {
        const nint topMost = -1;
        const uint noSize = 0x1, noMove = 0x2, noActivate = 0x10, showWindow = 0x40;
        SetWindowPos(window, topMost, 0, 0, 0, 0, noSize | noMove | noActivate | showWindow);
    }

    public const uint MbIconWarning = 0x30;

    /// <summary>Remet à zéro le délai de mise en veille, sans garder l'écran allumé.</summary>
    public const uint ExecutionSystemRequired = 1;

    [LibraryImport("kernel32.dll")]
    public static partial uint SetThreadExecutionState(uint flags);
}
