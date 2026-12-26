using Microsoft.Data.Sqlite;
using Wintodo.Core.Models;
using Wintodo.Data.Mapping;

namespace Wintodo.Data;

public sealed partial class SqliteTaskStore
{
    // Older clients published their built-in list as a new calendar. Only the publishing
    // device knows this: its persisted sticky row still owns that exact account binding.
    // Combine the two in the organizer while both are enabled, without changing either
    // calendar, its task UIDs, cursor, attachments or pending writes. A cold peer never
    // synthesizes a relationship from a title, server order or similar-looking URL.
    private sealed record CloudDefaultChoice(long Original, long Canonical, long AccountId,
        string Key, string Binding, bool Included, string RemoteUrl);

    private static CloudDefaultChoice? ReadCloudDefaultPair(SqliteConnection connection, SqliteTransaction? transaction = null)
        => ReadCloudDefaultChoices(connection, transaction, includedOnly: true).SingleOrDefault();

    private static void GuardGroupedList(SqliteConnection connection, SqliteTransaction transaction, long listId)
    {
        if (ReadCloudDefaultPair(connection, transaction) is { } pair && (pair.Canonical == listId || pair.Original == listId))
            throw new InvalidOperationException("Separate the calendars in sync settings before changing an underlying list.");
    }

    private static List<CloudDefaultChoice> ReadCloudDefaultChoices(SqliteConnection connection,
        SqliteTransaction? transaction = null, bool includedOnly = false)
    {
        using var command = connection.CreateCommand();
        command.Transaction = transaction;
        command.CommandText = """
            SELECT src.id, dst.id, a.id, 'sync.cloud.default.source.' || dst.uid,
                src.uid || char(10) || src.remote_url,
                CASE WHEN pref.value IS NULL THEN src.is_default ELSE pref.value = src.uid || char(10) || src.remote_url END AS included,
                src.remote_url
            FROM lists src
            JOIN accounts a ON src.account_id=a.id AND substr(a.credential_key,1,14)='Wintodo.Cloud.'
            JOIN lists dst ON dst.account_id=a.id AND dst.remote_url=a.home_set_url || 'tasks/'
            LEFT JOIN settings pref ON pref.key='sync.cloud.default.source.' || dst.uid
            WHERE (src.is_default=1 OR dst.is_default=1) AND src.is_deleted=0 AND dst.is_deleted=0 AND src.id<>dst.id
              AND (SELECT count(*) FROM lists WHERE is_default=1 AND is_deleted=0)=1 AND (@only=0 OR included)
              AND a.principal_url=a.home_set_url AND a.home_set_url=a.server_url || a.username || '/'
              AND substr(a.username,1,4)='acc_' AND length(a.username)=36 AND substr(a.username,5) NOT GLOB '*[^0-9a-f]*'
              AND substr(src.remote_url,1,length(a.home_set_url))=a.home_set_url
              AND length(src.remote_url)>length(a.home_set_url)+1 AND substr(src.remote_url,-1)='/'
              AND instr(rtrim(substr(src.remote_url,length(a.home_set_url)+1),'/'),'/')=0
              AND NOT EXISTS (SELECT 1 FROM settings WHERE value='true' AND key IN
                ('sync.list.' || src.uid || '.disabled','sync.list.' || dst.uid || '.disabled'));
            """;
        command.Parameters.AddWithValue("@only", includedOnly);
        using var row = command.ExecuteReader();
        var result = new List<CloudDefaultChoice>();
        while (row.Read()) result.Add(new(row.GetInt64(0), row.GetInt64(1), row.GetInt64(2),
            row.GetString(3), row.GetString(4), row.GetBoolean(5), row.GetString(6)));
        return result;
    }

    public Task SetCloudDefaultInclusionAsync(long accountId, long listId, bool included,
        CancellationToken cancellationToken = default, string? expectedRemoteUrl = null) => ExecuteWriteAsync((connection, transaction, context) =>
    {
        var choices = ReadCloudDefaultChoices(connection, transaction);
        var choice = choices.Find(c => c.AccountId == accountId && c.Original == listId)
            ?? throw new InvalidOperationException("Both calendars must be connected to the same Cloud account.");
        if (expectedRemoteUrl is not null && expectedRemoteUrl != choice.RemoteUrl)
            throw new InvalidOperationException("The selected calendar's address changed. Review the current list before grouping it.");
        if (choice.Included == included) return;
        if (included && choices.Exists(c => c.Included))
            throw new InvalidOperationException("Separate the previously included calendar first.");
        using var preference = connection.CreateCommand();
        preference.Transaction = transaction;
        preference.CommandText = UpsertSettingSql;
        preference.Parameters.AddWithValue("@key", choice.Key);
        preference.Parameters.AddWithValue("@value", included ? choice.Binding : "separate");
        preference.ExecuteNonQuery();
        context.AddList(choice.Original);
        context.AddList(choice.Canonical);
    }, cancellationToken);

    private static void ProjectCloudDefault(SqliteConnection connection, List<TodoList> lists)
    {
        var choices = ReadCloudDefaultChoices(connection);
        if (choices.Count == 0) return;
        var byId = lists.ToDictionary(l => l.Id);
        var pair = choices.SingleOrDefault(c => c.Included);
        foreach (var choice in choices)
        {
            if (!byId.TryGetValue(choice.Original, out var original)) continue;
            original.CanChooseCloudDefaultInclusion = pair is null || pair == choice;
            if (!choice.Included || !byId.TryGetValue(choice.Canonical, out var canonical)) continue;
            original.IsDefault = false;
            original.IncludedInCloudDefault = true;
            canonical.IsDefault = true;
            canonical.IncludedPublishedListId = original.Id;
        }
    }

    public Task<bool> JoinCloudDefaultAsync(long privateListId, long accountId, string canonicalUrl,
        CancellationToken cancellationToken = default) => ExecuteWriteAsync((connection, transaction, context) =>
    {
        var target = ReadListByRemoteUrl(connection, transaction, accountId, canonicalUrl);
        if (target is null || target.IsDeleted) throw new InvalidOperationException("The Cloud default is no longer available.");
        return ReconcileCloudDefault(connection, transaction, context, accountId, target, privateListId);
    }, cancellationToken);

    // Keep the established remote row and all its ETags, checkpoints, pending moves and
    // references. There is no DAV MOVE/DELETE in this operation or new list to create.
    private bool ReconcileCloudDefault(SqliteConnection connection, SqliteTransaction transaction, WriteContext context,
        long accountId, TodoList target, long? approvedPrivateListId)
    {
        using var lookup = connection.CreateCommand();
        lookup.Transaction = transaction;
        lookup.CommandText = """
            SELECT l.id FROM accounts a JOIN lists l ON l.is_default=1 AND l.is_deleted=0
            WHERE a.id=@account AND substr(a.credential_key,1,14)='Wintodo.Cloud.'
              AND a.principal_url=a.home_set_url AND a.home_set_url=a.server_url || a.username || '/'
              AND a.home_set_url || 'tasks/'=@url;
            """;
        lookup.Parameters.AddWithValue("@account", accountId);
        lookup.Parameters.AddWithValue("@url", target.RemoteUrl!);
        long sourceId;
        using (var rows = lookup.ExecuteReader())
        {
            if (!rows.Read())
            {
                if (approvedPrivateListId is null) return false;
                throw new InvalidOperationException("Cannot establish the Cloud default list identity.");
            }
            sourceId = rows.GetInt64(0);
            if (rows.Read())
            {
                if (approvedPrivateListId is null) return false;
                throw new InvalidOperationException("Multiple capture destinations exist.");
            }
        }
        if (approvedPrivateListId is not null && approvedPrivateListId != sourceId)
            throw new InvalidOperationException("The device default changed during upload review.");
        if (sourceId == target.Id) return true;
        var source = ReadListById(connection, transaction, sourceId);
        using var sql = connection.CreateCommand();
        sql.Transaction = transaction;
        sql.Parameters.AddWithValue("@source", source.Id);
        sql.Parameters.AddWithValue("@target", target.Id);
        sql.Parameters.AddWithValue("@sourceUid", source.Uid);
        sql.Parameters.AddWithValue("@targetUid", target.Uid);
        sql.Parameters.AddWithValue("@account", accountId);
        // An older client may have explicitly published its built-in list at another URL.
        // The origin's sticky row is the only reliable proof of that relationship. Keep the
        // row, its capture role, resources and pending writes together until an account-wide
        // migration can tell other devices the same identity. Never demote it by discovery.
        if (source.AccountId is not null) return false;
        sql.CommandText = """
            SELECT EXISTS(SELECT 1 FROM calendar_publications p JOIN accounts a ON a.id=@account
                WHERE p.list_id=@source AND p.username=a.username AND p.principal_url=a.principal_url AND p.home_set_url=a.home_set_url);
            """;
        if ((long)sql.ExecuteScalar()! != 0) return false; // recover the original MKCALENDAR
        sql.CommandText = """
            SELECT EXISTS(SELECT 1 FROM disconnected_calendars WHERE list_id=@source)
                OR EXISTS(SELECT 1 FROM calendar_publications WHERE list_id=@source)
                OR EXISTS(SELECT 1 FROM tasks WHERE list_id=@source AND (remote_href IS NOT NULL OR remote_etag IS NOT NULL OR remote_delete_state<>0))
                OR EXISTS(SELECT 1 FROM task_move_outbox WHERE source_list_id=@source OR destination_list_id=@source OR resolution_list_id=@source);
            """;
        if ((long)sql.ExecuteScalar()! != 0)
        {
            if (approvedPrivateListId is not null) throw new InvalidOperationException("Resolve the previous calendar binding or pending move before combining Tasks.");
            return false;
        }
        if (approvedPrivateListId is null)
        {
            // Don't infer consent from signing in, downloading a list, or the list name.
            sql.CommandText = """
                SELECT EXISTS(SELECT 1 FROM tasks WHERE list_id=@source)
                    OR EXISTS(SELECT 1 FROM change_log WHERE entity_type=1 AND entity_uid=@sourceUid AND operation<>0)
                    OR EXISTS(SELECT 1 FROM import_links WHERE entity_type=1 AND local_uid=@sourceUid)
                    OR (SELECT count(*) FROM accounts)<>1;
                """;
            if ((long)sql.ExecuteScalar()! != 0) return false;
        }
        sql.Parameters.AddWithValue("@now", SqliteMapper.FormatInstant(_clock.UtcNow));
        sql.CommandText = """
            INSERT INTO change_log(entity_type,entity_uid,operation,changed_utc)
                SELECT 0,t.uid,0,@now FROM tasks t WHERE t.list_id=@source AND t.is_deleted=0
                  AND NOT EXISTS(SELECT 1 FROM change_log j WHERE j.entity_type=0 AND j.entity_uid=t.uid AND j.synced=0);
            UPDATE tasks SET list_id=@target, is_dirty=CASE WHEN is_deleted=0 THEN 1 ELSE is_dirty END WHERE list_id=@source;
            UPDATE import_links SET local_uid=@targetUid WHERE entity_type=1 AND local_uid=@sourceUid;
            UPDATE lists SET is_default=0,is_deleted=1 WHERE id=@source;
            """;
        sql.ExecuteNonQuery();
        LogChange(connection, transaction, ListEntityType, source.Uid, ChangeOperation.Delete);
        sql.CommandText = "UPDATE lists SET is_default=1 WHERE id=@target;";
        if (approvedPrivateListId is not null)
        {
            sql.Parameters.AddWithValue("@disabled", GetListSyncDisabledKey(target.Uid));
            sql.CommandText += "DELETE FROM settings WHERE key=@disabled;";
        }
        sql.ExecuteNonQuery();
        target.IsDefault = true;
        context.AddList(source.Id);
        context.AddList(target.Id);
        return true;
    }
}
