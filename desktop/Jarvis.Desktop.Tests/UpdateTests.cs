using System.Security.Cryptography;
using System.Text.Json;
using Jarvis.Desktop.Core;
using static Jarvis.Desktop.Core.DesktopUpdateEngine;

static class UpdateTests
{
    public static void Run(Action<bool,string> check)
    {
        void Reject(Action action,string title)
        {
            try { action(); }
            catch (Exception e) when (e is CryptographicException or InvalidDataException or JsonException)
            {
                check(true,title);
                return;
            }
            throw new InvalidOperationException(title);
        }
        using var list = JsonDocument.Parse("""
            [{"tag_name":"jarvis-9999","draft":false},{"tag_name":"desktop-v3.0.0","draft":true},
             {"tag_name":"desktop-v1.9.1","draft":false},{"tag_name":"desktop-v1.10.0","draft":false}]
            """);
        var target = new Version(1,10,0);
        check(Candidate(list.RootElement,new Version(1,0,0)) == target,"Canal Desktop ignora APK e rascunho, ordena numericamente");
        check(Candidate(list.RootElement,target) == null,"Sem reinstalação ou downgrade");
        Reject(()=>Parse("01.2.3"),"Versão não canônica recusada");
        using var signer = ECDsa.Create(ECCurve.NamedCurves.nistP256);
        byte[] package = [1,2,3,4];
        string digest = Convert.ToHexString(SHA256.HashData(package));
        var manifest = new DesktopManifest(Product,target.ToString(),package.Length,digest,digest);
        byte[] body = JsonSerializer.SerializeToUtf8Bytes(manifest);
        byte[] signature = signer.SignData(body,HashAlgorithmName.SHA256);
        check(Verify(body,signature,target,signer) == manifest,"Assinatura ECDSA válida com chave efêmera");
        using var trusted = TrustedKey();
        check(trusted.KeySize == 256,"Chave pública incorporada no assembly");
        Reject(()=>VerifyTrusted(body,signature,target),"Origem diferente da chave incorporada");
        Reject(()=>Verify(body,signature,new Version(2,0,0),signer),"Troca de tag recusada");
        Reject(()=>Verify(body,signature[..63],target,signer),"Assinatura truncada");
        body[0] ^= 1;
        Reject(()=>Verify(body,signature,target,signer),"Manifesto adulterado");
        VerifyFile(new MemoryStream(package),manifest);
        check(true,"SHA-256 e tamanho do instalador");
        Reject(()=>VerifyFile(new MemoryStream([1,2,3]),manifest),"Pacote incompleto");
        Reject(()=>VerifyFile(new MemoryStream([1,2,3,0]),manifest),"Pacote adulterado");
        var test = Directory.CreateTempSubdirectory("JarvisSwap-").FullName;
        string root = Path.Combine(test,"app"), stage = Path.Combine(test,"next"), backup = Path.Combine(test,"old");
        Directory.CreateDirectory(root);
        Directory.CreateDirectory(stage);
        File.WriteAllText(Path.Combine(root,"version"),"1");
        File.WriteAllText(Path.Combine(stage,"version"),"2");
        string Read() => File.ReadAllText(Path.Combine(root,"version"));
        bool running = true, committed = false;
        void Stop() => running = false;
        void Start() => running = true;
        void Complete() => committed = true;
        try
        {
            InstallSwap.Apply(root,stage,backup,Stop,()=>{
                if (Read()=="2") throw new IOException("Falha simulada");
                Start();
            },Complete);
            throw new InvalidOperationException("Falha ignorada");
        }
        catch (IOException) { check(committed && running && Read()=="1","Falha ao iniciar restaura a instalação anterior"); }
        stage = Directory.GetDirectories(test,"app.failed-*").Single();
        committed = false;
        InstallSwap.Apply(root,stage,backup,Stop,Start,Complete);
        check(running && committed && Read()=="2" && Directory.Exists(backup),"Troca com cópia recuperável");
        InstallSwap.Restore(root,backup,Stop,Start,Complete);
        check(Read()=="1" && running,"Recuperação após interrupção");
        foreach (var folder in Directory.GetDirectories(test))
        {
            File.Delete(Path.Combine(folder,"version"));
            Directory.Delete(folder);
        }
        Directory.Delete(test);
    }
}