namespace Jarvis.Desktop.Core;

public static class DesktopCommand
{
    public static bool Valid(string payload)
    {
        var fields = payload.Split(':');
        if (fields.Length != 2 || !Guid.TryParseExact(fields[0],"N",out _) || fields[0].Length != 32) return false;
        return Control.Parse(fields[1]) != null || fields[1] is "state" or "hardware" or "cpu" or "ram" or "storage" or "temperature"
            or "uptime" or "apps" or "open-vscode" or "open-notepad" or "lock" or "restart" or "shutdown" or "remote";
    }
}