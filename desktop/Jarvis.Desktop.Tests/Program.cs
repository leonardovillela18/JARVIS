using Jarvis.Desktop.Core;
using Jarvis.Desktop.Protocol;
using System.Text.Json;

int count = 0;
void Check(bool valid,string title)
{
    if (!valid) throw new InvalidOperationException(title);
    Console.WriteLine($"OK  {title}");
    count++;
}
ControlTests.Run(Check);
var first = new Times(10,20,30);
Check(new Times(30,50,40).UsageSince(first) == 50,"CPU desconta ociosidade do kernel");
Check(first.UsageSince(first) == null,"Intervalo zero");
Check(new Times(100,21,31).UsageSince(first) == null,"Contadores inconsistentes");
Check(Status.Trusted(4,123,123),"Processo registrado");
Check(!Status.Trusted(4,123,456) && !Status.Trusted(1,123,123) && !Status.Trusted(4,0,0),"Rejeição de servidor falso ou parado");
Check(Enumerable.Range(0,256).Where(i=>Status.Valid((byte)i)).SequenceEqual([1,2,3,4,5]),"Pedidos locais limitados");
var (used,total) = Metrics.Memory();
Check(used > 0 && total >= used,"RAM real");
var times = Times.Read();
Thread.Sleep(200);
Check(Times.Read().UsageSince(times) is >= 0 and <= 100,"CPU real");
var disks = Metrics.Disks();
Check(disks.Count > 0 && disks.Values.All(v=>v>=0),"Discos locais");
var sample = new Status("PC","Windows",42,used,total,disks,TimeSpan.FromDays(3),null);
var copy = JsonSerializer.Deserialize<Status>(JsonSerializer.Serialize(sample));
Check(copy?.Uptime == sample.Uptime && copy.Free.SequenceEqual(disks),"Contrato JSON");
var refused = JsonSerializer.Deserialize<Status>(JsonSerializer.Serialize(sample with { PairingError = "Sessão não confirmada" }));
Check(refused is { Invitation: null, PairingError: "Sessão não confirmada" }, "Recusa preserva estado do serviço e não emite convite");
if (Status.Lookup().State == 0)
{
    using var fake = new System.IO.Pipes.NamedPipeServerStream(Status.Pipe,
        System.IO.Pipes.PipeDirection.InOut,1,System.IO.Pipes.PipeTransmissionMode.Byte,
        System.IO.Pipes.PipeOptions.Asynchronous | System.IO.Pipes.PipeOptions.FirstPipeInstance);
    using var deadline = new CancellationTokenSource(3000);
    var connected = fake.WaitForConnectionAsync(deadline.Token);
    try
    {
        await Status.ReadAsync(deadline.Token,true);
        throw new Exception("Servidor não autenticado aceito.");
    }
    catch (UnauthorizedAccessException)
    {
        await connected;
        Check(await fake.ReadAsync(new byte[1],deadline.Token) == 0,"Canal falso não recebe solicitação");
    }
}
var denied = PrivateFirewall.Excluded(["100.64.0.1","100.64.0.3"]);
Check(denied=="0.0.0.0-100.64.0.0,100.64.0.2,100.64.0.4-255.255.255.255,::/1,8000::/1",
    "Complemento dos pares bloqueia IPv4 restante e IPv6");
Check(PrivateFirewall.Excluded(["100.80.10.20"])=="0.0.0.0-100.80.10.19,100.80.10.21-255.255.255.255,::/1,8000::/1",
    "Par único sem prefixo IPv6 zero rejeitado por INetFwRules.Add");
Check(PrivateFirewall.Excluded([])=="*","Revogação bloqueia todas as origens");
foreach (string invalid in new[]{"*", "127.0.0.1", "100.64.0.1,100.64.0.1", "100.80.0.1/24", "100.75.0.5,0.0.0.0"})
{
    try { PrivateFirewall.Peers(invalid); throw new InvalidOperationException(); }
    catch (ArgumentException) { Check(true,"Entrada não autorizada rejeitada"); }
}
var testInterface = System.Net.NetworkInformation.NetworkInterface.GetAllNetworkInterfaces()
    .First(n=>n.OperationalStatus==System.Net.NetworkInformation.OperationalStatus.Up &&
        n.NetworkInterfaceType!=System.Net.NetworkInformation.NetworkInterfaceType.Loopback).Name;
dynamic memoryRule = PrivateFirewall.CreateRule("JARVIS.Test","100.64.0.2",1,1,6,3389,
    Path.Combine(Environment.SystemDirectory,"svchost.exe"),"100.64.0.5","TermService",testInterface);
Check((string)memoryRule.LocalPorts=="3389" && (string)memoryRule.serviceName=="TermService" &&
    ((Array)memoryRule.Interfaces).GetValue(0)?.ToString()==testInterface,"Escopo da regra RDP em memória sem gravar firewall");
dynamic memoryDeny = PrivateFirewall.CreateRule("JARVIS.Test.Block",denied,1,0,6,21118,null);
Check((string)memoryDeny.LocalAddresses=="*" && (string)memoryDeny.InterfaceTypes=="All" &&
    string.IsNullOrEmpty((string?)memoryDeny.ApplicationName),"Bloqueio cobre todas as interfaces");
var normalized = PrivateFirewall.NormalizeRangesForTest(denied);
Check(PrivateFirewall.Matches(normalized,denied),"Regra Windows em memória mantém os intervalos: "+normalized);
Console.WriteLine("Firewall habilitado para configuração local: "+PrivateFirewall.FirewallReady());
await RemoteTests.Run(Check);
UpdateTests.Run(Check);
Console.WriteLine($"{count} testes aprovados.");
