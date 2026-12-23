using System.Text;

namespace Jarvis.Desktop.Core;

public record Control(string Verb,string Arg,string Permission)
{
    public static readonly Dictionary<string,string> Groups = new() {
        ["Desempenho"]="overview gpu network disks topcpu topram topdisk hung",
        ["Aplicativos"]="catalog running launch minimize maximize restore focus close usage",
        ["Forçar fechamento"]="force",
        ["Áudio"]="audio media endgame outputs louder quieter gamervolume volume mute unmute mic micoff micon pause play next previous",
        ["Arquivos"]="folders list search today biggest info",
        ["Editar arquivos"]="mkdir rename copy move trash organize preview view",
        ["Transferências"]="download upload chunk finish cancel probe",
        ["Captura"]="capture frame verified discard",
        ["Energia"]="sleep hibernate schedule abort",
        ["Projetos"]="projects editor folder branch changes commit repo build test",
        ["Jogos"]="game",
        ["Texto"]="sendtext gettext"
    };

    public static Control? Parse(string input)
    {
        int i=input.IndexOf('|');
        if(i is <2 or >12 || input.Length>140000) return null;
        var verb=input[..i];
        var group=Groups.FirstOrDefault(x=>x.Value.Split(' ').Contains(verb)).Key;
        if(group==null) return null;
        try {
            if(!input[(i+1)..].All(ch=>char.IsAsciiLetterOrDigit(ch)||ch is '-' or '_' or '='))return null;
            var data=input[(i+1)..].Replace('-','+').Replace('_','/');
            var arg=new UTF8Encoding(false,true).GetString(Convert.FromBase64String(data));
            if(arg.Length>(verb=="chunk"?90000:2048) || arg.Any(char.IsControl)) return null;
            bool valid=verb switch {
                "probe"=>arg.Length==512&&arg.All(char.IsAsciiHexDigit),
                "volume" or "gamervolume"=>int.TryParse(arg,out var v)&&v is >=0 and <=100,
                "schedule"=>int.TryParse(arg,out var n)&&n is >=1 and <=1440,
                "capture"=>int.TryParse(arg,out var m)&&m is >=1 and <=16,
                "overview" or "gpu" or "network" or "disks" or "topcpu" or "topram" or "topdisk" or "hung"
                or "audio" or "media" or "outputs" or "louder" or "quieter" or "mute" or "unmute" or "mic" or "micoff" or "micon"
                or "pause" or "play" or "next" or "previous" or "folders" or "sleep" or "hibernate" or "abort"
                or "projects" or "endgame" or "gettext"=>arg=="",
                "catalog" or "running"=>arg.Length<=64,
                "launch" or "minimize" or "maximize" or "restore" or "focus" or "close" or "force" or "usage"
                or "editor" or "folder" or "branch" or "changes" or "commit" or "repo" or "build" or "test" or "game" =>
                    !string.IsNullOrWhiteSpace(arg)&&arg.Length<=48&&arg.All(ch=>char.IsLetterOrDigit(ch)||ch is ' ' or '_' or '-'),
                _=>!string.IsNullOrWhiteSpace(arg)
            };
            return valid ? new(verb,arg,group):null;
        } catch(ArgumentException){return null;} catch(FormatException){return null;}
    }
}
