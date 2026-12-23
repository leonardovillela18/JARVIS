using Jarvis.Desktop.Core;
using System.Text;

static class ControlTests
{
    public static void Run(Action<bool,string> check)
    {
        string Encode(string arg)=>Convert.ToBase64String(Encoding.UTF8.GetBytes(arg)).Replace('+','-').Replace('/','_');
        string prefix=Guid.NewGuid().ToString("N")+":";
        check(DesktopCommand.Valid(prefix+"apps")&&DesktopCommand.Valid(prefix+"open-vscode"),"Compatibilidade clássica");
        check(Control.Parse("volume|"+Encode("30"))?.Permission=="Áudio" &&
            Control.Parse("volume|"+Encode("101"))==null,"Volume e intervalo");
        check(Control.Parse("force|"+Encode("discord"))?.Permission!="Aplicativos" &&
            Control.Parse("capture|"+Encode("1"))?.Permission=="Captura","Permissões de encerramento e captura separadas");
        check(!DesktopCommand.Valid(prefix+"shell|")&&!DesktopCommand.Valid(prefix+"pause|"+Encode("args"))&&
              !DesktopCommand.Valid(prefix+"launch|"+Encode("app\n")),"Verbo livre, argumentos extras e delimitadores recusados");
        check(DesktopCommand.Valid(prefix+"chunk|"+Encode(new string('A',88000))) &&
              !DesktopCommand.Valid(prefix+"chunk|"+Encode(new string('A',91000))),"Bloco limitado");
        check(Control.Parse("launch|"+Encode("C:/Windows/cmd.exe"))==null &&
              Control.Parse("launch|"+Encode("discord --arg /c"))==null,"Catálogo não recebe caminhos ou argumentos livres");
        check(!DesktopCommand.Valid(prefix+"media|\n"),"Delimitador de pipe recusado antes da entrega");
        check(Control.Parse("media|")?.Permission=="Áudio","Consulta de mídia tipada");
        check(Control.Parse("schedule|"+Encode("0"))==null && Control.Parse("schedule|"+Encode("1441"))==null,"Agenda limitada");
        var probe=System.Security.Cryptography.RandomNumberGenerator.GetBytes(256);
        check(Control.Parse("probe|"+Encode(Convert.ToHexString(probe)))?.Permission=="Transferências"
            &&Control.Parse("probe|"+Encode("a"))==null,"Sonda limitada com permissão de transferência");
        check(SharedFiles.Probe(probe)==Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(probe)),
            "Integridade da sonda em arquivo temporário");
        string dir=Directory.CreateDirectory(Path.Combine(Environment.CurrentDirectory,"control-test-"+Guid.NewGuid().ToString("N"))).FullName;
        string sample=Path.Combine(dir,"currículo.pdf");
        try{
            File.WriteAllText(sample,"amostra");
            check(SharedFiles.Resolve(dir,"currículo.pdf")==sample,"Arquivo autorizado");
            string folder=Directory.CreateDirectory(Path.Combine(dir,"dados")).FullName;
            try {
                using var lease=new SharedFiles.Lease();
                var target=lease.ResolvePinned(dir,"dados/copia.pdf",false,true);
                bool blocked=false;
                try{Directory.Move(folder,folder+"-alterada");}catch(IOException){blocked=true;}catch(UnauthorizedAccessException){blocked=true;}
                check(blocked,"Pasta protegida contra troca durante o uso");
                using(var input=SharedFiles.ReadPinned(sample))SharedFiles.WritePinned(input,target);
                check(File.ReadAllText(target)=="amostra","Publicação por handle");
                bool duplicate=false;
                try{SharedFiles.WritePinned(new MemoryStream([1]),target);}catch(IOException){duplicate=true;}
                check(duplicate&&File.ReadAllText(target)=="amostra"&&Directory.GetFiles(folder).Length==1,"Sem sobrescrita ou parcial");
                var next=lease.ResolvePinned(dir,"dados/movido.pdf",false,true);
                SharedFiles.MovePinned(target,next);
                check(!File.Exists(target)&&File.ReadAllText(next)=="amostra","Mover por handle");
                File.Delete(next);
            }finally{if(Directory.Exists(folder)&&!Directory.EnumerateFileSystemEntries(folder).Any())Directory.Delete(folder);}
            foreach(var name in new[]{"../arquivo.pdf","C:/arquivo.pdf","a\\b.pdf",".env","cookies.pdf","cmd.exe","a.pdf:stream","currículo.pdf"}){
                bool denied=false;
                try{SharedFiles.Resolve(dir,name,false,true);}
                catch(Exception e)when(e is IOException or UnauthorizedAccessException){denied=true;}
                check(denied,"Caminho ou duplicata recusado • "+name);
            }
        }finally{File.Delete(sample);if(!Directory.EnumerateFileSystemEntries(dir).Any())Directory.Delete(dir);}
    }
}
