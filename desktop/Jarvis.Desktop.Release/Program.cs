using System.Security.Cryptography;
using System.Text.Json;
using Jarvis.Desktop.Core;
using static Jarvis.Desktop.Core.DesktopUpdateEngine;

try { Execute(args); }
catch (Exception error)
{
    Console.Error.WriteLine($"Falha na operação de release: {error.Message}");
    Environment.ExitCode = 1;
}

static void Execute(string[] args)
{
    if (args is ["init-recovery",var destination]) { Recovery.Initialize(destination); return; }
    if (args is ["backup",var fileName]) { Recovery.Backup(fileName); return; }
    if (args is ["restore-test",var source]) { Recovery.Test(source); return; }
    if (args is ["drill"]) { Recovery.Drill(); return; }
    if (args is ["rotate-operational",var publicFile]) { Recovery.Rotate(publicFile); return; }
    if (args is ["check"])
    {
        using var timeout = new CancellationTokenSource(TimeSpan.FromSeconds(45));
        var update = new DesktopUpdateEngine().Check(timeout.Token).GetAwaiter().GetResult();
        Console.WriteLine(update == null ? "Nenhuma versão Windows mais recente." : $"Versão verificada: {update.Version}");
        return;
    }
    if (args is ["check-key"])
    {
        using var local = Recovery.OperationalKey();
        using var signing = new ECDsaCng(local);
        using var pin = TrustedKey();
        var proof = RandomNumberGenerator.GetBytes(32);
        if (local.ExportPolicy != CngExportPolicies.None ||
            !pin.VerifyData(proof, signing.SignData(proof,HashAlgorithmName.SHA256),HashAlgorithmName.SHA256))
            throw new CryptographicException("A chave local não corresponde à chave confiável.");
        Console.WriteLine("Chave CNG não exportável conferida por desafio.");
        return;
    }
    if (args is not (["prepare" or "sign" or "verify",_,_] or ["sign-recovery",_,_,_]))
        throw new ArgumentException("prepare|sign|verify PASTA VERSÃO");
    var dir = Path.GetFullPath(args[1]);
    var version = Parse(args[2]);
    if (version != Installed) throw new InvalidDataException("Use a revisão do código correspondente à versão.");
    string FileAt(string name) => Path.Combine(dir,name);
    using var file = File.OpenRead(FileAt(Installer));
    var digest = Convert.ToHexString(SHA256.HashData(file));
    var notes = File.ReadAllBytes(FileAt("RELEASE_NOTES.md"));
    if (!System.Text.Encoding.UTF8.GetString(notes).StartsWith($"# JARVIS Desktop {version}\n",StringComparison.Ordinal) &&
        !System.Text.Encoding.UTF8.GetString(notes).StartsWith($"# JARVIS Desktop {version}\r\n",StringComparison.Ordinal))
        throw new InvalidDataException("Confira a versão das notas.");
    var data = JsonSerializer.SerializeToUtf8Bytes(new DesktopManifest(Product,version.ToString(),file.Length,digest,
        Convert.ToHexString(SHA256.HashData(notes))));
    var checksum = $"{digest}  {Installer}\n";
    if (args[0] == "prepare")
    {
        File.WriteAllBytes(FileAt(Manifest),data);
        File.WriteAllText(FileAt(Installer+".sha256"),checksum);
        return;
    }
    if (!File.ReadAllBytes(FileAt(Manifest)).SequenceEqual(data) || File.ReadAllText(FileAt(Installer+".sha256")) != checksum)
        throw new InvalidDataException("Os arquivos não correspondem ao manifesto.");
    if (args[0] is "sign" or "sign-recovery")
    {
        if (!string.IsNullOrEmpty(Environment.GetEnvironmentVariable("CI"))) throw new InvalidOperationException();
        using var trusted = args[0] == "sign" ? TrustedKey() : Recovery.Pin();
        using var signer = args[0] == "sign" ? Recovery.Operational() : Recovery.OpenBackup(args[3]);
        if (!trusted.ExportSubjectPublicKeyInfo().SequenceEqual(signer.ExportSubjectPublicKeyInfo()))
            throw new CryptographicException("Chave não autorizada.");
        Console.WriteLine($"Instalador {version} SHA-256 {digest}");
        Console.Write("Após revisar os artefatos, digite ASSINAR para confirmar: ");
        if (Console.ReadLine() != "ASSINAR") throw new OperationCanceledException();
        File.WriteAllBytes(FileAt(Signature),signer.SignData(data,HashAlgorithmName.SHA256));
    }
    VerifyTrusted(data,File.ReadAllBytes(FileAt(Signature)),version);
    Console.WriteLine($"Manifesto, instalador e notas verificados para {version}.");
}
