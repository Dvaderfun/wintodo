using Wintodo.Core.Models;

namespace Wintodo.Sync.Tests;

public sealed partial class CalDavSyncServiceTests
{
    [Fact]
    public async Task ReportedDeletionChecksLiveParentAndStepBeforeAdvancingCursorAfterRestart()
    {
        var ct = TestContext.Current.CancellationToken;
        await using MoveTestFixture f = await MoveTestFixture.CreateAsync();
        f.Server.PreferDeleteInDelta = true; // Nextcloud 33 groups one token interval by MAX(operation).
        TodoTask parent = await f.SeedAsync();
        TodoTask step = await f.SeedAsync("step", parent.Uid, "step.ics");
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        await f.Store.DeleteTaskAsync(parent.Uid, ct);
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        Assert.Empty(f.Server.Tasks(f.Source.RemoteUrl!));
        string? previous = (await f.Store.GetSyncListsAsync(f.SourceAccount.Id, cancellationToken: ct))
            .Single(l => l.Id == f.Source.Id).SyncToken;
        Assert.NotNull(previous);
        // Android recreates the same two resources before Windows sees the deletion events.
        step.Summary = "Edited on phone";
        string parentTag = f.Server.Seed(parent.RemoteHref!, f.Serialize(f.Source, parent));
        string stepTag = f.Server.Seed(step.RemoteHref!, f.Serialize(f.Source, step));
        string trashHref = f.Source.RemoteUrl + "step-deleted.ics";
        f.Server.Seed(trashHref, f.Serialize(f.Source, step));
        f.Server.Remove(trashHref); // Nextcloud also reports a gone trash href unknown to this client.
        await f.ReopenAsync();
        f.Server.Requests.Clear();
        f.Server.BeforeRequest = (r, _) =>
        {
            if (r.Method == "GET" && r.Url == parent.RemoteHref) throw new HttpRequestException("Interrupted verification");
            return Task.CompletedTask;
        };
        Assert.Equal(SyncRunStatus.Offline, (await f.SyncAsync()).Status);
        Assert.Equal(previous, (await f.Store.GetSyncListsAsync(f.SourceAccount.Id, cancellationToken: ct))
            .Single(l => l.Id == f.Source.Id).SyncToken);
        Assert.Null(await f.Store.GetTaskAsync(parent.Uid, ct));
        Assert.Null(await f.Store.GetTaskAsync(step.Uid, ct));
        await f.ReopenAsync();
        f.Server.BeforeRequest = null;
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        Assert.Equal(parentTag, (await f.Store.GetTaskAsync(parent.Uid, ct))!.RemoteETag);
        TodoTask restored = (await f.Store.GetTaskAsync(step.Uid, ct))!;
        Assert.Equal(parent.Uid, restored.ParentUid);
        Assert.Equal("Edited on phone", restored.Summary);
        Assert.Equal(stepTag, restored.RemoteETag);
        Assert.Contains(f.Server.Requests, r => r.Method == "GET" && r.Url == trashHref);
        Assert.DoesNotContain(f.Server.Requests, r => r.Method is "PUT" or "DELETE");
        Assert.Equal(0, (await f.SyncAsync()).PulledCount);

        // An actual removal still propagates when the resource GET agrees with the report.
        f.Server.Remove(step.RemoteHref!);
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        Assert.Null(await f.Store.GetTaskAsync(step.Uid, ct));
        Assert.NotNull(await f.Store.GetTaskAsync(parent.Uid, ct));
    }
}
