using System.Diagnostics;
using System.Runtime.InteropServices;

[DllImport("wtsapi32", EntryPoint="WTSQuerySessionInformationW")]
static extern bool Query(IntPtr server, int session, int kind, out IntPtr buffer, out int length);
[DllImport("wtsapi32")]
static extern void WTSFreeMemory(IntPtr buffer);

int id = Process.GetCurrentProcess().SessionId;
if (id == 0 || !Environment.UserInteractive || !Query(0,id,25,out var data,out var size)) return 1;
try
{
    // WTSINFOEXW x64: level, alignment padding, session ID, connection state, flags.
    if (size < 20 || Marshal.ReadInt32(data) != 1 || Marshal.ReadInt32(data,8) != id) return 1;
    Console.WriteLine(Marshal.ReadInt32(data,12) switch {
        4 => "disconnected",
        0 => Marshal.ReadInt32(data,16) switch { 0 => "locked", 1 => "active", _ => "unknown" },
        _ => "unknown"
    });
    return 0;
}
finally { WTSFreeMemory(data); }
