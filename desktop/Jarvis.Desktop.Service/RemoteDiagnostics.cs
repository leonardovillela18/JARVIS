using System.Net;
using System.Net.NetworkInformation;
using System.ServiceProcess;
using Microsoft.Win32;
using Jarvis.Desktop.Core;

static class RemoteDiagnostics
{
    static string State(string name)
    {
        try
        {
            using var service = new ServiceController(name);
            return service.Status == ServiceControllerStatus.Running ? "running" : "stopped";
        }
        catch (InvalidOperationException e) when (e.InnerException is System.ComponentModel.Win32Exception { NativeErrorCode:1060 })
        {
            return "missing";
        }
        catch (Exception e) when (e is InvalidOperationException or System.ComponentModel.Win32Exception or UnauthorizedAccessException)
        {
            return "unknown";
        }
    }

    public static RemoteReport Read(string address,string source)
    {
        var local = IPAddress.Parse(address);
        var peer = IPAddress.Parse(source);
        var stack = IPGlobalProperties.GetIPGlobalProperties();
        var listeners = stack.GetActiveTcpListeners();
        var established = stack.GetActiveTcpConnections().Where(c=>c.State == TcpState.Established)
            .Select(c=>(c.LocalEndPoint,c.RemoteEndPoint)).ToArray();
        using var os = Registry.LocalMachine.OpenSubKey(@"SOFTWARE\Microsoft\Windows NT\CurrentVersion");
        var edition = os?.GetValue("EditionID") as string;
        return new(
            RemoteReport.Observe(State("RustDesk"),21118,local,peer,listeners,established) with {
                Restricted = PrivateFirewall.Restricted(AccessKind.RustDesk,address,source) },
            RemoteReport.Observe(State("TermService"),3389,local,peer,listeners,established) with {
                Restricted = PrivateFirewall.Restricted(AccessKind.Rdp,address,source) },
            edition?.StartsWith("Core",StringComparison.OrdinalIgnoreCase) == true);
    }
}