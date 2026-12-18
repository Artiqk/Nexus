using System.Text.Json;
using Windows.Media.Control;

namespace Nexus.Agent.Commands;

/// <summary>
/// now_playing : ce que Windows montre dans ses contrôles média (Spotify, un navigateur,
/// le lecteur multimédia…). state vaut null quand rien ne joue ni n'est en pause.
/// </summary>
internal sealed class NowPlayingCommand : ICommand
{
    public string Id => CommandIds.NowPlaying;

    public async Task<object> RunAsync(JsonElement? parameters, CancellationToken cancel)
    {
        Parameters.Read(parameters);
        var manager = await GlobalSystemMediaTransportControlsSessionManager.RequestAsync().AsTask(cancel);
        var session = manager.GetCurrentSession();
        if (session is null) return Nothing();
        var playback = session.GetPlaybackInfo();
        var state = playback?.PlaybackStatus switch
        {
            GlobalSystemMediaTransportControlsSessionPlaybackStatus.Playing => "playing",
            GlobalSystemMediaTransportControlsSessionPlaybackStatus.Paused => "paused",
            _ => null,
        };
        if (state is null) return Nothing();

        GlobalSystemMediaTransportControlsSessionMediaProperties? media = null;
        try
        {
            media = await session.TryGetMediaPropertiesAsync().AsTask(cancel);
        }
        catch (Exception error) when (error is not OperationCanceledException)
        {
            Log.Info($"now_playing: no media properties ({error.Message}).");
        }

        // La position donnée par Windows date de sa dernière mise à jour : on avance d'autant si ça joue.
        var timeline = session.GetTimelineProperties();
        double? position = null, duration = null;
        if (timeline is not null && timeline.EndTime > TimeSpan.Zero)
        {
            var at = timeline.Position;
            if (state == "playing" && timeline.LastUpdatedTime > DateTimeOffset.MinValue)
                at += DateTimeOffset.Now - timeline.LastUpdatedTime;
            duration = Math.Round((timeline.EndTime - timeline.StartTime).TotalSeconds);
            position = Math.Round(Math.Clamp((at - timeline.StartTime).TotalSeconds, 0, duration.Value));
        }

        return new
        {
            state,
            app = AppName(session.SourceAppUserModelId),
            title = Clip(media?.Title),
            artist = Clip(string.IsNullOrWhiteSpace(media?.Artist) ? media?.AlbumArtist : media?.Artist),
            position_s = position,
            duration_s = duration,
        };
    }

    private static object Nothing() => new { state = (string?)null };

    private static string? Clip(string? text) =>
        string.IsNullOrWhiteSpace(text) ? null : text.Length > 200 ? text[..200] : text.Trim();

    /// <summary>« Spotify.exe », « SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify », « Chrome » → un nom lisible.</summary>
    internal static string AppName(string? id)
    {
        if (string.IsNullOrWhiteSpace(id)) return "Unknown app";
        var name = id;
        var bang = name.LastIndexOf('!');
        if (bang >= 0 && bang < name.Length - 1) name = name[(bang + 1)..];
        name = name.Split('\\', '/')[^1];
        if (name.EndsWith(".exe", StringComparison.OrdinalIgnoreCase)) name = name[..^4];
        if (name.Equals("App", StringComparison.OrdinalIgnoreCase) && bang > 0)
        {
            // Applications du Store dont l'entrée s'appelle « App » : le nom du paquet, sans l'éditeur.
            var package = id[..bang].Split('_')[0];
            name = package[(package.LastIndexOf('.') + 1)..];
        }
        if (name.Equals("msedge", StringComparison.OrdinalIgnoreCase)) return "Edge";
        return name.Length == 0 ? "Unknown app" : char.ToUpperInvariant(name[0]) + name[1..];
    }
}
