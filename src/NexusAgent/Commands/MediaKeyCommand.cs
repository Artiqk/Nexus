using System.Text.Json;

namespace Nexus.Agent.Commands;

/// <summary>
/// Touches multimédia, comme celles d'un clavier : Windows les transmet au lecteur actif
/// (Spotify, navigateur, etc.).
/// </summary>
internal sealed class MediaKeyCommand(string id, byte key) : ICommand
{
    public string Id => id;

    public static MediaKeyCommand PlayPause() => new("media_play_pause", Native.VkMediaPlayPause);

    public static MediaKeyCommand Previous() => new("media_previous", Native.VkMediaPrevTrack);

    public static MediaKeyCommand Next() => new("media_next", Native.VkMediaNextTrack);

    public Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        Native.keybd_event(key, 0, 0, 0);
        Native.keybd_event(key, 0, Native.KeyEventFKeyUp, 0);
        return Task.FromResult<object>(new { pressed = true });
    }
}
