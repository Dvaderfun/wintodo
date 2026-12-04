using Wintodo.Core.Models;
using Wintodo.Sync.Cloud;

namespace Wintodo.Sync.Tests;

public sealed partial class CalDavSyncServiceTests
{
    private const string CloudUser = "acc_0123456789abcdef0123456789abcdef";
    private const string CloudDeviceId = "dev_fedcba9876543210fedcba9876543210";
    private const string CloudHome = "/dav/" + CloudUser + "/";
    private static readonly Uri TestCloudOrigin = new("https://cloud.example/");

    [Theory]
    [InlineData("new", true)]
    [InlineData("private task", false)]
    [InlineData("tombstone", false)]
    [InlineData("another list", false)]
    [InlineData("renamed", false)]
    [InlineData("previous binding", false)]
    [InlineData("capture during discovery", false)]
    [InlineData("ordinary DAV", false)]
    [InlineData("noncanonical", false)]
    public async Task OnlyAnExplicitCloudConnectionCanBindAnUntouchedDeviceDefault(string scenario, bool shouldBind)
    {
        var ct = TestContext.Current.CancellationToken;
        await using SyncFixture f = await SyncFixture.CreateAsync();
        TodoList device = await f.Store.EnsureDefaultListAsync("Tasks", ct);
        switch (scenario)
        {
            case "private task":
            case "tombstone":
                TodoTask privateTask = await f.Store.CreateTaskAsync(new() { ListId = device.Id, Summary = "Private" }, ct);
                if (scenario == "tombstone") await f.Store.DeleteTaskAsync(privateTask.Uid, ct);
                break;
            case "another list":
                await f.Store.CreateListAsync("Private list", cancellationToken: ct);
                break;
            case "renamed":
                await f.Store.RenameListAsync(device.Id, "Private name", ct);
                break;
            case "previous binding":
                const string oldHome = "https://former.example/cal/";
                Account old = await f.Store.SaveAccountAsync(new Account { DisplayName = "Former", ServerUrl = oldHome,
                    Username = "old", CredentialKey = "former", PrincipalUrl = oldHome, HomeSetUrl = oldHome }, ct);
                await f.Store.SetListSyncMetadataAsync(device.Id, old.Id, oldHome + "old/", null, null,
                    markListChangesSynced: true, cancellationToken: ct);
                await f.Store.DeleteAccountAsync(old.Id, ct);
                break;
        }
        const string reportedHome = CloudHome;
        using var server = new SyncedMoveTestServer { DiscoveryPath = "/dav/", PrincipalPath = CloudHome, HomePath = reportedHome };
        server.AddAccount(TestCloudOrigin.Host, "secret", CloudUser);
        string other = new Uri(TestCloudOrigin, reportedHome + "other/").AbsoluteUri;
        string canonical = new Uri(TestCloudOrigin, reportedHome + (scenario == "noncanonical" ? "Tasks/" : "tasks/")).AbsoluteUri;
        server.AddCollection(other, "Tasks"); // a namesake appears before the real default in discovery
        server.AddCollection(canonical, "Cloud inbox");
        if (scenario == "capture during discovery")
        {
            server.BeforeRequest = async (request, token) =>
            {
                if (request.Url != new Uri(TestCloudOrigin, reportedHome).AbsoluteUri) return;
                server.BeforeRequest = null;
                await f.Store.CreateTaskAsync(new() { ListId = device.Id, Summary = "Typed during sign-in" }, token);
            };
        }
        using var http = new HttpClient(server, disposeHandler: false);
        using var sync = new CalDavSyncService(f.Store, new FakeCredentialStore(), f.Clock, http);
        Account account = scenario == "ordinary DAV"
            ? await sync.ConnectAsync("Cloud", new Uri(TestCloudOrigin, "dav/").AbsoluteUri, CloudUser, "secret", ct)
            : await sync.ConnectCloudAsync("Cloud", TestCloudOrigin, CloudUser, CloudDeviceId, "secret", ct);

        // The classifier survives a restart even if setup stopped before any separate setting was written.
        Account reopened = Assert.Single(await f.Store.GetAccountsAsync(ct));
        Assert.Equal(scenario != "ordinary DAV", CloudDavBinding.IsManaged(reopened));
        Assert.Equal(scenario == "ordinary DAV" ? null : CloudDeviceId, CloudDavBinding.InitialDeviceId(reopened));
        Assert.True(CloudDavBinding.MatchesRegistration(reopened, TestCloudOrigin));
        Assert.False(CloudDavBinding.MatchesRegistration(reopened, null));
        Assert.False(CloudDavBinding.MatchesRegistration(reopened, new Uri("https://other.example/")));

        var lists = await f.Store.GetListsAsync(ct);
        TodoList capture = Assert.Single(lists, l => l.IsDefault);
        Assert.Equal(device.Uid, capture.Uid);
        Assert.Equal(shouldBind ? canonical : null, capture.RemoteUrl);
        Assert.NotEqual(device.Id, Assert.Single(lists, l => l.RemoteUrl == other).Id);
        Assert.Empty(await f.Store.GetPendingSyncChangesAsync(account.Id, ct));
        TodoTask added = await f.Store.CreateTaskAsync(new() { ListId = capture.Id, Summary = "Quick capture after sign-in" }, ct);
        Assert.Equal(SyncRunStatus.Success, (await sync.SyncAccountAsync(account, ct)).Status);
        Assert.DoesNotContain(server.Requests, r => r.Method is "MKCALENDAR" or "PROPPATCH" or "DELETE");
        if (shouldBind) Assert.Equal(added.Uid, Assert.Single(server.Tasks(canonical)).Uid);
        else Assert.DoesNotContain(server.Requests, r => r.Method == "PUT");
    }

    [Theory]
    [InlineData("/dav/another/", CloudHome)]
    [InlineData(CloudHome, "/dav/another/")]
    public async Task CloudRejectsMismatchedIdentityBeforeReadingCollections(string principal, string home)
    {
        var ct = TestContext.Current.CancellationToken;
        await using SyncFixture f = await SyncFixture.CreateAsync();
        TodoList local = await f.Store.EnsureDefaultListAsync("Tasks", ct);
        using var server = new SyncedMoveTestServer { DiscoveryPath = "/dav/", PrincipalPath = principal, HomePath = home };
        server.AddAccount(TestCloudOrigin.Host, "secret", CloudUser);
        server.AddCollection(new Uri(TestCloudOrigin, home + "tasks/").AbsoluteUri, "Other account");
        var vault = new MoveCredentials();
        using var http = new HttpClient(server, disposeHandler: false);
        using var sync = new CalDavSyncService(f.Store, vault, f.Clock, http);
        await Assert.ThrowsAsync<InvalidDataException>(() => sync.ConnectCloudAsync("Cloud", TestCloudOrigin,
            CloudUser, CloudDeviceId, "secret", ct));
        var request = Assert.Single(server.Requests);
        Assert.Equal("PROPFIND", request.Method);
        Assert.Equal(new Uri(TestCloudOrigin, "dav/").AbsoluteUri, request.Url);
        Assert.Empty(vault.Secrets);
        Assert.Empty(await f.Store.GetAccountsAsync(ct));
        TodoList kept = Assert.Single(await f.Store.GetListsAsync(ct));
        Assert.Equal(local.Id, kept.Id);
        Assert.Null(kept.RemoteUrl);
    }
}
