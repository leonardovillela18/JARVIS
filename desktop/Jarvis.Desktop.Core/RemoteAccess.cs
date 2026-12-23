using System.Net;
using System.Security.Cryptography;
using System.Text;

namespace Jarvis.Desktop.Core;

public sealed class ConsoleAccess
{
    readonly System.Collections.Concurrent.ConcurrentDictionary<int,bool> active = new();
    readonly System.Collections.Concurrent.ConcurrentDictionary<int,bool> locked = new();
    public bool Locked(int session) => locked.ContainsKey(session);
    public void Notify(int session,bool unlocked,bool screenLocked = false)
    {
        if (screenLocked) locked[session] = true;
        else locked.TryRemove(session,out _);
        if (unlocked && session > 0) active[session] = true;
        else active.TryRemove(session,out _);
    }
    public bool Unlocked(int session) => active.ContainsKey(session);
}

public record Device(string Key, string Address, DateTimeOffset Expires, string? Owner = null)
{
    public string Id => Convert.ToHexString(SHA256.HashData(Convert.FromBase64String(Key)))[..16];
}
public record MobileRequest(string Operation, string Key, string Code, string Signature);
public record MobileResponse(bool Ok, string? Computer = null, Device[]? Devices = null, long Uptime = 0, string? Result = null, bool Done = false, RemoteReport? Remote = null, int ControlVersion = 1) {
    public string DesktopVersion => typeof(MobileResponse).Assembly.GetName().Version!.ToString(3);
}

public sealed class Challenge
{
    public string Value { get; } = Convert.ToBase64String(RandomNumberGenerator.GetBytes(32));
    int consumed;
    public bool Verify(MobileRequest request)
    {
        if (Interlocked.Exchange(ref consumed,1) != 0 ||
            request is not { Operation: "pair" or "status" or "revoke" or "tool", Key: { Length: <= 160 },
                Code: { Length: <= 140040 }, Signature: { Length: <= 128 } } || (request.Operation!="tool" && request.Code.Length>96)) return false;
        try
        {
            using var signer = ECDsa.Create();
            var key = Convert.FromBase64String(request.Key);
            signer.ImportSubjectPublicKeyInfo(key,out int used);
            if (used != key.Length || signer.ExportParameters(false).Curve.Oid.Value != ECCurve.NamedCurves.nistP256.Oid.Value ||
                Convert.ToBase64String(signer.ExportSubjectPublicKeyInfo()) != request.Key) return false;
            var data = Encoding.UTF8.GetBytes($"JARVIS/1\n{Value}\n{request.Operation}\n{request.Key}\n{request.Code}");
            return signer.VerifyData(data,Convert.FromBase64String(request.Signature),HashAlgorithmName.SHA256,
                DSASignatureFormat.Rfc3279DerSequence);
        }
        catch (Exception e) when (e is FormatException or CryptographicException or ArgumentException) { return false; }
    }
}

public sealed class RemoteAccess(Device[] initial, Action<Device[]> save, TimeProvider clock, Action<string>? audit = null, Func<Device,string,MobileResponse>? dispatch = null)
{
    readonly object sync = new();
    Device[] devices = initial;
    string? invitation, owner;
    DateTimeOffset deadline;
    int attempts;
    public static bool TailAddress(IPAddress address) =>
        address.GetAddressBytes() is [100, >=64 and <=127, _, _];

    public Device[] List()
    {
        return Volatile.Read(ref devices).Where(x => x.Expires > clock.GetUtcNow()).ToArray();
    }

    public bool Enabled
    {
        get { lock(sync) return List().Length > 0 || invitation != null && attempts > 0 && clock.GetUtcNow() < deadline; }
    }

    public string Invite(bool physicalConsole,string? account = null)
    {
        lock(sync)
        {
            if (!physicalConsole) throw new UnauthorizedAccessException();
            deadline = clock.GetUtcNow().AddMinutes(2);
            owner = account;
            attempts = 5;
            invitation = Convert.ToHexString(RandomNumberGenerator.GetBytes(12));
            return invitation;
        }
    }

    void Commit(Device[] next)
    {
        save(next);
        Volatile.Write(ref devices,next);
    }

    public bool Revoke(string id,string ownerName)
    {
        lock(sync){
            var active=List();
            var match=active.SingleOrDefault(d=>d.Id==id&&d.Owner==ownerName);
            if(match==null)return false;
            Commit(active.Where(d=>d!=match).ToArray());
            audit?.Invoke($"Acesso revogado pelo proprietário para {id}.");
            return true;
        }
    }

    public void RevokeAll()
    {
        lock(sync)
        {
            invitation = null;
            Commit([]);
        }
    }

    public MobileResponse Handle(Challenge challenge, MobileRequest request, string address)
    {
        if (!challenge.Verify(request)) return new(false);
        lock(sync)
        {
            var active = List();
            var existing = active.FirstOrDefault(d => d.Key == request.Key && d.Address == address);
            if (request.Operation == "pair")
            {
                if (invitation == null || clock.GetUtcNow() >= deadline || attempts-- <= 0 ||
                    !CryptographicOperations.FixedTimeEquals(Encoding.UTF8.GetBytes(invitation),Encoding.UTF8.GetBytes(request.Code)))
                    return new(false);
                invitation = null;
                // Re-pairing the same Tailscale node replaces its previous credential.
                Commit(active.Where(d => d.Address != address && d.Key != request.Key)
                    .Append(new Device(request.Key,address,clock.GetUtcNow().AddDays(90),owner)).ToArray());
                audit?.Invoke($"Celular autorizado em {address}.");
            }
            else
            {
                if (existing == null) return new(false);
                if (request.Operation == "tool")
                {
                    if (dispatch == null || !DesktopCommand.Valid(request.Code)) return new(false);
                    var action = request.Code.Split(':')[1].Split('|')[0];
                    var log=action is not ("chunk" or "frame");
                    if(log)audit?.Invoke($"{existing.Id} solicitou {action}.");
                    try
                    {
                        var result = dispatch(existing,request.Code);
                        if(log)audit?.Invoke($"{existing.Id} {action}: {(result.Done ? "aceito" : "não confirmado")}.");
                        return result;
                    }
                    catch (Exception e)
                    {
                        audit?.Invoke($"{existing.Id} {action}: falha {e.GetType().Name}.");
                        return new(true,Result:"Falha no Desktop. Efeito desconhecido.");
                    }
                }
                if (request.Code.Length != 0) return new(false);
                if (request.Operation == "revoke")
                {
                    Commit(active.Where(d => d != existing).ToArray());
                    audit?.Invoke($"Acesso revogado pelo celular {address}.");
                    return new(true);
                }
            }
            return new(true,Environment.MachineName,List().Select(d=>d with { Owner = null }).ToArray(),Environment.TickCount64 / 1000);
        }
    }
}
