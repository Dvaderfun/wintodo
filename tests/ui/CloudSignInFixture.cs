// Disposable WintodoTest-only HTTPS endpoints. No real identity provider, credentials, charge, or user data.
using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Net.Http;
using System.Net.Security;
using System.Net.Sockets;
using System.Security.Authentication;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Text;
using System.Threading;
using System.Threading.Tasks;

public sealed class CloudSignInFixture : IDisposable
{
    const string Client = "wintodo-ui-test", Scope = "wintodo-ui-test/CloudSync.Access";
    const string Account = "acc_0123456789abcdef0123456789abcdef", Access = "guest-fixture-only";
    string code;
    readonly X509Certificate2 certificate;
    readonly TcpListener broker = new TcpListener(IPAddress.Loopback, 41873), api = new TcpListener(IPAddress.Loopback, 41874);
    readonly CancellationTokenSource lifetime = new CancellationTokenSource();
    readonly object gate = new object();
    // When a gate supplies its M13 loopback DAV fixture, exercise a complete connected account.
    public int DavFixturePort { get; set; }
    // Drop only this app's DAV connections. The gate's independent peer can still edit the server.
    public volatile bool DavOffline;
    public int DroppedDavRequests;
    readonly HttpClient davPeer = new HttpClient(new HttpClientHandler { UseProxy = false, AllowAutoRedirect = false });
    string redirect, challenge, heldState, heldChallenge;
    public volatile bool HoldRedirect = true;
    public volatile bool DifferentStatusOwner;
    public int HeldAuthorizations, Authorizations, VerifiedExchanges, Registrations, StatusReads, TrialStarts, DeviceRequests, AccountDeletes, ApiRequests;
    public string LastFailure { get; private set; } = "none";

    public CloudSignInFixture(X509Certificate2 certificate) { this.certificate = certificate; }
    public void Start() { broker.Start(); api.Start(); _ = Accept(broker, true); _ = Accept(api, false); }
    async Task Accept(TcpListener listener, bool isBroker)
    {
        try {
            while (!lifetime.IsCancellationRequested) {
                var client = await listener.AcceptTcpClientAsync(lifetime.Token).ConfigureAwait(false);
                _ = Task.Run(() => Handle(client, isBroker));
            }
        } catch (Exception) when (lifetime.IsCancellationRequested) { }
    }
    void Handle(TcpClient peer, bool isBroker)
    {
        using (peer) using (var tls = new SslStream(peer.GetStream(), false)) {
            try {
                peer.ReceiveTimeout = peer.SendTimeout = 10000;
                tls.AuthenticateAsServer(certificate, false, SslProtocols.Tls12 | SslProtocols.Tls13, false);
                using var data = new MemoryStream();
                int tail = 0;
                while (data.Length < 16384 && tail != 0x0d0a0d0a) {
                    int b = tls.ReadByte(); if (b < 0) return;
                    data.WriteByte((byte)b); tail = unchecked((tail << 8) | b);
                }
                if (tail != 0x0d0a0d0a) return;
                string[] lines = Encoding.ASCII.GetString(data.ToArray()).Split(new[] { "\r\n" }, StringSplitOptions.None);
                string[] first = lines[0].Split(' ');
                if (first.Length != 3 || !first[1].StartsWith("/", StringComparison.Ordinal)) return;
                var url = new Uri("https://127.0.0.1:" + (isBroker ? "41873" : "41874") + first[1]);
                var headers = new Dictionary<string,string>(StringComparer.OrdinalIgnoreCase);
                foreach (string line in lines) { int i=line.IndexOf(':'); if (i>0) headers[line.Substring(0,i)]=line.Substring(i+1).Trim(); }
                int length=0;
                if (headers.TryGetValue("Content-Length", out string raw) && (!Int32.TryParse(raw, out length) || length < 0 || length > 16384)) return;
                byte[] body=new byte[length]; tls.ReadExactly(body,0,length);
                lock (gate) Serve(tls, isBroker, first[0], url, headers, Encoding.UTF8.GetString(body));
            } catch (Exception ex) when (ex is IOException || ex is SocketException || ex is AuthenticationException || ex is ArgumentException) {
                // Browsers can abandon speculative sockets. Never log requests, OAuth codes, state or tokens.
                if (ex is AuthenticationException) LastFailure = "TLS handshake";
            }
        }
    }
    static Dictionary<string,string> Form(string input)
    {
        var list=new Dictionary<string,string>(StringComparer.Ordinal);
        foreach (string segment in input.TrimStart('?').Split('&')) {
            int pos=segment.IndexOf('='); if(pos<1) continue;
            list.Add(Uri.UnescapeDataString(segment.Substring(0,pos).Replace('+',' ')), Uri.UnescapeDataString(segment.Substring(pos+1).Replace('+',' ')));
        }
        return list;
    }
    static string Field(Dictionary<string,string> values, string key) => values.TryGetValue(key,out string s) ? s : "";
    void Serve(SslStream stream, bool isBroker, string method, Uri url, Dictionary<string,string> headers, string body)
    {
        if (!isBroker) Interlocked.Increment(ref ApiRequests); // Includes DAV on this origin.
        if (isBroker && method=="GET" && url.AbsolutePath=="/authorize") {
            var q=Form(url.Query); string state=Field(q,"state"); string uri=Field(q,"redirect_uri");
            if (Field(q,"client_id")!=Client || Field(q,"response_type")!="code" || Array.IndexOf(Field(q,"scope").Split(' '),Scope)<0 ||
                Field(q,"code_challenge_method")!="S256" || Field(q,"code_challenge").Length!=43 || state.Length==0 ||
                !Uri.TryCreate(uri,UriKind.Absolute,out Uri target) || target.Scheme!="http" || target.Host!="localhost" ||
                target.AbsolutePath!="/" || target.Port<=0 || target.UserInfo.Length!=0 || target.Query.Length!=0 || target.Fragment.Length!=0) {
                LastFailure="authorization parameters"; Reply(stream,"400 Bad Request","{}"); return;
            }
            if (HoldRedirect) {
                heldState=state; heldChallenge=Field(q,"code_challenge"); Interlocked.Increment(ref HeldAuthorizations);
                Reply(stream,"200 OK","{\"fixture\":\"return to the app to cancel this sign-in\"}"); return;
            }
            if (state==heldState || Field(q,"code_challenge")==heldChallenge) { LastFailure="retried stale authorization"; Reply(stream,"400 Bad Request","{}"); return; }
            code=Guid.NewGuid().ToString("N"); redirect=uri; challenge=Field(q,"code_challenge"); Interlocked.Increment(ref Authorizations);
            Reply(stream,"302 Found","", "Location: " + target.AbsoluteUri + "?code="+code+"&state="+Uri.EscapeDataString(state)+"\r\n"); return;
        }
        if (isBroker && method=="POST" && url.AbsolutePath=="/token") {
            var p=Form(body); string verifier=Field(p,"code_verifier");
            string digest=Convert.ToBase64String(SHA256.HashData(Encoding.ASCII.GetBytes(verifier))).TrimEnd('=').Replace('+','-').Replace('/','_');
            if (redirect==null || code==null || Field(p,"grant_type")!="authorization_code" || Field(p,"client_id")!=Client ||
                Field(p,"redirect_uri")!=redirect || Field(p,"code")!=code || verifier.Length<43 || digest!=challenge) {
                LastFailure="token parameters or PKCE"; Reply(stream,"400 Bad Request","{\"error\":\"invalid_grant\"}"); return;
            }
            code=null; Interlocked.Increment(ref VerifiedExchanges);
            Reply(stream,"200 OK","{\"access_token\":\""+Access+"\",\"token_type\":\"Bearer\",\"expires_in\":300,\"display_name\":\"Jamie Example\"}"); return;
        }
        if (!isBroker && Field(headers,"Authorization")=="Bearer "+Access && VerifiedExchanges>0) {
            if (method=="POST" && url.AbsolutePath=="/v1/account") { Interlocked.Increment(ref Registrations); Reply(stream,"200 OK","{\"account_id\":\""+Account+"\"}"); return; }
            if (method=="GET" && url.AbsolutePath=="/v1/account/status") {
                Interlocked.Increment(ref StatusReads);
                string access = DavFixturePort==0 ? "\"state\":\"trial_available\"" :
                    "\"state\":\"trial_active\",\"access_until\":\"" + DateTime.UtcNow.AddDays(7).ToString("O") + "\"";
                // The display name can be identical after a browser account switch.
                string owner = DifferentStatusOwner ? "acc_1123456789abcdef0123456789abcdef" : Account;
                Reply(stream,"200 OK","{\"account_id\":\""+owner+"\","+access+"}"); return;
            }
            if (url.AbsolutePath=="/v1/account/trial") Interlocked.Increment(ref TrialStarts);
            if (url.AbsolutePath=="/v1/account/devices") {
                Interlocked.Increment(ref DeviceRequests);
                if (DavFixturePort!=0 && method=="POST") {
                    Reply(stream,"201 Created","{\"account_id\":\""+Account+"\",\"device_id\":\"dev_0123456789abcdef0123456789abcdef\",\"password\":\"synthetic-dav-secret\"}"); return;
                }
            }
            if (method=="DELETE" && url.AbsolutePath=="/v1/account") { Interlocked.Increment(ref AccountDeletes); Reply(stream,"204 No Content",""); return; }
        }
        if (!isBroker && DavFixturePort!=0 && url.AbsolutePath.StartsWith("/dav/",StringComparison.Ordinal) &&
            Field(headers,"Authorization")=="Basic "+Convert.ToBase64String(Encoding.UTF8.GetBytes(Account+":synthetic-dav-secret"))) {
            if (DavOffline) { Interlocked.Increment(ref DroppedDavRequests); return; }
            ServeDav(stream,method,url.AbsolutePath,headers,body); return;
        }
        if (!isBroker) LastFailure="unexpected account API request";
        Reply(stream,"404 Not Found","{}");
    }
    void ServeDav(Stream stream, string method, string path, Dictionary<string,string> headers, string body)
    {
        string home="/dav/"+Account+"/";
        string target = path=="/dav/" ? "/" : path==home && Field(headers,"Depth")=="0" ? "/principal/" :
            path.StartsWith(home,StringComparison.Ordinal) ? "/cal/"+path.Substring(home.Length) : null;
        if (target==null) { Reply(stream,"404 Not Found","{}"); return; }
        using var request = new HttpRequestMessage(new HttpMethod(method),new Uri("http://127.0.0.1:"+DavFixturePort+target));
        foreach (string name in new[]{"Depth","If-Match","If-None-Match"})
            if (headers.TryGetValue(name,out var value)) request.Headers.TryAddWithoutValidation(name,value);
        if (body.Length!=0) request.Content = new StringContent(body,Encoding.UTF8,method=="PUT"?"text/calendar":"application/xml");
        using var response = davPeer.Send(request);
        string content=response.Content.ReadAsStringAsync().GetAwaiter().GetResult();
        string media=response.Content.Headers.ContentType?.MediaType ?? "application/octet-stream";
        if (media=="application/xml") content=content.Replace("/principal/",home).Replace("/cal/",home);
        string tag=response.Headers.ETag?.ToString();
        Reply(stream,(int)response.StatusCode+" "+response.ReasonPhrase,content,tag==null?"":"ETag: "+tag+"\r\n",media);
    }
    static void Reply(Stream stream,string status,string body,string extra="",string media="application/json")
    {
        if (status.StartsWith("204 ", StringComparison.Ordinal))
        {
            byte[] emptyHead=Encoding.ASCII.GetBytes("HTTP/1.1 204 No Content\r\nCache-Control: no-store\r\nConnection: close\r\n"+extra+"\r\n");
            stream.Write(emptyHead); stream.Flush(); return;
        }
        byte[] bytes=Encoding.UTF8.GetBytes(body);
        byte[] head=Encoding.ASCII.GetBytes("HTTP/1.1 "+status+"\r\nContent-Type: "+media+"\r\nCache-Control: no-store\r\nConnection: close\r\n"+extra+"Content-Length: "+bytes.Length+"\r\n\r\n");
        stream.Write(head); stream.Write(bytes); stream.Flush();
    }
    public void Dispose() { lifetime.Cancel(); broker.Stop(); api.Stop(); davPeer.Dispose(); lifetime.Dispose(); }
}
