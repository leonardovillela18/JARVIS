using Jarvis.Desktop.Core;
using System.IO.Pipes;
using System.Management;
using System.Runtime.InteropServices;
using Microsoft.Win32;

sealed partial class PrivateNetwork
{
    record Pending(string Owner,string Action,long Until,TaskCompletionSource<byte> Reply, TaskCompletionSource<string> Detail);
    Pending? pending;
    readonly Dictionary<string,long> lastRequest = new();

    public async Task Poll(NamedPipeServerStream pipe,CancellationToken token)
    {
        var job = Volatile.Read(ref pending);
        if (job == null || job.Until <= Environment.TickCount64 ||
            pipe.GetImpersonationUserName() != job.Owner || !AtConsole(pipe) ||
            Interlocked.CompareExchange(ref pending,null,job) != job)
        {
            await pipe.WriteAsync("-\n"u8.ToArray(),token);
            return;
        }
        await pipe.WriteAsync(System.Text.Encoding.ASCII.GetBytes(job.Action+"\n"),token);
        byte[] reply = new byte[1];
        await pipe.ReadExactlyAsync(reply,token);
        if(reply[0]==254 && job.Action.StartsWith('!'))
        {
            byte[] length=new byte[4];
            await pipe.ReadExactlyAsync(length,token);
            int size=BitConverter.ToInt32(length);
            if(size is <1 or >240000) return;
            byte[] bytes=new byte[size];
            await pipe.ReadExactlyAsync(bytes,token);
            job.Detail.SetResult(System.Text.Encoding.UTF8.GetString(bytes));
        }
        job.Reply.TrySetResult(reply[0]);
    }

    string Session()
    {
        uint id = WTSGetActiveConsoleSessionId();
        if (id is 0 or uint.MaxValue) return "sem sessão de console";
        if (!Query(0,id,25,out var data,out int size))
            return console.Locked((int)id) ? "tela bloqueada" :
                console.Unlocked((int)id) ? "sessão ativa" : "sem sessão desbloqueada confirmada";
        try
        {
            if (size < 20 || Marshal.ReadInt32(data) != 1 || Marshal.ReadInt32(data,8) != id ||
                Marshal.ReadInt32(data,12) != 0) return "sem sessão ativa";
            return Marshal.ReadInt32(data,16) switch {
                0 => "tela bloqueada", 1 => "sessão ativa", _ => "sessão desconhecida"
            };
        }
        finally { WTSFreeMemory(data); }
    }

    static MobileResponse Ok(string text) => new(true,Result:text,Done:true);
    static MobileResponse Fail(string text) => new(true,Result:text);

    static MobileResponse Temperature()
    {
        try
        {
            using var query = new ManagementObjectSearcher(@"root\WMI","SELECT CurrentTemperature FROM MSAcpi_ThermalZoneTemperature");
            using var sensors = query.Get();
            var readings = sensors.Cast<ManagementObject>().Select(s=>Convert.ToDouble(s["CurrentTemperature"])/10-273.15)
                .Where(c=>c is > -40 and < 150).ToArray();
            if (readings.Length > 0) return Ok($"Zona térmica ACPI mais quente: {readings.Max():F1} °C. Pode não representar a CPU.");
        }
        catch (Exception e) when (e is ManagementException or UnauthorizedAccessException or COMException) { }
        return Fail("Sem sensor térmico compatível acessível.");
    }

    MobileResponse Dispatch(Device device,string payload)
    {
        var parts = payload.Split(':');
        string action = parts[1];
        switch (action)
        {
            case "state": return Ok($"Computador ligado, serviço online, {Session()}.");
            case "remote": return new(true,Result:"Diagnóstico do acesso remoto.",Done:true,
                Remote:RemoteDiagnostics.Read(local!,device.Address));
            case "uptime": return Ok($"Tempo ligado em segundos: {Environment.TickCount64/1000}.");
            case "hardware": return Ok($"{RuntimeInformation.OSArchitecture}, {Environment.ProcessorCount} processadores lógicos, {Metrics.Memory().Total/1073741824d:F1} GiB de RAM.");
            case "ram":
                var (used,total) = Metrics.Memory();
                return Ok($"RAM em uso: {used/1073741824d:F2} de {total/1073741824d:F2} GiB.");
            case "storage":
                var drives = DriveInfo.GetDrives().Where(d=>d.DriveType == DriveType.Fixed && d.IsReady).ToArray();
                return drives.Length == 0 ? Fail("Sem disco fixo disponível.") :
                    Ok($"Discos fixos: {drives.Sum(d=>d.AvailableFreeSpace)/1073741824d:F1} GiB livres de {drives.Sum(d=>d.TotalSize)/1073741824d:F1} GiB.");
            case "temperature": return Temperature();
            case "cpu":
                var before = Times.Read();
                Thread.Sleep(350);
                return Times.Read().UsageSince(before) is double cpu ? Ok($"Uso da CPU: {cpu:F1}%.") : Fail("Amostra de CPU indisponível.");
        }
        if (device.Owner == null) return Fail("Refaça o pareamento no painel do proprietário.");
        var session = Session();
        if (session != "sessão ativa") return Fail($"Ação exige sessão desbloqueada. Estado: {session}.");
        // Persist before delivery. Never retry an uncertain effect.
        var control=Control.Parse(action);
        string effect = device.Id+":"+(control?.Verb??action);
        if(control!=null && control.Verb is not ("chunk" or "frame") && lastRequest.TryGetValue(effect,out var previous) && Environment.TickCount64-previous<50)
            return Fail("Aguarde antes de repetir a ação.");
        if (action != "apps" && control==null && lastRequest.TryGetValue(effect,out long last) && Environment.TickCount64-last < 10000)
            return Fail("Ação repetida em menos de dez segundos.");
        var key = "Requests."+device.Id;
        var recent = policy.GetValue(key) as string[] ?? [];
        if (recent.Contains(parts[0],StringComparer.OrdinalIgnoreCase)) return Fail("Solicitação duplicada.");
        policy.SetValue(key,recent.TakeLast(127).Append(parts[0]).ToArray());
        policy.Flush();
        lastRequest[effect] = Environment.TickCount64;
        var job = new Pending(device.Owner,control==null?"@"+device.Id+":"+action:"!"+device.Id+":"+action,Environment.TickCount64+2400,new(),new());
        Volatile.Write(ref pending,job);
        try
        {
            if (!job.Reply.Task.Wait(control==null?4000:26000)) return Fail("Sem resposta do painel do proprietário. Efeito desconhecido.");
            if(control!=null) {
                if(!job.Detail.Task.IsCompletedSuccessfully) return Fail("Atualize e abra o painel Desktop.");
                var result=job.Detail.Task.Result;
                return result.StartsWith('+')?Ok(result[1..]):Fail(result[1..]);
            }
            return job.Reply.Task.Result switch {
                1 => Ok(action switch {
                    "restart" => "Reinicialização solicitada ao Windows. Conclusão não verificada.",
                    "shutdown" => "Desligamento solicitado ao Windows. Conclusão não verificada.",
                    "lock" => "Bloqueio solicitado ao Windows. Conclusão não verificada.",
                    _ => "O Windows iniciou o processo do aplicativo. Janela não verificada."
                }),
                2 => Fail("Aplicativo não autorizado ou não instalado."),
                3 => Fail("Sessão bloqueada ou indisponível."),
                10 => Ok("Nenhum aplicativo autorizado."),
                11 => Ok("Autorizado: vscode."),
                12 => Ok("Autorizado: notepad."),
                13 => Ok("Autorizados: vscode, notepad."),
                _ => Fail("O Windows não confirmou a ação.")
            };
        }
        finally { Interlocked.CompareExchange(ref pending,null,job); }
    }
}