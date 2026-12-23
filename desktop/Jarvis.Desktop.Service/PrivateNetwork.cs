using System.IO.Pipes;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Text.Json;
using Jarvis.Desktop.Core;
using Microsoft.Win32;
using Microsoft.Win32.SafeHandles;

sealed partial class PrivateNetwork(RegistryKey policy, Action<string> audit,ConsoleAccess console) : IDisposable
{
    const string KeyName = "Jarvis.Desktop.TLS.v1";
    RemoteAccess? instance;
    readonly object init = new();
    RemoteAccess access
    {
        get
        {
            lock(init) return instance ??= new(
                JsonSerializer.Deserialize<Device[]>((string?)policy.GetValue("Devices") ?? "[]") ?? [],
                next => { policy.SetValue("Devices",JsonSerializer.Serialize(next)); policy.Flush(); },
                TimeProvider.System,audit,Dispatch);
        }
    }
    X509Certificate2? cert;
    volatile string? local;
    public volatile string State = "Verificando Tailscale…";
    public string[] Devices => access.List().Select(d => $"{d.Address} • {d.Id} • até {d.Expires.LocalDateTime:d}").ToArray();
    public bool Revoke(NamedPipeServerStream pipe,string id) =>
        AtConsole(pipe)&&access.Revoke(id,pipe.GetImpersonationUserName());

    public void Revoke() => access.RevokeAll();

    [DllImport("kernel32")] static extern uint WTSGetActiveConsoleSessionId();
    [DllImport("kernel32")] static extern bool GetNamedPipeClientSessionId(SafePipeHandle pipe,out uint id);
    [DllImport("wtsapi32",EntryPoint="WTSQuerySessionInformationW")]
    static extern bool Query(IntPtr server,uint id,int kind,out IntPtr data,out int size);
    [DllImport("wtsapi32")] static extern void WTSFreeMemory(IntPtr data);
    bool AtConsole(NamedPipeServerStream pipe)
    {
        if (!GetNamedPipeClientSessionId(pipe.SafePipeHandle,out uint id) || id is 0 or uint.MaxValue ||
            id != WTSGetActiveConsoleSessionId()) return false;
        // LocalService may lack permission to query another session. Only trust a
        // positive SCM session notification in that case, never assume unlocked.
        if (!Query(0,id,25,out var data,out int size)) return console.Unlocked((int)id);
        try
        {
            return size >= 20 && Marshal.ReadInt32(data) == 1 && Marshal.ReadInt32(data,8) == id &&
                Marshal.ReadInt32(data,12) == 0 && Marshal.ReadInt32(data,16) == 1;
        }
        finally { WTSFreeMemory(data); }
    }

    public string Invite(NamedPipeServerStream pipe)
    {
        if (local == null || cert == null)
            throw new UnauthorizedAccessException($"Canal privado indisponível. {State}");
        bool present = AtConsole(pipe);
        if (!present)
            throw new UnauthorizedAccessException("Sessão presencial desbloqueada não confirmada. No console físico, use Win+L, desbloqueie e tente novamente.");
        var pin = SHA256.HashData(cert.PublicKey.ExportSubjectPublicKeyInfo());
        var account = pipe.GetImpersonationUserName();
        var secret = access.Invite(present,account);
        audit($"Pareamento aberto no console por {account}.");
        return Convert.ToHexString(pin)[..32] + "-" + secret;
    }

    static IPAddress? Adapter() => NetworkInterface.GetAllNetworkInterfaces()
        .Where(n => n.Name == "Tailscale" && n.OperationalStatus == OperationalStatus.Up)
        .SelectMany(n => n.GetIPProperties().UnicastAddresses)
        .Select(a => a.Address).FirstOrDefault(RemoteAccess.TailAddress);

    string? lastFailure;
    public async Task Run(CancellationToken token)
    {
        while (!token.IsCancellationRequested)
        {
            try
            {
                await Listen(token);
            }
            catch (OperationCanceledException) when (token.IsCancellationRequested) { return; }
            catch (Exception e)
            {
                local = null;
                var failure = $"Conexão privada indisponível ({e.GetType().Name}, 0x{e.HResult:X8})";
                if (lastFailure != failure) audit(failure + " " + e.StackTrace);
                lastFailure = State = failure;
            }
            await Task.Delay(3000,token);
        }
    }

    async Task Listen(CancellationToken token)
    {
        local = null;
        using var service = Registry.LocalMachine.OpenSubKey(@"SYSTEM\CurrentControlSet\Services\Tailscale");
        if (service == null) { State = "Tailscale não instalado"; return; }
        var ip = Adapter();
        if (ip == null) { State = "Tailscale sem endereço privado"; return; }
        using var settings = Registry.LocalMachine.OpenSubKey(@"SOFTWARE\JarvisDesktop");
        var peers = settings?.GetValue("Peers") as string[] ?? [];
        if (settings?.GetValue("Local") as string != ip.ToString() || peers.Length is < 1 or > 16 ||
            peers.Any(p=>!IPAddress.TryParse(p,out var a) || !RemoteAccess.TailAddress(a)))
        {
            State = $"{ip} • Configure o firewall privado";
            return;
        }
        cert ??= RemoteChannel.Identity(KeyName);
        local = ip.ToString();
        State = $"{ip} • Rede privada configurada";
        if (!access.Enabled) { lastFailure = null; return; }
        using var listener = new TcpListener(ip,48321) { ExclusiveAddressUse = true };
        listener.Start(8);
        lastFailure = null;
        State = $"{ip} • Aguardando conexão privada";
        bool Allowed() => access.Enabled && ip.Equals(Adapter()) && settings!.GetValue("Local") as string == local &&
            peers.SequenceEqual(settings.GetValue("Peers") as string[] ?? []);
        var lastContact = DateTime.UtcNow;
        while (Allowed())
        {
            if (DateTime.UtcNow - lastContact > TimeSpan.FromSeconds(45))
                State = $"{ip} • Sem contato recente";
            using var limit = CancellationTokenSource.CreateLinkedTokenSource(token);
            limit.CancelAfter(1500);
            try
            {
                using var client = await listener.AcceptTcpClientAsync(limit.Token);
                var address = ((IPEndPoint)client.Client.RemoteEndPoint!).Address.ToString();
                if (!peers.Contains(address) || !Allowed()) continue;
                limit.CancelAfter(32000);
                bool ok = await RemoteChannel.Serve(client.GetStream(),cert,access,address,limit.Token);
                State = $"{ip} • {(ok ? "Último contato" : "Recusado")} {DateTime.Now:T}";
                if (ok) lastContact = DateTime.UtcNow;
                else audit($"Autenticação privada recusada para {address}.");
            }
            catch (OperationCanceledException) when (!token.IsCancellationRequested) { }
            catch (Exception e) when (e is IOException or JsonException or System.Security.Authentication.AuthenticationException)
            { State = $"{ip} • Falha na comunicação segura"; }
        }
    }

    public void Dispose() => cert?.Dispose();
}

