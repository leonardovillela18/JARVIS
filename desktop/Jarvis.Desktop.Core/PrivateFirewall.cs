using System.Buffers.Binary;
using System.Net;
using System.Runtime.InteropServices;
using Microsoft.Win32;

namespace Jarvis.Desktop.Core;

public enum AccessKind { Mobile, RustDesk, Rdp }

// Only the installed, elevated setup assistant writes policies. The service only reads.
public static class PrivateFirewall
{
    const string Settings = @"SOFTWARE\JarvisDesktop";
    const int Tcp=6, Udp=17, Any=256, In=1, Out=2, Block=0, Allow=1;
    public static string Programs => Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles);
    public static string RustPath => Path.Combine(Programs,@"RustDesk\rustdesk.exe");
    static string Application(AccessKind kind) => kind switch {
        AccessKind.Mobile => Path.Combine(Programs,@"JARVIS Desktop\Jarvis.Desktop.Service.exe"),
        AccessKind.RustDesk => RustPath,
        AccessKind.Rdp => Path.Combine(Environment.SystemDirectory,"svchost.exe"),
        _ => throw new ArgumentOutOfRangeException()
    };
    static int Port(AccessKind kind) => kind switch {
        AccessKind.Mobile => 48321, AccessKind.RustDesk => 21118, AccessKind.Rdp => 3389,
        _ => throw new ArgumentOutOfRangeException()
    };
    public static string[] Peers(string input)
    {
        var entries = input.Split(',',StringSplitOptions.TrimEntries);
        if (entries.Length is <1 or >16 || entries.Distinct().Count()!=entries.Length ||
            entries.Any(p=>!IPAddress.TryParse(p,out var ip) || ip.ToString()!=p || !RemoteAccess.TailAddress(ip)))
            throw new ArgumentException("Informe de 1 a 16 IPv4 Tailscale distintos, separados por vírgula.");
        return entries;
    }

    static uint Number(string ip) => BinaryPrimitives.ReadUInt32BigEndian(IPAddress.Parse(ip).GetAddressBytes());
    static string Ip(uint n) => $"{n>>24}.{(n>>16)&255}.{(n>>8)&255}.{n&255}";
    public static string Excluded(string[] peers)
    {
        if (peers.Length==0) return "*";
        var ranges = new List<string>();
        uint start=0;
        foreach (var n in Peers(string.Join(",",peers)).Select(Number).Order())
        {
            if (start<n) ranges.Add(start==n-1 ? Ip(start) : $"{Ip(start)}-{Ip(n-1)}");
            start=n+1;
        }
        ranges.Add($"{Ip(start)}-255.255.255.255");
        // INetFwRules.Add rejects ::/0 even when the in-memory setter accepts it.
        ranges.Add("::/1");
        ranges.Add("8000::/1");
        return string.Join(",",ranges);
    }

    static dynamic Com(string type) => Activator.CreateInstance(Type.GetTypeFromProgID(type,true)!)!;
    static string Prefix(AccessKind kind) => "JARVIS.Private.v2."+kind+".";
    static bool Enabled(dynamic policy) => policy.FirewallEnabled[1] && policy.FirewallEnabled[2] &&
        policy.FirewallEnabled[4] && (int)policy.LocalPolicyModifyState==0;

    static void Replace(dynamic rules,string name,string remote,int direction,int action,int protocol,
        int port,string? program,string? local=null,string? service=null)
    {
        var rule = CreateRule(name,remote,direction,action,protocol,port,program,local,service);
        rules.Remove(name);
        try { rules.Add(rule); }
        catch (Exception ex) { throw new InvalidOperationException($"Firewall recusou a regra {name} (INetFwRules.Add, 0x{ex.HResult:X8}).",ex); }
    }

    internal static dynamic CreateRule(string name,string remote,int direction,int action,int protocol,
        int port,string? program,string? local=null,string? service=null,string adapter="Tailscale")
    {
        dynamic rule = Com("HNetCfg.FWRule");
        rule.Name = name;
        rule.Protocol = protocol;
        if (port!=0) rule.LocalPorts = port.ToString();
        if (program!=null) rule.ApplicationName = program;
        if (service!=null) rule.serviceName = service;
        rule.Direction = direction;
        rule.Profiles = int.MaxValue;
        rule.Action = action;
        rule.RemoteAddresses = remote;
        if (local!=null)
        {
            rule.LocalAddresses = local;
            rule.Interfaces = new object[]{adapter};
        }
        rule.Enabled = true;
        return rule;
    }

    public static bool FirewallReady() => Enabled(Com("HNetCfg.FwPolicy2"));

    internal static string NormalizeRangesForTest(string ranges)
    {
        dynamic rule = Com("HNetCfg.FWRule");
        rule.RemoteAddresses = ranges;
        return rule.RemoteAddresses;
    }

    public static void Apply(AccessKind kind,string? local,string[] peers)
    {
        bool revoke = peers.Length==0;
        if (!revoke && (local==null || Peers(local).Length!=1 || peers.Contains(local))) throw new ArgumentException();
        string blocked = Excluded(peers);
        dynamic policy = Com("HNetCfg.FwPolicy2");
        if (!Enabled(policy)) throw new InvalidOperationException("Firewall inativo ou política local indisponível.");
        dynamic rules = policy.Rules;
        var prefix = Prefix(kind);
        using var settings = Registry.LocalMachine.OpenSubKey(Settings,true) ?? throw new InvalidOperationException();
        var key = kind==AccessKind.Mobile ? "Peers" : kind+"Peers";
        settings.DeleteValue(key,false);
        if (kind==AccessKind.Mobile) settings.DeleteValue("Local",false);
        int port = Port(kind);
        string app = Application(kind);
        // During replacement leave a restrictive barrier in place, including on errors.
        Replace(rules,prefix+"Guard","*",In,Block,Tcp,port,null);
        if (kind==AccessKind.RustDesk)
        {
            Replace(rules,prefix+"GuardOut","*",Out,Block,Any,0,app);
            Replace(rules,prefix+"Egress",blocked,Out,Block,Any,0,app);
            Replace(rules,prefix+"Program",blocked,In,Block,Any,0,app);
        }
        if (kind==AccessKind.Rdp) Replace(rules,prefix+"UDP","*",In,Block,Udp,port,null);
        Replace(rules,prefix+"Deny",blocked,In,Block,Tcp,port,null);
        rules.Remove(prefix+"Allow");
        if (!revoke)
        {
            string? service = kind switch { AccessKind.Mobile => "JarvisDesktop", AccessKind.Rdp => "TermService", _ => null };
            Replace(rules,prefix+"Allow",string.Join(",",peers),In,Allow,Tcp,port,app,local,service);
            if (!PolicyMatches(kind,local!,peers))
                throw new InvalidOperationException("A leitura das regras não confirmou o escopo solicitado. Bloqueio mantido.");
            settings.SetValue(key,peers,RegistryValueKind.MultiString);
            settings.SetValue(kind==AccessKind.Mobile ? "Local" : kind+"Local",local!);
        }
        settings.Flush();
        rules.Remove(prefix+"Guard");
        if (kind==AccessKind.RustDesk) rules.Remove(prefix+"GuardOut");
    }

    public static bool Restricted(AccessKind kind,string local,string peer)
    {
        try
        {
            using var settings = Registry.LocalMachine.OpenSubKey(Settings);
            var peers = settings?.GetValue(kind+"Peers") as string[] ?? [];
            if (!peers.Contains(peer) || settings?.GetValue(kind+"Local") as string != local) return false;
            if (kind==AccessKind.Rdp)
            {
                using var rdp = Registry.LocalMachine.OpenSubKey(@"SYSTEM\CurrentControlSet\Control\Terminal Server\WinStations\RDP-Tcp");
                if (rdp?.GetValue("UserAuthentication") is not 1 || rdp.GetValue("PortNumber") is not 3389) return false;
            }
            if (kind==AccessKind.RustDesk)
            {
                using var service = Registry.LocalMachine.OpenSubKey(@"SYSTEM\CurrentControlSet\Services\RustDesk");
                var path = (service?.GetValue("ImagePath") as string)?.TrimStart().TrimStart('"');
                if (path==null || !(path.Equals(RustPath,StringComparison.OrdinalIgnoreCase) ||
                    path.StartsWith(RustPath+"\" ",StringComparison.OrdinalIgnoreCase) ||
                    path.StartsWith(RustPath+" ",StringComparison.OrdinalIgnoreCase))) return false;
            }
            return PolicyMatches(kind,local,peers);
        }
        catch (Exception) { return false; }
    }

    internal static bool PolicyMatches(AccessKind kind,string local,string[] peers)
    {
            dynamic policy = Com("HNetCfg.FwPolicy2");
            if (!Enabled(policy)) return false;
            bool Active(string suffix,int action,int direction,int protocol,string addresses)
            {
                dynamic rule = policy.Rules.Item(Prefix(kind)+suffix);
                if (!rule.Enabled || rule.Action!=action || rule.Direction!=direction || rule.Protocol!=protocol ||
                    ((int)rule.Profiles & 7)!=7) return false;
                if (protocol!=Any && rule.LocalPorts!=Port(kind).ToString()) return false;
                if ((protocol==Any || action==Allow) && !string.Equals((string)rule.ApplicationName,Application(kind),
                    StringComparison.OrdinalIgnoreCase)) return false;
                if (action==Allow)
                {
                    string? service = kind switch { AccessKind.Mobile => "JarvisDesktop", AccessKind.Rdp => "TermService", _ => null };
                    if (!string.Equals((string?)rule.serviceName ?? "",service ?? "",StringComparison.OrdinalIgnoreCase) ||
                        !Matches((string)rule.LocalAddresses,local) || rule.Interfaces is not Array adapters ||
                        adapters.Length!=1 || adapters.GetValue(0)?.ToString()!="Tailscale") return false;
                }
                else if (rule.LocalAddresses!="*" || rule.InterfaceTypes!="All" ||
                    !string.IsNullOrEmpty((string?)rule.serviceName) || protocol!=Any && rule.RemotePorts!="*" ||
                    rule.Interfaces is Array interfaces && interfaces.Length!=0 ||
                    protocol!=Any && !string.IsNullOrEmpty((string?)rule.ApplicationName)) return false;
                return Matches((string)rule.RemoteAddresses,addresses);
            }
            var excluded = Excluded(peers);
            return Active("Allow",Allow,In,Tcp,string.Join(",",peers)) && Active("Deny",Block,In,Tcp,excluded) &&
                (kind==AccessKind.Mobile || (kind==AccessKind.RustDesk ? Active("Egress",Block,Out,Any,excluded) &&
                    Active("Program",Block,In,Any,excluded) : Active("UDP",Block,In,Udp,"*")));
    }

    internal static bool Matches(string actual,string expected)
    {
        static HashSet<string> Normalize(string value) => value.Replace("/255.255.255.255","").Replace("/32","")
            .Split(',',StringSplitOptions.TrimEntries).ToHashSet(StringComparer.OrdinalIgnoreCase);
        return Normalize(actual).SetEquals(Normalize(expected));
    }
}