using System.IO;
using System.Drawing;
using System.Drawing.Imaging;
using System.Diagnostics;
using System.Security.Cryptography;
using Jarvis.Desktop.Core;
using Forms=System.Windows.Forms;

partial class Dashboard
{
    static string ResolveShared(SharedFiles.Lease lease,string input,bool folder=false,bool create=false){
        var pair=input.Split('/',2);
        var entry=Catalog.SingleOrDefault(x=>x.Kind=="Pasta"&&x.Alias==pair[0].ToLowerInvariant())??throw new Refusal("Pasta não autorizada.");
        return lease.ResolvePinned(entry.Path,pair.Length==1?"":pair[1],folder,create);
    }
    static IEnumerable<FileSystemInfo> Contents(string alias){
        using var lease=new SharedFiles.Lease();
        string Shared(string path,bool folder=false,bool create=false)=>ResolveShared(lease,path,folder,create);
        foreach(var item in new DirectoryInfo(Shared(alias,true)).EnumerateFileSystemInfos().Take(2000)){
            try{Shared(alias+"/"+item.Name,item is DirectoryInfo);}catch{continue;}
            yield return item;
        }
    }

    static string Documents(string id,Control c,Action<string> ask){
        using var lease=new SharedFiles.Lease();
        string Shared(string path,bool folder=false,bool create=false)=>ResolveShared(lease,path,folder,create);
        string arg=c.Arg;
        var pair=arg.Split('>',2);
        if(c.Permission is "Transferências" or "Captura")return Transfer(id,c,ask);
        if(c.Verb=="folders")return Join(Catalog.Where(x=>x.Kind=="Pasta").Select(x=>x.Alias));
        if(c.Verb is "list" or "search" or "today" or "biggest" or "preview" or "organize"){
            var items=Contents(pair[0]);
            if(c.Verb=="search")items=items.Where(x=>x.Name.Contains(pair[1],StringComparison.OrdinalIgnoreCase));
            if(c.Verb=="today")items=items.Where(x=>x.LastWriteTime.Date==DateTime.Today&&(pair.Length==1||x.Extension.Equals(pair[1],StringComparison.OrdinalIgnoreCase)));
            if(c.Verb=="biggest")items=items.OfType<FileInfo>().OrderByDescending(x=>x.Length);
            if(c.Verb is "preview" or "organize"){
                var moves=items.OfType<FileInfo>().Take(25).Select(x=>(x.Name,Category:x.Extension.ToLowerInvariant() switch{
                    ".jpg" or ".png" or ".jpeg" or ".webp"=>"Imagens",".mp4" or ".mov"=>"Vídeos",".mp3"=>"Áudio",_=>"Documentos"})).ToList();
                Check(moves.Count>0);
                var plan=Join(moves.Select(x=>x.Name+" → "+x.Category));
                if(c.Verb=="preview")return plan;
                ask("organizar "+arg+"\n"+plan);
                int done=0;
                foreach(var move in moves){
                    var folder=arg+"/"+move.Category;
                    try{
                        if(!Directory.Exists(Path.Combine(Shared(arg,true),move.Category)))Directory.CreateDirectory(Shared(folder,true,true));
                        SharedFiles.MovePinned(Shared(arg+"/"+move.Name),Shared(folder+"/"+move.Name,false,true));
                        done++;
                    }catch{throw new Refusal($"Organização interrompida após {done} movimentos. Confira destinos e duplicatas.");}
                }
                return $"{done} arquivos movidos.";
            }
            return Join(items.Select(x=>x is FileInfo f?$"{x.Name} • {f.Length} bytes • {x.LastWriteTime:g}":x.Name+"/"));
        }
        if(c.Verb=="info"){
            var file=new FileInfo(Shared(arg));
            return $"{file.Name} • {file.Length} bytes • {file.LastWriteTime:g}";
        }
        ask(c.Verb+" • "+arg);
        if(c.Verb=="mkdir")Directory.CreateDirectory(Shared(arg,true,true));
        else{
            var source=Shared(pair[0]);
            switch(c.Verb){
                case "view": {
                    using var viewLock=SharedFiles.ReadPinned(source);
                    Check(Process.Start(new ProcessStartInfo(source){UseShellExecute=true})!=null);
                    return "Abertura solicitada ao Windows.";
                }
                case "trash":
                    Microsoft.VisualBasic.FileIO.FileSystem.DeleteFile(source,Microsoft.VisualBasic.FileIO.UIOption.AllDialogs,
                        Microsoft.VisualBasic.FileIO.RecycleOption.SendToRecycleBin,Microsoft.VisualBasic.FileIO.UICancelOption.ThrowException);
                    break;
                case "rename": case "move":case "copy":
                    var target=Shared(pair[1],false,true);
                    Check(string.Equals(Path.GetExtension(target),Path.GetExtension(source),StringComparison.OrdinalIgnoreCase));
                    if(c.Verb=="copy"){
                        using var input=SharedFiles.ReadPinned(source);
                        SharedFiles.WritePinned(input,target);
                    }else SharedFiles.MovePinned(source,target);
                    break;
                default:throw new InvalidDataException();
            }
        }
        return "Operação concluída pelo Windows.";
    }

    sealed class ExchangeFile(Stream stream,string destination,string permission):IDisposable {
        public readonly Stream Data=stream;
        public readonly string Destination=destination,Permission=permission,Key=Guid.NewGuid().ToString("N");
        public long Last=Environment.TickCount64;
        public void Dispose()=>Data.Dispose();
    }
    static readonly Dictionary<string,ExchangeFile> transfers=new();
    static readonly System.Threading.Timer cleanup=new(_=>{
        lock(transfers)foreach(var (id,file) in transfers.ToArray())
            if(Environment.TickCount64-file.Last>90000){file.Dispose();transfers.Remove(id);}
    },null,30000,30000);

    static Stream Screenshot(int number,Action<string> ask){
        var screens=Forms.Screen.AllScreens.OrderByDescending(x=>x.Primary).ToArray();
        Check(number<=screens.Length,"Monitor indisponível.");
        var area=screens[number-1].Bounds;
        Check((long)area.Width*area.Height<=34000000);
        ask($"capturar uma imagem do monitor {number} e enviá-la ao celular");
        return System.Windows.Application.Current.Dispatcher.Invoke<Stream>(()=>{
            var notice=new System.Windows.Window{Topmost=true,ShowActivated=false,Width=350,Height=76,
                Title="JARVIS Desktop",Content="Captura de tela autorizada em andamento"};
            notice.Show();
            try{
                notice.UpdateLayout();
                notice.Dispatcher.Invoke(()=>{},System.Windows.Threading.DispatcherPriority.Render);
                Check(Session().GetAwaiter().GetResult()=="Ativa");
                using var image=new Bitmap(area.Width,area.Height);
                using(var g=Graphics.FromImage(image))g.CopyFromScreen(area.Location,Point.Empty,area.Size);
                var output=new MemoryStream();
                image.Save(output,ImageFormat.Png);
                output.Position=0;
                return output;
            } finally{notice.Close();}
        });
    }
    static string Transfer(string id,Control c,Action<string> ask){
        using var lease=new SharedFiles.Lease();
        string Shared(string path,bool folder=false,bool create=false)=>ResolveShared(lease,path,folder,create);
        lock(transfers){
            var arg=c.Arg;
            long max=Limit*1048576L;
            if(c.Verb=="probe"){
                ask("testar a transferência de 256 bytes de diagnóstico, sem ler documentos");
                return SharedFiles.Probe(Convert.FromHexString(arg));
            }
            if(c.Verb is "download" or "upload" or "capture"){
                bool upload=c.Verb=="upload";
                if(c.Verb!="capture"){
                    Shared(arg,false,upload);
                    ask((upload?"receber arquivo em ":"enviar ao celular ")+arg);
                }
                Stream data=c.Verb=="capture"?Screenshot(int.Parse(arg),ask):upload?
                    new FileStream(Path.Combine(Path.GetTempPath(),Guid.NewGuid().ToString("N")),FileMode.CreateNew,FileAccess.ReadWrite,FileShare.None,65536,FileOptions.DeleteOnClose):
                    SharedFiles.ReadPinned(Shared(arg));
                if(data.Length>max){data.Dispose();throw new Refusal("Acima do limite de transferência.");}
                if(transfers.Remove(id,out var old))old.Dispose();
                var created=new ExchangeFile(data,upload?arg:"",c.Permission);
                transfers.Add(id,created);
                return $"{created.Key} {data.Length} {max}";
            }
            var args=arg.Split(' ',3);
            var session=transfers[id];
            Check(session.Key==args[0]&&session.Permission==c.Permission);
            var stream=session.Data;
            session.Last=Environment.TickCount64;
            if(c.Verb is "chunk" or "frame"){
                Check(long.Parse(args[1])==stream.Position);
                if(session.Destination==""){
                    var buffer=new byte[Math.Min(65536,stream.Length-stream.Position)];
                    stream.ReadExactly(buffer);
                    return Convert.ToBase64String(buffer);
                }
                var bytes=Convert.FromBase64String(args[2]);
                Check(bytes.Length is >0 and <=65536 && stream.Position+bytes.Length<=max);
                stream.Write(bytes);
                return stream.Position.ToString();
            }
            transfers.Remove(id);
            using(session){
                if(c.Verb is "cancel" or "discard")return "Cancelada.";
                Check(stream.Position==stream.Length&&stream.Length<=max);
                stream.Position=0;
                var hash=Convert.ToHexString(SHA256.HashData(stream));
                Check(args[1]==hash,"Integridade não confirmada.");
                if(session.Destination!=""){
                    Check(Granted(id,session.Permission));
                    var target=Shared(session.Destination,false,true);
                    stream.Position=0;
                    SharedFiles.WritePinned(stream,target);
                }
                return hash;
            }
        }
    }
}
