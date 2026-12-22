using System.Runtime.InteropServices;
using System.Text.RegularExpressions;
using Microsoft.Win32.SafeHandles;

namespace Jarvis.Desktop.Core;

public static class SharedFiles
{
    [DllImport("kernel32",SetLastError=true)]
    static extern bool GetFileInformationByHandle(SafeFileHandle handle,out Info info);
    [StructLayout(LayoutKind.Sequential)]
    struct Info {public uint Flags,A,B,C,D,E,F,Serial,High,Low,Links,IndexHigh,IndexLow;}

    public static string Resolve(string root,string relative,bool folder=false,bool create=false)
    {
        var parts=relative.Split('/');
        if(relative==""&&folder)parts=[];
        string path=Path.GetFullPath(root);
        void Safe(string value){
            if((File.GetAttributes(value)&(FileAttributes.ReparsePoint|FileAttributes.Hidden|FileAttributes.System))!=0)
                throw new UnauthorizedAccessException();
        }
        for(var d=new DirectoryInfo(path);d?.Parent!=null;d=d.Parent)Safe(d.FullName);
        for(int i=0;i<parts.Length;i++){
            string name=parts[i];
            if(!Regex.IsMatch(name,@"^[\p{L}\d_()\[\]-][\p{L}\d _().\[\]-]{0,119}$")||name.EndsWith('.')||name.EndsWith(' ')||
               Regex.IsMatch(name,@"(?i)^(con|nul|aux|prn|com\d|lpt\d)(\.|$)|cookie|login|senha|password|token|secret|credencial|credential|chave|private|key|config|session|appdata|wallet|backup|recovery"))
                throw new UnauthorizedAccessException();
            path=Path.Combine(path,name);
            if(!create||i<parts.Length-1)Safe(path);
        }
        if(!folder){
            if(Path.GetExtension(path).ToLowerInvariant() is not (".pdf" or ".png" or ".jpg" or ".jpeg" or ".webp" or ".mp4" or ".mov" or ".docx" or ".xlsx" or ".pptx" or ".mp3"))
                throw new UnauthorizedAccessException();
            if(!create){
                using var f=File.OpenHandle(path,FileMode.Open,FileAccess.Read,FileShare.Read);
                if(!GetFileInformationByHandle(f,out var info)||info.Links!=1)throw new UnauthorizedAccessException();
            }
        } else if(!create&&!Directory.Exists(path))throw new DirectoryNotFoundException();
        if(create&&(File.Exists(path)||Directory.Exists(path)))throw new IOException("Destino ocupado.");
        return path;
    }
}
