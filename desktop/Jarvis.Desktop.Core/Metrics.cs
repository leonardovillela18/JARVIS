using System.Runtime.InteropServices;
using System.ComponentModel;

namespace Jarvis.Desktop.Core;

public record Times(long Idle, long Kernel, long User)
{
    public double? UsageSince(Times before)
    {
        long total = Kernel - before.Kernel + User - before.User;
        long idle = Idle - before.Idle;
        return total <= 0 || idle < 0 || idle > total ? null : 100d * (total - idle) / total;
    }

    [DllImport("kernel32", SetLastError = true)]
    static extern bool GetSystemTimes(out long idle, out long kernel, out long user);

    public static Times Read() => GetSystemTimes(out var i, out var k, out var u)
        ? new(i,k,u) : throw new Win32Exception();
}

public static class Metrics
{
    [DllImport("kernel32", SetLastError = true)]
    static extern bool GlobalMemoryStatusEx([In, Out] long[] data);

    public static (long Used, long Total) Memory()
    {
        // MEMORYSTATUSEX begins with two DWORDs, followed by seven ULONGLONGs.
        long[] data = new long[8];
        data[0] = 64;
        if (!GlobalMemoryStatusEx(data)) throw new Win32Exception();
        return (data[1] - data[2], data[1]);
    }

    public static Dictionary<string,long> Disks() => DriveInfo.GetDrives()
        .Where(d => d.DriveType == DriveType.Fixed && d.IsReady)
        .ToDictionary(d => d.Name, d => d.AvailableFreeSpace);
}
