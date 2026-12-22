using System.IO;
using System.Text.Json;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using Microsoft.Win32;
using Command = Jarvis.Desktop.Core.Control;

partial class Dashboard
{
    record Entry(string Kind,string Alias,string Path,string Site,bool Favorite,bool Tasks);
    static Entry[] Catalog => JsonSerializer.Deserialize<Entry[]>((string?)Registry.GetValue(Settings,"Catalog","[]")??"[]")??[];
    static bool Granted(string id,string group)=>Registry.GetValue(Settings,id+"."+group,0) is 1;
    sealed class Refusal(string reason):Exception(reason);
    static void Check(bool valid,string message="Parâmetro inválido ou acesso negado.")
    {
        if(!valid) throw new Refusal(message);
    }
    void ControlPanel()
    {
        foreach(var row in status?.Devices??[]) {
            var id=row.Split('•')[1].Trim();
            body.Children.Add(LabelText(row,16,Cyan));
            foreach(var group in Command.Groups.Keys) {
                var box=new CheckBox { Content=group,Foreground=Brushes.White,IsChecked=Granted(id,group) };
                box.Click+=(_,_)=>Registry.SetValue(Settings,id+"."+group,box.IsChecked==true?1:0);
                body.Children.Add(box);
            }
        }
        body.Children.Add(LabelText("Limite por transferência em MiB (1 a 1024)",15));
        var limit=new TextBox{Text=Limit.ToString()};
        body.Children.Add(limit);
        body.Children.Add(ActionButton("Aplicar limite",()=>{
            if(int.TryParse(limit.Text,out int n)&&n is >=1 and <=1024) Registry.SetValue(Settings,"Limit",n);
            ShowPage(8);
        }));
        body.Children.Add(LabelText("Apelido único e site HTTPS opcional do projeto. Selecione apenas programas e projetos de confiança.",16,Cyan));
        var alias=new TextBox();
        var site=new TextBox();
        var fav=new CheckBox{Content="Favorito",Foreground=Brushes.White};
        var tasks=new CheckBox{Content="Autorizar build e test do .NET neste projeto (executam código local)",Foreground=Brushes.White};
        body.Children.Add(alias); body.Children.Add(site); body.Children.Add(fav); body.Children.Add(tasks);
        void Save(IEnumerable<Entry> list) {
            Registry.SetValue(Settings,"Catalog",JsonSerializer.Serialize(list));
            ShowPage(8);
        }
        foreach(string kind in new[]{"Aplicativo","Jogo","Pasta","Projeto"})
            body.Children.Add(ActionButton("Cadastrar • "+kind,()=>{
                var name=alias.Text.Trim().ToLowerInvariant();
                if(!System.Text.RegularExpressions.Regex.IsMatch(name,@"^[\p{L}\d _-]{1,48}$")||Catalog.Any(x=>x.Alias==name)){
                    MessageBox.Show("Escolha outro apelido, usando letras, números, espaços, _ ou hífen."); return;
                }
                string path;
                if(kind is "Aplicativo" or "Jogo"){
                    var file=new OpenFileDialog{Filter="Programa Windows|*.exe"};
                    if(file.ShowDialog()!=true)return;
                    path=file.FileName;
                    if(Path.GetExtension(path).ToLowerInvariant()!=".exe")return;
                } else {
                    var folder=new OpenFolderDialog();
                    if(folder.ShowDialog()!=true)return;
                    path=folder.FolderName;
                }
                if(path.StartsWith('\\')||path==Path.GetPathRoot(path)||new DriveInfo(path[..3]).DriveType!=DriveType.Fixed)return;
                if(site.Text!=""&&(!Uri.TryCreate(site.Text,UriKind.Absolute,out var url)||url.Scheme!="https"||url.UserInfo!=""))return;
                Save(Catalog.Append(new Entry(kind,name,path,site.Text,fav.IsChecked==true,tasks.IsChecked==true)));
            }));
        foreach(var entry in Catalog.OrderByDescending(x=>x.Favorite)) {
            body.Children.Add(LabelText($"{entry.Kind} • {entry.Alias} • {entry.Path}",14));
            body.Children.Add(ActionButton("Remover "+entry.Alias,()=>Save(Catalog.Where(x=>x.Alias!=entry.Alias))));
        }
    }
    static int Limit=>(int)(Registry.GetValue(Settings,"Limit",32)??32);
    static string Detailed(string line,CancellationToken token)
    {
        try {
            var id=line[1..17];
            var c=Command.Parse(line[18..])??throw new InvalidDataException();
            void Guard(){
                token.ThrowIfCancellationRequested();
                Check(Granted(id,c.Permission),"Ative "+c.Permission+" para este celular no painel Desktop Control.");
                Check(Session().GetAwaiter().GetResult()=="Ativa","Desbloqueie a sessão do proprietário.");
            }
            Guard();
            void Ask(string prompt){
                Check(Confirm($"Celular {id} solicita {prompt}. Autorizar agora?"),"Solicitação recusada.");
                Guard();
            }
            var result=c.Permission switch {
                "Aplicativos" or "Forçar fechamento" or "Jogos"=>Programs(c,Ask),
                "Áudio" when c.Verb=="endgame"=>RestoreAudio(),
                "Desempenho"=>Report(c.Verb),
                "Áudio"=>Sound(c,Ask),
                "Arquivos" or "Editar arquivos" or "Transferências" or "Captura"=>Documents(id,c,Ask),
                "Projetos"=>Project(c,Ask),
                "Energia"=>Power(c,Ask),
                "Texto"=>TextExchange(c,Ask),
                _=>throw new InvalidDataException()
            };
            return "+"+(result.Length>100000?result[..100000]:result);
        } catch(Refusal ex) {return "-"+ex.Message;}
        catch(Exception){return "-O Windows não confirmou a operação. Confira permissões, sessão e disponibilidade.";}
    }
}
