using System.Net;

namespace Jarvis.Desktop.Core;

public record RemoteEndpoint(string Service, bool Listening, bool Transport, bool Restricted = false);
public record RemoteReport(RemoteEndpoint RustDesk, RemoteEndpoint Rdp, bool Home)
{
    // Transport is evidence of a TCP connection only, never authentication.
    public static RemoteEndpoint Observe(string service, int port, IPAddress local, IPAddress peer,
        IPEndPoint[] listeners, IEnumerable<(IPEndPoint Local,IPEndPoint Peer)> established)
    {
        bool listening = listeners.Any(ep => ep.Port == port &&
            (ep.Address.Equals(local) || ep.Address.Equals(IPAddress.Any) || ep.Address.Equals(IPAddress.IPv6Any)));
        bool transport = established.Any(pair => pair.Local.Port == port &&
            pair.Local.Address.Equals(local) && pair.Peer.Address.Equals(peer));
        return new(service,listening,transport);
    }
}