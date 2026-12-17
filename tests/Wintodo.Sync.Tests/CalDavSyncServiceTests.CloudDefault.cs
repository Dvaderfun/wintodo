using Wintodo.Core.Models;
using Wintodo.Core.Queries;
using Wintodo.Sync.Cloud;

namespace Wintodo.Sync.Tests;

public sealed partial class CalDavSyncServiceTests
{
    private const string CloudUser = "acc_0123456789abcdef0123456789abcdef";
    private const string CloudDeviceId = "dev_fedcba9876543210fedcba9876543210";
    private const string CloudHome = "/dav/" + CloudUser + "/";
    private static readonly Uri TestCloudOrigin = new("https://cloud.example/");

    [Theory]
    [InlineData(false)]
    [InlineData(true)]
    public async Task CanonicalDefaultJoinsOnlyPrivateTasksAndPreservesPublishedCaptureIdentity(bool previouslyPublished)
    {
        var ct = TestContext.Current.CancellationToken;
        await using var f = await SyncFixture.CreateAsync();
        var sticky = await f.Store.EnsureDefaultListAsync("Tasks", ct);
        var local = await f.Store.CreateTaskAsync(new() { ListId = sticky.Id, Summary = "Offline" }, ct);
        var step = await f.Store.AddStepAsync(local.Uid, "Step", ct);
        var gone = await f.Store.CreateTaskAsync(new() { ListId = sticky.Id, Summary = "Discard" }, ct);
        await f.Store.DeleteTaskAsync(gone.Uid, ct);
        var namesake = await f.Store.CreateListAsync("Tasks", cancellationToken: ct);
        await f.Store.CreateTaskAsync(new() { ListId = namesake.Id, Summary = "Keep private" }, ct);
        using var server = new SyncedMoveTestServer { DiscoveryPath = "/dav/", PrincipalPath = CloudHome, HomePath = CloudHome };
        server.AddAccount(TestCloudOrigin.Host, "secret", CloudUser);
        var canonical = new Uri(TestCloudOrigin, CloudHome + "tasks/").AbsoluteUri;
        var custom = new Uri(TestCloudOrigin, CloudHome + "custom/").AbsoluteUri;
        server.AddCollection(canonical, "Renamed Cloud inbox");
        server.Seed(canonical + "peer.ics", System.Text.Encoding.UTF8.GetBytes(
            "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Fixture//EN\r\nBEGIN:VTODO\r\nUID:peer\r\nSUMMARY:From peer\r\nDTSTAMP:20261201T000000Z\r\nEND:VTODO\r\nEND:VCALENDAR\r\n"));
        using var http = new HttpClient(server, disposeHandler: false);
        using var sync = new CalDavSyncService(f.Store, new FakeCredentialStore(), f.Clock, http);
        var account = await sync.ConnectCloudAsync("Cloud", TestCloudOrigin, CloudUser, CloudDeviceId, "secret", ct);
        if (previouslyPublished)
        {
            // Reproduce a legacy mapping without inventing another list with the same URL.
            server.AddCollection(custom, "Tasks");
            await f.Store.SetListSyncMetadataAsync(sticky.Id, account.Id, custom, null, null, true, ct);
        }
        Assert.Equal(SyncRunStatus.Success, (await sync.SyncAccountAsync(account, ct)).Status);
        if (!previouslyPublished)
        {
            Assert.DoesNotContain(server.Requests, r => r.Method == "PUT");
            Assert.Equal(sticky.Id, (await f.Store.GetTaskAsync(local.Uid, ct))!.ListId);
            await sync.SetListSyncEnabledAsync(account, sticky, true, ct);
            Assert.Equal(SyncRunStatus.Success, (await sync.SyncAccountAsync(account, ct)).Status);
        }
        var lists = await f.Store.GetListsAsync(ct);
        var capture = Assert.Single(lists, l => l.IsDefault);
        Assert.Equal(canonical, capture.RemoteUrl);
        Assert.Equal(previouslyPublished ? sticky.Id : (long?)null, capture.IncludedPublishedListId);
        Assert.Equal(previouslyPublished, lists.Any(l => l.Id == sticky.Id && l.IncludedInCloudDefault));
        Assert.Null(Assert.Single(lists, l => l.Id == namesake.Id).RemoteUrl);
        long source = previouslyPublished ? sticky.Id : capture.Id;
        Assert.Equal(source, (await f.Store.GetTaskAsync(local.Uid, ct))!.ListId);
        Assert.Equal(source, (await f.Store.GetTaskAsync(step.Uid, ct))!.ListId);
        var future = await f.Store.CreateTaskAsync(new() { ListId = (await f.Store.EnsureDefaultListAsync("Tasks", ct)).Id, Summary = "New capture" }, ct);
        Assert.Equal(SyncRunStatus.Success, (await sync.SyncAccountAsync(account, ct)).Status);
        Assert.Contains(server.Tasks(canonical), t => t.Uid == future.Uid);
        Assert.Contains(server.Tasks(canonical), t => t.Uid == "peer");
        Assert.Contains(server.Tasks(previouslyPublished ? custom : canonical), t => t.Uid == step.Uid && t.ParentUid == local.Uid);
        var visible = await f.Store.GetTasksAsync(ListQuery.ForList(capture.Id), ct);
        Assert.Equal(new HashSet<string> { "peer", local.Uid, future.Uid }, visible.Select(t => t.Uid).ToHashSet());
        var exported = await f.Store.GetTasksForExportAsync(capture.Id, includeGroupedCalendar: true, ct);
        Assert.Equal(new HashSet<string> { "peer", local.Uid, step.Uid, future.Uid }, exported.Select(t => t.Uid).ToHashSet());
        if (previouslyPublished)
        {
            Assert.DoesNotContain(await f.Store.GetTasksForExportAsync(capture.Id, ct), t => t.Uid == local.Uid);
            var original = Assert.Single(lists, l => l.Id == sticky.Id);
            await sync.SetListSyncEnabledAsync(account, original, false, ct);
            var separated = await f.Store.GetListsAsync(ct);
            Assert.DoesNotContain(separated, l => l.IncludedInCloudDefault);
            Assert.Equal(sticky.Id, Assert.Single(separated, l => l.IsDefault).Id);
            Assert.DoesNotContain(await f.Store.GetTasksAsync(ListQuery.ForList(capture.Id), ct), t => t.Uid == local.Uid);
            await sync.SetListSyncEnabledAsync(account, original, true, ct);
            Assert.Equal(capture.Id, (await f.Store.EnsureDefaultListAsync("Tasks", ct)).Id);
            Assert.Equal(sticky.Id, (await f.Store.GetTaskAsync(local.Uid, ct))!.ListId);
        }
        Assert.DoesNotContain(server.Requests, r => r.Method is "MKCALENDAR" or "DELETE" or "PROPPATCH");
    }

    [Fact]
    public async Task AColdDesktopGroupsOnlyTheExplicitConnectedCalendarAndCanSeparateItWithoutDavWrites()
    {
        var ct = TestContext.Current.CancellationToken;
        await using var f = await SyncFixture.CreateAsync();
        await f.Store.EnsureDefaultListAsync("Tasks", ct);
        using var server = new SyncedMoveTestServer { DiscoveryPath = "/dav/", PrincipalPath = CloudHome, HomePath = CloudHome };
        server.AddAccount(TestCloudOrigin.Host, "secret", CloudUser);
        var canonical = new Uri(TestCloudOrigin, CloudHome + "tasks/").AbsoluteUri;
        var chosenUrl = new Uri(TestCloudOrigin, CloudHome + "list-A/").AbsoluteUri;
        var otherUrl = new Uri(TestCloudOrigin, CloudHome + "list-B/").AbsoluteUri;
        foreach (var href in new[] { canonical, chosenUrl, otherUrl }) server.AddCollection(href, "Tasks");
        using var http = new HttpClient(server, disposeHandler: false);
        using var sync = new CalDavSyncService(f.Store, new FakeCredentialStore(), f.Clock, http);
        var account = await sync.ConnectCloudAsync("Cloud", TestCloudOrigin, CloudUser, CloudDeviceId, "secret", ct);
        var lists = await f.Store.GetListsAsync(ct);
        var inbox = Assert.Single(lists, l => l.IsDefault);
        var chosen = Assert.Single(lists, l => l.RemoteUrl == chosenUrl);
        var other = Assert.Single(lists, l => l.RemoteUrl == otherUrl);
        Assert.Equal(canonical, inbox.RemoteUrl);
        Assert.True(chosen.CanChooseCloudDefaultInclusion && other.CanChooseCloudDefaultInclusion);
        Assert.DoesNotContain(lists, l => l.IncludedInCloudDefault);
        var task = await f.Store.CreateTaskAsync(new() { ListId = chosen.Id, Summary = "Earlier capture" }, ct);
        await f.Store.CreateTaskAsync(new() { ListId = other.Id, Summary = "Different list" }, ct);
        var privateList = await f.Store.CreateListAsync("Tasks", cancellationToken: ct);
        await Assert.ThrowsAsync<InvalidOperationException>(() => f.Store.SetCloudDefaultInclusionAsync(account.Id, privateList.Id, true, ct));
        await Assert.ThrowsAsync<InvalidOperationException>(() => f.Store.SetCloudDefaultInclusionAsync(account.Id, chosen.Id, true, ct, otherUrl));
        await f.Store.SetCloudDefaultInclusionAsync(account.Id, chosen.Id, true, ct, chosenUrl);
        var projected = await f.Store.GetListsAsync(ct);
        Assert.Equal(chosen.Id, Assert.Single(projected, l => l.IncludedInCloudDefault).Id);
        Assert.Equal(chosen.Id, Assert.Single(projected, l => l.IsDefault).IncludedPublishedListId);
        Assert.False(Assert.Single(projected, l => l.Id == other.Id).CanChooseCloudDefaultInclusion);
        Assert.Equal(task.Uid, Assert.Single(await f.Store.GetTasksAsync(ListQuery.ForList(inbox.Id), ct)).Uid);
        await Assert.ThrowsAsync<InvalidOperationException>(() => f.Store.DeleteListAsync(inbox.Id, ct));
        await Assert.ThrowsAsync<InvalidOperationException>(() => f.Store.RenameListAsync(chosen.Id, "Stale selection", ct));
        await Assert.ThrowsAsync<InvalidOperationException>(() => f.Store.SetCloudDefaultInclusionAsync(account.Id, other.Id, true, ct));
        await f.Store.SetCloudDefaultInclusionAsync(account.Id, chosen.Id, false, ct);
        Assert.Empty(await f.Store.GetTasksAsync(ListQuery.ForList(inbox.Id), ct));
        Assert.Equal(chosen.Id, (await f.Store.GetTaskAsync(task.Uid, ct))!.ListId);
        Assert.DoesNotContain(server.Requests, r => r.Method is "PUT" or "MKCALENDAR" or "DELETE" or "PROPPATCH");
    }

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
