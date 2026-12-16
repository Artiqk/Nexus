using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// Touches multimédia, comme celles d'un clavier : Windows les transmet au lecteur actif
/// (Spotify, navigateur, etc.).
/// </summary>
internal sealed class MediaKeyCommand(string id, byte key) : ICommand
{
    public string Id => id;

    public static MediaKeyCommand PlayPause() => new(CommandIds.MediaPlayPause, Native.VkMediaPlayPause);

    public static MediaKeyCommand Previous() => new(CommandIds.MediaPrevious, Native.VkMediaPrevTrack);

    public static MediaKeyCommand Next() => new(CommandIds.MediaNext, Native.VkMediaNextTrack);

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        Native.keybd_event(key, 0, 0, 0);
        Native.keybd_event(key, 0, Native.KeyEventFKeyUp, 0);
        return Task.FromResult<object>(new { pressed = true });
    }
}
