using System.Net;
using System.Net.Http.Headers;
using System.Text.Json;
using System.Text.Json.Serialization;
using System.Text.Json.Serialization.Metadata;

namespace Wintodo.Sync.Cloud;

/// <summary>The account plane of Wintodo Cloud. DAV credentials and OAuth tokens are never interchangeable.</summary>
public sealed partial class CloudAccountClient : IDisposable
{
    private readonly HttpClient _http;

    public CloudAccountClient(Uri origin) : this(origin, new HttpClientHandler { AllowAutoRedirect = false }) { }

    internal CloudAccountClient(Uri origin, HttpMessageHandler handler)
    {
        ValidateOrigin(origin);
        _http = new HttpClient(handler) { BaseAddress = origin, MaxResponseContentBufferSize = 16 * 1024,
            Timeout = TimeSpan.FromSeconds(30) };
    }

    internal static void ValidateOrigin(Uri origin)
    {
        if (!origin.IsAbsoluteUri || origin.Scheme != Uri.UriSchemeHttps || origin.UserInfo.Length != 0
            || origin.Query.Length != 0 || origin.Fragment.Length != 0 || origin.AbsolutePath != "/")
            throw new ArgumentException("A trusted HTTPS origin is required.", nameof(origin));
    }

    public async Task<string> RegisterAsync(string token, CancellationToken ct)
    {
        CloudResponse reply = await RequestAsync(HttpMethod.Post, "v1/account", token, HttpStatusCode.OK, ct);
        return RequireAccountId(reply.AccountId);
    }

    public Task<CloudAccess> GetStatusAsync(string account, string token, CancellationToken ct) =>
        AccessAsync(HttpMethod.Get, "v1/account/status", account, token, ct);

    public Task<CloudAccess> ActivateTrialAsync(string account, string token, CancellationToken ct) =>
        AccessAsync(HttpMethod.Post, "v1/account/trial", account, token, ct);

    private async Task<CloudAccess> AccessAsync(HttpMethod method, string path, string account, string token, CancellationToken ct)
    {
        CloudResponse reply = await RequestAsync(method, path, token, HttpStatusCode.OK, ct);
        return ParseAccess(reply, account);
    }

    private static CloudAccess ParseAccess(CloudResponse reply, string account)
    {
        CheckAccount(reply, account);
        CloudAccessState state = reply.State switch
        {
            "trial_available" => CloudAccessState.TrialAvailable, "trial_active" => CloudAccessState.TrialActive,
            "paid_active" => CloudAccessState.PaidActive, "expired" => CloudAccessState.Expired,
            _ => throw new InvalidDataException("Unrecognized Cloud access state."),
        };
        bool active = state is CloudAccessState.PaidActive or CloudAccessState.TrialActive;
        if (active != reply.AccessUntil.HasValue) throw new InvalidDataException("Invalid Cloud access expiry.");
        return new CloudAccess(state, reply.AccessUntil);
    }

    public async Task<CloudDevice> IssueDeviceAsync(string account, string token, CancellationToken ct)
    {
        CloudResponse reply = await RequestAsync(HttpMethod.Post, "v1/account/devices", token, HttpStatusCode.Created, ct);
        CheckAccount(reply, account);
        if (string.IsNullOrWhiteSpace(reply.Password)) throw new InvalidDataException("Missing device password.");
        return new CloudDevice(RequireDeviceId(reply.DeviceId), reply.Password);
    }

    public async Task RevokeDeviceAsync(string id, string token, CancellationToken ct)
    {
        using HttpResponseMessage response = await SendAsync(HttpMethod.Delete, "v1/account/devices/" + RequireId(id, "dev_"),
            token, HttpStatusCode.NoContent, ct);
    }

    public async Task DeleteAccountAsync(string account, string token, CancellationToken ct = default)
    {
        // The browser can return a different Microsoft account. DELETE targets only the
        // token owner, so bind this same session to the confirmed Cloud ID before erasure.
        await GetStatusAsync(RequireAccountId(account), token, ct);
        ct.ThrowIfCancellationRequested();
        using HttpResponseMessage response = await SendAsync(HttpMethod.Delete, "v1/account",
            token, HttpStatusCode.NoContent, ct);
    }

    public async Task<IReadOnlyList<CloudDeviceEntry>> GetDevicesAsync(string token, CancellationToken ct)
    {
        CloudResponse reply = await RequestAsync(HttpMethod.Get, "v1/account/devices", token, HttpStatusCode.OK, ct);
        if (reply.Devices is null || reply.Devices.Count > 8)
            throw new InvalidDataException("Invalid Cloud device list.");
        var ids = new HashSet<string>(StringComparer.Ordinal);
        foreach (CloudDeviceEntry entry in reply.Devices)
        {
            if (entry is null || entry.CreatedAt == default || !ids.Add(RequireId(entry.Id, "dev_")))
                throw new InvalidDataException("Invalid Cloud device entry.");
        }
        return reply.Devices;
    }

    private async Task<CloudResponse> RequestAsync(HttpMethod method, string path, string token, HttpStatusCode status, CancellationToken ct,
        HttpContent? content = null)
    {
        using HttpResponseMessage response = await SendAsync(method, path, token, status, ct, content);
        JsonTypeInfo<CloudResponse> json = CloudJsonContext.Default.CloudResponse;
        return JsonSerializer.Deserialize(await response.Content.ReadAsByteArrayAsync(ct), json)
            ?? throw new InvalidDataException("Invalid Cloud response.");
    }

    private async Task<HttpResponseMessage> SendAsync(HttpMethod method, string path, string token, HttpStatusCode status,
        CancellationToken ct, HttpContent? content = null)
    {
        using var request = new HttpRequestMessage(method, path) { Content = content };
        request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", token);
        HttpResponseMessage response = await _http.SendAsync(request, ct);
        if (response.StatusCode == status) return response;
        var code = response.StatusCode;
        response.Dispose();
        throw new HttpRequestException("Cloud account request did not complete.", null, code);
    }

    internal static bool IsId(string? id, string prefix) =>
        id is not null && id.Length == prefix.Length + 32 && id.StartsWith(prefix, StringComparison.Ordinal)
        && id.AsSpan(prefix.Length).IndexOfAnyExcept("0123456789abcdef") < 0;

    private static string RequireId(string? id, string prefix) =>
        IsId(id, prefix) ? id! : throw new InvalidDataException("Invalid Cloud identifier.");

    internal static string RequireAccountId(string? id) => RequireId(id, "acc_");
    internal static string RequireDeviceId(string? id) => RequireId(id, "dev_");

    private static void CheckAccount(CloudResponse reply, string expected)
    {
        if (RequireAccountId(reply.AccountId) != expected) throw new InvalidDataException("Cloud account changed.");
    }

    public void Dispose() => _http.Dispose();
}

public enum CloudAccessState { TrialAvailable, TrialActive, PaidActive, Expired }
public sealed record CloudAccess(CloudAccessState State, DateTimeOffset? AccessUntil);
public sealed class CloudDeviceEntry
{
    [JsonPropertyName("id")] public string Id { get; set; } = string.Empty;
    [JsonPropertyName("created_at")] public DateTimeOffset CreatedAt { get; set; }
}
// Never generate a record ToString containing a device password.
public sealed class CloudDevice(string id, string password)
{
    public string Id { get; } = id;
    public string Password { get; } = password;
}

internal sealed class CloudResponse
{
    [JsonPropertyName("service_ticket")] public string? ServiceTicket { get; set; }
    [JsonPropertyName("monthly_product_id")] public string? MonthlyProductId { get; set; }
    [JsonPropertyName("annual_product_id")] public string? AnnualProductId { get; set; }
    [JsonPropertyName("account_id")] public string? AccountId { get; set; }
    [JsonPropertyName("device_id")] public string? DeviceId { get; set; }
    [JsonPropertyName("password")] public string? Password { get; set; }
    [JsonPropertyName("state")] public string? State { get; set; }
    [JsonPropertyName("access_until")] public DateTimeOffset? AccessUntil { get; set; }
    [JsonPropertyName("devices")] public List<CloudDeviceEntry>? Devices { get; set; }
}

[JsonSerializable(typeof(CloudResponse))]
[JsonSerializable(typeof(MicrosoftStoreProof))]
internal sealed partial class CloudJsonContext : JsonSerializerContext;
