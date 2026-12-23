using System.Diagnostics;
using System.IO.Pipes;
using System.Security.AccessControl;
using System.Security.Principal;
using System.ServiceProcess;
using System.Text.Json;
using Jarvis.Desktop.Protocol;
using Jarvis.Desktop.Core;

ServiceBase.Run(new MonitorService());

sealed class MonitorService : ServiceBase
{
    readonly CancellationTokenSource stop = new();
    readonly ConsoleAccess console = new();
    Task? worker;
    public MonitorService()
    {
        ServiceName = Status.Service;
        CanHandleSessionChangeEvent = true;
        AutoLog = false;
    }

    static void Audit(string message) => System.Diagnostics.EventLog.WriteEntry(Status.Service, message);
    protected override void OnSessionChange(SessionChangeDescription change) =>
        console.Notify(change.SessionId,change.Reason is SessionChangeReason.SessionUnlock or SessionChangeReason.SessionLogon,
            change.Reason == SessionChangeReason.SessionLock);

    protected override void OnStart(string[] args)
    {
        Audit("Monitor iniciado. Verificando política privada.");
        var pipe = CreatePipe();
        worker = Task.Run(async () => {
            using var policy = Microsoft.Win32.Registry.CurrentUser.CreateSubKey(@"Software\JarvisDesktop");
            using var installation = Microsoft.Win32.Registry.LocalMachine.OpenSubKey(@"SOFTWARE\JarvisDesktop");
            var instance = installation?.GetValue("Installation") as string;
            if (instance == null || instance != policy.GetValue("Installation") as string)
            {
                policy.DeleteValue("Devices",false);
                if (instance != null) policy.SetValue("Installation",instance);
            }
            using var network = new PrivateNetwork(policy,Audit,console);
            var listener = Task.Run(() => network.Run(stop.Token));
            try { await Serve(pipe,policy,network,stop.Token); }
            finally
            {
                stop.Cancel();
                try { await listener; } catch (OperationCanceledException) { }
            }
        });
        _ = worker.ContinueWith(t => {
            Audit($"Monitor interrompido por falha de {t.Exception!.GetBaseException().GetType().Name}");
            Stop();
        }, TaskContinuationOptions.OnlyOnFaulted);
    }

    static NamedPipeServerStream CreatePipe()
    {
        var acl = new PipeSecurity();
        void Rule(WellKnownSidType sid, PipeAccessRights rights, AccessControlType type) =>
            acl.AddAccessRule(new PipeAccessRule(new SecurityIdentifier(sid,null),rights,type));
        Rule(WellKnownSidType.NetworkSid, PipeAccessRights.FullControl, AccessControlType.Deny);
        Rule(WellKnownSidType.InteractiveSid, PipeAccessRights.Read | PipeAccessRights.WriteData, AccessControlType.Allow);
        Rule(WellKnownSidType.LocalServiceSid, PipeAccessRights.FullControl, AccessControlType.Allow);
        return NamedPipeServerStreamAcl.Create(Status.Pipe, PipeDirection.InOut, 1,
            PipeTransmissionMode.Byte, PipeOptions.Asynchronous | PipeOptions.FirstPipeInstance, 0, 8192, acl);
    }

    static async Task Serve(NamedPipeServerStream pipe, Microsoft.Win32.RegistryKey policy,
        PrivateNetwork network, CancellationToken token)
    {
        using (pipe)
        {
            var before = Times.Read();
            while (!token.IsCancellationRequested)
            {
                await pipe.WaitForConnectionAsync(token);
                try
                {
                    using var timeout = CancellationTokenSource.CreateLinkedTokenSource(token);
                    timeout.CancelAfter(2000);
                    byte[] request = new byte[1];
                    await pipe.ReadExactlyAsync(request,timeout.Token);
                    if (!Status.Valid(request[0])) { Audit("Solicitação inválida recusada."); continue; }
                    if(request[0]==5){
                        var id=new byte[16];
                        await pipe.ReadExactlyAsync(id,timeout.Token);
                        bool removed=network.Revoke(pipe,System.Text.Encoding.ASCII.GetString(id));
                        await pipe.WriteAsync(System.Text.Encoding.ASCII.GetBytes(removed?"OK\n":"NO\n"),timeout.Token);
                        _=await pipe.ReadAsync(request,timeout.Token);
                        continue;
                    }
                    if (request[0] == 4)
                    {
                        timeout.CancelAfter(27000);
                        await network.Poll(pipe,timeout.Token);
                        continue;
                    }
                    if (request[0] == 2)
                    {
                        var actor = pipe.GetImpersonationUserName();
                        network.Revoke();
                        policy.SetValue("RevokedUtc",DateTimeOffset.UtcNow.ToString("O"));
                        Audit($"Acesso remoto revogado por {actor}.");
                    }
                    string? invitation = null, pairingError = null;
                    if (request[0] == 3)
                    {
                        try { invitation = network.Invite(pipe); }
                        catch (UnauthorizedAccessException ex)
                        {
                            pairingError = ex.Message;
                            Audit($"Pareamento recusado. {pairingError} (0x{ex.HResult:X8}) {ex.StackTrace}");
                        }
                    }
                    var now = Times.Read();
                    var (used,total) = Metrics.Memory();
                    var snapshot = new Status(Environment.MachineName, Environment.OSVersion.VersionString,
                        now.UsageSince(before), used,total, Metrics.Disks(), TimeSpan.FromMilliseconds(Environment.TickCount64),
                        policy.GetValue("RevokedUtc") as string, network.State,network.Devices,invitation,pairingError);
                    before = now;
                    await pipe.WriteAsync(System.Text.Encoding.UTF8.GetBytes(JsonSerializer.Serialize(snapshot)+"\n"),timeout.Token);
                    _ = await pipe.ReadAsync(request,timeout.Token);
                }
                catch (IOException) { /* Cliente desconectado ou unidade indisponível. */ }
                catch (UnauthorizedAccessException) { Audit("Acesso recusado durante a consulta."); }
                catch (OperationCanceledException) when (!token.IsCancellationRequested) { }
                finally { pipe.Disconnect(); }
            }
        }
    }

    protected override void OnStop()
    {
        stop.Cancel();
        try { worker?.GetAwaiter().GetResult(); }
        catch (Exception) when (worker?.IsCompleted == true) { }
        Audit("Monitor parado.");
    }
}

