using System.IO.Pipes;
using System.Runtime.InteropServices;
using Microsoft.Win32.SafeHandles;

namespace Jarvis.Desktop.Protocol;

public record Status(string Computer, string Windows, double? Cpu, long Used, long Total,
    Dictionary<string,long> Free, TimeSpan Uptime, string? Revoked,
    string Network = "", string[]? Devices = null, string? Invitation = null, string? PairingError = null)
{
    public const string Service = "JarvisDesktop";
    public const string Pipe = "JarvisDesktop.Status.v1";

    [DllImport("kernel32")]
    static extern bool GetNamedPipeServerProcessId(SafePipeHandle pipe, out uint pid);
    [DllImport("advapi32", CharSet = CharSet.Unicode)]
    static extern IntPtr OpenSCManager(string? host, string? database, uint access);
    [DllImport("advapi32", CharSet = CharSet.Unicode)]
    static extern IntPtr OpenService(IntPtr manager, string name, uint access);
    [DllImport("advapi32")]
    static extern bool QueryServiceStatusEx(IntPtr service, int level, [Out] uint[] info, int size, out int needed);
    [DllImport("advapi32")]
    static extern bool CloseServiceHandle(IntPtr handle);

    public static (uint State, uint Pid) Lookup()
    {
        var manager = OpenSCManager(null,null,1);
        if (manager == 0) return default;
        var service = OpenService(manager, Service, 4);
        try
        {
            uint[] info = new uint[9];
            return service != 0 && QueryServiceStatusEx(service,0,info,36,out _)
                ? (info[1],info[7]) : default;
        }
        finally
        {
            if (service != 0) CloseServiceHandle(service);
            CloseServiceHandle(manager);
        }
    }

    public static bool Trusted(uint state, uint expected, uint actual) =>
        state == 4 && expected != 0 && expected == actual;

    public static bool Valid(byte request) => request is 1 or 2 or 3 or 4 or 5;
    public static async Task<Status> ReadAsync(CancellationToken token, bool revoke = false, bool invite = false) =>
        System.Text.Json.JsonSerializer.Deserialize<Status>(await Exchange(token,revoke ? (byte)2 : invite ? (byte)3 : (byte)1))
            ?? throw new InvalidDataException();

    public static Task<string> Poll(CancellationToken token, Func<string,byte> execute, Func<string,string> detail) => Exchange(token,4,execute,detail);

    public static async Task<bool> RevokeDevice(string id,CancellationToken token) =>
        id.Length==16 && id.All(Uri.IsHexDigit) && await Exchange(token,5,device:id)=="OK";

    static async Task<string> Exchange(CancellationToken token, byte operation, Func<string,byte>? execute = null, Func<string,string>? detail = null,string? device=null)
    {
        using var pipe = new NamedPipeClientStream(".", Pipe, PipeAccessRights.Read | PipeAccessRights.WriteData,
            PipeOptions.Asynchronous, System.Security.Principal.TokenImpersonationLevel.Identification, HandleInheritability.None);
        await pipe.ConnectAsync(1200, token);
        var (state,pid) = Lookup();
        if (!GetNamedPipeServerProcessId(pipe.SafePipeHandle,out var actual) || !Trusted(state,pid,actual))
            throw new UnauthorizedAccessException();
        await pipe.WriteAsync(new byte[]{ operation }, token);
        if(device!=null)await pipe.WriteAsync(System.Text.Encoding.ASCII.GetBytes(device),token);
        using var reader = new StreamReader(pipe);
        var line = await reader.ReadLineAsync(token) ?? throw new EndOfStreamException();
        if(device!=null)await pipe.WriteAsync(new byte[]{1},token);
        if (execute != null && line != "-")
        {
            if(line.StartsWith('!') && detail!=null) {
                var data=System.Text.Encoding.UTF8.GetBytes(detail(line));
                await pipe.WriteAsync(new byte[]{254},token);
                await pipe.WriteAsync(BitConverter.GetBytes(data.Length),token);
                await pipe.WriteAsync(data,token);
            } else await pipe.WriteAsync(new byte[]{execute(line)},token);
        }
        return line;
    }
}
