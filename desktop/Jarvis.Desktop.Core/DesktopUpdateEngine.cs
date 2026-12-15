using System.Net.Http.Headers;
using System.Security.Cryptography;
using System.Text.Json;
using System.Text.Json.Serialization;

[assembly: System.Runtime.CompilerServices.InternalsVisibleTo("Jarvis.Desktop.Tests")]

namespace Jarvis.Desktop.Core;

[JsonUnmappedMemberHandling(JsonUnmappedMemberHandling.Disallow)]
public record DesktopManifest(string Product,string Version,long Bytes,string Sha256,string NotesSha256);

public sealed class DesktopUpdateEngine
{
    public const string Product = "jarvis-desktop-win-x64-v1";
    public const string Repository = "leonardovillela18/JARVIS-Releases";
    public const string Installer = "Jarvis.Desktop.Installer.exe";
    public const string Manifest = "desktop-update.json";
    public const string Signature = "desktop-update.sig";
    public static readonly Version Installed = new(typeof(DesktopUpdateEngine).Assembly.GetName().Version!.ToString(3));
    static readonly HttpClient Client = new() { Timeout = TimeSpan.FromMinutes(5) };

    public static Version Parse(string value)
    {
        if (!Version.TryParse(value,out var v) || v.Build < 0 || v.Revision >= 0 ||
            v.ToString() != value || v.Major > 65534 || v.Minor > 65534 || v.Build > 65534)
            throw new InvalidDataException("Versão inválida.");
        return v;
    }

    public static ECDsa TrustedKey()
    {
        using var stream = typeof(DesktopUpdateEngine).Assembly.GetManifestResourceStream("desktop-public")!;
        using var reader = new StreamReader(stream);
        using var key = CngKey.Import(Convert.FromBase64String(reader.ReadToEnd()),CngKeyBlobFormat.EccPublicBlob);
        return new ECDsaCng(key);
    }

    public static ECDsa RecoveryKey()
    {
        using var file = typeof(DesktopUpdateEngine).Assembly.GetManifestResourceStream("desktop-recovery")!;
        using var reader = new StreamReader(file);
        var bytes = Convert.FromBase64String(reader.ReadToEnd());
        var pin = ECDsa.Create();
        pin.ImportSubjectPublicKeyInfo(bytes,out var read);
        if (read != bytes.Length || pin.KeySize != 256) throw new CryptographicException();
        return pin;
    }

    public static DesktopManifest VerifyTrusted(byte[] body,byte[] signature,Version expected)
    {
        using var key = TrustedKey();
        try { return Verify(body,signature,expected,key); }
        catch (CryptographicException)
        {
            using var recovery = RecoveryKey();
            return Verify(body,signature,expected,recovery);
        }
    }

    internal static DesktopManifest Verify(byte[] body,byte[] signature,Version expected,ECDsa key)
    {
        if (signature.Length != 64 || !key.VerifyData(body,signature,HashAlgorithmName.SHA256))
            throw new CryptographicException("Assinatura inválida.");
        var m = JsonSerializer.Deserialize<DesktopManifest>(body) ?? throw new InvalidDataException();
        if (m.Product != Product || Parse(m.Version) != expected || m.Bytes is <= 0 or > 419430400 ||
            m.Sha256.Length != 64 || m.NotesSha256.Length != 64 ||
            !m.Sha256.All(Uri.IsHexDigit) || !m.NotesSha256.All(Uri.IsHexDigit))
            throw new InvalidDataException("Manifesto incompatível.");
        return m;
    }

    public static void VerifyFile(Stream package,DesktopManifest manifest)
    {
        if (package.Length != manifest.Bytes ||
            !CryptographicOperations.FixedTimeEquals(SHA256.HashData(package),Convert.FromHexString(manifest.Sha256)))
            throw new CryptographicException("Integridade do instalador inválida.");
    }

    internal static Version? Candidate(JsonElement releases,Version installed)
    {
        Version? newest = null;
        foreach (var item in releases.EnumerateArray())
        {
            var tag = item.GetProperty("tag_name").GetString();
            if (item.GetProperty("draft").GetBoolean() || tag == null ||
                !tag.StartsWith("desktop-v",StringComparison.Ordinal)) continue;
            var version = Parse(tag[9..]);
            if (version > installed && (newest == null || version > newest)) newest = version;
        }
        return newest;
    }

    static string Asset(Version version,string file) =>
        $"https://github.com/{Repository}/releases/download/desktop-v{version}/{file}";

    static async Task Fetch(string url,Stream output,long limit,CancellationToken token)
    {
        using var request = new HttpRequestMessage(HttpMethod.Get,url);
        request.Headers.UserAgent.Add(new ProductInfoHeaderValue("JarvisDesktop",Installed.ToString()));
        using var response = await Client.SendAsync(request,HttpCompletionOption.ResponseHeadersRead,token);
        response.EnsureSuccessStatusCode();
        if (response.RequestMessage?.RequestUri?.Scheme != "https" || response.Content.Headers.ContentLength > limit)
            throw new InvalidDataException();
        using var stream = await response.Content.ReadAsStreamAsync(token);
        var buffer = new byte[81920];
        int n;
        while ((n = await stream.ReadAsync(buffer,token)) > 0)
        {
            limit -= n;
            if (limit < 0) throw new InvalidDataException();
            await output.WriteAsync(buffer.AsMemory(0,n),token);
        }
    }

    static async Task<byte[]> Read(string url,int limit,CancellationToken token)
    {
        using var data = new MemoryStream();
        await Fetch(url,data,limit,token);
        return data.ToArray();
    }

    public async Task<DesktopManifest?> Check(CancellationToken token)
    {
        Version? latest = null;
        for (int page = 1; page <= 50; page++)
        {
            var url = $"https://api.github.com/repos/{Repository}/releases?per_page=100&page={page}";
            using var json = JsonDocument.Parse(await Read(url,8388608,token));
            latest = Candidate(json.RootElement,latest ?? Installed) ?? latest;
            if (json.RootElement.GetArrayLength() < 100) break;
            if (page == 50) throw new InvalidDataException("Consulta incompleta.");
        }
        if (latest == null) return null;
        return VerifyTrusted(await Read(Asset(latest,Manifest),4096,token),
            await Read(Asset(latest,Signature),64,token),latest);
    }

    public async Task Download(DesktopManifest release,string directory,CancellationToken token)
    {
        var version = Parse(release.Version);
        if (version <= Installed) throw new InvalidDataException("Versão antiga.");
        var body = await Read(Asset(version,Manifest),4096,token);
        var signature = await Read(Asset(version,Signature),64,token);
        if (VerifyTrusted(body,signature,version) != release) throw new CryptographicException("A publicação mudou.");
        File.WriteAllBytes(Path.Combine(directory,Manifest),body);
        File.WriteAllBytes(Path.Combine(directory,Signature),signature);
        string destination = Path.Combine(directory,Installer);
        using var output = new FileStream(destination,FileMode.CreateNew,FileAccess.ReadWrite,FileShare.None);
        await Fetch(Asset(version,Installer),output,release.Bytes,token);
        output.Position = 0;
        VerifyFile(output,release);
    }
}