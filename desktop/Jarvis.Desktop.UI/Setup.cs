using Jarvis.Desktop.Core;
using System.Diagnostics;
using System.IO;
using System.Security.Principal;
using System.Text.Json;
using System.Windows;
using System.Windows.Controls;

partial class Dashboard
{
    static readonly string PanelPath = Path.Combine(PrivateFirewall.Programs,@"JARVIS Desktop\Jarvis.Desktop.UI.exe");

    static void Link(string url)
    {
        try { Process.Start(new ProcessStartInfo(url){ UseShellExecute=true }); }
        catch { MessageBox.Show("Abra manualmente "+url); }
    }

    static string TailAddress(string[] peers)
    {
        using var process = Process.Start(new ProcessStartInfo(
            Path.Combine(PrivateFirewall.Programs,@"Tailscale\tailscale.exe"),"status --json") {
            UseShellExecute=false,CreateNoWindow=true,RedirectStandardOutput=true
        }) ?? throw new InvalidOperationException();
        var text = process.StandardOutput.ReadToEndAsync();
        if (!process.WaitForExit(6000)) { process.Kill(); throw new TimeoutException(); }
        if (process.ExitCode!=0) throw new InvalidOperationException("Conecte o Tailscale.");
        using var json = JsonDocument.Parse(text.GetAwaiter().GetResult());
        var state = json.RootElement;
        var self = state.GetProperty("Self");
        if (state.GetProperty("BackendState").GetString()!="Running" || !self.GetProperty("Online").GetBoolean())
            throw new InvalidOperationException("Tailscale offline.");
        var known = state.GetProperty("Peer").EnumerateObject()
            .SelectMany(p=>p.Value.GetProperty("TailscaleIPs").EnumerateArray()).Select(ip=>ip.GetString()).ToHashSet();
        if (!peers.All(known.Contains)) throw new InvalidOperationException("Há um IP fora da lista de pares Tailscale.");
        var address = self.GetProperty("TailscaleIPs").EnumerateArray().Select(ip=>ip.GetString()!)
            .Single(ip=>System.Net.IPAddress.TryParse(ip,out var parsed) && RemoteAccess.TailAddress(parsed));
        var adapter = System.Net.NetworkInformation.NetworkInterface.GetAllNetworkInterfaces().Single(n=>n.Name=="Tailscale");
        if (!adapter.GetIPProperties().UnicastAddresses.Any(a=>a.Address.ToString()==address))
            throw new InvalidOperationException("Interface Tailscale divergente.");
        return address;
    }

    static void ConfigureNetwork(string provider,string input)
    {
        string step = "Validar instalação e privilégios";
        try
        {
            if (!PanelPath.Equals(Environment.ProcessPath,StringComparison.OrdinalIgnoreCase) ||
                !new WindowsPrincipal(WindowsIdentity.GetCurrent()).IsInRole(WindowsBuiltInRole.Administrator))
                throw new UnauthorizedAccessException();
            if (!Enum.TryParse<AccessKind>(provider,out var kind) || !Enum.IsDefined(kind)) throw new ArgumentException();
            step = "Validar IPv4 e interface Tailscale";
            string[] peers = input=="deny" ? [] : PrivateFirewall.Peers(input);
            string? address = peers.Length==0 ? null : TailAddress(peers);
            var question = address==null ? $"Bloquear o canal {kind} para todos os dispositivos?" :
                $"Substituir a lista de {kind} neste PC ({address}) e permitir apenas {string.Join(", ",peers)}?\nRevise os dispositivos no Tailscale antes de confirmar.";
            if (kind == AccessKind.RustDesk) question+="\nO RustDesk padrão perderá acesso aos servidores públicos e às atualizações pelo aplicativo.";
            if (kind == AccessKind.Rdp) question+="\nRDP via UDP e conexões de outros IPs serão bloqueados. Faça isso somente no console local.";
            if (!Confirm(question)) return;
            step = "Aplicar e conferir o firewall";
            PrivateFirewall.Apply(kind,address,peers);
            Record("Firewall configurado para " + kind + ". Pares permitidos: " + peers.Length);
            MessageBox.Show("Regras gravadas. Confira a conectividade e teste a recusa antes de deixar o PC sozinho.");
        }
        catch (Exception ex)
        {
            Record(step + " — " + ex);
            MessageBox.Show($"{step}. {ex.Message} ({ex.GetType().Name}, 0x{ex.HResult:X8}). Consulte Histórico de atividades. Mantenha o acesso permanente desligado.");
        }
    }

    static void Record(string message)
    {
        try { EventLog.WriteEntry("JarvisDesktop",message); }
        catch (Exception e) { MessageBox.Show($"Falha ao registrar no log Aplicativo ({e.GetType().Name})."); }
    }

    void Setup()
    {
        void Explain(string text) => body.Children.Add(LabelText(text,15,Muted));
        void Button(string title,Action run) => body.Children.Add(ActionButton(title,run));
        Explain("1. O instalador registra o serviço automático JarvisDesktop. Use o painel sem elevação. Verifique o serviço na barra lateral.");
        Card("Tailscale");
        Explain("2. Conecte PC e celular à mesma rede pessoal gratuita. Confira os dispositivos e limite as permissões no Tailscale. Não abra portas no roteador.");
        Button("Instalar Tailscale no Windows ↗",()=>Link("https://tailscale.com/download/windows"));
        Button("Revisar dispositivos autorizados ↗",()=>Link("https://login.tailscale.com/admin/machines"));
        Explain("3. Informe os IPv4 Tailscale dos dispositivos de origem, separados por vírgula. Cada botão substitui a lista inteira do canal escolhido e pede autorização do Windows.");
        var input = new TextBox { MaxLength=255, Padding=new Thickness(10), Margin=new Thickness(0,6,0,6) };
        System.Windows.Automation.AutomationProperties.SetName(input,"Endereços Tailscale permitidos");
        body.Children.Add(input);
        void Apply(AccessKind kind,bool revoke=false)
        {
            try
            {
                var list = revoke ? "deny" : string.Join(",",PrivateFirewall.Peers(input.Text));
                if (!PanelPath.Equals(Environment.ProcessPath,StringComparison.OrdinalIgnoreCase))
                    throw new InvalidOperationException();
                Process.Start(new ProcessStartInfo(PanelPath,$"--private-network {kind} {list}") {
                    UseShellExecute=true,Verb="runas"
                });
            }
            catch { MessageBox.Show("Use o painel instalado. Confira os IPs e a autorização administrativa."); }
        }
        Button("Restringir JARVIS aos celulares indicados • TCP 48321",()=>Apply(AccessKind.Mobile));
        Explain("4. Pareie no console desbloqueado. Em Acesso remoto, escolha Autorizar novo celular. No Android, entre em Computadores e informe o IP do PC e o código temporário.");
        Button("Abrir pareamento presencial",()=>ShowPage(3));
        Card("Dispositivos ativos");
        Explain("5. Escolha um provedor. Windows Pro com RDP e autenticação em nível de rede permite login remoto, mas pode bloquear o console. RustDesk permite ver a sessão existente. Configure antes os filtros e faça o primeiro teste acompanhado.");
        Button("Restringir RDP • TCP 3389",()=>Apply(AccessKind.Rdp));
        Button("Abrir configurações de Área de Trabalho Remota",()=>Link("ms-settings:remotedesktop"));
        Button("Restringir RustDesk padrão • TCP 21118",()=>Apply(AccessKind.RustDesk));
        Button("Obter RustDesk independente ↗",()=>Link("https://github.com/rustdesk/rustdesk/releases"));
        Explain("No RustDesk instalado em Arquivos de Programas, use apenas IP direto, lista de IPs e senha obrigatória. O assistente não habilita acesso permanente. Para uso antes do login, autorize separadamente o serviço do provedor e o modo sem login do Tailscale.");
        Explain("6. Teste no Android por Wi-Fi e depois com dados móveis. A porta em escuta não confirma login. Teste a recusa de outro aparelho. Encerre no cliente e remova dispositivos perdidos do Tailscale e do provedor.");
        Button("Consultar diagnóstico e métricas",()=>ShowPage(0));
        Button("Revogar vínculos JARVIS…",()=>ShowPage(3));
        Button("Bloquear todos os clientes RustDesk",()=>Apply(AccessKind.RustDesk,true));
        Button("Bloquear todos os clientes RDP",()=>Apply(AccessKind.Rdp,true));
        Button("Bloquear todos os celulares no canal JARVIS",()=>Apply(AccessKind.Mobile,true));
    }
}
