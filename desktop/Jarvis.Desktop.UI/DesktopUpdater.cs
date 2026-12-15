using System.Diagnostics;
using System.IO;
using System.Security.Principal;
using System.Windows;
using Jarvis.Desktop.Core;

static class DesktopUpdater
{
    static readonly string Programs = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles);
    static readonly string Panel = Path.Combine(Programs,"JARVIS Desktop","Jarvis.Desktop.UI.exe");
    static bool busy;

    public static async Task Check()
    {
        if (busy) return;
        busy = true;
        try
        {
            using var timeout = new CancellationTokenSource(TimeSpan.FromSeconds(45));
            var release = await new DesktopUpdateEngine().Check(timeout.Token);
            if (release == null) { MessageBox.Show("Nenhuma versão mais recente publicada para Windows."); return; }
            if (!Panel.Equals(Environment.ProcessPath,StringComparison.OrdinalIgnoreCase))
            {
                MessageBox.Show($"Versão {release.Version} disponível. Use o painel instalado para atualizar.");
                return;
            }
            if (MessageBox.Show($"Versão {release.Version} verificada. Fechar o painel, baixar o instalador e reiniciar o serviço? O Windows solicitará autorização.",
                "Atualizar JARVIS Desktop",MessageBoxButton.YesNo,MessageBoxImage.Question,MessageBoxResult.No) != MessageBoxResult.Yes) return;
            using var helper = Process.Start(new ProcessStartInfo(Panel,
                $"--prepare-update {release.Version} {release.Sha256}") { UseShellExecute=true, Verb="runas" })
                ?? throw new InvalidOperationException();
            Application.Current.Shutdown();
        }
        catch (Exception e) { MessageBox.Show($"Consulta ou autorização interrompida ({e.GetType().Name})."); }
        finally { busy = false; }
    }

    // The elevated installed helper accepts no path, URL or arbitrary arguments.
    public static void Prepare(string version,string digest)
    {
        try
        {
            if (!Panel.Equals(Environment.ProcessPath,StringComparison.OrdinalIgnoreCase) ||
                !new WindowsPrincipal(WindowsIdentity.GetCurrent()).IsInRole(WindowsBuiltInRole.Administrator))
                throw new UnauthorizedAccessException();
            var engine = new DesktopUpdateEngine();
            using var timeout = new CancellationTokenSource(TimeSpan.FromMinutes(8));
            var release = engine.Check(timeout.Token).GetAwaiter().GetResult();
            if (release == null || release.Version != version || release.Sha256 != digest)
                throw new InvalidDataException("A versão aprovada mudou.");
            var directory = Path.Combine(Programs,"JARVIS Desktop.update-"+Guid.NewGuid().ToString("N"));
            Directory.CreateDirectory(directory);
            engine.Download(release,directory,timeout.Token).GetAwaiter().GetResult();
            var installer = Path.Combine(directory,DesktopUpdateEngine.Installer);
            File.WriteAllText(installer+":Zone.Identifier","[ZoneTransfer]\r\nZoneId=3\r\n");
            // The installer waits for this panel to exit before swapping directories.
            using var process = Process.Start(new ProcessStartInfo(installer,"--upgrade")
                { UseShellExecute=true, WorkingDirectory=directory }) ?? throw new InvalidOperationException();
        }
        catch (Exception e) { MessageBox.Show($"Atualização interrompida. A instalação não foi substituída ({e.GetType().Name})."); }
    }
}