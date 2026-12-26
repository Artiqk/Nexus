using System.Security.Cryptography;
using System.Text;
using Nexus.Agent;

// Ce que l'agent doit accepter et refuser : une mise à jour, puis un message de SEC_CHAT. Et SHELL : ShellTests.cs.

using var key = ECDsa.Create(ECCurve.NamedCurves.nistP256);
using var otherKey = ECDsa.Create(ECCurve.NamedCurves.nistP256);
var publicKey = Convert.ToBase64String(key.ExportSubjectPublicKeyInfo());
var exe = Encoding.UTF8.GetBytes("MZ fake agent");
var good = UpdateManifest.Create("0.19.0", new MemoryStream(exe), key);
var failures = 0;

Check("signed and newer: accepted", good.Refusal(publicKey, "0.18.0") is null);
Check("survives JSON", UpdateManifest.Parse(good.ToJson()).Refusal(publicKey, "0.18.0") is null);
Check("0.19.0 is newer than 0.9.0", good.Refusal(publicKey, "0.9.0") is null);
Check("same version: refused", good.Refusal(publicKey, "0.19.0") is not null);
Check("older version: refused", good.Refusal(publicKey, "0.20.0") is not null);

Check("other key: refused", UpdateManifest.Create("0.19.0", new MemoryStream(exe), otherKey).Refusal(publicKey, "0.18.0") == "wrong signature");
Check("changed version: refused", (good with { Version = "0.20.0" }).Refusal(publicKey, "0.18.0") == "wrong signature");
Check("changed size: refused", (good with { Size = 14 }).Refusal(publicKey, "0.18.0") == "wrong signature");
Check("changed hash: refused", (good with { Sha256 = new string('0', 64) }).Refusal(publicKey, "0.18.0") == "wrong signature");
Check("signature not base64: refused", (good with { Signature = "!" }).Refusal(publicKey, "0.18.0") == "wrong signature");
Check("no key in the agent: refused", good.Refusal("", "0.18.0") == "wrong signature");
Check("empty manifest: refused", UpdateManifest.Parse("{}").Refusal(publicKey, "0.18.0") == "incomplete manifest");
Check("path in the version: refused", UpdateManifest.Create(@"..\..\0.19.0", new MemoryStream(exe), key).Refusal(publicKey, "0.18.0") == "invalid version");
Check("too big, even signed: refused", UpdateManifest.Create("0.19.0", new HugeStream(), key).Refusal(publicKey, "0.18.0") == "invalid size");

Check("the signed file: accepted", good.Matches(new MemoryStream(exe)));
Check("changed file: refused", !good.Matches(new MemoryStream(Encoding.UTF8.GetBytes("MZ evil agent"))));
Check("longer file: refused", !good.Matches(new MemoryStream([.. exe, 0])));

// SEC_CHAT : des valeurs calculées à part avec node:crypto (server/simulator/lib/fake-cipher.js), les mêmes que dans ProtocolTests.swift.
const string Phone = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE/5ARhBvAIE4NIebB2dA5+WcN4y0ipUrCwZHfvA+VTMJKdkP4i/sywccDin2dS8fMzYeGsJ3VxOWfk9K923qhsg==";
const string Offer = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEGUgp8HjaSdO9JiidacXgNWzeVxi3rVJqCYzeyeUy0SWX4DVD0uKyGVAI/JIHvgT9GTtop8Qg8fV6oYyKVHfhvg==";
using var identity = ECDsa.Create();
identity.ImportPkcs8PrivateKey(Convert.FromBase64String("MIGHAgEAMBMGByqGSM49AgEGCCqGSM49AwEHBG0wawIBAQQgP6QEyuNdi7bpRRxDEcgyiuhXypmuuEHTTyw+zpt3U9ihRANCAAShf9W8wGoGzwzlPu0WBYnv7eVr7jJ9+CvqCuyLZ8xQHy2EAI8sU/RqbfzZ7sv7RKLtKpe4tG0EFM9Hx22uUumV"), out _);

using (var line = NewLine())
{
    Check("cipher, the keys of the PC", line.Key == "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEoX/VvMBqBs8M5T7tFgWJ7+3la+4yffgr6grsi2fMUB8thACPLFP0am382e7L+0Si7SqXuLRtBBTPR8dtrlLplQ=="
        && line.Ephemeral == "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE99IQlA5pHErQ/w1QqKxmnueAOdepquMzRpDA41mHmFQCvxF3MOekvG9vZXpui3VXwRItiWE6m1X++n4/7k+ajg==");
    var signed = Encoding.UTF8.GetBytes($"nexus-cipher:1:pc-1:{Phone}:{Offer}:{line.Key}:{line.Ephemeral}:chat-1");
    Check("cipher, the PC signs the line", identity.VerifyData(signed, Convert.FromBase64String(line.Signature), HashAlgorithmName.SHA256, DSASignatureFormat.Rfc3279DerSequence));
    const string first = "5fd5ar15hfF2jxCdk9oqDNGhNfjaAaTcunvIAQ==";
    Check("cipher, a message changed on the way: refused", Refused(() => line.Open(1, first.Replace("5fd5", "AAAA"))));
    Check("cipher, a message skipped: refused", Refused(() => line.Open(2, first)));
    Check("cipher, a message of the phone", line.Open(1, first) == "Knock knock.");
    Check("cipher, the same message again: ignored", line.Open(1, first) is null);
    Check("cipher, an old message under a new number: refused", Refused(() => line.Open(2, first)));
    Check("cipher, a message of the PC", line.Seal("Who is this?? é") == (1, "bQrUpSoYqn30ppO78JthpglAiMCntkFJyaaHWe+PZpY="));
    Check("cipher, the same text never looks the same", line.Seal("Who is this?? é").Sealed != "bQrUpSoYqn30ppO78JthpglAiMCntkFJyaaHWe+PZpY=");
}
Check("cipher, an offer that is not a key: refused", Refused(() => new CipherLine(identity, "pc-1", Phone, "AAAA", "chat-1").Dispose()));
Check("cipher, an offer that is not base64: refused", Refused(() => new CipherLine(identity, "pc-1", Phone, "!", "chat-1").Dispose()));

await ShellTests.RunAsync(Check);

Console.WriteLine(failures == 0 ? "All checks pass." : $"{failures} check(s) failed.");
return failures;

CipherLine NewLine()
{
    var mine = ECDiffieHellman.Create();
    mine.ImportPkcs8PrivateKey(Convert.FromBase64String("MIGHAgEAMBMGByqGSM49AgEGCCqGSM49AwEHBG0wawIBAQQgD2oB0S+ugJJ4Hy7iDGxiWBC7HFzX9YZ/B8vdrBQ9RqmhRANCAAT30hCUDmkcStD/DVCorGae54A516mq4zNGkMDjWYeYVAK/EXcw56S8b29lem6LdVfBEi2JYTqbVf76fj/uT5qO"), out _);
    return new CipherLine(identity, mine, "pc-1", Phone, Offer, "chat-1");
}

static bool Refused(Action action)
{
    try { action(); }
    catch (CryptographicException) { return true; }
    return false;
}

void Check(string name, bool ok)
{
    if (!ok) failures++;
    Console.WriteLine($"{(ok ? "ok  " : "FAIL")} {name}");
}

/// <summary>Annonce une taille énorme sans rien contenir.</summary>
file sealed class HugeStream : MemoryStream
{
    public override long Length => UpdateManifest.MaxSize + 1;
}
