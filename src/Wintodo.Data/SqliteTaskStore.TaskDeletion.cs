using Microsoft.Data.Sqlite;
using Wintodo.Core.Models;
using Wintodo.Data.Mapping;

namespace Wintodo.Data;

public sealed partial class SqliteTaskStore
{
    public Task<bool> IsRestoringAcknowledgedDeletionAsync(string uid, string href, CancellationToken cancellationToken = default)
        => ExecuteReadAsync(db =>
        {
            using SqliteCommand cmd = db.CreateCommand();
            cmd.CommandText = """
                SELECT 1 FROM tasks WHERE uid=@uid AND remote_href=@href AND remote_etag IS NULL AND is_dirty=1 AND is_deleted=0
                AND (SELECT operation FROM change_log WHERE entity_type=@task AND entity_uid=@uid AND synced=1 ORDER BY id DESC LIMIT 1)=@delete;
                """;
            cmd.Parameters.AddWithValue("@uid", uid);
            cmd.Parameters.AddWithValue("@href", href);
            cmd.Parameters.AddWithValue("@task", TaskEntityType);
            cmd.Parameters.AddWithValue("@delete", (int)ChangeOperation.Delete);
            return cmd.ExecuteScalar() is not null;
        }, cancellationToken);

    public Task<bool> CanPushTaskDeletionAsync(TodoTask expected, CancellationToken cancellationToken = default)
    {
        ArgumentNullException.ThrowIfNull(expected);
        return ExecuteReadAsync(db =>
        {
            using SqliteCommand cmd = db.CreateCommand();
            cmd.CommandText = """
                SELECT 1 FROM tasks t WHERE t.uid=@uid AND t.is_deleted=1 AND t.sequence=@seq AND t.list_id=@list
                    AND t.remote_href IS @href AND t.remote_etag IS @tag AND NOT EXISTS
                    (SELECT 1 FROM tasks c WHERE c.parent_uid=t.uid AND c.list_id=t.list_id
                     AND (c.is_deleted=0 OR c.remote_etag IS NOT NULL OR c.is_dirty=1));
                """;
            cmd.Parameters.AddWithValue("@uid", expected.Uid);
            cmd.Parameters.AddWithValue("@seq", expected.Sequence);
            cmd.Parameters.AddWithValue("@list", expected.ListId);
            AddParameter(cmd,"@href",expected.RemoteHref);
            AddParameter(cmd,"@tag",expected.RemoteETag);
            return cmd.ExecuteScalar() is not null;
        }, cancellationToken);
    }

    private void SetFamilyDeletion(SqliteConnection db, SqliteTransaction tx, WriteContext context,
        TodoTask task, bool deleted)
    {
        if (task.IsDeleted == deleted)
        {
            // A conflict choice may already have revived just the parent for one kept step.
            if (!deleted && task.ParentUid is null) RestoreDeletedSteps(db, tx, context, task);
            return;
        }
        if (!deleted) GetListUid(db, tx, task.ListId);
        if (deleted && task.ParentUid is null)
        {
            using SqliteCommand remember = db.CreateCommand();
            remember.Transaction = tx;
            remember.CommandText = "DELETE FROM task_deleted_steps WHERE parent_uid = @uid;";
            remember.Parameters.AddWithValue("@uid", task.Uid);
            remember.ExecuteNonQuery();
            DeleteLiveSteps(db, tx, context, task, task.Sequence + 1);
        }

        SetDeletionRow(db, tx, context, task.ListId, task.Uid, deleted);
        if (!deleted && task.ParentUid is null)
        {
            RestoreDeletedSteps(db, tx, context, task);
            QueueRestoredSteps(db, tx, context, task.Uid);
        }
    }

    private void DeleteLiveSteps(SqliteConnection db, SqliteTransaction tx, WriteContext context,
        TodoTask parent, int deletionSequence)
    {
        using SqliteCommand remember = db.CreateCommand();
        remember.Transaction = tx;
        remember.CommandText = """
            INSERT INTO task_deleted_steps(parent_uid,step_uid,deletion_sequence,parent_sequence)
            SELECT @uid,uid,sequence+1,@parentSeq FROM tasks WHERE list_id=@list AND parent_uid=@uid AND is_deleted=0
            ON CONFLICT(parent_uid,step_uid) DO UPDATE SET
                deletion_sequence=excluded.deletion_sequence,parent_sequence=excluded.parent_sequence;
            """;
        remember.Parameters.AddWithValue("@uid", parent.Uid);
        remember.Parameters.AddWithValue("@list", parent.ListId);
        remember.Parameters.AddWithValue("@parentSeq", deletionSequence);
        remember.ExecuteNonQuery();
        foreach (string child in FamilyDeletionMembers(db, tx, parent, restoring: false))
            SetDeletionRow(db, tx, context, parent.ListId, child, deleted: true);
    }

    private bool RetainParentForKeptStep(SqliteConnection db, SqliteTransaction tx, WriteContext context,
        TodoTask step, string parentUid, long listId)
    {
        TodoTask? parent = ReadTaskByUid(db, tx, parentUid, includeDeleted: true);
        if (parent is null || parent.ParentUid is not null || parent.ListId != listId) return false;
        if (!parent.IsDeleted) return true;
        if (step.ParentUid != parentUid || step.ListId != listId || HasTaskMove(db, tx, parentUid)) return false;
        using SqliteCommand match = db.CreateCommand();
        match.Transaction = tx;
        match.CommandText = """
            SELECT 1 FROM task_deleted_steps WHERE parent_uid=@parent AND step_uid=@step
                AND parent_sequence=@parentSeq AND deletion_sequence=@stepSeq;
            """;
        match.Parameters.AddWithValue("@parent", parentUid);
        match.Parameters.AddWithValue("@step", step.Uid);
        match.Parameters.AddWithValue("@parentSeq", parent.Sequence);
        match.Parameters.AddWithValue("@stepSeq", step.Sequence);
        if (match.ExecuteScalar() is null) return false;
        // Keeping one step needs a live parent, but does not choose other siblings or
        // authorize overwriting a newer parent ETag. Its own revision syncs conditionally.
        SetDeletionRow(db, tx, context, listId, parentUid, deleted: false);
        return true;
    }

    private void RestoreDeletedSteps(SqliteConnection db, SqliteTransaction tx, WriteContext context, TodoTask parent)
    {
        foreach (string child in FamilyDeletionMembers(db, tx, parent, restoring: true))
            SetDeletionRow(db, tx, context, parent.ListId, child, deleted: false);
        using SqliteCommand clear = db.CreateCommand();
        clear.Transaction = tx;
        clear.CommandText = "DELETE FROM task_deleted_steps WHERE parent_uid=@uid;";
        clear.Parameters.AddWithValue("@uid", parent.Uid);
        clear.ExecuteNonQuery();
    }

    private static List<string> FamilyDeletionMembers(SqliteConnection db, SqliteTransaction tx,
        TodoTask parent, bool restoring)
    {
        using SqliteCommand command = db.CreateCommand();
        command.Transaction = tx;
        command.CommandText = """
            SELECT t.uid FROM task_deleted_steps d JOIN tasks t ON t.uid=d.step_uid
            WHERE d.parent_uid=@uid AND t.parent_uid=@uid AND t.list_id=@list AND t.is_deleted=@restoring
              AND (NOT @restoring OR (t.sequence=d.deletion_sequence AND t.remote_delete_state=0))
            ORDER BY t.id;
            """;
        command.Parameters.AddWithValue("@uid", parent.Uid);
        command.Parameters.AddWithValue("@list", parent.ListId);
        command.Parameters.AddWithValue("@restoring", restoring);
        using SqliteDataReader reader = command.ExecuteReader();
        var members = new List<string>();
        while (reader.Read()) members.Add(reader.GetString(0));
        return members;
    }

    private void SetDeletionRow(SqliteConnection db, SqliteTransaction tx, WriteContext context,
        long listId, string uid, bool deleted)
    {
        using SqliteCommand command = db.CreateCommand();
        command.Transaction = tx;
        command.CommandText = """
            UPDATE tasks SET is_deleted=@deleted,is_dirty=1,remote_delete_state=0,
                modified_utc=@now,sequence=sequence+1 WHERE uid=@uid;
            """;
        command.Parameters.AddWithValue("@deleted", deleted);
        command.Parameters.AddWithValue("@now", SqliteMapper.FormatInstant(_clock.UtcNow));
        command.Parameters.AddWithValue("@uid", uid);
        command.ExecuteNonQuery();
        LogChange(db, tx, TaskEntityType, uid, deleted ? ChangeOperation.Delete : ChangeOperation.Update);
        context.AddTask(listId, uid);
    }
}
