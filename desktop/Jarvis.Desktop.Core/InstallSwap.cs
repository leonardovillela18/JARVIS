namespace Jarvis.Desktop.Core;

public static class InstallSwap
{
    public static void Apply(string root,string staged,string backup,Action stop,Action start,Action complete)
    {
        if (Directory.Exists(backup) || !Directory.Exists(staged)) throw new IOException("Conflito na preparação.");
        bool moved = false;
        try
        {
            stop();
            Directory.Move(root,backup);
            moved = true;
            Directory.Move(staged,root);
            start();
            complete();
        }
        catch
        {
            if (moved) Restore(root,backup,stop,start,complete);
            else { start(); complete(); }
            throw;
        }
    }

    public static void Restore(string root,string backup,Action stop,Action start,Action complete)
    {
        if (!Directory.Exists(backup)) throw new IOException("Cópia anterior indisponível.");
        stop();
        if (Directory.Exists(root)) Directory.Move(root,root+".failed-"+Guid.NewGuid().ToString("N"));
        Directory.Move(backup,root);
        start();
        complete();
    }
}