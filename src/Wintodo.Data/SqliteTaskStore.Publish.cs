using Microsoft.Data.Sqlite;
using Wintodo.Core.Models;
using Wintodo.Data.Mapping;

namespace Wintodo.Data;

public sealed partial class SqliteTaskStore
{
    public Task<CalendarPublication> ReserveCalendarPublicationAsync(long listId, long accountId, string suggestedUrl,
        CancellationToken cancellationToken = default)
    {
        ArgumentException.ThrowIfNullOrWhiteSpace(suggestedUrl);
        return ExecuteWriteAsync((connection, transaction, _) =>
        {
            GuardMoveObligations(connection, transaction, listId: listId);
            using SqliteCommand command = connection.CreateCommand();
            command.Transaction = transaction;
            command.CommandText = """
                INSERT INTO calendar_publications(list_id, username, principal_url, home_set_url, remote_url, proof)
                    SELECT l.id, a.username, a.principal_url, a.home_set_url, @url, @proof
                    FROM lists l JOIN accounts a ON a.id = @accountId
                    WHERE l.id = @listId AND l.account_id IS NULL AND l.remote_url IS NULL AND l.is_deleted = 0
                ON CONFLICT(list_id, username, principal_url, home_set_url) DO UPDATE SET remote_url = calendar_publications.remote_url
                RETURNING remote_url, proof;
                """;
            command.Parameters.AddWithValue("@listId", listId);
            command.Parameters.AddWithValue("@accountId", accountId);
            command.Parameters.AddWithValue("@url", suggestedUrl);
            command.Parameters.AddWithValue("@proof", Guid.NewGuid().ToString("D"));
            using SqliteDataReader reader = command.ExecuteReader();
            return reader.Read() ? new CalendarPublication(reader.GetString(0), reader.GetString(1))
                : throw new InvalidOperationException("The list is not available to publish.");
        }, cancellationToken);
    }

    public Task PublishLocalListAsync(long listId, long accountId, string remoteUrl,
        CancellationToken cancellationToken = default)
    {
        ArgumentException.ThrowIfNullOrWhiteSpace(remoteUrl);
        return ExecuteWriteAsync((connection, transaction, context) =>
        {
            GuardMoveObligations(connection, transaction, listId: listId);
            string uid = GetListUid(connection, transaction, listId);
            using SqliteCommand bind = connection.CreateCommand();
            bind.Transaction = transaction;
            bind.CommandText = """
                UPDATE lists SET account_id = @accountId, remote_url = @url, remote_ctag = NULL, sync_token = NULL
                WHERE id = @listId AND is_deleted = 0 AND account_id IS NULL AND remote_url IS NULL
                    AND EXISTS (SELECT 1 FROM calendar_publications p JOIN accounts a ON a.id = @accountId
                        WHERE p.list_id = @listId AND p.username = a.username AND p.principal_url = a.principal_url
                            AND p.home_set_url = a.home_set_url AND p.remote_url = @url)
                    AND NOT EXISTS (SELECT 1 FROM lists WHERE account_id = @accountId AND remote_url = @url);
                """;
            bind.Parameters.AddWithValue("@accountId", accountId);
            bind.Parameters.AddWithValue("@url", remoteUrl);
            bind.Parameters.AddWithValue("@listId", listId);
            if (bind.ExecuteNonQuery() != 1)
                throw new InvalidOperationException("The list or destination is already connected.");

            // The server has no prior version of these rows. Neither the old server's
            // acknowledgements nor its deletions authorize a write to this calendar.
            using SqliteCommand seed = connection.CreateCommand();
            seed.Transaction = transaction;
            seed.CommandText = """
                UPDATE change_log SET synced = 1 WHERE synced = 0 AND
                    ((entity_type = 1 AND entity_uid = @uid) OR
                     (entity_type = 0 AND entity_uid IN (SELECT uid FROM tasks WHERE list_id = @listId)));
                UPDATE tasks SET remote_href = NULL, remote_etag = NULL, remote_delete_state = 0,
                    is_dirty = (is_deleted = 0) WHERE list_id = @listId;
                INSERT INTO change_log(entity_type, entity_uid, operation, changed_utc)
                    SELECT 0, uid, 0, @now FROM tasks WHERE list_id = @listId AND is_deleted = 0 ORDER BY id;
                DELETE FROM settings WHERE key = @disabled;
                DELETE FROM calendar_publications WHERE list_id = @listId AND remote_url = @url
                    AND (username, principal_url, home_set_url) =
                        (SELECT username, principal_url, home_set_url FROM accounts WHERE id = @accountId);
                """;
            seed.Parameters.AddWithValue("@uid", uid);
            seed.Parameters.AddWithValue("@listId", listId);
            seed.Parameters.AddWithValue("@now", SqliteMapper.FormatInstant(_clock.UtcNow));
            seed.Parameters.AddWithValue("@disabled", GetListSyncDisabledKey(uid));
            seed.Parameters.AddWithValue("@accountId", accountId);
            seed.Parameters.AddWithValue("@url", remoteUrl);
            seed.ExecuteNonQuery();
            ForgetDisconnectedCalendar(connection, transaction, listId);
            context.AddList(listId);
        }, cancellationToken);
    }

    private static TodoList? ReadReservedPublication(SqliteConnection connection, SqliteTransaction transaction,
        long accountId, string remoteUrl)
    {
        using SqliteCommand command = connection.CreateCommand();
        command.Transaction = transaction;
        command.CommandText = $"""
            SELECT {ListColumns} FROM lists WHERE account_id IS NULL AND remote_url IS NULL AND id IN (
                SELECT p.list_id FROM calendar_publications p JOIN accounts a ON a.id = @accountId
                WHERE p.username = a.username AND p.principal_url = a.principal_url AND p.home_set_url = a.home_set_url
                    AND p.remote_url = @url);
            """;
        command.Parameters.AddWithValue("@accountId", accountId);
        command.Parameters.AddWithValue("@url", remoteUrl);
        using SqliteDataReader reader = command.ExecuteReader();
        return reader.Read() ? SqliteMapper.ReadList(reader) : null;
    }

    private static void RestoreCalendarRemovedWhileDisconnected(SqliteConnection connection, SqliteTransaction transaction,
        TodoList list)
    {
        using SqliteCommand check = connection.CreateCommand();
        check.Transaction = transaction;
        check.CommandText = "SELECT was_deleted FROM disconnected_calendars WHERE list_id = @listId;";
        check.Parameters.AddWithValue("@listId", list.Id);
        if (check.ExecuteScalar() is not 0L) return; // A pending deletion from before disconnect retains its intent.

        // Removing a list from this device after signing out did not authorize a
        // server deletion. Refresh its previously tracked tasks, not discarded drafts.
        using SqliteCommand restore = connection.CreateCommand();
        restore.Transaction = transaction;
        restore.CommandText = """
            UPDATE change_log SET synced = 1 WHERE synced = 0 AND ((entity_type = 1 AND entity_uid = @uid)
                OR (entity_type = 0 AND entity_uid IN (SELECT task_uid FROM list_deleted_tasks WHERE list_id = @listId)));
            UPDATE tasks SET is_deleted = (remote_href IS NULL), is_dirty = 0, remote_etag = NULL, remote_delete_state = 0
                WHERE list_id = @listId AND uid IN (SELECT task_uid FROM list_deleted_tasks WHERE list_id = @listId);
            DELETE FROM list_deleted_tasks WHERE list_id = @listId;
            UPDATE lists SET is_deleted = 0 WHERE id = @listId;
            """;
        restore.Parameters.AddWithValue("@listId", list.Id);
        restore.Parameters.AddWithValue("@uid", list.Uid);
        restore.ExecuteNonQuery();
        list.IsDeleted = false;
    }
}
