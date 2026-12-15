using System.Diagnostics;
using Jarvis.Desktop.Core;
using System.ServiceProcess;
using System.IO.Compression;
using System.Reflection;
using System.Security.Principal;
using Microsoft.Win32;

const string name = "JarvisDesktop";
const string key = @"SYSTEM\CurrentControlSet\Services\JarvisDesktop";
const string events = @"SYSTEM\CurrentControlSet\Services\EventLog\Application\JarvisDesktop";
var root = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),"JARVIS Desktop");
var shortcut = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.CommonPrograms),"JARVIS Desktop.lnk");
var exe = Path.Combine(root,"Jarvis.Desktop.Service.exe");
var path = $"\"{exe}\"";

static void Sc(params string[] args)
{
    var info = new ProcessStartInfo(Path.Combine(Environment.SystemDirectory,"sc.exe")) { UseShellExecute = false };
    foreach (string item in args) info.ArgumentList.Add(item);
    using var process = Process.Start(info)!;
    process.WaitForExit();
    if (process.ExitCode != 0) throw new InvalidOperationException($"SCM: {process.ExitCode}");
}

try
{
    using var payload = Assembly.GetExecutingAssembly().GetManifestResourceStream("payload")
        ?? throw new InvalidOperationException("Use build.ps1 para gerar o pacote.");
    using var zip = new ZipArchive(payload);
    foreach (var part in new[]{"UI","Service","SessionAgent"})
        if (zip.GetEntry($"Jarvis.Desktop.{part}.exe") == null) throw new InvalidDataException(part);
    if (args is ["--verify"])
    {
        foreach (var entry in zip.Entries)
        {
            using var input = entry.Open();
            input.CopyTo(Stream.Null);
        }
        Console.WriteLine($"Pacote legível com {zip.Entries.Count} arquivos.");
        return 0;
    }
    if (args.Length == 0)
    {
        Console.WriteLine("JARVIS Desktop   [1] Instalar e iniciar automaticamente   [2] Desinstalar   [3] Atualizar com assinatura   [4] Recuperar atualização interrompida   [Enter] Sair");
        args = Console.ReadLine() switch { "1" => ["--install"], "2" => ["--uninstall"], "3" => ["--upgrade"], "4" => ["--recover"], _ => [] };
    }
    if (args is not (["--install"] or ["--uninstall"] or ["--upgrade"] or ["--recover"])) return 1;
    if (!new WindowsPrincipal(WindowsIdentity.GetCurrent()).IsInRole(WindowsBuiltInRole.Administrator))
    {
        using var elevated = Process.Start(new ProcessStartInfo(Environment.ProcessPath!,args[0])
            { UseShellExecute = true, Verb = "runas" })!;
        elevated.WaitForExit();
        return elevated.ExitCode;
    }

    using var registration = Registry.LocalMachine.OpenSubKey(key);
    void CleanFiles()
    {
        foreach (var entry in zip.Entries)
        {
            var file = Path.GetFullPath(entry.FullName,root);
            if (!file.StartsWith(root+"\\",StringComparison.OrdinalIgnoreCase)) throw new InvalidDataException();
            File.Delete(file);
        }
        foreach (var dir in Directory.GetDirectories(root))
            if (!Directory.EnumerateFileSystemEntries(dir).Any()) Directory.Delete(dir);
        if (!Directory.EnumerateFileSystemEntries(root).Any()) Directory.Delete(root);
    }

    if (args[0] is "--upgrade" or "--recover")
    {
        if (registration?.GetValue("ImagePath") as string != path ||
            !string.Equals(registration.GetValue("ObjectName") as string,@"NT AUTHORITY\LocalService",StringComparison.OrdinalIgnoreCase))
            throw new InvalidOperationException("Serviço não reconhecido.");
        using var gate = new Mutex(false,@"Global\JarvisDesktopUpdate");
        try { if (!gate.WaitOne(0)) throw new InvalidOperationException("Outra atualização em andamento."); }
        catch (AbandonedMutexException) { }
        using var settings = Registry.LocalMachine.OpenSubKey(@"SOFTWARE\JarvisDesktop",true)
            ?? throw new InvalidOperationException("Configuração ausente.");
        if (settings.GetValue("Installation") is not string) throw new InvalidDataException();
        for (int i=0; i<50 && Process.GetProcessesByName("Jarvis.Desktop.UI").Length != 0; i++) Thread.Sleep(100);
        if (Process.GetProcessesByName("Jarvis.Desktop.UI").Length != 0)
            throw new InvalidOperationException("Feche todos os painéis antes de continuar.");
        using var service = new ServiceController(name);
        var limit = TimeSpan.FromSeconds(30);
        void Stop()
        {
            service.Refresh();
            if (service.Status is not (ServiceControllerStatus.Stopped or ServiceControllerStatus.StopPending)) service.Stop();
            service.WaitForStatus(ServiceControllerStatus.Stopped,limit);
        }
        void Start()
        {
            service.Refresh();
            if (service.Status == ServiceControllerStatus.Stopped) service.Start();
            service.WaitForStatus(ServiceControllerStatus.Running,limit);
            Thread.Sleep(2000);
            service.Refresh();
            if (service.Status != ServiceControllerStatus.Running) throw new InvalidOperationException("Serviço instável.");
        }
        void Complete()
        {
            settings.DeleteValue("PendingUpdate",false);
            settings.Flush();
        }
        static void CheckFolder(string folder)
        {
            if (Directory.Exists(folder) && File.GetAttributes(folder).HasFlag(FileAttributes.ReparsePoint))
                throw new InvalidDataException("Pasta redirecionada.");
        }
        CheckFolder(root);
        var pending = settings.GetValue("PendingUpdate") as string;
        if (args[0] == "--recover")
        {
            if (!Guid.TryParseExact(pending,"N",out _)) throw new InvalidOperationException("Nenhuma atualização interrompida.");
            var previous = root+".previous-"+pending;
            CheckFolder(previous);
            if (Directory.Exists(previous)) InstallSwap.Restore(root,previous,Stop,Start,Complete);
            else { Start(); Complete(); }
            Console.WriteLine("Serviço recuperado.");
            return 0;
        }
        if (pending != null) throw new InvalidOperationException("Recupere a atualização interrompida primeiro.");
        var package = Environment.ProcessPath!;
        var folder = Path.GetDirectoryName(package)!;
        var target = DesktopUpdateEngine.Installed;
        var manifest = DesktopUpdateEngine.VerifyTrusted(
            File.ReadAllBytes(Path.Combine(folder,DesktopUpdateEngine.Manifest)),
            File.ReadAllBytes(Path.Combine(folder,DesktopUpdateEngine.Signature)),target);
        using (var file = File.OpenRead(package)) DesktopUpdateEngine.VerifyFile(file,manifest);
        var current = AssemblyName.GetAssemblyName(Path.Combine(root,"Jarvis.Desktop.Service.dll")).Version!;
        if (target <= new Version(current.ToString(3))) throw new InvalidOperationException("É necessário avançar a versão.");
        Console.WriteLine($"Atualizar {current.ToString(3)} para {target} e reiniciar o serviço? Digite SIM para instalar.");
        if (Console.ReadLine() != "SIM") return 1;
        var transaction = Guid.NewGuid().ToString("N");
        var staged = root+".next-"+transaction;
        zip.ExtractToDirectory(staged);
        var stagedVersion = AssemblyName.GetAssemblyName(Path.Combine(staged,"Jarvis.Desktop.Service.dll")).Version!;
        if (new Version(stagedVersion.ToString(3)) != target) throw new InvalidDataException("Versão do serviço divergente.");
        settings.SetValue("PendingUpdate",transaction);
        settings.Flush();
        InstallSwap.Apply(root,staged,root+".previous-"+transaction,Stop,Start,Complete);
        Console.WriteLine("Atualização concluída. Abra o painel no menu Iniciar.");
        return 0;
    }

    if (args[0] == "--uninstall")
    {
        if (registration?.GetValue("ImagePath") as string != path ||
            File.GetAttributes(root).HasFlag(FileAttributes.ReparsePoint))
            throw new InvalidOperationException("Instalação não reconhecida.");
        if (Process.GetProcessesByName("Jarvis.Desktop.UI").Length != 0)
            throw new InvalidOperationException("Feche o painel primeiro.");
        try { Sc("stop",name); } catch (InvalidOperationException ex) when (ex.Message == "SCM: 1062") { }
        for (var i=0; i<100 && Process.GetProcessesByName("Jarvis.Desktop.Service").Length != 0; i++) Thread.Sleep(100);
        if (Process.GetProcessesByName("Jarvis.Desktop.Service").Length != 0) throw new System.TimeoutException();
        using (var settings = Registry.LocalMachine.OpenSubKey(@"SOFTWARE\JarvisDesktop",true))
        {
            settings?.DeleteValue("Local",false);
            settings?.DeleteValue("Peers",false);
        }
        CleanFiles();
        Sc("delete",name);
        File.Delete(shortcut);
        Registry.LocalMachine.DeleteSubKey(events,false);
        Console.WriteLine("JARVIS Desktop removido.");
        return 0;
    }

    if (registration != null || Directory.Exists(root) || File.Exists(shortcut) ||
        Registry.LocalMachine.OpenSubKey(events) != null)
        throw new InvalidOperationException("Já existe uma instalação ou conflito de nomes.");
    bool created = false;
    try
    {
        zip.ExtractToDirectory(root);
        using var source = Registry.LocalMachine.CreateSubKey(events);
        source.SetValue("TypesSupported",7);
        dynamic shell = Activator.CreateInstance(Type.GetTypeFromProgID("WScript.Shell")!)!;
        dynamic link = shell.CreateShortcut(shortcut);
        link.TargetPath = Path.Combine(root,"Jarvis.Desktop.UI.exe");
        link.WorkingDirectory = root;
        link.Save();
        Sc("create",name,"binPath=",path,"start=","auto","obj=",@"NT AUTHORITY\LocalService","DisplayName=","JARVIS Desktop");
        created = true;
        Sc("sidtype",name,"unrestricted");
        using (var settings = Registry.LocalMachine.CreateSubKey(@"SOFTWARE\JarvisDesktop"))
            settings.SetValue("Installation",Guid.NewGuid().ToString("N"));
        Sc("start",name);
        Console.WriteLine("Serviço registrado. Abra JARVIS Desktop pelo menu Iniciar.");
    }
    catch
    {
        if (created) Sc("delete",name);
        File.Delete(shortcut);
        Registry.LocalMachine.DeleteSubKey(events,false);
        if (Directory.Exists(root)) CleanFiles();
        throw;
    }
    return 0;
}
catch (Exception ex)
{
    Console.Error.WriteLine($"Falha: {ex.Message}");
    return 1;
}
