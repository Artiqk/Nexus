namespace Nexus.Agent.Commands;

/// <summary>
/// La liste fermée des commandes de cet agent. C'est elle qui est annoncée dans « hello »,
/// et rien d'autre ne peut être exécuté, quoi qu'envoie le serveur.
/// </summary>
internal sealed class CommandRegistry
{
    private readonly Dictionary<string, ICommand> _commands;

    public CommandRegistry(IEnumerable<ICommand> commands) =>
        _commands = commands.ToDictionary(command => command.Id, StringComparer.Ordinal);

    public static CommandRegistry Create(AgentConfig config, AgentUpdateCommand? update)
    {
        List<ICommand> commands =
        [
            PowerCommand.Shutdown(),
            PowerCommand.Restart(),
            PowerCommand.Sleep(),
            new TimerStatusCommand(),
            new TimerAbortCommand(),
            new ScreenshotCommand(),
            new ScreenListCommand(),
            new PingCommand(),
            new TracerouteCommand(),
            new PortScanCommand(),
            AudioCommand.Mute(),
            AudioCommand.VolumeSet(),
            AudioCommand.VolumeGet(),
            new NowPlayingCommand(),
            new AudioOutputsCommand(),
            new AudioOutputSetCommand(),
            ClipboardCommand.Set(),
            ClipboardCommand.Get(),
            new DropFileCommand(),
            new EavesdropCommand(),
            new FileGetCommand(),
            new FileListCommand(),
            new FileSearchCommand(),
            new FileRenameCommand(),
            new FileDeleteCommand(),
            new FilePreviewCommand(),
            new ProcessListCommand(),
            new ProcessKillCommand(),
            new ProfileCommand(),
            new EventLogCommand(),
            new LiveStatsCommand(),
            new NetworkDevicesCommand(),
            new MessageBoxCommand(),
            new LockCommand(),
            new BsodCommand(),
            new BsodCloseCommand(),
            new BsodStatusCommand(),
            new ScreamerCommand(),
            new BlackoutCommand(),
            new BlackoutStatusCommand(),
            MediaKeyCommand.PlayPause(),
            MediaKeyCommand.Previous(),
            MediaKeyCommand.Next(),
            new OpenUrlCommand(),
            new AppListCommand(config.Apps),
            new LaunchAppCommand(config.Apps),
        ];

        // Absente sans clé de signature : le téléphone ne propose alors pas de mise à jour.
        if (update is not null) commands.Add(update);

        // Seulement si activé à la main dans config.json, jamais à distance.
        if (config.Shell) commands.Add(new ShellCommand());

        return new CommandRegistry(commands);
    }

    public IReadOnlyCollection<string> Ids => _commands.Keys;

    public ICommand? Find(string cmdId) => _commands.GetValueOrDefault(cmdId);
}
