using Wintodo.Core.Models;
using Wintodo.Core.Queries;

namespace Wintodo.Sync.Tests;

public sealed partial class CalDavSyncServiceTests
{
    [Fact]
    public async Task OpenCloudPeersUseOneIdleRequestAndTransferOnlyTheChangedListInBothDirections()
    {
        var ct = TestContext.Current.CancellationToken;
        using var server = new SyncedMoveTestServer
        {
            DiscoveryPath = "/dav/", PrincipalPath = CloudHome, HomePath = CloudHome, AdvertiseCollectionTokens = true,
        };
        server.AddAccount(TestCloudOrigin.Host, "secret", CloudUser);
        string home = new Uri(TestCloudOrigin, CloudHome).AbsoluteUri;
        string inbox = home + "tasks/";
        string untouched = home + "another/";
        server.AddCollection(inbox, "Tasks");
        server.AddCollection(untouched, "Tasks");
        await using var first = await SyncFixture.CreateAsync();
        await using var second = await SyncFixture.CreateAsync();
        using var http = new HttpClient(server, disposeHandler: false);
        using var a = new CalDavSyncService(first.Store, new FakeCredentialStore(), first.Clock, http);
        using var b = new CalDavSyncService(second.Store, new FakeCredentialStore(), second.Clock, http);
        var aa = await a.ConnectCloudAsync("Cloud", TestCloudOrigin, CloudUser, CloudDeviceId, "secret", ct);
        var ba = await b.ConnectCloudAsync("Cloud", TestCloudOrigin, CloudUser, CloudDeviceId, "secret", ct);
        Assert.Equal(SyncRunStatus.Success, (await a.SyncAccountAsync(aa, ct)).Status);
        Assert.Equal(SyncRunStatus.Success, (await b.SyncAccountAsync(ba, ct)).Status);
        server.Requests.Clear();
        Assert.Empty(await b.CheckForegroundChangesAsync(ba, ct));
        Assert.Equal(("PROPFIND", home), Assert.Single(server.Requests.Select(r => (r.Method, r.Url))));
        var local = Assert.Single(await first.Store.GetSyncListsAsync(aa.Id, cancellationToken: ct), l => l.RemoteUrl == inbox);
        var peer = Assert.Single(await second.Store.GetSyncListsAsync(ba.Id, cancellationToken: ct), l => l.RemoteUrl == inbox);
        var task = await first.Store.CreateTaskAsync(new() {ListId = local.Id, Summary = "Live", MyDayDate = DateOnly.FromDateTime(first.Clock.UtcNow.UtcDateTime)}, ct);
        var dirty = await a.CheckForegroundChangesAsync(aa, ct);
        Assert.Equal(local.Id, Assert.Single(dirty));
        Assert.Equal(1, (await a.SyncForegroundChangesAsync(aa, dirty, ct)).PushedCount);

        var changed = await b.CheckForegroundChangesAsync(ba, ct);
        Assert.Equal(peer.Id, Assert.Single(changed));
        Assert.Equal(1, (await b.SyncForegroundChangesAsync(ba, changed, ct)).PulledCount);
        var received = Assert.Single(await second.Store.GetTasksAsync(ListQuery.ForSmartList(ListQueryKind.MyDay), ct));
        Assert.Equal(task.Uid, received.Uid);
        received.Summary = "Phone edit";
        await second.Store.UpdateTaskAsync(received, ct);
        await b.SyncForegroundChangesAsync(ba, await b.CheckForegroundChangesAsync(ba, ct), ct);
        await a.SyncForegroundChangesAsync(aa, await a.CheckForegroundChangesAsync(aa, ct), ct);
        Assert.Equal("Phone edit", (await first.Store.GetTaskAsync(task.Uid, ct))!.Summary);
        Assert.DoesNotContain(server.Requests, r => r.Url.StartsWith(untouched, StringComparison.Ordinal));

        await first.Store.SetListSyncEnabledAsync(local.Id, false, ct);
        var other = Assert.Single(await first.Store.GetSyncListsAsync(aa.Id, cancellationToken: ct));
        await first.Store.SetListSyncEnabledAsync(other.Id, false, ct);
        await first.Store.CreateTaskAsync(new() { ListId = local.Id, Summary = "Paused" }, ct);
        server.Requests.Clear();
        Assert.Empty(await a.CheckForegroundChangesAsync(aa, ct));
        Assert.Equal(home, Assert.Single(server.Requests).Url);

        // A just-published calendar arrives through the same foreground probe. A paused existing
        // calendar with the same title must not be chosen or re-enabled during discovery.
        var newCalendar = home + "recently-published/";
        server.AddCollection(newCalendar, "Tasks");
        var newId = Assert.Single(await a.CheckForegroundChangesAsync(aa, ct));
        Assert.NotEqual(local.Id, newId);
        var added = Assert.Single(await first.Store.GetSyncListsAsync(aa.Id, cancellationToken: ct), l => l.Id == newId);
        Assert.Equal(newCalendar, added.RemoteUrl);
        Assert.False(added.IsDefault);
        Assert.Equal(SyncRunStatus.Success, (await a.SyncForegroundChangesAsync(aa, new HashSet<long> {newId}, ct)).Status);
        Assert.Empty(await a.CheckForegroundChangesAsync(aa, ct));
    }
}
