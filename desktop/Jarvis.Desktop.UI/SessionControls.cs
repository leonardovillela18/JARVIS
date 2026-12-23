using System.Diagnostics;
using System.IO;
using System.Management;
using System.Net.NetworkInformation;
using System.Runtime.InteropServices;
using NAudio.CoreAudioApi;
using Jarvis.Desktop.Core;

partial class Dashboard
{
    [DllImport("user32")] static extern bool ShowWindowAsync(nint window,int mode);
    [DllImport("user32")] static extern bool SetForegroundWindow(nint window);
    [DllImport("kernel32")] static extern bool IsProcessCritical(nint process,out bool critical);

    static string Join(IEnumerable<string> lines)=>string.Join("\n",lines.Take(100)) is {Length:>0} text?text:"Nenhum resultado disponível.";
    static bool IsRunning(Entry entry) {
        bool found=false;
        foreach(var p in Running(entry)){p.Dispose();found=true;}
        return found;
    }
    static IEnumerable<Process> Running(Entry entry) {
        using var self=Process.GetCurrentProcess();
        foreach(var p in Process.GetProcessesByName(Path.GetFileNameWithoutExtension(entry.Path))) {
            bool match;
            try {match=p.SessionId==self.SessionId && string.Equals(entry.Path,p.MainModule?.FileName,StringComparison.OrdinalIgnoreCase);}
            catch {match=false;}
            if(match)yield return p;
            else p.Dispose();
        }
    }
    static string Programs(Control c,Action<string> ask)
    {
        var entries=Catalog.Where(x=>x.Kind is "Aplicativo" or "Jogo").OrderByDescending(x=>x.Favorite);
        if(c.Verb is "catalog" or "running")
            return Join(entries.Where(x=>x.Alias.Contains(c.Arg,StringComparison.OrdinalIgnoreCase)&&(c.Verb=="catalog"||IsRunning(x)))
                .Select(x=>(x.Favorite?"★ ":"")+x.Alias+" • "+x.Kind));
        var entry=entries.SingleOrDefault(x=>x.Alias==c.Arg.ToLowerInvariant());
        if(entry==null)return Missing();
        if(c.Verb is "launch" or "game"){
            Check(c.Verb!="game"||entry.Kind=="Jogo");
            Check(Process.Start(new ProcessStartInfo(entry.Path){UseShellExecute=false,WorkingDirectory=Path.GetDirectoryName(entry.Path)!})!=null);
            return "Processo iniciado. Janela não verificada.";
        }
        var all=Running(entry).ToArray();
        try{
            if(c.Verb=="usage")return Join(all.Select(p=>$"PID {p.Id} • {p.WorkingSet64/1048576} MiB • CPU acumulada {p.TotalProcessorTime.TotalSeconds:F1} s"));
            var windows=all.Where(x=>x.MainWindowHandle!=0).ToArray();
            Check(windows.Length==1,"É necessária uma única janela principal identificável.");
            var app=windows[0];
            var h=app.MainWindowHandle;
            if(c.Verb=="force"){
                Check(!entry.Path.StartsWith(Environment.GetFolderPath(Environment.SpecialFolder.Windows),StringComparison.OrdinalIgnoreCase));
                ask($"encerrar {entry.Alias} (PID {app.Id}) à força, perdendo alterações não salvas");
                Check(!app.HasExited&&IsProcessCritical(app.Handle,out var critical)&&!critical);
                app.Kill();
                Check(app.WaitForExit(1500));
                return "Processo encerrado.";
            }
            Check(c.Verb switch {
                "close"=>app.CloseMainWindow(),"focus"=>SetForegroundWindow(h),
                "minimize"=>ShowWindowAsync(h,6),"maximize"=>ShowWindowAsync(h,3),"restore"=>ShowWindowAsync(h,9),_=>false
            });
            return "Solicitação enviada à janela. Verifique o resultado e eventuais avisos do aplicativo.";
        } finally {foreach(var p in all)p.Dispose();}
    }
    static string Missing()=>throw new Refusal("Cadastre o apelido no Desktop Control.");
    static string Wmi(string query,Func<ManagementObject,string> format) {
        try{
            using var search=new ManagementObjectSearcher("SELECT "+query);
            using var rows=search.Get();
            return Join(rows.Cast<ManagementObject>().Select(format));
        } catch{return "Métrica indisponível.";}
    }
    static string GpuLoad(){
        try {
            using var search=new ManagementObjectSearcher("SELECT Name,UtilizationPercentage FROM Win32_PerfFormattedData_GPUPerformanceCounters_GPUEngine");
            using var rows=search.Get();
            var peak=rows.Cast<ManagementObject>().Where(x=>x["UtilizationPercentage"]!=null)
                .Select(x=>Convert.ToDouble(x["UtilizationPercentage"])).Where(x=>x is >=0 and <=100).Max();
            return $"Motor de GPU com maior carga por processo {peak:F0}%";
        }catch{return "Carga da GPU indisponível.";}
    }
    static string Report(string verb){
        string gpu()=>Wmi("Name,DriverVersion,AdapterRAM FROM Win32_VideoController",x=>$"{x["Name"]} • driver {x["DriverVersion"]} • VRAM informada por WMI {x["AdapterRAM"]??"indisponível"} bytes")+
            "\nTemperatura da GPU indisponível. "+GpuLoad();
        if(verb=="gpu")return gpu()+"\n"+Wmi("DedicatedUsage FROM Win32_PerfFormattedData_GPUPerformanceCounters_GPUAdapterMemory",x=>$"Dedicada em uso {Convert.ToInt64(x["DedicatedUsage"])/1048576} MiB");
        if(verb=="disks")return Join(DriveInfo.GetDrives().Where(d=>d.IsReady&&d.DriveType==DriveType.Fixed)
            .Select(d=>$"{d.Name} {d.DriveType} • {(d.TotalSize-d.TotalFreeSpace)/1073741824d:F1} usados • {d.TotalFreeSpace/1073741824d:F1} livres de {d.TotalSize/1073741824d:F1} GiB"+(d.TotalFreeSpace<d.TotalSize/10?" • Pouco espaço":"")));
        if(verb=="network"){
            var active=NetworkInterface.GetAllNetworkInterfaces().Where(x=>x.OperationalStatus==OperationalStatus.Up&&x.NetworkInterfaceType!=NetworkInterfaceType.Loopback)
                .Select(x=>(nic:x,start:x.GetIPStatistics())).ToList();
            var time=Stopwatch.StartNew();
            Thread.Sleep(500);
            var latency="Sem destino de latência configurado.";
            if(System.Net.IPAddress.TryParse(Microsoft.Win32.Registry.GetValue(Settings,"Latency","") as string,out var ip)){
                try{
                    using var ping=new Ping();
                    var reply=ping.Send(ip,1200);
                    latency=reply.Status==IPStatus.Success?$"Latência {reply.RoundtripTime} ms":"Latência indisponível.";
                }catch{latency="Latência indisponível.";}
            }
            return latency+"\n"+(active.Count==0?"Nenhuma interface ativa.":Join(active.Select(x=>{
                var now=x.nic.GetIPStatistics();
                return $"{x.nic.Name} • ↓ {(now.BytesReceived-x.start.BytesReceived)/time.Elapsed.TotalSeconds:F0} B/s • ↑ {(now.BytesSent-x.start.BytesSent)/time.Elapsed.TotalSeconds:F0} B/s";
            })));
        }
        if(verb=="overview")return $"{Environment.MachineName} • {Environment.OSVersion} • ligado há {TimeSpan.FromMilliseconds(Environment.TickCount64):g} • serviço online • sessão ativa\n"+
            Wmi("Name,NumberOfCores,NumberOfLogicalProcessors,CurrentClockSpeed,LoadPercentage FROM Win32_Processor",x=>$"{x["Name"]} • {x["NumberOfCores"]} núcleos / {x["NumberOfLogicalProcessors"]} lógicos • {x["CurrentClockSpeed"]} MHz • CPU {x["LoadPercentage"]??"indisponível"} %")+"\n"+
            Wmi("TotalVisibleMemorySize,FreePhysicalMemory FROM Win32_OperatingSystem",x=>{
                double total=Convert.ToDouble(x["TotalVisibleMemorySize"])/1048576,free=Convert.ToDouble(x["FreePhysicalMemory"])/1048576;
                return $"RAM {total-free:F1} de {total:F1} GiB ({100-100*free/total:F0}%) • {free:F1} disponíveis";
            })+"\n"+gpu();
        if(verb=="topdisk")return Wmi("Name,DiskBytesPersec FROM Win32_PerfFormattedData_PerfDisk_PhysicalDisk",x=>$"{x["Name"]} • {x["DiskBytesPersec"]} B/s (por disco, atribuição por processo indisponível)");
        var ps=Process.GetProcesses();
        try{
            var times=new Dictionary<int,TimeSpan>();
            var timer=Stopwatch.StartNew();
            if(verb=="topcpu"){
                foreach(var p in ps)try{times[p.Id]=p.TotalProcessorTime;}catch{}
                Thread.Sleep(600);
            }
            var items=new List<(string Name,double Value)>();
            foreach(var p in ps)try{
                if(p.Id==0)continue;
                if(verb=="hung"&&(p.MainWindowHandle==0||p.Responding))continue;
                items.Add((p.ProcessName,verb=="topcpu"?(p.TotalProcessorTime-times[p.Id]).TotalSeconds*100/timer.Elapsed.TotalSeconds/Environment.ProcessorCount:p.WorkingSet64/1048576d));
            }catch{}
            return $"{ps.Length} processos • amostra acessível, sem inferir a causa\n"+Join(items.OrderByDescending(x=>x.Value).Take(8).Select(x=>$"{x.Name} {x.Value:F1} "+(verb=="topcpu"?"% CPU":"MiB RAM")));
        } finally{foreach(var p in ps)p.Dispose();}
    }

    static async Task<string> Media(string verb){
        var manager=await Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager.RequestAsync();
        var session=manager.GetCurrentSession()??throw new Refusal("Sem sessão de mídia compatível.");
        if(verb=="media"){
            var metadata=await session.TryGetMediaPropertiesAsync();
            return $"{metadata.Title} • {metadata.Artist} • {session.GetPlaybackInfo().PlaybackStatus}";
        }
        bool accepted=verb switch{
            "pause"=>await session.TryPauseAsync(),"play"=>await session.TryPlayAsync(),
            "next"=>await session.TrySkipNextAsync(),"previous"=>await session.TrySkipPreviousAsync(),
            _=>false
        };
        Check(accepted,"Comando recusado pelo reprodutor.");
        return "Comando aceito pelo reprodutor.";
    }
    static (string Id,float Level,bool Muted)? saved;
    static string RestoreAudio(){
        using var devices=new MMDeviceEnumerator();
        using var output=devices.GetDefaultAudioEndpoint(DataFlow.Render,Role.Multimedia);
        var old=saved??throw new Refusal("Sem ajuste gamer anterior.");
        Check(old.Id==output.ID);
        output.AudioEndpointVolume.MasterVolumeLevelScalar=old.Level;
        output.AudioEndpointVolume.Mute=old.Muted;
        saved=null;
        return "Volume e silêncio anteriores reaplicados.";
    }
    static string Sound(Control c,Action<string> ask){
        if(c.Verb is "media" or "pause" or "play" or "next" or "previous")
            return Media(c.Verb).WaitAsync(TimeSpan.FromSeconds(6)).GetAwaiter().GetResult();
        using var devices=new MMDeviceEnumerator();
        if(c.Verb=="outputs")return Join(devices.EnumerateAudioEndPoints(DataFlow.Render,DeviceState.Active).Select(d=>d.FriendlyName));
        using var device=devices.GetDefaultAudioEndpoint(c.Verb.StartsWith("mic")?DataFlow.Capture:DataFlow.Render,Role.Multimedia);
        var audio=device.AudioEndpointVolume;
        float level=audio.MasterVolumeLevelScalar;
        switch(c.Verb){
            case "micon":ask("reativar o microfone");audio.Mute=false;break;
            case "mute":case "micoff":audio.Mute=true;break;
            case "unmute":audio.Mute=false;break;
            case "gamervolume":saved??=(device.ID,level,audio.Mute);goto case "volume";
            case "volume":audio.MasterVolumeLevelScalar=int.Parse(c.Arg)/100f;break;
            case "louder":case "quieter":audio.MasterVolumeLevelScalar=Math.Clamp(level+(c.Verb=="louder"?.05f:-.05f),0,1);break;
        }
        return $"{device.FriendlyName} • {audio.MasterVolumeLevelScalar*100:F0}% • {(audio.Mute?"silenciado":"não silenciado")}";
    }
}
