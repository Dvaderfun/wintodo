using System.Text;
using System.Xml.Linq;
using Wintodo.Core.Models;
using Wintodo.Core.Queries;

namespace Wintodo.Sync.Tests;

public sealed class CalDavOnboardingTests
{
    [Fact]
    public async Task TurningOffALinkedListWithoutItsDevicePasswordPersistsWithoutContactingTheServer()
    {
        var ct = TestContext.Current.CancellationToken;
        await using var f = await MoveTestFixture.CreateAsync();
        Account account = f.SourceAccount;
        await f.Credentials.DeleteAsync(account.CredentialKey, account.Username, ct);
        using var http = new HttpClient(f.Server, disposeHandler: false);
        using (var sync = new CalDavSyncService(f.Store, f.Credentials, f.Clock, http))
        {
            await sync.SetListSyncEnabledAsync(account, f.Source, false, ct);
            Assert.False(f.Source.IsSyncEnabled);
            await Assert.ThrowsAsync<InvalidOperationException>(() => sync.SetListSyncEnabledAsync(account, f.Source, true, ct));
        }
        await f.ReopenAsync();
        TodoList saved = Assert.Single(await f.Store.GetListsAsync(ct), l => l.Id == f.Source.Id);
        Assert.False(saved.IsSyncEnabled);
        Assert.Equal(f.Source.RemoteUrl, saved.RemoteUrl);
        Assert.Equal(account.Id, saved.AccountId);
        Assert.Empty(f.Server.Requests);
    }

    [Fact]
    public async Task ReauthorizingAMissingOrRevokedDevicePreservesTheQueueUntilTheSameHomeIsVerified()
    {
        var ct = TestContext.Current.CancellationToken;
        await using var f = await MoveTestFixture.CreateAsync();
        Account account = f.SourceAccount;
        TodoTask original = await f.SeedAsync();
        await f.Store.RenameTaskAsync(original.Uid, "Edited while paused", ct);
        using var http = new HttpClient(f.Server, disposeHandler: false);
        using var sync = new CalDavSyncService(f.Store, f.Credentials, f.Clock, http);

        await f.Credentials.DeleteAsync(account.CredentialKey, account.Username, ct);
        Assert.False(await sync.HasStoredDevicePasswordAsync(account, ct));
        SyncRunResult missing = await sync.SyncAllAsync(ct);
        Assert.Equal(SyncRunStatus.AttentionRequired, missing.Status);
        Assert.Equal(System.Net.HttpStatusCode.Unauthorized, missing.ServerStatusCode);
        Assert.Empty(f.Server.Requests);
        Assert.False(await sync.HasValidDevicePasswordAsync(account, ct));
        await f.Credentials.SaveAsync(account.CredentialKey, account.Username, "revoked", ct);
        Assert.True(await sync.HasStoredDevicePasswordAsync(account, ct));
        Assert.False(await sync.HasValidDevicePasswordAsync(account, ct));

        f.Server.AddAccount("dav.example", "replacement");
        f.Server.BeforeRequest = (_, _) => throw new HttpRequestException("Fixture offline");
        await f.Credentials.SaveAsync(account.CredentialKey, account.Username, "replacement", ct);
        await Assert.ThrowsAsync<HttpRequestException>(() => sync.HasValidDevicePasswordAsync(account, ct));
        f.Server.BeforeRequest = null;
        await f.Credentials.SaveAsync(account.CredentialKey, account.Username, "revoked", ct);
        string? home = account.HomeSetUrl;
        account.HomeSetUrl = account.ServerUrl + "unrelated/";
        await Assert.ThrowsAsync<InvalidDataException>(() => sync.RenewDevicePasswordAsync(account, "replacement", ct));
        Assert.Equal("revoked", await f.Credentials.GetSecretAsync(account.CredentialKey, account.Username, ct));
        account.HomeSetUrl = home;

        await sync.RenewDevicePasswordAsync(account, "replacement", ct);
        Assert.True(await sync.HasValidDevicePasswordAsync(account, ct));
        Assert.All(f.Server.Requests, request => Assert.Equal("PROPFIND", request.Method));
        Assert.Equal(original.Summary, Assert.Single(f.Server.Tasks(f.Source.RemoteUrl!)).Summary);
        Assert.Equal(SyncRunStatus.Success, (await sync.SyncAccountAsync(account, ct)).Status);
        Assert.Equal("Edited while paused", Assert.Single(f.Server.Tasks(f.Source.RemoteUrl!)).Summary);
    }

    [Fact]
    public async Task DiscoveryDownloadsTasksWithoutClaimingAnySameNamedPrivateList()
    {
        var ct = TestContext.Current.CancellationToken;
        await using var f = await MoveTestFixture.CreateAsync();
        TodoList local = await f.Store.EnsureDefaultListAsync("Tasks", ct);
        TodoTask privateTask = await f.Store.CreateTaskAsync(new() { ListId = local.Id, Summary = "Private" }, ct);
        string calendar = f.SourceAccount.HomeSetUrl + "inbox/";
        f.Server.AddCollection(calendar, "TASKS");
        TodoTask remote = new() { Uid = "server-task", Summary = "Shared", Created = f.Clock.UtcNow, LastModified = f.Clock.UtcNow };
        f.Server.Seed(calendar + "server.ics", f.Serialize(local, remote));
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        Assert.DoesNotContain(f.Server.Requests, r => r.Method == "PUT");
        TodoList downloaded = Assert.Single(await f.Store.GetListsAsync(ct), l => l.RemoteUrl == calendar);
        Assert.NotEqual(local.Id, downloaded.Id);
        Assert.Null((await f.Store.GetListsAsync(ct)).Single(l => l.Id == local.Id).AccountId);
        Assert.Equal(local.Id, (await f.Store.GetTaskAsync(privateTask.Uid, ct))!.ListId);
        Assert.Equal(downloaded.Id, (await f.Store.GetTaskAsync(remote.Uid, ct))!.ListId);
    }

    [Fact]
    public async Task DisconnectSwitchAndExplicitPublishPreserveSourceAndReseedOnlyLiveFamily()
    {
        var ct = TestContext.Current.CancellationToken;
        await using var f = await MoveTestFixture.CreateAsync();
        TodoTask parent = await f.SeedAsync();
        TodoTask step = await f.SeedAsync("step", parent.Uid, "step.ics");
        TodoTask removed = await f.SeedAsync("removed", fileName: "removed.ics");
        using var http = new HttpClient(f.Server, disposeHandler: false);
        using (var first = new CalDavSyncService(f.Store, f.Credentials, f.Clock, http))
            await first.DisconnectAsync(f.SourceAccount, ct);
        await f.Store.RenameTaskAsync(step.Uid, "Offline change", ct);
        await f.Store.DeleteTaskAsync(removed.Uid, ct);
        await f.ReopenAsync();
        using var service = new CalDavSyncService(f.Store, f.Credentials, f.Clock, http);
        f.Server.AddAccount("second.example", "other");
        string otherCalendar = "https://second.example/cal/a/";
        f.Server.AddCollection(otherCalendar, f.Source.DisplayName);
        Account second = await service.ConnectAsync("Second", "https://second.example/", "synthetic", "other", ct);
        Assert.Equal(SyncRunStatus.Success, (await service.SyncAllAsync(ct)).Status);
        TodoList local = (await f.Store.GetListsAsync(ct)).Single(l => l.Id == f.Source.Id);
        Assert.Null(local.RemoteUrl);
        Assert.Equal(local.Id, (await f.Store.GetTaskAsync(parent.Uid, ct))!.ListId);
        Assert.Empty(f.Server.Tasks(otherCalendar));

        await service.SetListSyncEnabledAsync(second, local, true, ct);
        Assert.Equal(SyncRunStatus.Success, (await service.SyncAllAsync(ct)).Status);
        Assert.NotEqual(otherCalendar, local.RemoteUrl);
        IReadOnlyList<TodoTask> published = f.Server.Tasks(local.RemoteUrl!);
        Assert.Equal(2, published.Count);
        Assert.Contains(published, t => t.Uid == parent.Uid);
        Assert.Contains(published, t => t.Uid == step.Uid && t.ParentUid == parent.Uid && t.Summary == "Offline change");
        Assert.Empty(f.Server.Tasks(otherCalendar));
        Assert.Equal(3, f.Server.Tasks(f.Source.RemoteUrl!).Count);
        Assert.All(f.Server.Requests.Where(r => r.Method == "PUT"), r =>
        { Assert.StartsWith(local.RemoteUrl!, r.Url); Assert.Equal("*", r.IfNoneMatch); Assert.Null(r.IfMatch); });
        Assert.DoesNotContain(f.Server.Requests, r => r.Method == "DELETE");
        Assert.Equal(0, (await service.SyncAllAsync(ct)).PushedCount);
    }

    [Fact]
    public async Task ReconnectSameAccountAfterRestartRestoresBindingAndPendingEdits()
    {
        var ct = TestContext.Current.CancellationToken;
        await using var f = await MoveTestFixture.CreateAsync();
        TodoTask task = await f.SeedAsync();
        using var http = new HttpClient(f.Server, disposeHandler: false);
        using (var sync = new CalDavSyncService(f.Store, f.Credentials, f.Clock, http))
            await sync.DisconnectAsync(f.SourceAccount, ct);
        await f.Store.RenameTaskAsync(task.Uid, "Kept pending edit", ct);
        await f.ReopenAsync();
        using var restored = new CalDavSyncService(f.Store, f.Credentials, f.Clock, http);
        await restored.ConnectAsync("New display label", f.SourceAccount.ServerUrl, "synthetic", "source-secret", ct);
        var result = await restored.SyncAllAsync(ct);
        Assert.Equal(SyncRunStatus.Success, result.Status);
        Assert.Equal(1, result.PushedCount);
        Assert.Equal(f.Source.Id, Assert.Single(await f.Store.GetListsAsync(ct), l => l.RemoteUrl == f.Source.RemoteUrl).Id);
        Assert.Equal("Kept pending edit", Assert.Single(f.Server.Tasks(f.Source.RemoteUrl!)).Summary);
        Assert.Equal(task.RemoteETag, Assert.Single(f.Server.Requests, r => r.Method == "PUT").IfMatch);
    }

    [Fact]
    public async Task ReconnectingARemovedLocalCalendarRestoresTrackedTasksWithoutPublishingDiscardedDraftsOrDeletes()
    {
        var ct = TestContext.Current.CancellationToken;
        await using var f = await MoveTestFixture.CreateAsync();
        TodoTask serverTask = await f.SeedAsync();
        using var http = new HttpClient(f.Server, disposeHandler: false);
        using var sync = new CalDavSyncService(f.Store, f.Credentials, f.Clock, http);
        await sync.DisconnectAsync(f.SourceAccount, ct);
        TodoTask privateDraft = await f.Store.CreateTaskAsync(new() { ListId = f.Source.Id, Summary = "Discard me" }, ct);
        await f.Store.DeleteListAsync(f.Source.Id, ct);
        await sync.ConnectAsync("Same server", f.SourceAccount.ServerUrl, "synthetic", "source-secret", ct);
        Assert.Equal(SyncRunStatus.Success, (await sync.SyncAllAsync(ct)).Status);
        Assert.NotNull(await f.Store.GetTaskAsync(serverTask.Uid, ct));
        Assert.Null(await f.Store.GetTaskAsync(privateDraft.Uid, ct));
        Assert.Equal(serverTask.Uid, Assert.Single(f.Server.Tasks(f.Source.RemoteUrl!)).Uid);
        Assert.DoesNotContain(f.Server.Requests, r => r.Method is "PUT" or "DELETE");
    }

    [Fact]
    public async Task FirstPullOfAnOldMisboundListCannotDeleteItsTasksFromAnUnrelatedSnapshot()
    {
        var ct = TestContext.Current.CancellationToken;
        await using var f = await MoveTestFixture.CreateAsync();
        TodoTask saved = await f.SeedAsync();
        Account other = await f.CreateAccountAsync("other.example", "other");
        const string empty = "https://other.example/cal/a/";
        f.Server.AddCollection(empty, f.Source.DisplayName);
        // Model an older client's interruption after replacing the list mapping,
        // before it compared the previous account's task hrefs to the new snapshot.
        await f.Store.SetListSyncMetadataAsync(f.Source.Id, other.Id, empty, null, null, true, ct);
        await f.Store.CreateTaskAsync(new() { ListId = f.Source.Id, Summary = "New private draft" }, ct);
        using var http = new HttpClient(f.Server, disposeHandler: false);
        using var sync = new CalDavSyncService(f.Store, f.Credentials, f.Clock, http);
        Assert.Equal(SyncRunStatus.AttentionRequired, (await sync.SyncAccountAsync(other, ct)).Status);
        Assert.NotNull(await f.Store.GetTaskAsync(saved.Uid, ct));
        Assert.Single(f.Server.Tasks(f.Source.RemoteUrl!));
        Assert.Empty(f.Server.Tasks(empty));
        Assert.DoesNotContain(f.Server.Requests, r => r.Method is "PUT" or "DELETE");
    }

    [Fact]
    public async Task IdenticalUidOnAnotherServerCannotClaimOrOfferToOverwriteTheDisconnectedTask()
    {
        var ct = TestContext.Current.CancellationToken;
        await using var f = await MoveTestFixture.CreateAsync();
        TodoTask original = await f.SeedAsync();
        using var http = new HttpClient(f.Server, disposeHandler: false);
        using var sync = new CalDavSyncService(f.Store, f.Credentials, f.Clock, http);
        await sync.DisconnectAsync(f.SourceAccount, ct);
        f.Server.AddAccount("other.example", "other");
        const string calendar = "https://other.example/cal/a/";
        f.Server.AddCollection(calendar, f.Source.DisplayName);
        var different = new TodoTask { Uid = original.Uid, Summary = "Unrelated server copy",
            Created = f.Clock.UtcNow, LastModified = f.Clock.UtcNow };
        f.Server.Seed(calendar + "other.ics", f.Serialize(f.Source, different));
        await sync.ConnectAsync("Another server", "https://other.example/", "synthetic", "other", ct);
        SyncRunResult run = await sync.SyncAllAsync(ct);
        Assert.Equal(SyncRunStatus.AttentionRequired, run.Status);
        Assert.Empty(run.Conflicts);
        Assert.Equal(original.Summary, (await f.Store.GetTaskAsync(original.Uid, ct))!.Summary);
        Assert.Equal(different.Summary, Assert.Single(f.Server.Tasks(calendar)).Summary);
        Assert.DoesNotContain(f.Server.Requests, r => r.Method is "PUT" or "DELETE");
    }

    [Theory]
    [InlineData("verified", true)]
    [InlineData("verified412", true)]
    [InlineData("no-marker", false)]
    [InlineData("wrong-marker", false)]
    [InlineData("wrong-url", false)]
    [InlineData("wrong-type", false)]
    [InlineData("no-tasks", false)]
    public async Task LostCreationReplyRequiresIndependentProofFromTheSameTaskCalendarOnRetry(string returned, bool verified)
    {
        var ct = TestContext.Current.CancellationToken;
        await using var f = await MoveTestFixture.CreateAsync();
        TodoList local = await f.Store.CreateListAsync("Private", cancellationToken: ct);
        await f.Store.CreateTaskAsync(new() { ListId = local.Id, Summary = "Still private" }, ct);
        f.Server.AfterWrite = (r, _) => r.Method == "MKCALENDAR" ? throw new HttpRequestException() : Task.CompletedTask;
        using var http = new HttpClient(f.Server, disposeHandler: false);
        using (var first = new CalDavSyncService(f.Store, f.Credentials, f.Clock, http))
            await Assert.ThrowsAsync<HttpRequestException>(() => first.SetListSyncEnabledAsync(f.SourceAccount, local, true, ct));
        f.Server.AfterWrite = null;
        await f.ReopenAsync();
        using var retry = new CalDavSyncService(f.Store, f.Credentials, f.Clock, http);
        await retry.SyncAllAsync(ct);
        XNamespace cal = "urn:ietf:params:xml:ns:caldav", dav = "DAV:";
        MoveServerRequest firstRequest = Assert.Single(f.Server.Requests, r => r.Method == "MKCALENDAR");
        string marker = XDocument.Parse(Encoding.UTF8.GetString(firstRequest.Payload!)).Descendants(cal + "calendar-description").Single().Value;
        const string prefix = "Created by Wintodo: ";
        Assert.StartsWith(prefix, marker);
        Assert.True(Guid.TryParse(marker[prefix.Length..], out Guid proof));
        Assert.DoesNotContain(proof.ToString(), firstRequest.Url);
        f.Server.RejectExistingWithPrecondition = returned == "verified412";
        f.Server.ChangePublicationProofResponse = response =>
        {
            switch (returned)
            {
                case "no-marker": response.Descendants(cal + "calendar-description").Remove(); break;
                case "wrong-marker": response.Descendants(cal + "calendar-description").Single().Value = prefix + Guid.NewGuid(); break;
                case "wrong-url": response.Element(dav + "href")!.Value += "other/"; break;
                case "wrong-type": response.Descendants(cal + "calendar").Remove(); break;
                case "no-tasks": response.Descendants(cal + "comp").Single().SetAttributeValue("name", "VEVENT"); break;
            }
        };
        if (verified)
        {
            await retry.SetListSyncEnabledAsync(f.SourceAccount, local, true, ct);
            Assert.Equal(SyncRunStatus.Success, (await retry.SyncAllAsync(ct)).Status);
            Assert.Equal("Still private", Assert.Single(f.Server.Tasks(firstRequest.Url)).Summary);
            Assert.Equal(0, (await retry.SyncAllAsync(ct)).PushedCount);
            Assert.Single(f.Server.Requests, r => r.Method == "PUT");
        }
        else
        {
            CalendarPublicationNeedsReviewException review = await Assert.ThrowsAsync<CalendarPublicationNeedsReviewException>(
                () => retry.SetListSyncEnabledAsync(f.SourceAccount, local, true, ct));
            Assert.Equal(firstRequest.Url, review.CalendarUrl.AbsoluteUri);
            Assert.Null((await f.Store.GetListsAsync(ct)).Single(l => l.Id == local.Id).AccountId);
            Assert.DoesNotContain(f.Server.Requests, r => r.Method is "PUT" or "DELETE");
        }
        var attempts = f.Server.Requests.Where(r => r.Method == "MKCALENDAR").ToArray();
        Assert.Equal(2, attempts.Length);
        Assert.All(attempts, r => { Assert.Equal(firstRequest.Url, r.Url); Assert.Equal("*", r.IfNoneMatch); });
    }

    [Fact]
    public async Task RemotelyDeletedCleanListIsRemovedWhileDirtyListIsDetachedLocally()
    {
        var ct = TestContext.Current.CancellationToken;
        await using var f = await MoveTestFixture.CreateAsync();
        string cleanUrl = f.SourceAccount.HomeSetUrl + "clean-list/";
        string dirtyUrl = f.SourceAccount.HomeSetUrl + "dirty-list/";
        f.Server.AddCollection(cleanUrl, "Clean");
        f.Server.AddCollection(dirtyUrl, "Dirty");

        using var http = new HttpClient(f.Server, disposeHandler: false);
        using var sync = new CalDavSyncService(f.Store, f.Credentials, f.Clock, http);
        Assert.Equal(SyncRunStatus.Success, (await sync.SyncAllAsync(ct)).Status);

        TodoList clean = Assert.Single(await f.Store.GetListsAsync(ct), l => l.RemoteUrl == cleanUrl);
        TodoList dirty = Assert.Single(await f.Store.GetListsAsync(ct), l => l.RemoteUrl == dirtyUrl);
        await f.Store.CreateTaskAsync(new() { ListId = dirty.Id, Summary = "Keep offline edit" }, ct);

        // Another device deletes both custom lists on the server.
        f.Server.RemoveCollection(cleanUrl);
        f.Server.RemoveCollection(dirtyUrl);
        await f.Store.CreateTaskAsync(new() { ListId = f.Source.Id, Summary = "Still syncs" }, ct);

        SyncRunResult run = await sync.SyncAllAsync(ct);
        Assert.Equal(SyncRunStatus.Success, run.Status);
        Assert.Null(run.ServerStatusCode);

        IReadOnlyList<TodoList> lists = await f.Store.GetListsAsync(ct);
        Assert.DoesNotContain(lists, l => l.Id == clean.Id);
        TodoList preserved = Assert.Single(lists, l => l.Id == dirty.Id);
        Assert.Null(preserved.AccountId);
        Assert.Null(preserved.RemoteUrl);
        Assert.Equal("Keep offline edit", Assert.Single(await f.Store.GetTasksAsync(ListQuery.ForList(dirty.Id), ct)).Summary);
        Assert.Contains(f.Server.Tasks(f.Source.RemoteUrl!), t => t.Summary == "Still syncs");
    }

    [Fact]
    public async Task RefusedCollectionDeleteReportsMethodNotAllowedWithoutBlockingOtherLists()
    {
        var ct = TestContext.Current.CancellationToken;
        await using var f = await MoveTestFixture.CreateAsync();
        string extraUrl = f.SourceAccount.HomeSetUrl + "extra/";
        f.Server.AddCollection(extraUrl, "Extra");

        using var http = new HttpClient(f.Server, disposeHandler: false);
        using var sync = new CalDavSyncService(f.Store, f.Credentials, f.Clock, http);
        Assert.Equal(SyncRunStatus.Success, (await sync.SyncAllAsync(ct)).Status);

        TodoList extra = Assert.Single(await f.Store.GetListsAsync(ct), l => l.RemoteUrl == extraUrl);
        await f.Store.DeleteListAsync(extra.Id, ct);
        await f.Store.CreateTaskAsync(new() { ListId = f.Source.Id, Summary = "Unrelated upload" }, ct);
        f.Server.RefuseCollectionDeletes = true;

        SyncRunResult refused = await sync.SyncAllAsync(ct);
        Assert.Equal(SyncRunStatus.Error, refused.Status);
        Assert.Equal(System.Net.HttpStatusCode.MethodNotAllowed, refused.ServerStatusCode);
        Assert.Contains(f.Server.Tasks(f.Source.RemoteUrl!), t => t.Summary == "Unrelated upload");

        // Once the server supports collection DELETE, the queued delete succeeds cleanly.
        f.Server.RefuseCollectionDeletes = false;
        SyncRunResult cleared = await sync.SyncAllAsync(ct);
        Assert.Equal(SyncRunStatus.Success, cleared.Status);
        Assert.Null(cleared.ServerStatusCode);
    }
}
