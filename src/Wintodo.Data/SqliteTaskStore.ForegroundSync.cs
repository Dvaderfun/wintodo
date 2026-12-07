using Microsoft.Data.Sqlite;

namespace Wintodo.Data;

public sealed partial class SqliteTaskStore
{
    public Task<IReadOnlySet<string>> GetKnownCollectionUrlsAsync(long accountId, CancellationToken cancellationToken = default) =>
        ExecuteReadAsync<IReadOnlySet<string>>(connection =>
        {
            using var query = connection.CreateCommand();
            query.CommandText = "SELECT remote_url FROM lists WHERE account_id=@account AND remote_url IS NOT NULL";
            query.Parameters.AddWithValue("@account", accountId);
            using var rows = query.ExecuteReader();
            var urls = new HashSet<string>(StringComparer.Ordinal);
            while (rows.Read()) urls.Add(rows.GetString(0));
            return urls;
        }, cancellationToken);

    public Task<IReadOnlySet<long>> GetPendingSyncListIdsAsync(long accountId, CancellationToken cancellationToken = default) =>
        ExecuteReadAsync<IReadOnlySet<long>>(connection =>
        {
            using SqliteCommand command = connection.CreateCommand();
            command.CommandText = """
                SELECT DISTINCT t.list_id FROM tasks t JOIN lists l ON t.list_id=l.id
                  WHERE l.account_id=@account AND t.is_dirty=1
                UNION SELECT l.id FROM change_log c JOIN lists l ON c.entity_uid=l.uid
                  WHERE c.synced=0 AND c.entity_type=1 AND l.account_id=@account
                UNION SELECT source_list_id FROM task_move_outbox WHERE source_account_id=@account
                UNION SELECT destination_list_id FROM task_move_outbox WHERE destination_account_id=@account
                """;
            command.Parameters.AddWithValue("@account", accountId);
            using var rows = command.ExecuteReader();
            var ids = new HashSet<long>();
            while (rows.Read()) ids.Add(rows.GetInt64(0));
            return ids;
        }, cancellationToken);
}
