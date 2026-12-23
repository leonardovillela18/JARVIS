using System.Diagnostics;
using System.IO;
using System.Runtime.InteropServices;
using Jarvis.Desktop.Core;

partial class Dashboard
{
    [DllImport("powrprof")] static extern byte SetSuspendState(byte hibernate,byte force,byte disableWake);
    static System.Threading.Timer? shutdown;
    static string Power(string id,Control c,Action<string> ask){
        if(c.Verb=="abort"){
            var pending=Interlocked.Exchange(ref shutdown,null);
            Check(pending!=null,"Sem agendamento ativo neste painel.");
            pending!.Dispose();
            return "Temporizador removido.";
        }
        if(c.Verb=="schedule"){
            ask($"desligar em {c.Arg} minutos, enquanto o painel estiver aberto");
            System.Threading.Timer? timer=null;
            timer=new System.Threading.Timer(async _=>{
                if(Interlocked.CompareExchange(ref shutdown,null,timer)!=timer)return;
                try{
                    using var timeout=new CancellationTokenSource(3500);
                    var status=await Jarvis.Desktop.Protocol.Status.ReadAsync(timeout.Token);
                    if(Granted(id,"Energia") && status.Devices?.Any(d=>d.Contains("• "+id+" •"))==true)
                        Execute("shutdown",timeout.Token);
                } catch { /* Falha fechada se o serviço não confirmar o vínculo. */ }
                finally{timer?.Dispose();}
            },null,TimeSpan.FromMinutes(int.Parse(c.Arg)),Timeout.InfiniteTimeSpan);
            Interlocked.Exchange(ref shutdown,timer)?.Dispose();
            return "Agendado no painel. Fechar o painel ou bloquear a sessão no vencimento impede a ação.";
        }
        ask(c.Verb=="hibernate"?"hibernar":"suspender");
        Check(SetSuspendState((byte)(c.Verb=="hibernate"?1:0),0,0)!=0,"Estado de energia indisponível.");
        return "Pedido aceito pelo Windows.";
    }
    static string TextExchange(Control c,Action<string> ask){
        ask(c.Verb=="gettext"?"receber o texto da área de transferência. Confira se há dados sensíveis":"substituir o texto da área de transferência");
        return System.Windows.Application.Current.Dispatcher.Invoke(()=>{
            if(c.Verb=="gettext"){
                var text=System.Windows.Clipboard.GetText();
                Check(text.Length is >0 and <=2048&&!text.Any(char.IsControl),"Selecione texto simples de até 2048 caracteres.");
                return text;
            }
            System.Windows.Clipboard.SetText(c.Arg);
            return "Texto enviado à área de transferência.";
        });
    }

    static string Project(Control c,Action<string> ask){
        var projects=Catalog.Where(x=>x.Kind=="Projeto");
        if(c.Verb=="projects")return Join(projects.Select(x=>x.Alias+(x.Tasks?" • build, test":"")));
        var project=(c.Arg=="unico"?projects:projects.Where(x=>x.Alias==c.Arg.ToLowerInvariant())).SingleOrDefault();
        if(project==null)return Missing();
        var root=project.Path;
        Check(Directory.Exists(root));
        if(c.Verb=="repo"){
            Check(Uri.TryCreate(project.Site,UriKind.Absolute,out var uri)&&uri.Scheme=="https"&&uri.UserInfo=="");
            Check(Process.Start(new ProcessStartInfo(project.Site){UseShellExecute=true})!=null);
            return "Site solicitado ao navegador.";
        }
        string programs=Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles);
        if(c.Verb is "folder" or "editor"){
            var code=Catalog.FirstOrDefault(x=>x.Kind=="Aplicativo"&&Path.GetFileName(x.Path).Equals("Code.exe",StringComparison.OrdinalIgnoreCase));
            string path=c.Verb=="folder"?Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Windows),"explorer.exe"):
                code?.Path??Path.Combine(programs,@"Microsoft VS Code\Code.exe");
            Check(Process.Start(new ProcessStartInfo(path){ArgumentList={root},UseShellExecute=false})!=null);
            return "Abertura solicitada.";
        }
        bool task=c.Verb is "build" or "test";
        if(task){
            Check(project.Tasks,"Tarefa não autorizada para este projeto.");
            ask($"executar dotnet {c.Verb} em {root}. O projeto pode executar código");
        }
        var start=new ProcessStartInfo(Path.Combine(programs,task?@"dotnet\dotnet.exe":@"Git\cmd\git.exe")){
            WorkingDirectory=root,UseShellExecute=false,CreateNoWindow=true,RedirectStandardOutput=true,RedirectStandardError=true
        };
        if(!task){
            Check(Directory.Exists(Path.Combine(root,".git")));
            foreach(var arg in new[]{"--no-optional-locks","-c","core.fsmonitor=false","-c","core.hooksPath=NUL"})start.ArgumentList.Add(arg);
            start.Environment["GIT_TERMINAL_PROMPT"]="0";
        }
        string[] args=c.Verb switch{
            "branch"=>["branch","--show-current"],"changes"=>["status","--short"],"commit"=>["log","-1","--format=%h %s"],
            "build" or "test"=>[c.Verb,"--no-restore"],_=>throw new InvalidDataException()
        };
        foreach(var arg in args)start.ArgumentList.Add(arg);
        using var process=Process.Start(start)!;
        var output=process.StandardOutput.ReadToEndAsync();
        var errors=process.StandardError.BaseStream.CopyToAsync(Stream.Null);
        if(!process.WaitForExit(12000)){process.Kill(true);throw new Refusal("Tempo da tarefa excedido.");}
        Check(process.ExitCode==0,"Comando local retornou erro.");
        if(task)return "Tarefa concluída com código zero.";
        Check(output.Wait(1000));
        var text=output.Result.Trim();
        return text.Length>0?text[..Math.Min(text.Length,3000)]:c.Verb=="changes"?"Sem alterações pendentes.":"Sem branch ativa.";
    }
}
