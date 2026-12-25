using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text;

namespace Nexus.Agent.Commands;

/// <summary>
/// Les applications du menu Démarrer (le dossier virtuel « AppsFolder » de Windows) : programmes
/// installés et applications du Store. Le téléphone n'en reçoit qu'un nom et une empreinte, jamais
/// un chemin.
/// </summary>
internal static class StartMenu
{
    private const string Folder = "shell:AppsFolder";
    private const int MaxApps = 1000;

    /// <param name="Target">Le nom de l'application dans AppsFolder, que Windows sait ouvrir.</param>
    internal sealed record App(string Id, string Name, string Target)
    {
        public string Path => $"{Folder}\\{Target}";
    }

    /// <summary>Lue à chaque demande : une application installée depuis y est déjà.</summary>
    public static Task<IReadOnlyList<App>> ListAsync(CancellationToken cancel)
    {
        var done = new TaskCompletionSource<IReadOnlyList<App>>(TaskCreationOptions.RunContinuationsAsynchronously);
        // Les objets du shell de Windows demandent un fil STA.
        var thread = new Thread(() =>
        {
            try { done.SetResult(Read()); }
            catch (Exception error) { done.SetException(new CommandError("APPS_UNREADABLE", $"Windows did not list its apps: {error.Message}")); }
        })
        {
            IsBackground = true,
            Name = "start menu",
        };
        thread.SetApartmentState(ApartmentState.STA);
        thread.Start();
        return done.Task.WaitAsync(cancel);
    }

    /// <summary>Stable d'un démarrage à l'autre, pour les routines et les récentes du téléphone.</summary>
    internal static string IdOf(string target) =>
        "start:" + Convert.ToHexStringLower(SHA256.HashData(Encoding.UTF8.GetBytes(target)))[..16];

    private static IReadOnlyList<App> Read()
    {
        var itemId = typeof(IShellItem).GUID;
        SHCreateItemFromParsingName(Folder, 0, ref itemId, out var found);
        var folder = (IShellItem)found;
        var handler = new Guid("94f60519-2850-4924-aa5a-d15e84868039"); // BHID_EnumItems
        var listId = typeof(IEnumShellItems).GUID;
        Marshal.ThrowExceptionForHR(folder.BindToHandler(0, ref handler, ref listId, out var entries));
        var list = (IEnumShellItems)entries;

        var apps = new List<App>();
        while (apps.Count < MaxApps && list.Next(1, out var item, out var count) == 0 && count == 1)
        {
            try
            {
                var name = Text(item, 0); // SIGDN_NORMALDISPLAY
                var target = Text(item, 0x80018001); // SIGDN_PARENTRELATIVEPARSING
                if (string.IsNullOrWhiteSpace(name) || string.IsNullOrEmpty(target)) continue;
                apps.Add(new App(IdOf(target), name.Length > 60 ? name[..60] : name, target));
            }
            finally
            {
                Marshal.ReleaseComObject(item);
            }
        }
        Marshal.ReleaseComObject(list);
        Marshal.ReleaseComObject(folder);
        return apps;
    }

    private static string? Text(IShellItem item, uint kind)
    {
        if (item.GetDisplayName(kind, out var pointer) != 0) return null;
        try { return Marshal.PtrToStringUni(pointer); }
        finally { Marshal.FreeCoTaskMem(pointer); }
    }

    [DllImport("shell32.dll", CharSet = CharSet.Unicode, PreserveSig = false)]
    private static extern void SHCreateItemFromParsingName(string path, nint context, ref Guid id, [MarshalAs(UnmanagedType.IUnknown)] out object item);
}

[ComImport, Guid("43826d1e-e718-42ee-bc55-a1e261c37bfe"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
internal interface IShellItem
{
    [PreserveSig] int BindToHandler(nint context, ref Guid handler, ref Guid id, [MarshalAs(UnmanagedType.IUnknown)] out object result);
    [PreserveSig] int GetParent(out IShellItem parent);
    [PreserveSig] int GetDisplayName(uint kind, out nint name);
}

[ComImport, Guid("70629033-e363-4a28-a567-0db78006e6d7"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
internal interface IEnumShellItems
{
    [PreserveSig] int Next(uint count, out IShellItem item, out uint fetched);
}
