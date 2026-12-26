using Wintodo.Core.Models;
using Wintodo.Core.Services;

namespace Wintodo.Sync.Tests;

public sealed partial class CalDavSyncServiceTests
{
    [Theory]
    [InlineData(SyncConflictChoice.KeepMine)]
    [InlineData(SyncConflictChoice.KeepTheirs)]
    public async Task FamilyDeleteStepPreconditionFailureRetainsParentThroughRestartAndExplicitChoice(SyncConflictChoice choice)
    {
        var ct = TestContext.Current.CancellationToken;
        await using MoveTestFixture f = await MoveTestFixture.CreateAsync();
        TodoTask parent = await f.SeedAsync();
        TodoTask step = await f.SeedAsync("step", parent.Uid, "step.ics");
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        await f.Store.DeleteTaskAsync(parent.Uid, ct);
        f.Server.BeforeRequest = (r, _) =>
        {
            if (r.Method == "DELETE" && r.Url == step.RemoteHref)
            {
                step.Summary = "Edited by second client";
                step.Sequence++;
                f.Server.Seed(r.Url, f.Serialize(f.Source, step));
                f.Server.BeforeRequest = null;
            }
            return Task.CompletedTask;
        };
        Assert.Single((await f.SyncAsync()).Conflicts);
        Assert.True(f.Server.Contains(parent.RemoteHref!));
        await f.ReopenAsync();
        SyncConflict conflict = Assert.Single((await f.SyncAsync()).Conflicts);
        Assert.Equal(step.Uid, conflict.LocalTask.Uid);
        Assert.DoesNotContain(f.Server.Requests, r => r.Method == "DELETE" && r.Url == parent.RemoteHref);
        Assert.Contains(await f.Store.GetPendingSyncChangesAsync(f.SourceAccount.Id, ct), c => c.EntityUid == parent.Uid);
        await f.ResolveAsync(conflict, choice);
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        var server = f.Server.Tasks(f.Source.RemoteUrl!);
        if (choice == SyncConflictChoice.KeepMine) Assert.Empty(server);
        else
        {
            Assert.Equal(2, server.Count);
            Assert.Equal("Edited by second client", server.Single(t => t.ParentUid == parent.Uid).Summary);
            Assert.NotNull(await f.Store.GetTaskAsync(parent.Uid, ct));
            Assert.Equal(parent.Uid, (await f.Store.GetTaskAsync(step.Uid, ct))!.ParentUid);
        }
        Assert.Empty(await f.Store.GetPendingSyncChangesAsync(f.SourceAccount.Id, ct));
    }

    [Fact]
    public async Task FamilyDeleteNeverOffersToOverwriteAForeignReplacementAtTheStepHref()
    {
        var ct = TestContext.Current.CancellationToken;
        await using MoveTestFixture f = await MoveTestFixture.CreateAsync();
        TodoTask parent = await f.SeedAsync();
        TodoTask step = await f.SeedAsync("step", parent.Uid, "step.ics");
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        await f.Store.DeleteTaskAsync(parent.Uid, ct);
        var foreign = new TodoTask { Uid = "someone-else", Summary = "Replacement", ParentUid = parent.Uid };
        string tag = f.Server.Seed(step.RemoteHref!, f.Serialize(f.Source, foreign));
        for (int i = 0; i < 2; i++)
        {
            SyncRunResult result = await f.SyncAsync();
            Assert.Equal(SyncRunStatus.AttentionRequired, result.Status);
            Assert.Empty(result.Conflicts);
            Assert.Equal(tag, f.Server.ETag(step.RemoteHref!));
            Assert.True(f.Server.Contains(parent.RemoteHref!));
            await f.ReopenAsync();
        }
    }

    [Fact]
    public async Task FamilyUndoDuringChildDeleteKeepsParentAndLaterStepEdit()
    {
        var ct = TestContext.Current.CancellationToken;
        await using MoveTestFixture f = await MoveTestFixture.CreateAsync();
        TodoTask parent = await f.SeedAsync();
        TodoTask step = await f.SeedAsync("step", parent.Uid, "step.ics");
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        await f.Store.DeleteTaskAsync(parent.Uid, ct);
        f.Server.AfterWrite = async (r, token) =>
        {
            if (r.Method == "DELETE" && r.Url == step.RemoteHref)
            {
                f.Server.AfterWrite = null;
                await f.Store.RestoreTaskAsync(parent.Uid, token);
                await f.Store.RenameTaskAsync(step.Uid, "Later edit", token);
            }
        };
        await f.SyncAsync();
        Assert.DoesNotContain(f.Server.Requests, r => r.Method == "DELETE" && r.Url == parent.RemoteHref);
        await f.ReopenAsync();
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        Assert.Equal("Later edit", f.Server.Tasks(f.Source.RemoteUrl!).Single(t => t.ParentUid == parent.Uid).Summary);
        Assert.Empty(await f.Store.GetPendingSyncChangesAsync(f.SourceAccount.Id, ct));
    }

    [Theory]
    [InlineData(false)]
    [InlineData(true)]
    public async Task DeletingTaskFamilyRemovesConditionalResourcesAndUndoRestoresOnlyItsMembers(bool batch)
    {
        var ct = TestContext.Current.CancellationToken;
        await using MoveTestFixture f = await MoveTestFixture.CreateAsync();
        TodoTask parent = await f.SeedAsync();
        TodoTask child = await f.SeedAsync("step", parent.Uid, "step.ics");
        TodoTask old = await f.SeedAsync("removed", parent.Uid, "removed.ics");
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        await f.Store.DeleteTaskAsync(old.Uid, ct);
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        // Consume the prior removal before observing this family's tombstones.
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        IReadOnlyList<TaskUndoState> undo = await f.Store.CaptureTaskUndoAsync(
            batch ? [child.Uid,parent.Uid] : [parent.Uid], TaskUndoFields.Deleted, ct);
        if (batch) await f.Store.ApplyTaskBatchAsync([child.Uid,parent.Uid,child.Uid], TaskBatchAction.Delete, ct);
        else await f.Store.DeleteTaskAsync(parent.Uid, ct);
        Assert.Null(await f.Store.GetTaskAsync(child.Uid, ct));
        Assert.Equal([child.Uid,parent.Uid], (await f.Store.GetPendingSyncChangesAsync(f.SourceAccount.Id, ct))
            .Select(c => c.EntityUid));
        await f.ReopenAsync();
        f.Server.Requests.Clear();
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        Assert.Empty(f.Server.Tasks(f.Source.RemoteUrl!));
        Assert.Equal([(child.RemoteHref,child.RemoteETag),(parent.RemoteHref,parent.RemoteETag)],
            f.Server.Requests.Where(r => r.Method == "DELETE").Select(r => ((string?)r.Url,r.IfMatch)));
        Assert.Empty(await f.Store.GetPendingSyncChangesAsync(f.SourceAccount.Id, ct));
        await f.ReopenAsync();
        if (batch) await f.Store.RestoreTaskFieldsAsync(undo, ct);
        else await f.Store.RestoreTaskAsync(parent.Uid, ct);
        Assert.Null(await f.Store.GetTaskAsync(old.Uid, ct));
        f.Server.Requests.Clear();
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        Assert.Equal([parent.RemoteHref,child.RemoteHref],
            f.Server.Requests.Where(r => r.Method == "PUT" && r.IfNoneMatch == "*").Select(r => r.Url));
        var restored = f.Server.Tasks(f.Source.RemoteUrl!);
        Assert.Equal(2, restored.Count);
        Assert.Equal(parent.Uid, restored.Single(t => t.Uid == child.Uid).ParentUid);
        Assert.Empty(await f.Store.GetPendingSyncChangesAsync(f.SourceAccount.Id, ct));
    }
}
