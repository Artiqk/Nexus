using System.Security.Cryptography;
using System.Text;
using Nexus.Agent.Commands;

namespace Nexus.Agent;

/// <summary>
/// Côté propriétaire, sur son PC : « keygen » crée la clé de signature, « sign » signe cet
/// exécutable. L'agent se signe lui-même : sa version ne peut donc pas être mal recopiée.
/// </summary>
internal static class UpdateSigning
{
    private const int MinPassword = 12;
    // En dessous, c'est un « dotnet build », qui ne marche pas sans les fichiers à côté de lui.
    private const long MinStandaloneSize = 10L * Limits.Mb;
    private static readonly PbeParameters Encryption = new(PbeEncryptionAlgorithm.Aes256Cbc, HashAlgorithmName.SHA256, 600_000);

    public static int CreateKey(string keyFile)
    {
        var path = Path.GetFullPath(keyFile);
        // FILES et TRANSFER lisent le dossier de l'utilisateur : un serveur piraté pourrait y prendre la clé.
        if (path.StartsWith(UserFolder.Root + Path.DirectorySeparatorChar, StringComparison.OrdinalIgnoreCase))
            return Fail($"Keep the key outside {UserFolder.Root}: the phone and the server can read files there. A USB stick is best.");
        if (File.Exists(path)) return Fail($"{path} already exists. A key is never overwritten.");

        var password = AskPassword($"Choose a password ({MinPassword} characters or more): ");
        if (password.Length < MinPassword) return Fail("This password is too short.");
        if (AskPassword("Same password again: ") != password) return Fail("The two passwords are different.");

        using var key = ECDsa.Create(ECCurve.NamedCurves.nistP256);
        try
        {
            using var file = new FileStream(path, FileMode.CreateNew, FileAccess.Write);
            file.Write(Encoding.ASCII.GetBytes(key.ExportEncryptedPkcs8PrivateKeyPem(password, Encryption)));
        }
        catch (Exception error) when (error is IOException or UnauthorizedAccessException)
        {
            return Fail($"Cannot write {path}: {error.Message}");
        }

        Console.WriteLine();
        Console.WriteLine($"Signing key saved in {path}. Make an offline backup, and never put it on the server or on GitHub.");
        Console.WriteLine("Public key, to paste in UpdateKey.cs before building the agent (safe to share):");
        Console.WriteLine();
        Console.WriteLine(Convert.ToBase64String(key.ExportSubjectPublicKeyInfo()));
        Console.WriteLine();
        return 0;
    }

    /// <summary>Écrit NexusAgent.exe.json à côté de cet exécutable.</summary>
    public static int Sign(string keyFile)
    {
        if (!UpdateKey.IsSet) return Fail("This build has no update key. Paste the public key in UpdateKey.cs and build again.");
        if (Embedded.Read() is not null) return Fail("This copy was downloaded from the dashboard. Sign the original build instead.");

        using var exe = File.OpenRead(AgentPaths.Executable);
        if (exe.Length < MinStandaloneSize) return Fail("This is not the standalone build. Use: dotnet publish -c Release -r win-x64");

        using var key = ECDsa.Create();
        try
        {
            key.ImportFromEncryptedPem(File.ReadAllText(keyFile), AskPassword("Key password: "));
        }
        catch (Exception error) when (error is IOException or UnauthorizedAccessException or CryptographicException or ArgumentException)
        {
            return Fail($"Cannot open the key (wrong file or password): {error.Message}");
        }

        var manifest = UpdateManifest.Create(Watchdog.AgentVersion(), exe, key);
        // Contrôlée comme le fera un agent : une autre clé, ou un fichier trop gros, se voit ici et pas sur les PC.
        if (manifest.Refusal(UpdateKey.Public, "0.0.0") is { } refusal) return Fail($"Agents would refuse this update: {refusal}.");

        var output = AgentPaths.Executable + ".json";
        File.WriteAllText(output, manifest.ToJson());
        Console.WriteLine();
        Console.WriteLine($"Signed version {manifest.Version}: {output}");
        Console.WriteLine("Copy both files to the server's agent folder: the .exe first, then the .json.");
        return 0;
    }

    private static string AskPassword(string prompt)
    {
        Console.Write(prompt);
        if (Console.IsInputRedirected) return Console.ReadLine() ?? "";
        var password = new StringBuilder();
        while (true)
        {
            var pressed = Console.ReadKey(intercept: true); // Rien ne s'affiche.
            if (pressed.Key == ConsoleKey.Enter) break;
            if (pressed.Key == ConsoleKey.Backspace) password.Length = Math.Max(0, password.Length - 1);
            else if (!char.IsControl(pressed.KeyChar)) password.Append(pressed.KeyChar);
        }
        Console.WriteLine();
        return password.ToString();
    }

    private static int Fail(string message)
    {
        Console.WriteLine(message);
        return 1;
    }
}
