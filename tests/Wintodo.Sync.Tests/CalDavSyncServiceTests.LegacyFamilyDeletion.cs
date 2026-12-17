using Microsoft.Data.Sqlite;
using Wintodo.Core.Models;
using Wintodo.Core.Services;
using Wintodo.Data;

namespace Wintodo.Sync.Tests;

public sealed partial class CalDavSyncServiceTests
{
    [Theory]
    [InlineData(SyncConflictChoice.KeepTheirs, false)]
    [InlineData(SyncConflictChoice.KeepMine, false)]
    [InlineData(SyncConflictChoice.KeepMine, true)]
    [InlineData(SyncConflictChoice.KeepBoth, false)]
    [InlineData(SyncConflictChoice.KeepBoth, true)]
    public async Task LegacyParentOnlyDeletionRequiresAChoiceBeforeDeletingAnyStep(SyncConflictChoice choice, bool peerDeletesParent)
    {
        var ct = TestContext.Current.CancellationToken;
        await using MoveTestFixture f = await MoveTestFixture.CreateAsync();
        TodoTask parent = await f.SeedAsync();
        TodoTask step = await f.SeedAsync("legacy-step", parent.Uid, "step.ics");
        string path = Path.Combine(Path.GetDirectoryName(f.DatabasePath)!, "v7.db");
        await SeedLegacyDeleteAsync(path, parent, step, ct);
        await using (var first = new SqliteTaskStore(path, f.Clock))
        {
            await first.InitializeAsync(ct);
            Assert.True(File.Exists(path + ".bak-8"));
            Account source = f.SourceAccount;
            Account account = await first.SaveAccountAsync(new Account
            {
                DisplayName = source.DisplayName, ServerUrl = source.ServerUrl, Username = source.Username,
                CredentialKey = source.CredentialKey, PrincipalUrl = source.PrincipalUrl, HomeSetUrl = source.HomeSetUrl,
            }, ct);
            await first.SetListSyncMetadataAsync(1, account.Id, f.Source.RemoteUrl, null, null, true, ct);
            using var http = new HttpClient(f.Server, disposeHandler: false);
            using var sync = new CalDavSyncService(first, f.Credentials, f.Clock, http);
            Assert.Single((await sync.SyncAllAsync(ct)).Conflicts);
        }

        await using var store = new SqliteTaskStore(path, f.Clock);
        await store.InitializeAsync(ct);
        using var client = new HttpClient(f.Server, disposeHandler: false);
        using var service = new CalDavSyncService(store, f.Credentials, f.Clock, client);
        SyncConflict conflict = Assert.Single((await service.SyncAllAsync(ct)).Conflicts);
        Assert.Equal(parent.Uid, conflict.LocalTask.Uid);
        Assert.True(conflict.LocalTask.IsDeleted);
        Assert.Contains(conflict.LocalFamily, t => t.Uid == step.Uid && t.Summary == "Newer local edit");
        Assert.DoesNotContain(f.Server.Requests, request => request.Method is "PUT" or "DELETE");

        // An explicit decision cannot authorize an edit made after the chooser was shown.
        await store.RenameTaskAsync(step.Uid, "Latest edit", ct);
        await service.ResolveConflictAsync(conflict, choice, ct);
        conflict = Assert.Single((await service.SyncAllAsync(ct)).Conflicts);
        Assert.Equal("Latest edit", (await store.GetTaskAsync(step.Uid, ct))!.Summary);
        if (peerDeletesParent)
        {
            f.Server.Remove(parent.RemoteHref!);
            await service.ResolveConflictAsync(conflict, choice, ct);
            conflict = Assert.Single((await service.SyncAllAsync(ct)).Conflicts);
            Assert.True(conflict.RemoteDeleted);
            Assert.DoesNotContain(f.Server.Requests, r => r.Method == "DELETE");
        }
        await service.ResolveConflictAsync(conflict, choice, ct);
        Assert.Equal(SyncRunStatus.Success, (await service.SyncAllAsync(ct)).Status);
        if (choice == SyncConflictChoice.KeepMine)
        {
            var writes = f.Server.Requests.Where(r => r.Method == "DELETE").Select(r => ((string?)r.Url, r.IfMatch));
            if (peerDeletesParent) Assert.Equal([(step.RemoteHref, step.RemoteETag)], writes);
            else Assert.Equal([(step.RemoteHref, step.RemoteETag), (parent.RemoteHref, parent.RemoteETag)], writes);
            Assert.Empty(f.Server.Tasks(f.Source.RemoteUrl!));
            await store.RestoreTaskAsync(parent.Uid, ct);
            Assert.Equal(SyncRunStatus.Success, (await service.SyncAllAsync(ct)).Status);
        }
        else Assert.DoesNotContain(f.Server.Requests, r => r.Method == "DELETE");
        if (choice == SyncConflictChoice.KeepBoth && peerDeletesParent) Assert.Null(await store.GetTaskAsync(parent.Uid, ct));
        else Assert.NotNull(await store.GetTaskAsync(parent.Uid, ct));
        Assert.Equal("Latest edit", (await store.GetTaskAsync(step.Uid, ct))!.Summary);
        Assert.Null(await store.GetTaskAsync("already-deleted", ct));
        var remoteTasks = f.Server.Tasks(f.Source.RemoteUrl!);
        if (choice == SyncConflictChoice.KeepBoth)
        {
            TodoTask copy = Assert.Single(remoteTasks, t => t.ParentUid is null && t.Uid != parent.Uid);
            Assert.Equal("Latest edit", Assert.Single(remoteTasks, t => t.ParentUid == copy.Uid).Summary);
        }
        if (!peerDeletesParent || choice != SyncConflictChoice.KeepBoth)
            Assert.Equal("Latest edit", Assert.Single(remoteTasks, t => t.ParentUid == parent.Uid).Summary);
    }

    private static async Task SeedLegacyDeleteAsync(string path, TodoTask parent, TodoTask step, CancellationToken ct)
    {
        await using var db = new SqliteConnection(new SqliteConnectionStringBuilder { DataSource = path, Pooling = false }.ToString());
        await db.OpenAsync(ct);
        var assembly = typeof(SqliteTaskStore).Assembly;
        foreach (string script in assembly.GetManifestResourceNames()
                     .Where(n => n.StartsWith("Wintodo.Data.Migrations.", StringComparison.Ordinal))
                     .Order(StringComparer.Ordinal).Take(7))
        {
            using var reader = new StreamReader(assembly.GetManifestResourceStream(script)!);
            using var migration = db.CreateCommand();
            migration.CommandText = await reader.ReadToEndAsync(ct);
            await migration.ExecuteNonQueryAsync(ct);
        }
        using var seed = db.CreateCommand();
        seed.CommandText = """
            INSERT INTO lists(id,uid,display_name,sort_order,created_utc,modified_utc)
            VALUES(1,'legacy-list','Legacy',1,@now,@now);
            INSERT INTO tasks(uid,parent_uid,list_id,summary,sort_order,created_utc,modified_utc,sequence,is_dirty,is_deleted,remote_href,remote_etag)
            VALUES(@parent,NULL,1,'Parent',1,@now,@now,5,1,1,@parentHref,@parentTag),
                  (@step,@parent,1,'Newer local edit',1,@now,@now,5,1,0,@stepHref,@stepTag),
                  ('already-deleted',@parent,1,'Older step',2,@now,@now,6,0,1,NULL,NULL);
            INSERT INTO change_log(entity_type,entity_uid,operation,changed_utc,synced)
            VALUES(0,@parent,2,@now,0),(0,@step,1,@now,0);
            """;
        seed.Parameters.AddWithValue("@now", "2026-11-08T12:00:00.0000000Z");
        seed.Parameters.AddWithValue("@parent", parent.Uid);
        seed.Parameters.AddWithValue("@step", step.Uid);
        seed.Parameters.AddWithValue("@parentHref", parent.RemoteHref!);
        seed.Parameters.AddWithValue("@parentTag", parent.RemoteETag!);
        seed.Parameters.AddWithValue("@stepHref", step.RemoteHref!);
        seed.Parameters.AddWithValue("@stepTag", step.RemoteETag!);
        await seed.ExecuteNonQueryAsync(ct);
    }
}
