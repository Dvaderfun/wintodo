using System.Net;
using System.Text;
using System.Text.Json;
using Wintodo.Sync.Cloud;

namespace Wintodo.Sync.Tests;

public sealed class CloudAccountClientTests
{
    private const string Account = "acc_0123456789abcdef0123456789abcdef";
    private const string Device = "dev_0123456789abcdef0123456789abcdef";
    private const string Token = "synthetic-delegated-access";

    [Fact]
    public async Task StatusDoesNotStartTrialAndDevicePasswordIsNeverUsedForAccountRequests()
    {
        var ct = TestContext.Current.CancellationToken;
        using var handler = new Handler();
        using var api = new CloudAccountClient(new Uri("https://cloud.example/"), handler);
        handler.Next(HttpMethod.Post, "/v1/account", HttpStatusCode.OK, $$"""{"account_id":"{{Account}}"}""");
        string account = await api.RegisterAsync(Token, ct);
        handler.Next(HttpMethod.Get, "/v1/account/status", HttpStatusCode.OK,
            $$"""{"account_id":"{{Account}}","state":"trial_available"}""");
        Assert.Equal(CloudAccessState.TrialAvailable, (await api.GetStatusAsync(account, Token, ct)).State);
        handler.Next(HttpMethod.Post, "/v1/account/trial", HttpStatusCode.OK,
            $$"""{"account_id":"{{Account}}","state":"trial_active","access_until":"2026-12-08T13:00:00Z"}""");
        CloudAccess trial = await api.ActivateTrialAsync(account, Token, ct);
        Assert.Equal(CloudAccessState.TrialActive, trial.State);
        Assert.Equal(new DateTimeOffset(2026, 12, 8, 13, 0, 0, TimeSpan.Zero), trial.AccessUntil);
        handler.Next(HttpMethod.Post, "/v1/account/devices", HttpStatusCode.Created,
            $$"""{"account_id":"{{Account}}","device_id":"{{Device}}","password":"synthetic-device-password"}""");
        CloudDevice device = await api.IssueDeviceAsync(account, Token, ct);
        Assert.Equal("synthetic-device-password", device.Password);
        Assert.DoesNotContain(device.Password, device.ToString());
        handler.Next(HttpMethod.Delete, "/v1/account/devices/" + Device, HttpStatusCode.NoContent, "");
        await api.RevokeDeviceAsync(device.Id, Token, ct);
        Assert.Equal(5, handler.Calls);
    }

    [Theory]
    [InlineData("{\"account_id\":\"acc_11111111111111111111111111111111\",\"state\":\"expired\"}")]
    [InlineData("{\"account_id\":\"acc_0123456789abcdef0123456789abcdef\",\"state\":\"trial_active\"}")]
    [InlineData("{\"account_id\":\"acc_0123456789abcdef0123456789abcdef\",\"state\":\"expired\",\"access_until\":\"2026-12-08T00:00:00Z\"}")]
    public async Task AnotherIdentityOrInconsistentExpiryCannotGrantAccess(string body)
    {
        using var handler = new Handler();
        using var api = new CloudAccountClient(new Uri("https://cloud.example/"), handler);
        handler.Next(HttpMethod.Get, "/v1/account/status", HttpStatusCode.OK, body);
        await Assert.ThrowsAsync<InvalidDataException>(() => api.GetStatusAsync(Account, Token, TestContext.Current.CancellationToken));
    }

    [Fact]
    public async Task RedirectDoesNotSendAnotherRequestOrReturnACredential()
    {
        using var handler = new Handler();
        using var api = new CloudAccountClient(new Uri("https://cloud.example/"), handler);
        handler.Next(HttpMethod.Post, "/v1/account/devices", HttpStatusCode.TemporaryRedirect, "");
        var ex = await Assert.ThrowsAsync<HttpRequestException>(() => api.IssueDeviceAsync(Account, Token, TestContext.Current.CancellationToken));
        Assert.Equal(HttpStatusCode.TemporaryRedirect, ex.StatusCode);
        Assert.Equal(1, handler.Calls);
    }

    [Fact]
    public async Task DeviceLimitRecoveryListsDevicesWithoutRevokingAnyAndRejectsAmbiguousIds()
    {
        using var handler = new Handler();
        using var api = new CloudAccountClient(new Uri("https://cloud.example/"), handler);
        var ct = TestContext.Current.CancellationToken;
        string entry = $$"""{"id":"{{Device}}","created_at":"2026-12-01T12:00:00Z"}""";
        handler.Next(HttpMethod.Get, "/v1/account/devices", HttpStatusCode.OK, "{\"devices\":[" + entry + "]}");
        var device = Assert.Single(await api.GetDevicesAsync(Token, ct));
        Assert.Equal(Device, device.Id);
        handler.Next(HttpMethod.Get, "/v1/account/devices", HttpStatusCode.OK, "{\"devices\":[" + entry + "," + entry + "]}");
        await Assert.ThrowsAsync<InvalidDataException>(() => api.GetDevicesAsync(Token, ct));
        Assert.Equal(2, handler.Calls);
    }

    [Fact]
    public async Task StoreRestoreUsesTheSignedInOwnerAndOnlyAcceptsTheServersVerifiedStatus()
    {
        var ct = TestContext.Current.CancellationToken;
        using var handler = new Handler();
        using var api = new CloudAccountClient(new Uri("https://cloud.example/"), handler);
        const string ticketJson = """{"account_id":"acc_0123456789abcdef0123456789abcdef","service_ticket":"synthetic-ticket","monthly_product_id":"9N0000000001","annual_product_id":"9N0000000002"}""";
        handler.Next(HttpMethod.Get, "/v1/account/billing/microsoft/ticket", HttpStatusCode.OK, ticketJson);
        var ticket = await api.GetMicrosoftStoreTicketAsync(Account, Token, ct);
        Assert.Equal(Account, ticket.AccountId);
        Assert.DoesNotContain(ticket.ServiceTicket, ticket.ToString());
        handler.ExpectedStoreKey = "synthetic-purchase-key";
        handler.Next(HttpMethod.Post, "/v1/account/billing/microsoft", HttpStatusCode.OK,
            $$"""{"account_id":"{{Account}}","state":"expired"}""");
        var status = await api.VerifyMicrosoftStorePurchaseAsync(Account, Token, handler.ExpectedStoreKey, ct);
        Assert.Equal(CloudAccessState.Expired, status.State);
        Assert.Null(status.AccessUntil);
        handler.Next(HttpMethod.Post, "/v1/account/billing/microsoft", HttpStatusCode.OK,
            """{"account_id":"acc_11111111111111111111111111111111","state":"paid_active","access_until":"2027-01-01T00:00:00Z"}""");
        await Assert.ThrowsAsync<InvalidDataException>(() => api.VerifyMicrosoftStorePurchaseAsync(Account, Token, handler.ExpectedStoreKey, ct));
    }

    [Fact]
    public async Task StoreTicketForAnotherOwnerCannotBeUsedToRequestAPurchaseKey()
    {
        using var handler = new Handler();
        using var api = new CloudAccountClient(new Uri("https://cloud.example/"), handler);
        handler.Next(HttpMethod.Get, "/v1/account/billing/microsoft/ticket", HttpStatusCode.OK,
            """{"account_id":"acc_11111111111111111111111111111111","service_ticket":"synthetic-ticket","monthly_product_id":"9N0000000001","annual_product_id":"9N0000000002"}""");
        await Assert.ThrowsAsync<InvalidDataException>(() => api.GetMicrosoftStoreTicketAsync(Account, Token, TestContext.Current.CancellationToken));
        Assert.Equal(1, handler.Calls);
    }

    [Theory]
    [InlineData("trial_available")]
    [InlineData("expired")]
    public async Task DeleteAccountVerifiesTheSameOwnerWithoutStartingATrial(string state)
    {
        using var handler = new Handler();
        using var api = new CloudAccountClient(new Uri("https://cloud.example/"), handler);
        handler.Next(HttpMethod.Get, "/v1/account/status", HttpStatusCode.OK,
            $$"""{"account_id":"{{Account}}","state":"{{state}}"}""");
        handler.Next(HttpMethod.Delete, "/v1/account", HttpStatusCode.NoContent, "");
        await api.DeleteAccountAsync(Account, Token, TestContext.Current.CancellationToken);
        Assert.Equal(2, handler.Calls);
    }

    [Theory]
    [InlineData("""{"account_id":"acc_1123456789abcdef0123456789abcdef","state":"expired"}""")]
    [InlineData("""{"state":"trial_available"}""")]
    [InlineData("""{"account_id":"acc_0123456789abcdef0123456789abcdef","state":"paid_active"}""")]
    public async Task DeleteAccountDoesNotSendDeleteForAnotherOwnerOrInvalidStatus(string body)
    {
        using var handler = new Handler();
        using var api = new CloudAccountClient(new Uri("https://cloud.example/"), handler);
        handler.Next(HttpMethod.Get, "/v1/account/status", HttpStatusCode.OK, body);
        await Assert.ThrowsAsync<InvalidDataException>(() =>
            api.DeleteAccountAsync(Account, Token, TestContext.Current.CancellationToken));
        Assert.Equal(1, handler.Calls);
    }

    [Fact]
    public async Task DeleteAccountRejectsADisplayNameBeforeContactingTheService()
    {
        using var handler = new Handler();
        using var api = new CloudAccountClient(new Uri("https://cloud.example/"), handler);
        await Assert.ThrowsAsync<InvalidDataException>(() =>
            api.DeleteAccountAsync("Jamie Example", Token, TestContext.Current.CancellationToken));
        Assert.Equal(0, handler.Calls);
    }

    [Fact]
    public async Task MissingAccountDuringVerificationIsNotProofOfDeletion()
    {
        using var handler = new Handler();
        using var api = new CloudAccountClient(new Uri("https://cloud.example/"), handler);
        handler.Next(HttpMethod.Get, "/v1/account/status", HttpStatusCode.NotFound, "");
        var ex = await Assert.ThrowsAsync<HttpRequestException>(() =>
            api.DeleteAccountAsync(Account, Token, TestContext.Current.CancellationToken));
        Assert.Equal(HttpStatusCode.NotFound, ex.StatusCode);
        Assert.Equal(1, handler.Calls);
    }

    [Theory]
    [InlineData(HttpStatusCode.Unauthorized)]
    [InlineData(HttpStatusCode.NotFound)]
    [InlineData(HttpStatusCode.TooManyRequests)]
    [InlineData(HttpStatusCode.ServiceUnavailable)]
    public async Task DeleteAccountSurfacesHttpStatusWithoutRetry(HttpStatusCode status)
    {
        using var handler = new Handler();
        using var api = new CloudAccountClient(new Uri("https://cloud.example/"), handler);
        handler.Next(HttpMethod.Get, "/v1/account/status", HttpStatusCode.OK,
            $$"""{"account_id":"{{Account}}","state":"paid_active","access_until":"2027-02-01T00:00:00Z"}""");
        handler.Next(HttpMethod.Delete, "/v1/account", status, "");
        var ex = await Assert.ThrowsAsync<HttpRequestException>(() => api.DeleteAccountAsync(Account, Token, TestContext.Current.CancellationToken));
        Assert.Equal(status, ex.StatusCode);
        Assert.Equal(2, handler.Calls);
    }

    private sealed class Handler : HttpMessageHandler
    {
        private readonly Queue<(HttpMethod Method, string Path, HttpStatusCode Code, string Json)> _requests = new();
        internal int Calls { get; private set; }
        internal string? ExpectedStoreKey { get; set; }
        internal void Next(HttpMethod method, string path, HttpStatusCode code, string json) => _requests.Enqueue((method, path, code, json));
        protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct)
        {
            var item = _requests.Dequeue();
            Calls++;
            Assert.Equal(item.Method, request.Method);
            Assert.Equal("https://cloud.example" + item.Path, request.RequestUri!.AbsoluteUri);
            Assert.Equal("Bearer", request.Headers.Authorization!.Scheme);
            Assert.Equal(Token, request.Headers.Authorization.Parameter);
            if (ExpectedStoreKey is null) Assert.Null(request.Content);
            else
            {
                Assert.Equal("application/json", request.Content!.Headers.ContentType!.MediaType);
                using var payload = JsonDocument.Parse(await request.Content.ReadAsByteArrayAsync(ct));
                Assert.Equal(ExpectedStoreKey, payload.RootElement.GetProperty("customer_id").GetString());
                Assert.Single(payload.RootElement.EnumerateObject());
            }
            var result = new HttpResponseMessage(item.Code) { Content = new StringContent(item.Json, Encoding.UTF8, "application/json") };
            if (item.Code == HttpStatusCode.TemporaryRedirect) result.Headers.Location = new Uri("https://other.example/");
            return result;
        }
    }
}
