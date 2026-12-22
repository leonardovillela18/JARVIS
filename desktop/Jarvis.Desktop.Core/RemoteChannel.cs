using System.Security.Cryptography;
using System.Buffers.Binary;
using System.Net.Security;
using System.Security.Cryptography.X509Certificates;
using System.Text;
using System.Text.Json;

namespace Jarvis.Desktop.Core;

public static class RemoteChannel
{
    public static X509Certificate2 Identity(string keyName)
    {
        using var key = CngKey.Exists(keyName) ? CngKey.Open(keyName) :
            CngKey.Create(CngAlgorithm.Rsa,keyName,new CngKeyCreationParameters {
                ExportPolicy = CngExportPolicies.None, KeyUsage = CngKeyUsages.Signing,
                Parameters = { new CngProperty("Length",BitConverter.GetBytes(3072),CngPropertyOptions.None) }
            });
        using var rsa = new RSACng(key);
        var csr = new CertificateRequest("CN=JarvisDesktop",rsa,HashAlgorithmName.SHA256,RSASignaturePadding.Pkcs1);
        return csr.CreateSelfSigned(DateTimeOffset.UtcNow.AddMinutes(-5),DateTimeOffset.UtcNow.AddYears(2));
    }

    public static async Task<bool> Serve(Stream stream, X509Certificate2 certificate, RemoteAccess access,
        string address, CancellationToken token)
    {
        using var tls = new SslStream(stream);
        await tls.AuthenticateAsServerAsync(new SslServerAuthenticationOptions {
            ServerCertificate = certificate, AllowRenegotiation = false,
            EnabledSslProtocols = System.Security.Authentication.SslProtocols.Tls12 |
                System.Security.Authentication.SslProtocols.Tls13
        },token);
        var challenge = new Challenge();
        await tls.WriteAsync(Encoding.ASCII.GetBytes(challenge.Value),token);
        byte[] header = new byte[4];
        await tls.ReadExactlyAsync(header,token);
        int length = BinaryPrimitives.ReadInt32BigEndian(header);
        if (length is <= 0 or > 150000) return false;
        var body = new byte[length];
        await tls.ReadExactlyAsync(body,token);
        var request = JsonSerializer.Deserialize<MobileRequest>(body);
        if (request == null) return false;
        var result = access.Handle(challenge,request,address);
        var response = JsonSerializer.SerializeToUtf8Bytes(result);
        BinaryPrimitives.WriteInt32BigEndian(header,response.Length);
        await tls.WriteAsync(header,token);
        await tls.WriteAsync(response,token);
        return result.Ok;
    }
}

