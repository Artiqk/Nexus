using System.Security.Cryptography;
using System.Text;
using Nexus.Agent;

// Ce que l'agent doit accepter et refuser avant d'installer une mise à jour.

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

Console.WriteLine(failures == 0 ? "All update checks pass." : $"{failures} update check(s) failed.");
return failures;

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
