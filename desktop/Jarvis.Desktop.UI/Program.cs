using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Threading;
using Jarvis.Desktop.Protocol;

partial class Dashboard : Window
{
    [STAThread]
    public static void Main(string[] args)
    {
        CultureInfo.CurrentCulture = CultureInfo.GetCultureInfo("pt-BR");
        if (args is ["--private-network",var provider,var addresses])
        {
            ConfigureNetwork(provider,addresses);
            return;
        }
        if (args is ["--prepare-update",var version,var digest])
        {
            DesktopUpdater.Prepare(version,digest);
            return;
        }
        new Application().Run(new Dashboard());
    }

    static SolidColorBrush ColorOf(string hex) => new((Color)ColorConverter.ConvertFromString("#"+hex));
    static readonly Brush Cyan = ColorOf("64E9FF"), Muted = ColorOf("A5B8C7"), PanelInk = ColorOf("111922");
    readonly string[] pages = ["Painel principal","Hardware","Dispositivos autorizados","Acesso remoto",
        "Histórico de atividades","Segurança","Configurações","Configurar acesso","Desktop Control"];
    readonly StackPanel body = new();
    readonly List<Button> links = [];
    readonly DispatcherTimer timer = new() { Interval = TimeSpan.FromSeconds(5) };
    readonly Dictionary<string,TextBlock> values = [];
    readonly TextBlock connection = LabelText("Conectando…",14,Cyan);
    Status? status;
    string session = "Consultando…";
    bool busy;
    int current;

    static TextBlock LabelText(string text,double size,Brush? brush = null) => new() {
        Text = text, FontSize = size, Foreground = brush ?? Brushes.White,
        TextWrapping = TextWrapping.Wrap, Margin = new Thickness(0,5,0,5)
    };

    static Button ActionButton(string name,Action run)
    {
        var button = new Button { Content = name, Background = PanelInk, Foreground = Cyan,
            Padding = new Thickness(16,11,16,11), BorderThickness = new Thickness(0),
            HorizontalContentAlignment = HorizontalAlignment.Left, Margin = new Thickness(0,3,0,3) };
        button.Click += (_,_) => run();
        return button;
    }

    Dashboard()
    {
        Title = "JARVIS Desktop";
        Width = 1080; Height = 730; MinWidth = 790; MinHeight = 530;
        Background = ColorOf("08090C"); FontFamily = new FontFamily("Segoe UI"); FontSize = 15;
        WindowStartupLocation = WindowStartupLocation.CenterScreen;
        var layout = new DockPanel();
        Content = layout;
        var nav = new StackPanel { Width = 238, Margin = new Thickness(20,28,12,0) };
        var brand = LabelText("◉  J A R V I S",26,Cyan);
        brand.FontWeight = FontWeights.Bold;
        nav.Children.Add(brand);
        nav.Children.Add(LabelText("DESKTOP     /     LOCAL\n",13,Muted));
        foreach (var name in pages)
        {
            var button = ActionButton(name, () => ShowPage(Array.IndexOf(pages,name)));
            nav.Children.Add(button);
            links.Add(button);
        }
        nav.Children.Add(connection);
        layout.Children.Add(new ScrollViewer { Content = nav, VerticalScrollBarVisibility = ScrollBarVisibility.Auto });
        layout.Children.Add(new ScrollViewer { Content = body, Padding = new Thickness(28),
            VerticalScrollBarVisibility = ScrollBarVisibility.Auto });
        ShowPage(7);
        Loaded += async (_,_) => await Refresh();
        var lifetime = new CancellationTokenSource();
        Loaded += (_,_) => _ = Task.Run(()=>Poll(lifetime.Token));
        Closed += (_,_) => lifetime.Cancel();
        timer.Tick += async (_,_) => await Refresh();
        timer.Start();
        Closed += (_,_) => timer.Stop();
    }

    void Card(string key,string value = "—",Panel? host = null)
    {
        var stack = new StackPanel();
        stack.Children.Add(LabelText(key,14,Muted));
        var text = LabelText(value,19);
        values[key] = text;
        stack.Children.Add(text);
        (host ?? body).Children.Add(new Border { Background = PanelInk, BorderBrush = ColorOf("245260"),
            BorderThickness = new Thickness(2,0,0,0), CornerRadius = new CornerRadius(7),
            Padding = new Thickness(19,12,19,12), Margin = new Thickness(0,0,12,12), Child = stack });
    }

    void ShowPage(int index)
    {
        current = index;
        for (int i = 0; i < links.Count; i++)
        {
            links[i].Background = i == index ? Cyan : PanelInk;
            links[i].Foreground = i == index ? Brushes.Black : Brushes.White;
        }
        body.Children.Clear(); values.Clear();
        body.Children.Add(LabelText($"SISTEMA   /   0{index+1}     ━━━━━",13,Cyan));
        body.Children.Add(LabelText(pages[index],32));
        body.Children.Add(new Border { Height = 18 });
        switch(index)
        {
            case 0:
            case 1:
                Card("Computador");
                var grid = new System.Windows.Controls.Primitives.UniformGrid { Columns = 2 };
                body.Children.Add(grid);
                foreach (string key in new[]{"CPU","Memória RAM","Tempo de atividade","Sessão do Windows"})
                    Card(key,host:grid);
                Card("Espaço disponível");
                if (index == 0) Card("Tailscale");
                else Card("Processadores lógicos",Environment.ProcessorCount.ToString());
                break;
            case 2:
                Card("Este computador",Environment.MachineName);
                Card("Dispositivos ativos");
                break;
            case 3:
                Card("Tailscale");
                body.Children.Add(ActionButton("Autorizar novo celular…",async () => {
                    if (!Confirm("Gerar um código por dois minutos para um celular da rede autorizada?")) return;
                    try
                    {
                        if (await Session() != "Ativa") { MessageBox.Show("Desbloqueie o console local."); return; }
                        await Refresh(invite:true);
                    }
                    catch (System.ComponentModel.Win32Exception) { MessageBox.Show("Agente de sessão indisponível."); }
                }));
                Card("Última revogação");
                body.Children.Add(ActionButton("Revogar acesso remoto",async () => {
                    if (Confirm("Registrar a revogação para todo o computador?")) await Refresh(true);
                }));
                break;
            case 4:
                body.Children.Add(ActionButton("Atualizar histórico",()=>ShowPage(4)));
                _ = History();
                break;
            case 5:
                Card("Comunicação","Canal local com verificação do serviço pelo Windows.");
                Card("Conta do serviço","LocalService • Sem acesso à área de trabalho");
                body.Children.Add(ActionButton("Interromper serviço…",StopMonitor));
                break;
            case 8: ControlPanel(); break;
            case 7:
                Setup();
                break;
            case 6:
                Card("Versão do JARVIS Desktop",Jarvis.Desktop.Core.DesktopUpdateEngine.Installed.ToString());
                body.Children.Add(ActionButton("Verificar atualização do aplicativo…",async () => await DesktopUpdater.Check()));
                body.Children.Add(LabelText("Aplicativos autorizados enquanto o painel estiver aberto",16,Cyan));
                foreach (var id in new[]{"vscode","notepad"})
                {
                    var box = new CheckBox { Content = id, Foreground = Brushes.White, IsChecked = Allowed(id) };
                    box.Click += (_,_) => Microsoft.Win32.Registry.SetValue(Settings,id,box.IsChecked == true ? 1 : 0);
                    body.Children.Add(box);
                }
                Card("Intervalo das métricas",$"A cada {timer.Interval.TotalSeconds} segundos");
                foreach (int seconds in new[]{5,15,60})
                    body.Children.Add(ActionButton($"{seconds} segundos",()=> {
                        timer.Interval = TimeSpan.FromSeconds(seconds);
                        values["Intervalo das métricas"].Text = $"A cada {seconds} segundos";
                    }));
                body.Children.Add(LabelText("Válido até fechar o painel.",14,Muted));
                break;
        }
        Render();
    }

    static bool Confirm(string prompt) => MessageBox.Show(prompt,"JARVIS Desktop",MessageBoxButton.YesNo,
        MessageBoxImage.Warning, MessageBoxResult.No) == MessageBoxResult.Yes;

    void StopMonitor()
    {
        if (!Confirm("Interromper o monitoramento para todos até reiniciar o serviço ou o Windows?")) return;
        try
        {
            using var process = Process.Start(new ProcessStartInfo(Path.Combine(Environment.SystemDirectory,"sc.exe"),
                "stop JarvisDesktop") { UseShellExecute = true, Verb = "runas" });
        }
        catch (System.ComponentModel.Win32Exception) { MessageBox.Show("Operação cancelada ou recusada."); }
    }

    async Task History()
    {
        try
        {
            var entries = await Task.Run(() => {
                var query = new System.Diagnostics.Eventing.Reader.EventLogQuery("Application",
                    System.Diagnostics.Eventing.Reader.PathType.LogName,
                    "*[System[Provider[@Name='JarvisDesktop']]]") { ReverseDirection = true };
                using var log = new System.Diagnostics.Eventing.Reader.EventLogReader(query);
                var result = new List<(string Date,string Message)>();
                while (result.Count < 25)
                {
                    using var e = log.ReadEvent();
                    if (e == null) break;
                    result.Add((e.TimeCreated?.ToString("g") ?? "Evento",string.Join(" ",e.Properties.Select(p=>p.Value))));
                }
                return result;
            });
            if (current != 4) return;
            if (entries.Count == 0) Card("Registro do Windows","Nenhum evento encontrado.");
            foreach (var e in entries) Card(e.Date,e.Message);
        }
        catch (Exception) { if (current == 4) Card("Histórico indisponível","Verifique o log Aplicativo no Windows."); }
    }

    const string Settings = @"HKEY_CURRENT_USER\Software\JarvisDesktop\Programs";
    static bool Allowed(string id) => Microsoft.Win32.Registry.GetValue(Settings,id,0) is 1;

    static async Task Poll(CancellationToken token)
    {
        while (!token.IsCancellationRequested)
        {
            using var timeout = CancellationTokenSource.CreateLinkedTokenSource(token);
            timeout.CancelAfter(25500);
            try { var job=await Status.Poll(timeout.Token,action=>Legacy(action,timeout.Token),line=>Detailed(line,timeout.Token));
                if(job.StartsWith('!'))continue;
            }
            catch (Exception e) when (e is IOException or TimeoutException or OperationCanceledException or UnauthorizedAccessException) { }
            await Task.Delay(750,token);
        }
    }

    [System.Runtime.InteropServices.DllImport("user32")]
    static extern bool LockWorkStation();

    static byte Legacy(string line,CancellationToken token)
    {
        if(!line.StartsWith('@'))return Execute(line,token);
        var verb=line[18..];
        var group=verb is "shutdown" or "restart" or "lock"?"Energia clássica":"Aplicativos clássicos";
        return Granted(line[1..17],group)?Execute(verb,token):(byte)2;
    }

    static byte Execute(string action,CancellationToken token)
    {
        try
        {
            if (Session().GetAwaiter().GetResult() != "Ativa" || token.IsCancellationRequested) return 3;
            if (action == "apps") return (byte)(10+(Allowed("vscode")?1:0)+(Allowed("notepad")?2:0));
            if (action == "lock") return (byte)(LockWorkStation()?1:0);
            string file;
            string args = "";
            switch (action)
            {
                case "open-vscode" when Allowed("vscode"):
                    file = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),@"Microsoft VS Code\Code.exe");
                    break;
                case "open-notepad" when Allowed("notepad"):
                    file = Path.Combine(Environment.SystemDirectory,"notepad.exe");
                    break;
                case "shutdown" or "restart":
                    file = Path.Combine(Environment.SystemDirectory,"shutdown.exe");
                    args = action == "restart" ? "/r /t 0" : "/s /t 0";
                    break;
                default: return 2;
            }
            if (!File.Exists(file)) return 2;
            using var process = Process.Start(new ProcessStartInfo(file,args) { UseShellExecute = false, CreateNoWindow = true });
            if (process == null || args.Length > 0 && (!process.WaitForExit(900) || process.ExitCode != 0)) return 0;
            return 1;
        }
        catch (Exception) { return 0; }
    }

    static async Task<string> Session()
    {
        using var agent = Process.Start(new ProcessStartInfo(Path.Combine(AppContext.BaseDirectory,
            "Jarvis.Desktop.SessionAgent.exe")) { UseShellExecute = false, CreateNoWindow = true, RedirectStandardOutput = true })!;
        using var timeout = new CancellationTokenSource(2500);
        try { await agent.WaitForExitAsync(timeout.Token); }
        catch (OperationCanceledException) { agent.Kill(); return "Indisponível"; }
        return (await agent.StandardOutput.ReadToEndAsync()).Trim() switch {
            "active" => "Ativa", "locked" => "Bloqueada", "disconnected" => "Desconectada", _ => "Indisponível"
        };
    }

    async Task Refresh(bool revoke = false,bool invite = false)
    {
        if (busy)
        {
            if (revoke || invite) MessageBox.Show("Consulta em andamento. Tente novamente em instantes.");
            return;
        }
        busy = true;
        try
        {
            using var timeout = new CancellationTokenSource(3500);
            status = await Status.ReadAsync(timeout.Token,revoke,invite);
            if (invite && string.IsNullOrEmpty(status.Invitation))
                MessageBox.Show(status.PairingError ?? "Convite não emitido. Consulte o histórico.", "Pareamento presencial");
            else if (invite) MessageBox.Show($"{status.Network}\n\nCódigo de uso único (2 min)\n{status.Invitation}\n\nDigite apenas no JARVIS Mobile.","Pareamento presencial");
            connection.Text = $"●  Serviço ativo · {status.Devices?.Length ?? 0} pareados";
            connection.ToolTip = $"Interface {typeof(Dashboard).Assembly.GetName().Version} · Control 1 · {status.Network}";
            if (revoke) MessageBox.Show("Revogação registrada.");
        }
        catch (Exception ex)
        {
            status = null;
            connection.Text = Status.Lookup().State switch {
                1 => "○  Serviço parado", 4 => "○  Canal indisponível", _ => "○  Serviço indisponível"
            };
            if (revoke) MessageBox.Show("Não foi possível confirmar a revogação.");
            if (invite) MessageBox.Show($"Falha no canal local com o serviço ({ex.GetType().Name}, 0x{ex.HResult:X8}). Confira o serviço e o histórico.");
        }
        try { session = await Session(); }
        catch (Exception) { session = "Indisponível"; }
        busy = false;
        Render();
    }

    void Render()
    {
        void Set(string key,string? value)
        {
            if (values.TryGetValue(key,out var field)) field.Text = value ?? "—";
        }
        static string Size(long bytes) => $"{bytes/1073741824d:N1} GiB";
        var s = status;
        Set("Sessão do Windows",session);
        Set("Tailscale",s?.Network);
        Set("Dispositivos ativos",s == null ? null : s.Devices is {Length:>0} ? string.Join("\n",s.Devices) : "Nenhum dispositivo autorizado");
        Set("Computador",s == null ? null : $"{s.Computer}   /   {s.Windows}");
        Set("CPU",s?.Cpu is double cpu ? $"{cpu:N1} %" : null);
        Set("Memória RAM",s == null ? null : $"{Size(s.Used)} de {Size(s.Total)}");
        Set("Tempo de atividade",s?.Uptime.ToString(@"d\ \d\ hh\:mm\:ss"));
        Set("Espaço disponível",s == null ? null : string.Join("     ",s.Free.Select(d=>$"{d.Key}  {Size(d.Value)}")));
        Set("Última revogação",s == null ? null : DateTimeOffset.TryParse(s.Revoked,out var date)
            ? date.ToLocalTime().ToString("g") : "Sem registro");
    }
}
