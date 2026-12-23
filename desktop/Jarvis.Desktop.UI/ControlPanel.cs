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
    static bool Granted(string id,string group)=>Registry.GetValue(Settings,id+"."+group,group.StartsWith("Aplicativos clássicos")||group=="Energia clássica"?1:0) is 1;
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
            body.Children.Add(ActionButton("Revogar este celular",async ()=>{
                if(!Confirm("Revogar acesso de "+id+"?"))return;
                try{
                    using var timeout=new CancellationTokenSource(4000);
                    if(!await Jarvis.Desktop.Protocol.Status.RevokeDevice(id,timeout.Token))throw new UnauthorizedAccessException();
                    foreach(var group in Command.Groups.Keys)Registry.SetValue(Settings,id+"."+group,0);
                    await Refresh();
                    ShowPage(8);
                }catch{MessageBox.Show("Revogação não confirmada. Confira a sessão e o serviço.");}
            }));
            foreach(var group in Command.Groups.Keys.Append("Energia clássica").Append("Aplicativos clássicos")) {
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
        var latency=new TextBox{Text=Registry.GetValue(Settings,"Latency","") as string??""};
        body.Children.Add(LabelText("IP para medir a latência de rede (opcional)",14));
        body.Children.Add(latency);
        body.Children.Add(ActionButton("Salvar destino",()=>{
            if(latency.Text==""||System.Net.IPAddress.TryParse(latency.Text,out _))Registry.SetValue(Settings,"Latency",latency.Text);
            else MessageBox.Show("Use um endereço IP válido.");
        }));
        var alias=new TextBox();
        var site=new TextBox();
        var fav=new CheckBox{Content="Favorito",Foreground=Brushes.White};
        var tasks=new CheckBox{Content="Autorizar build e test do .NET neste projeto (executam código local)",Foreground=Brushes.White};
        body.Children.Add(alias); body.Children.Add(site); body.Children.Add(fav); body.Children.Add(tasks);
        void Save(IEnumerable<Entry> list) {
            Registry.SetValue(Settings,"Catalog",JsonSerializer.Serialize(list));
            ShowPage(8);
        }
        var detected=new SortedSet<string>(StringComparer.OrdinalIgnoreCase);
        foreach(var hive in new[]{Registry.CurrentUser,Registry.LocalMachine}){
            using var apps=hive.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\App Paths");
            foreach(var key in apps?.GetSubKeyNames()??[]){
                try{
                using var app=apps!.OpenSubKey(key);
                if(app?.GetValue(null) is not string location)continue;
                var path=Environment.ExpandEnvironmentVariables(location.Trim('"'));
                if(Path.IsPathFullyQualified(path)&&!path.StartsWith('\\')&&Path.GetExtension(path).Equals(".exe",StringComparison.OrdinalIgnoreCase)
                   &&new DriveInfo(path[..3]).DriveType==DriveType.Fixed&&File.Exists(path))detected.Add(path);
                }catch(Exception e)when(e is UnauthorizedAccessException or IOException or ArgumentException or System.Security.SecurityException){continue;}
            }
        }
        var installed=new ComboBox{ItemsSource=detected,MaxDropDownHeight=220};
        body.Children.Add(LabelText("Programas detectados pelo Windows • confira o caminho antes de autorizar",14));
        body.Children.Add(installed);
        body.Children.Add(ActionButton("Autorizar programa detectado",()=>{
            if(installed.SelectedItem is not string path)return;
            var name=alias.Text.Trim().ToLowerInvariant();
            if(name=="")name=Path.GetFileNameWithoutExtension(path).ToLowerInvariant();
            if(!System.Text.RegularExpressions.Regex.IsMatch(name,@"^[\p{L}\d _-]{1,48}$")||Catalog.Any(x=>x.Alias==name)){
                MessageBox.Show("Use um apelido válido e único.");return;
            }
            if(Confirm($"Autorizar {name} • {path}?"))Save(Catalog.Append(new Entry("Aplicativo",name,path,"",fav.IsChecked==true,false)));
        }));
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
    static bool TimedApproval(string question,CancellationToken token) =>
        Application.Current.Dispatcher.Invoke(()=>{
            token.ThrowIfCancellationRequested();
            var dialog=new Window{Title="JARVIS • autorização local",Width=560,Height=410,Topmost=true,
                WindowStartupLocation=WindowStartupLocation.CenterScreen,Background=PanelInk};
            var panel=new DockPanel{Margin=new Thickness(16)};
            var buttons=new StackPanel{Orientation=Orientation.Horizontal};
            buttons.Children.Add(ActionButton("Recusar",()=>dialog.DialogResult=false));
            buttons.Children.Add(ActionButton("Autorizar",()=>dialog.DialogResult=true));
            DockPanel.SetDock(buttons,Dock.Bottom);
            panel.Children.Add(buttons);
            panel.Children.Add(new ScrollViewer{Content=LabelText(question,16)});
            dialog.Content=panel;
            using var registration=token.Register(()=>dialog.Dispatcher.InvokeAsync(()=>{if(dialog.IsVisible)dialog.Close();}));
            return dialog.ShowDialog()==true;
        });
    static string Detailed(string line,CancellationToken token)
    {
        try {
            var id=line[1..17];
            var c=Command.Parse(line[18..])??throw new InvalidDataException();
            void Guard(){
                token.ThrowIfCancellationRequested();
                Check(Granted(id,c.Permission),"Ative "+c.Permission+" para este celular no painel Desktop Control.");
                Check(Session().GetAwaiter().GetResult()=="Ativa","Desbloqueie a sessão do proprietário.");
                token.ThrowIfCancellationRequested();
                if(c.Verb=="force")Check(Granted(id,"Aplicativos"));
                if(c.Verb=="endgame")Check(Granted(id,"Áudio"));
            }
            Guard();
            void Ask(string prompt){
                Check(TimedApproval($"Celular {id} solicita {prompt}. Autorizar agora?",token),"Solicitação recusada ou expirada.");
                Guard();
            }
            var result=c.Permission switch {
                "Aplicativos" or "Forçar fechamento" or "Jogos"=>Programs(c,Ask),
                "Áudio" when c.Verb=="endgame"=>RestoreAudio(),
                "Desempenho"=>Report(c.Verb),
                "Áudio"=>Sound(c,Ask),
                "Arquivos" or "Editar arquivos" or "Transferências" or "Captura"=>Documents(id,c,Ask),
                "Projetos"=>Project(c,Ask),
                "Energia"=>Power(id,c,Ask),
                "Texto"=>TextExchange(c,Ask),
                _=>throw new InvalidDataException()
            };
            return "+"+(result.Length>100000?result[..100000]:result);
        } catch(Refusal ex) {return "-"+ex.Message;}
        catch(Exception){return "-O Windows não confirmou a operação. Confira permissões, sessão e disponibilidade.";}
    }
}
