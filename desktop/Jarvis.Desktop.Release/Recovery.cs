using System.Security.Cryptography;
using System.Text;
using Jarvis.Desktop.Core;

static class Recovery
{
    static readonly string Profile = Path.Combine(Environment.GetFolderPath(
        Environment.SpecialFolder.LocalApplicationData),"JARVIS","DesktopRecovery");
    static readonly string Bootstrap = Path.Combine(Profile,"bootstrap.dpapi");
    static readonly PbeParameters Protection = new(PbeEncryptionAlgorithm.Aes256Cbc,HashAlgorithmName.SHA256,600000);
    static void LocalOnly()
    {
        if (!string.IsNullOrEmpty(Environment.GetEnvironmentVariable("CI")))
            throw new InvalidOperationException("Operação restrita à estação local.");
    }

    static void Save(string path,byte[] bytes)
    {
        using var file = new FileStream(path,FileMode.CreateNew,FileAccess.Write,FileShare.None);
        file.Write(bytes);
        file.Flush(true);
    }

    public static CngKey OperationalKey()
    {
        LocalOnly();
        using var pin = DesktopUpdateEngine.TrustedKey();
        var hash = Convert.ToHexString(SHA256.HashData(pin.ExportSubjectPublicKeyInfo()));
        using var mapping = Microsoft.Win32.Registry.CurrentUser.OpenSubKey(@"Software\JarvisDesktop\Signing");
        return CngKey.Open(mapping?.GetValue(hash) as string ?? "Jarvis.Desktop.Release.v1");
    }

    public static ECDsa Operational()
    {
        using var key = OperationalKey();
        return new ECDsaCng(key);
    }

    public static void Rotate(string publicFile)
    {
        LocalOnly();
        if (File.Exists(publicFile)) throw new IOException("Use um arquivo novo para a chave pública.");
        using var key = CngKey.Create(CngAlgorithm.ECDsaP256,"Jarvis.Desktop.Release."+Guid.NewGuid().ToString("N"),
            new CngKeyCreationParameters { ExportPolicy=CngExportPolicies.None,KeyUsage=CngKeyUsages.Signing });
        using var generated = new ECDsaCng(key);
        using var mapping = Microsoft.Win32.Registry.CurrentUser.CreateSubKey(@"Software\JarvisDesktop\Signing");
        mapping.SetValue(Convert.ToHexString(SHA256.HashData(generated.ExportSubjectPublicKeyInfo())),key.KeyName!);
        Save(publicFile,Encoding.ASCII.GetBytes(Convert.ToBase64String(key.Export(CngKeyBlobFormat.EccPublicBlob))));
        Console.WriteLine($"Nova chave pública criada. Identificador CNG: {key.KeyName}");
    }

    public static ECDsa Pin() => DesktopUpdateEngine.RecoveryKey();

    public static void Initialize(string publicFile)
    {
        LocalOnly();
        if (File.Exists(publicFile) || File.Exists(Bootstrap)) throw new IOException("Recuperação já inicializada.");
        Directory.CreateDirectory(Profile);
        using var key = ECDsa.Create(ECCurve.NamedCurves.nistP256);
        byte[] raw = key.ExportPkcs8PrivateKey();
        try { Save(Bootstrap,ProtectedData.Protect(raw,null,DataProtectionScope.CurrentUser)); }
        finally { CryptographicOperations.ZeroMemory(raw); }
        Save(publicFile,Encoding.ASCII.GetBytes(Convert.ToBase64String(key.ExportSubjectPublicKeyInfo())));
        Console.WriteLine("Cópia inicial protegida pelo perfil. Faça o backup portátil antes de trocar de PC.");
    }

    static ECDsa LoadLocal()
    {
        LocalOnly();
        byte[] raw = ProtectedData.Unprotect(File.ReadAllBytes(Bootstrap),null,DataProtectionScope.CurrentUser);
        try
        {
            var key = ECDsa.Create();
            key.ImportPkcs8PrivateKey(raw,out _);
            Check(key);
            return key;
        }
        finally { CryptographicOperations.ZeroMemory(raw); }
    }

    static void Check(ECDsa key)
    {
        using var pin = Pin();
        if (!pin.ExportSubjectPublicKeyInfo().SequenceEqual(key.ExportSubjectPublicKeyInfo()))
            throw new CryptographicException("Chave de recuperação incorreta.");
    }

    static char[] Secret()
    {
        if (Console.IsInputRedirected) throw new InvalidOperationException("Use um terminal interativo local.");
        Console.Write("Frase secreta do backup (mínimo 20 caracteres, sem eco): ");
        char[] buffer = new char[256];
        int length = 0;
        try
        {
            while (true)
            {
                var input = Console.ReadKey(true);
                if (input.Key == ConsoleKey.Enter) break;
                if (input.Key == ConsoleKey.Escape) throw new OperationCanceledException();
                if (input.Key == ConsoleKey.Backspace) length = Math.Max(0,length-1);
                else if (!char.IsControl(input.KeyChar))
                {
                    if (length == buffer.Length) throw new ArgumentException("Máximo de 256 caracteres.");
                    buffer[length++] = input.KeyChar;
                }
            }
            Console.WriteLine();
            if (length < 20) throw new ArgumentException("Frase curta.");
            return buffer[..length];
        }
        finally { Array.Clear(buffer); }
    }

    static ECDsa Restore(byte[] encrypted,char[] secret)
    {
        var key = ECDsa.Create();
        try
        {
            key.ImportEncryptedPkcs8PrivateKey(secret,encrypted,out var read);
            if (read != encrypted.Length) throw new CryptographicException();
            Check(key);
            return key;
        }
        catch { key.Dispose(); throw; }
    }

    public static ECDsa OpenBackup(string path)
    {
        LocalOnly();
        var secret = Secret();
        try { return Restore(File.ReadAllBytes(path),secret); }
        finally { Array.Clear(secret); }
    }

    public static void Backup(string path)
    {
        LocalOnly();
        if (!path.EndsWith(".p8enc",StringComparison.OrdinalIgnoreCase) || !Path.IsPathFullyQualified(path))
            throw new ArgumentException("Use um caminho absoluto em mídia offline com extensão .p8enc.");
        for (var parent = Directory.GetParent(path); parent != null; parent = parent.Parent)
            if (Directory.Exists(Path.Combine(parent.FullName,".git")) || File.Exists(Path.Combine(parent.FullName,".git")))
                throw new InvalidOperationException("Não grave chaves em um repositório.");
        using var key = LoadLocal();
        var secret = Secret();
        try
        {
            Console.WriteLine("Repita a frase.");
            var confirmation = Secret();
            try { if (!secret.SequenceEqual(confirmation)) throw new ArgumentException("Frases diferentes."); }
            finally { Array.Clear(confirmation); }
            Save(path,key.ExportEncryptedPkcs8PrivateKey(secret,Protection));
            using var restored = Restore(File.ReadAllBytes(path),secret);
            Proof(restored);
        }
        finally { Array.Clear(secret); }
    }

    static void Proof(ECDsa key)
    {
        using var pin = Pin();
        var challenge = RandomNumberGenerator.GetBytes(64);
        if (!pin.VerifyData(challenge,key.SignData(challenge,HashAlgorithmName.SHA256),HashAlgorithmName.SHA256))
            throw new CryptographicException();
        Console.WriteLine("Recuperação conferida com desafio independente.");
    }

    public static void Test(string path)
    {
        using var key = OpenBackup(path);
        Proof(key);
    }

    public static void Drill()
    {
        var password = Convert.ToBase64String(RandomNumberGenerator.GetBytes(48)).ToCharArray();
        var path = Path.Combine(Profile,Guid.NewGuid().ToString("N")+".p8enc");
        try
        {
            using (var source = LoadLocal()) Save(path,source.ExportEncryptedPkcs8PrivateKey(password,Protection));
            var encrypted = File.ReadAllBytes(path);
            try
            {
                using var wrong = Restore(encrypted,"incorrect".ToCharArray());
                throw new InvalidOperationException("Senha incorreta aceita.");
            }
            catch (CryptographicException) { Console.WriteLine("Senha incorreta recusada."); }
            using var recovered = Restore(encrypted,password);
            Proof(recovered);
            // Synthetic manifest only. No package, no deployable signature.
            var sample = System.Text.Json.JsonSerializer.SerializeToUtf8Bytes(
                new DesktopManifest(DesktopUpdateEngine.Product,"0.0.0",1,new string('0',64),new string('0',64)));
            DesktopUpdateEngine.VerifyTrusted(sample,recovered.SignData(sample,HashAlgorithmName.SHA256),new Version(0,0,0));
            Console.WriteLine("Manifesto sintético aceito pelo verificador da atualização.");
        }
        finally { Array.Clear(password); File.Delete(path); }
    }
}