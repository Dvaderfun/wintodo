using Wintodo.Core.Models;

namespace Wintodo.Core.Services;

public interface ISyncStore
{
    Task<IReadOnlyList<TaskMoveIntent>> GetPendingTaskMovesAsync(
        long? accountId = null, CancellationToken cancellationToken = default);

    Task<TaskMoveIntent?> GetTaskMoveAsync(long id, CancellationToken cancellationToken = default);

    Task<TaskMoveIntent?> PrepareTaskMoveAttemptAsync(long id, int expectedSequence,
        string destinationHref, byte[] payload, CancellationToken cancellationToken = default);

    Task<IReadOnlyList<TaskMoveIntent>?> PrepareTaskMoveAttemptsAsync(
        IReadOnlyList<TaskMoveAttempt> attempts, CancellationToken cancellationToken = default);

    Task<bool> UpdateTaskMoveAsync(TaskMoveIntent intent, int expectedVersion,
        CancellationToken cancellationToken = default, int? expectedTaskSequence = null);

    Task<bool> UpdateTaskMoveGroupAsync(IReadOnlyList<TaskMoveUpdate> updates,
        CancellationToken cancellationToken = default);

    Task<bool> ReauthorizeTaskMoveResolutionAsync(IReadOnlyList<TaskMoveUpdate> updates,
        CancellationToken cancellationToken = default);

    Task<bool> ConfirmTaskMoveDestinationRestorationAsync(long id, int expectedVersion,
        string destinationETag, CancellationToken cancellationToken = default);

    Task<bool> ConfirmTaskMoveSourceRestorationAsync(long id, int expectedVersion,
        string sourceETag, CancellationToken cancellationToken = default);

    Task<bool> CompleteTaskMoveAsync(long id, int expectedVersion,
        CancellationToken cancellationToken = default);

    Task<bool> CompleteTaskMoveGroupAsync(IReadOnlyList<TaskMoveUpdate> updates,
        CancellationToken cancellationToken = default);

    Task<bool> RestoreTaskMoveSourceAsync(long id, int expectedVersion, TodoTask sourceTask,
        string sourceHref, string sourceETag, int expectedSequence,
        CancellationToken cancellationToken = default);

    Task<bool> RestoreTaskMoveSourcesAsync(IReadOnlyList<TaskMoveSourceRestore> restores,
        CancellationToken cancellationToken = default);

    /// <summary>Adopts a verified remote move only if its source binding and local revision still match.</summary>
    Task<RemotePullApplyResult> ApplyRemoteTaskMoveAsync(long destinationListId,
        RemoteTaskUpdate target, RemoteTaskState expectedLocal,
        CancellationToken cancellationToken = default);

    Task<IReadOnlyList<Account>> GetAccountsAsync(
        CancellationToken cancellationToken = default);

    Task<Account> SaveAccountAsync(
        Account account,
        CancellationToken cancellationToken = default);

    Task SetAccountDisplayNameAsync(long accountId, string displayName,
        CancellationToken cancellationToken = default);

    Task DeleteAccountAsync(
        long accountId,
        CancellationToken cancellationToken = default);

    Task DeleteAccountAsync(
        long accountId,
        bool clearPendingMoves,
        CancellationToken cancellationToken = default);

    Task UpdateAccountDiscoveryAsync(
        long accountId,
        string principalUrl,
        string homeSetUrl,
        CancellationToken cancellationToken = default);

    Task SetAccountLastSyncAsync(
        long accountId,
        DateTimeOffset value,
        CancellationToken cancellationToken = default);

    Task<IReadOnlyList<TodoList>> GetSyncListsAsync(
        long accountId,
        bool includeDeleted = false,
        CancellationToken cancellationToken = default);

    Task<TodoList> UpsertRemoteListAsync(
        long accountId,
        string remoteUrl,
        string displayName,
        string? remoteCTag,
        string? syncToken,
        CancellationToken cancellationToken = default);

    Task<TodoList> UpsertRemoteListAsync(long accountId, string remoteUrl, string displayName, string? remoteCTag,
        string? syncToken, bool usePristineDeviceDefault, CancellationToken cancellationToken = default);

    Task SetListSyncMetadataAsync(
        long listId,
        long? accountId,
        string? remoteUrl,
        string? remoteCTag,
        string? syncToken,
        bool markListChangesSynced = false,
        CancellationToken cancellationToken = default);

    Task SetListSyncEnabledAsync(
        long listId,
        bool isEnabled,
        CancellationToken cancellationToken = default);

    /// <summary>
    /// Reconciles a synced list confirmed missing (404) on the server: soft-deletes it
    /// locally when clean, or detaches it to a local-only list if unsynced edits exist.
    /// Returns true if the list was soft-deleted, false if preserved locally or unchanged.
    /// </summary>
    Task<bool> ReconcileRemotelyDeletedListAsync(
        long listId,
        long accountId,
        string expectedRemoteUrl,
        CancellationToken cancellationToken = default);

    Task<CalendarPublication> ReserveCalendarPublicationAsync(long listId, long accountId, string suggestedUrl,
        CancellationToken cancellationToken = default);

    /// <summary>Bind an explicitly chosen local list to its confirmed newly created, empty calendar.</summary>
    Task PublishLocalListAsync(long listId, long accountId, string remoteUrl,
        CancellationToken cancellationToken = default);

    /// <summary>Locally include or separate one verified connected calendar in the pinned Tasks view.</summary>
    Task SetCloudDefaultInclusionAsync(long accountId, long listId, bool included, CancellationToken cancellationToken = default,
        string? expectedRemoteUrl = null);

    /// <summary>Join an explicitly selected private built-in list to its verified canonical Cloud calendar.</summary>
    Task<bool> JoinCloudDefaultAsync(long privateListId, long accountId, string canonicalUrl,
        CancellationToken cancellationToken = default);

    Task<IReadOnlyList<SyncChange>> GetPendingSyncChangesAsync(
        long accountId,
        CancellationToken cancellationToken = default);

    /// <summary>Read only list identities with outstanding journal or move work, without loading task payloads.</summary>
    Task<IReadOnlySet<long>> GetPendingSyncListIdsAsync(long accountId, CancellationToken cancellationToken = default);

    /// <summary>Includes paused and deleted bindings so a home listing cannot re-enable them.</summary>
    Task<IReadOnlySet<string>> GetKnownCollectionUrlsAsync(long accountId, CancellationToken cancellationToken = default);

    Task<IReadOnlyList<RemoteTaskState>> GetRemoteTaskStatesAsync(
        long listId,
        CancellationToken cancellationToken = default);

    Task<TodoTask?> GetTaskForSyncAsync(
        string uid,
        CancellationToken cancellationToken = default);

    Task<IReadOnlyList<TodoTask>> GetTaskFamilyForSyncAsync(string uid,
        CancellationToken cancellationToken = default);

    /// <summary>Recheck the tombstone and any outstanding direct steps before a conditional DELETE.</summary>
    Task<bool> CanPushTaskDeletionAsync(TodoTask expected, CancellationToken cancellationToken = default);
    Task<bool> IsRestoringAcknowledgedDeletionAsync(string uid, string href, CancellationToken cancellationToken = default);

    Task<bool> ResolveRemoteConflictAsync(SyncConflict conflict, SyncConflictChoice choice,
        CancellationToken cancellationToken = default);

    Task ApplyRemoteChangesAsync(
        long listId,
        IReadOnlyList<RemoteTaskUpdate> updates,
        IReadOnlyList<string> deletedHrefs,
        CancellationToken cancellationToken = default,
        bool deleteLocalSteps = false);

    /// <summary>
    /// Applies a pull only while its original task snapshots still match.
    /// Conflicts and deferred changes never acknowledge local change-log rows.
    /// </summary>
    Task<RemotePullApplyResult> ApplyRemotePullAsync(
        long listId,
        IReadOnlyList<RemoteTaskUpdate> updates,
        IReadOnlyList<string> deletedHrefs,
        IReadOnlyList<RemoteTaskState> expectedStates,
        CancellationToken cancellationToken = default);

    Task MarkTaskChangeSyncedAsync(
        long changeId,
        string uid,
        string? remoteHref,
        string? remoteETag,
        CancellationToken cancellationToken = default);

    Task MarkListChangeSyncedAsync(
        long changeId,
        string uid,
        string? remoteUrl,
        CancellationToken cancellationToken = default);

    Task SetTaskRemoteVersionAsync(
        string uid,
        string? remoteHref,
        string? remoteETag,
        CancellationToken cancellationToken = default,
        bool ensureLocalChange = false);

    Task<TodoTask> CreateConflictCopyAsync(
        TodoTask source,
        CancellationToken cancellationToken = default,
        bool preserveSteps = false);
}
