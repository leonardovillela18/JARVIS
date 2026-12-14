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
var first = new Times(10,20,30);
Check(new Times(30,50,40).UsageSince(first) == 50,"CPU desconta ociosidade do kernel");
Check(first.UsageSince(first) == null,"Intervalo zero");
Check(new Times(100,21,31).UsageSince(first) == null,"Contadores inconsistentes");
Check(Status.Trusted(4,123,123),"Processo registrado");
Check(!Status.Trusted(4,123,456) && !Status.Trusted(1,123,123) && !Status.Trusted(4,0,0),"Rejeição de servidor falso ou parado");
Check(Enumerable.Range(0,256).Where(i=>Status.Valid((byte)i)).SequenceEqual([1,2,3]),"Pedidos locais limitados");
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
await RemoteTests.Run(Check);
Console.WriteLine($"{count} testes aprovados.");
