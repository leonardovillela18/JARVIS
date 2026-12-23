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

    [DllImport("kernel32.dll", CharSet=CharSet.Unicode, SetLastError=true)]
    static extern SafeFileHandle CreateFileW(string name,uint access,uint share,IntPtr security,
        uint mode,uint flags,IntPtr template);
    [DllImport("kernel32.dll",SetLastError=true)]
    static extern bool SetFileInformationByHandle(SafeFileHandle handle,int kind,byte[] data,uint size);

    // Open each component from the drive down. No delete sharing or reparse traversal.
    public sealed class Lease : IDisposable {
        readonly Dictionary<string,SafeFileHandle> held=new(StringComparer.Ordinal);
        public string ResolvePinned(string root,string relative,bool folder=false,bool create=false) {
            string path=Resolve(root,relative,folder,create);
            var dir=new DirectoryInfo(folder&&!create?path:Path.GetDirectoryName(path)!);
            var chain=new Stack<string>();
            if(!Regex.IsMatch(dir.Root.FullName,@"^[a-zA-Z]:\\$"))throw new UnauthorizedAccessException();
            for(;dir.Parent!=null;dir=dir.Parent)chain.Push(dir.FullName);
            foreach(string component in chain) {
                if(held.ContainsKey(component))continue;
                var h=CreateFileW(component,0x81,3,0,3,0x02200000,0);
                if(h.IsInvalid||!SamePath(h,component)||!GetFileInformationByHandle(h,out var info)||(info.Flags&0x416)!=0x10){
                    h.Dispose();
                    throw new UnauthorizedAccessException("Pasta ocupada ou não autorizada.");
                }
                held.Add(component,h);
            }
            return Resolve(root,relative,folder,create);
        }
        public void Dispose(){
            foreach(var handle in held.Values)handle.Dispose();
            held.Clear();
        }
    }

    public static string Probe(byte[] bytes) {
        if(bytes.Length!=256)throw new ArgumentException();
        using var file=new FileStream(Path.Combine(Path.GetTempPath(),Path.GetRandomFileName()),
            FileMode.CreateNew,FileAccess.ReadWrite,FileShare.None,4096,FileOptions.DeleteOnClose);
        file.Write(bytes);
        file.Flush(true);
        file.Position=0;
        return Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(file));
    }

    [DllImport("kernel32.dll",CharSet=CharSet.Unicode,SetLastError=true)]
    static extern uint GetFinalPathNameByHandleW(SafeFileHandle handle,System.Text.StringBuilder name,uint size,uint flags);
    static bool SamePath(SafeFileHandle handle,string path){
        var name=new System.Text.StringBuilder(32768);
        uint count=GetFinalPathNameByHandleW(handle,name,(uint)name.Capacity,0);
        return count>0&&count<name.Capacity&&String.Equals(name.ToString(),@"\\?\"+Path.GetFullPath(path),StringComparison.OrdinalIgnoreCase);
    }
    static SafeFileHandle Verified(string path,uint access) {
        var h=CreateFileW(path,access,1,0,3,0x00200000,0);
        if(h.IsInvalid||!SamePath(h,path)||!GetFileInformationByHandle(h,out var info)||(info.Flags&0x416)!=0||info.Links!=1){
            h.Dispose();
            throw new UnauthorizedAccessException("Arquivo ocupado ou não autorizado.");
        }
        return h;
    }

    public static FileStream ReadPinned(string path)=>new(Verified(path,0x80000000),FileAccess.Read);

    // FILE_RENAME_INFO, x64. Never replace a destination created concurrently.
    static void Publish(SafeFileHandle file,string target) {
        if(IntPtr.Size!=8)throw new PlatformNotSupportedException();
        byte[] name=System.Text.Encoding.Unicode.GetBytes(target);
        byte[] data=new byte[24+name.Length];
        BitConverter.GetBytes(name.Length).CopyTo(data,16);
        name.CopyTo(data,20);
        if(!SetFileInformationByHandle(file,3,data,(uint)data.Length))
            throw new IOException($"Windows {Marshal.GetLastWin32Error()}. Não foi possível publicar o arquivo sem substituir o destino.");
    }

    public static void MovePinned(string source,string target){
        using var file=Verified(source,0x10080);
        Publish(file,target);
    }

    public static void WritePinned(Stream source,string target){
        string temp=Path.Combine(Path.GetDirectoryName(target)!,"."+Guid.NewGuid().ToString("N")+".part");
        using var handle=CreateFileW(temp,0x40010000,0,0,1,0x00200000,0);
        if(handle.IsInvalid)throw new IOException("Não foi possível criar o arquivo temporário.");
        using var output=new FileStream(handle,FileAccess.Write);
        try{
            if(!SamePath(handle,temp))throw new UnauthorizedAccessException();
            source.CopyTo(output);
            output.Flush(true);
            Publish(handle,target);
        }catch{
            SetFileInformationByHandle(handle,4,BitConverter.GetBytes(1),4);
            throw;
        }
    }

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
                using var f=Verified(path,0x80000000);
            }
        } else if(!create&&!Directory.Exists(path))throw new DirectoryNotFoundException();
        if(create&&(File.Exists(path)||Directory.Exists(path)))throw new IOException("Destino ocupado.");
        return path;
    }
}
