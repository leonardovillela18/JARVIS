using Jarvis.Desktop.Core;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Net;
using System.Net.Sockets;
using System.Net.Security;
using System.Text;
using System.Text.Json;
using System.Buffers.Binary;

sealed class TestClock : TimeProvider
{
    public DateTimeOffset Now = DateTimeOffset.UtcNow;
    public override DateTimeOffset GetUtcNow() => Now;
}

static class RemoteTests
{
    public static async Task Run(Action<bool,string> check)
    {
        const string phone = "100.72.1.2";
        var here = new IPEndPoint(IPAddress.Parse("100.70.0.1"),21118);
        var peerPhone = new IPEndPoint(IPAddress.Parse(phone),50000);
        var observed = RemoteReport.Observe("running",21118,here.Address,peerPhone.Address,
            [new(IPAddress.Any,21118)],[(here,peerPhone)]);
        check(observed.Listening && observed.Transport,"Transporte do celular na porta privada");
        var unrelated = RemoteReport.Observe("running",21118,here.Address,peerPhone.Address,
            [new(IPAddress.Loopback,21118)],[(here,new IPEndPoint(IPAddress.Loopback,3000))]);
        check(!unrelated.Listening && !unrelated.Transport,"Conexões de terceiros e listener local ignorados");
        var console = new ConsoleAccess();
        check(!console.Unlocked(1),"Sessão desconhecida bloqueada");
        console.Notify(1,true);
        check(console.Unlocked(1) && !console.Unlocked(2),"Desbloqueio isolado por sessão");
        console.Notify(1,false);
        check(!console.Unlocked(1),"Bloqueio invalida presença");
        var clock = new TestClock();
        Device[] saved = [];
        int calls = 0;
        var access = new RemoteAccess([],items=>saved=items,clock,dispatch:(_,payload)=>{
            calls++;
            return new(true,Result:"ok",Done:true,Remote:payload.EndsWith(":remote",StringComparison.Ordinal)
                ? new RemoteReport(observed,unrelated,true) : null);
        });
        using var signer = ECDsa.Create(ECCurve.NamedCurves.nistP256);
        string key = Convert.ToBase64String(signer.ExportSubjectPublicKeyInfo());
        MobileRequest Sign(string nonce,string op,string code = "")
        {
            var data = Encoding.UTF8.GetBytes($"JARVIS/1\n{nonce}\n{op}\n{key}\n{code}");
            return new(op,key,code,Convert.ToBase64String(signer.SignData(data,HashAlgorithmName.SHA256,
                DSASignatureFormat.Rfc3279DerSequence)));
        }
        bool Send(string op,string code = "",string addr = phone)
        {
            var c = new Challenge();
            return access.Handle(c,Sign(c.Value,op,code),addr).Ok;
        }
        check(RemoteAccess.TailAddress(IPAddress.Parse(phone)) &&
            !RemoteAccess.TailAddress(IPAddress.Loopback) && !RemoteAccess.TailAddress(IPAddress.Parse("100.128.0.1")),
            "Restrição à faixa privada");
        try { access.Invite(false); throw new Exception(); }
        catch (UnauthorizedAccessException) { check(true,"Pareamento fora do console recusado"); }
        check(!Send("status") && !Send("revoke"),"Sem autorização");
        var expired = access.Invite(true);
        clock.Now += TimeSpan.FromMinutes(2);
        check(!Send("pair",expired),"Convite expirado");
        var exhausted = access.Invite(true);
        for (int i=0; i<5; i++) Send("pair","errado");
        check(!Send("pair",exhausted) && !access.Enabled,"Limite de tentativas");
        var code = access.Invite(true);
        check(!Send("pair","invalido"),"Código inválido");
        check(Send("pair",code) && !Send("pair",code),"Uso único");
        var ownerAccess=new RemoteAccess([saved[0] with{Owner="local"}],_=>{},clock);
        check(!ownerAccess.Revoke(saved[0].Id,"outro")&&ownerAccess.Revoke(saved[0].Id,"local")&&!ownerAccess.Enabled,
            "Revogação individual restrita ao proprietário");
        var id = Guid.NewGuid().ToString("N")+":";
        check(!Send("tool",id+"cmd") && !Send("tool",id+"open-vscode:--args") &&
            !Send("tool",id+"shutdown","100.72.1.9") && calls == 0,"Comandos, argumentos e dispositivo indevido recusados");
        check(Send("tool",id+"ram") && calls == 1,"Despacho assinado de RAM");
        check(Send("tool",id+"overview|") && !Send("tool",id+"overview|", "100.72.1.9"),"Desktop Control vinculado ao celular autenticado");
        var challenge = new Challenge();
        var signed = Sign(challenge.Value,"status");
        check(access.Handle(challenge,signed,phone).Ok && !access.Handle(challenge,signed,phone).Ok &&
            !access.Handle(new Challenge(),signed,phone).Ok,"Replay na mesma conexão e em outra");
        var bad = new Challenge();
        check(!access.Handle(bad,Sign(bad.Value,"status") with { Operation="revoke" },phone).Ok,"Assinatura adulterada");
        check(!Send("exec") && !Send("status","","100.70.1.3"),"Operação desconhecida e outro endereço");
        check(Send("revoke") && !Send("status") && saved.Length == 0,"Revogação individual persistida");
        check(Send("pair",access.Invite(true)),"Novo pareamento");
        clock.Now += TimeSpan.FromDays(90);
        check(!Send("status"),"Credencial expirada");
        var keyName = "Jarvis.Test." + Guid.NewGuid();
        try
        {
        using var cert = RemoteChannel.Identity(keyName);
        using var renewed = RemoteChannel.Identity(keyName);
        check(cert.PublicKey.ExportSubjectPublicKeyInfo().SequenceEqual(renewed.PublicKey.ExportSubjectPublicKeyInfo()),"Pin CNG estável");
        using var listener = new TcpListener(IPAddress.Loopback,0);
        listener.Start();
        using var timeout = new CancellationTokenSource(6000);
        var ct = timeout.Token;
        async Task<MobileResponse?> Exchange(string operation,string code)
        {
            using var client = new TcpClient();
            await client.ConnectAsync((IPEndPoint)listener.LocalEndpoint,ct);
            using var peer = await listener.AcceptTcpClientAsync(ct);
            var server = RemoteChannel.Serve(peer.GetStream(),cert,access,phone,ct);
            using var tls = new SslStream(client.GetStream(),false,(_,leaf,_,_)=>leaf?.GetCertHashString()==cert.GetCertHashString());
            try { await tls.AuthenticateAsClientAsync(new SslClientAuthenticationOptions{ TargetHost="localhost" },ct); }
            catch { if (server.IsFaulted) await server; throw; }
            byte[] nonce = new byte[44];
            await tls.ReadExactlyAsync(nonce,ct);
            var body = JsonSerializer.SerializeToUtf8Bytes(Sign(Encoding.ASCII.GetString(nonce),operation,code));
            byte[] header = new byte[4];
            BinaryPrimitives.WriteInt32BigEndian(header,body.Length);
            await tls.WriteAsync(header,ct);
            await tls.WriteAsync(body,ct);
            await tls.ReadExactlyAsync(header,ct);
            var reply = new byte[BinaryPrimitives.ReadInt32BigEndian(header)];
            await tls.ReadExactlyAsync(reply,ct);
            return await server ? JsonSerializer.Deserialize<MobileResponse>(reply) : null;
        }
        check(await Exchange("pair",access.Invite(true,"conta privada")) is { Ok:true, Devices:[{Owner:null}] },"Pareamento TLS local");
        check(await Exchange("tool",id+"ram") is { Ok:true, Done:true, Result:"ok", Devices:null, Computer:null },
            "Resultado isolado da ferramenta via TLS");
        check(await Exchange("tool",Guid.NewGuid().ToString("N")+":remote") is
            { Done:true, Devices:null, Computer:null, Remote:{ RustDesk.Transport:true, Rdp.Listening:false, Home:true } },
            "Diagnóstico remoto autenticado por TLS sem inventário do computador");
        access.RevokeAll();
        check(!Send("status") && !access.Enabled,"Bloqueio global");
        using var rejected = new TcpClient();
        await rejected.ConnectAsync((IPEndPoint)listener.LocalEndpoint,ct);
        using var badPeer = await listener.AcceptTcpClientAsync(ct);
        var rejectServer = RemoteChannel.Serve(badPeer.GetStream(),cert,access,phone,ct);
        using var wrongPin = new SslStream(rejected.GetStream(),false,(_,leaf,_,_) =>
            leaf != null && SHA256.HashData(leaf.GetPublicKey()).SequenceEqual(new byte[32]));
        try
        {
            await wrongPin.AuthenticateAsClientAsync(new SslClientAuthenticationOptions { TargetHost="localhost" },ct);
            throw new Exception("Pin falso aceito");
        }
        catch (System.Security.Authentication.AuthenticationException) { check(true,"Identidade TLS incorreta"); }
        rejected.Close();
        try { await rejectServer; }
        catch (Exception e) when (e is IOException or System.Security.Authentication.AuthenticationException) { }
        var endpoint = (IPEndPoint)listener.LocalEndpoint;
        listener.Stop();
        using var offline = new TcpClient();
        try { await offline.ConnectAsync(endpoint,ct); throw new Exception(); }
        catch (SocketException) { check(true,"Conexão recusada com serviço offline"); }
        }
        finally
        {
            if (CngKey.Exists(keyName)) { using var testKey = CngKey.Open(keyName); testKey.Delete(); }
        }
    }
}
