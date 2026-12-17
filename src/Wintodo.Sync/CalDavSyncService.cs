using System.Net;
using Wintodo.Core.Ical;
using Wintodo.Core.Models;
using Wintodo.Core.Services;

namespace Wintodo.Sync;

public sealed partial class CalDavSyncService : IDisposable
{
    private readonly ISyncStore _store;
    private readonly ICredentialStore _credentialStore;
    private readonly IClock _clock;
    private readonly CalDavClient _client;
    private readonly IcalReader _reader;
    private readonly IcalWriter _writer;
    private readonly SemaphoreSlim _syncGate = new(1, 1);
    private long? _activeListId;
    private int _disposed;

    public CalDavSyncService(
        ISyncStore store,
        ICredentialStore credentialStore,
        IClock clock,
        HttpClient httpClient)
    {
        ArgumentNullException.ThrowIfNull(store);
        ArgumentNullException.ThrowIfNull(credentialStore);
        ArgumentNullException.ThrowIfNull(clock);
        ArgumentNullException.ThrowIfNull(httpClient);
        _store = store;
        _credentialStore = credentialStore;
        _clock = clock;
        _client = new CalDavClient(httpClient, clock);
        _reader = new IcalReader(clock.LocalTimeZone);
        _writer = new IcalWriter(clock.LocalTimeZone);
    }

    public event EventHandler<SyncStatusChangedEventArgs>? StatusChanged;

    // Local database identity only. The transfer gate serializes these transitions;
    // a list is active only while its actual pull or push is being processed.
    public event Action<long?>? ActiveListChanged;

    private void SetActiveList(long? id)
    {
        if (_activeListId == id) return;
        _activeListId = id;
        ActiveListChanged?.Invoke(id);
    }

    public Task<Account> ConnectAsync(
        string displayName,
        string serverUrl,
        string username,
        string secret,
        CancellationToken cancellationToken = default) =>
        ConnectCoreAsync(displayName, serverUrl, username, secret, null, null, cancellationToken);

    public Task<Account> ConnectCloudAsync(string displayName, Uri origin, string accountId, string deviceId, string secret,
        CancellationToken cancellationToken = default)
    {
        Cloud.CloudAccountClient.ValidateOrigin(origin);
        string id = Cloud.CloudAccountClient.RequireAccountId(accountId);
        var dav = new Uri(origin, "dav/");
        return ConnectCoreAsync(displayName, dav.AbsoluteUri, id, secret, new Uri(dav, id + "/"),
            Cloud.CloudDavBinding.NewCredentialKey(deviceId), cancellationToken);
    }

    private async Task<Account> ConnectCoreAsync(string displayName, string serverUrl, string username,
        string secret, Uri? managedHome, string? managedCredentialKey, CancellationToken cancellationToken)
    {
        ThrowIfDisposed();
        ArgumentException.ThrowIfNullOrWhiteSpace(displayName);
        ArgumentException.ThrowIfNullOrWhiteSpace(serverUrl);
        ArgumentException.ThrowIfNullOrWhiteSpace(username);
        ArgumentException.ThrowIfNullOrWhiteSpace(secret);
        ValidateServerUrl(serverUrl);
        await _syncGate.WaitAsync(cancellationToken).ConfigureAwait(false);
        string credentialKey = managedCredentialKey ?? "Wintodo.CalDAV." + Guid.NewGuid().ToString("N");
        Account? account = null;
        try
        {
            RaiseStatus(SyncRunStatus.Syncing, null);
            var candidate = new Account
            {
                DisplayName = displayName.Trim(), ServerUrl = serverUrl.Trim(),
                Username = username.Trim(), CredentialKey = credentialKey,
            };
            if (managedHome is not null)
            {
                CalDavDiscovery discovery = await _client.DiscoverAsync(candidate, secret, cancellationToken).ConfigureAwait(false);
                candidate.PrincipalUrl = discovery.PrincipalUrl.AbsoluteUri;
                candidate.HomeSetUrl = discovery.HomeSetUrl.AbsoluteUri;
                if (!Cloud.CloudDavBinding.HasExpectedHome(candidate))
                    throw new InvalidDataException("The device credential belongs to another calendar home.");
            }
            await _credentialStore.SaveAsync(
                credentialKey,
                username.Trim(),
                secret,
                cancellationToken).ConfigureAwait(false);
            account = await _store.SaveAccountAsync(candidate, cancellationToken).ConfigureAwait(false);
            await DiscoverAndRefreshCollectionsAsync(
                account,
                secret,
                cancellationToken).ConfigureAwait(false);
            RaiseStatus(SyncRunStatus.Success, null);
            return account;
        }
        catch
        {
            if (account is not null)
            {
                await _store.DeleteAccountAsync(account.Id, CancellationToken.None)
                    .ConfigureAwait(false);
            }

            await _credentialStore.DeleteAsync(
                credentialKey,
                username.Trim(),
                CancellationToken.None).ConfigureAwait(false);
            RaiseStatus(SyncRunStatus.Error, null);
            throw;
        }
        finally
        {
            _syncGate.Release();
        }
    }

    public Task DisconnectAsync(
        Account account,
        CancellationToken cancellationToken = default) =>
        DisconnectCoreAsync(account, clearPendingMoves: false, cancellationToken);

    public Task DisconnectDeletedCloudAccountAsync(
        Account account,
        CancellationToken cancellationToken = default) =>
        DisconnectCoreAsync(account, clearPendingMoves: true, cancellationToken);

    private async Task DisconnectCoreAsync(
        Account account,
        bool clearPendingMoves,
        CancellationToken cancellationToken)
    {
        ThrowIfDisposed();
        ArgumentNullException.ThrowIfNull(account);
        await _syncGate.WaitAsync(cancellationToken).ConfigureAwait(false);
        try
        {
            if (!clearPendingMoves && (await _store.GetPendingTaskMovesAsync(account.Id, cancellationToken)
                    .ConfigureAwait(false)).Count > 0)
            {
                throw new PendingTaskMoveException();
            }

            await _store.DeleteAccountAsync(account.Id, clearPendingMoves, cancellationToken).ConfigureAwait(false);
            await _credentialStore.DeleteAsync(
                account.CredentialKey,
                account.Username,
                cancellationToken).ConfigureAwait(false);
            RaiseStatus(SyncRunStatus.Idle, null);
        }
        finally
        {
            _syncGate.Release();
        }
    }

    public async Task SetListSyncEnabledAsync(
        Account account,
        TodoList list,
        bool isEnabled,
        CancellationToken cancellationToken = default)
    {
        ThrowIfDisposed();
        ArgumentNullException.ThrowIfNull(account);
        ArgumentNullException.ThrowIfNull(list);
        if (list.AccountId is not null && list.AccountId != account.Id)
            throw new InvalidOperationException("The list belongs to another account.");
        await _syncGate.WaitAsync(cancellationToken).ConfigureAwait(false);
        try
        {
            // Opting out is local and must still work when the device password is missing.
            string? secret = isEnabled
                ? await GetRequiredSecretAsync(account, cancellationToken).ConfigureAwait(false)
                : null;
            if (secret is not null && string.IsNullOrWhiteSpace(list.RemoteUrl))
            {
                await EnsureDiscoveryAsync(account, secret, cancellationToken).ConfigureAwait(false);
                if (list.IsDefault && Cloud.CloudDavBinding.CanonicalTasksUrl(account) is { } canonical)
                {
                    var discovered = await _client.GetCollectionsAsync(account, secret, cancellationToken).ConfigureAwait(false);
                    var inbox = discovered.SingleOrDefault(c => c.Url.AbsoluteUri == canonical)
                        ?? throw new InvalidDataException("The account did not advertise its built-in task calendar.");
                    await _store.UpsertRemoteListAsync(account.Id, canonical, inbox.DisplayName, null, null,
                        cancellationToken).ConfigureAwait(false);
                    if (await _store.JoinCloudDefaultAsync(list.Id, account.Id, canonical, cancellationToken).ConfigureAwait(false))
                    {
                        // The established remote row survives with its checkpoint, ETags and pending operations.
                        // Refresh navigation to get it; don't relabel this retired source as a connected list.
                        list.IsDefault = false;
                        list.IsDeleted = true;
                        return;
                    }
                }
                Uri suggested = CalDavClient.GetNewCollectionUrl(account, Guid.NewGuid().ToString("D"));
                CalendarPublication reserved = await _store.ReserveCalendarPublicationAsync(list.Id, account.Id,
                    suggested.AbsoluteUri, cancellationToken).ConfigureAwait(false);
                Uri remoteUrl = await _client.CreateCollectionAtUrlAsync(
                    account,
                    secret,
                    new Uri(reserved.RemoteUrl, UriKind.Absolute),
                    list.DisplayName,
                    cancellationToken, reserved.Proof).ConfigureAwait(false);
                await _store.PublishLocalListAsync(list.Id, account.Id, remoteUrl.AbsoluteUri,
                    CancellationToken.None).ConfigureAwait(false);
                list.AccountId = account.Id;
                list.RemoteUrl = remoteUrl.AbsoluteUri;
                list.IsSyncEnabled = true;
                return;
            }

            await _store.SetListSyncEnabledAsync(list.Id, isEnabled, cancellationToken)
                .ConfigureAwait(false);
            list.IsSyncEnabled = isEnabled;
        }
        finally
        {
            _syncGate.Release();
        }
    }

    public async Task<SyncRunResult> SyncAllAsync(
        CancellationToken cancellationToken = default)
    {
        ThrowIfDisposed();
        await _syncGate.WaitAsync(cancellationToken).ConfigureAwait(false);
        try
        {
            RaiseStatus(SyncRunStatus.Syncing, null);
            IReadOnlyList<Account> accounts = await _store.GetAccountsAsync(cancellationToken)
                .ConfigureAwait(false);
            var aggregate = new SyncRunResult { Status = SyncRunStatus.Success };
            foreach (Account account in accounts)
            {
                SyncRunResult result = await SyncAccountCoreAsync(account, cancellationToken)
                    .ConfigureAwait(false);
                aggregate.PulledCount += result.PulledCount;
                aggregate.PushedCount += result.PushedCount;
                aggregate.Conflicts.AddRange(result.Conflicts);
                aggregate.IncompatibleCalendars.UnionWith(result.IncompatibleCalendars);
                if (result.Status > aggregate.Status)
                {
                    aggregate.Status = result.Status;
                    aggregate.ErrorMessage = result.ErrorMessage;
                    aggregate.ServerStatusCode = result.ServerStatusCode;
                    aggregate.WriteRejection = result.WriteRejection;
                }
            }

            if ((await _store.GetPendingTaskMovesAsync(cancellationToken: cancellationToken)
                    .ConfigureAwait(false)).Count > 0 && aggregate.Status is SyncRunStatus.Success or SyncRunStatus.Idle)
            {
                aggregate.Status = SyncRunStatus.AttentionRequired;
            }
            else if (accounts.Count == 0)
            {
                aggregate.Status = SyncRunStatus.Idle;
            }

            RaiseStatus(aggregate.Status, aggregate.ErrorMessage);
            return aggregate;
        }
        finally
        {
            _syncGate.Release();
        }
    }

    public Task<SyncRunResult> SyncAccountAsync(
        Account account,
        CancellationToken cancellationToken = default) => SyncAccountAsync(account, null, cancellationToken);

    private async Task<SyncRunResult> SyncAccountAsync(Account account, IReadOnlySet<long>? listIds, CancellationToken cancellationToken)
    {
        ThrowIfDisposed();
        ArgumentNullException.ThrowIfNull(account);
        await _syncGate.WaitAsync(cancellationToken).ConfigureAwait(false);
        try
        {
            RaiseStatus(SyncRunStatus.Syncing, null);
            SyncRunResult result = await SyncAccountCoreAsync(account, cancellationToken, listIds)
                .ConfigureAwait(false);
            RaiseStatus(result.Status, result.ErrorMessage);
            return result;
        }
        finally
        {
            _syncGate.Release();
        }
    }

    public async Task ResolveConflictAsync(
        SyncConflict conflict,
        SyncConflictChoice choice,
        CancellationToken cancellationToken = default)
    {
        ThrowIfDisposed();
        ArgumentNullException.ThrowIfNull(conflict);
        await _syncGate.WaitAsync(cancellationToken).ConfigureAwait(false);
        try
        {
            if (conflict.TaskMoveId is not null)
            {
                try
                {
                    await ResolveTaskMoveConflictAsync(conflict, choice, cancellationToken).ConfigureAwait(false);
                }
                catch (HttpRequestException exception)
                {
                    RaiseStatus(SyncRunStatus.Offline, DiagnosticException.Describe(exception));
                }
                catch (CalDavProtocolException exception)
                {
                    RaiseStatus(SyncRunStatus.AttentionRequired,
                        DiagnosticException.Describe(exception, exception.StatusCode));
                }
                catch (IcalFormatException)
                {
                    RaiseStatus(SyncRunStatus.AttentionRequired, null);
                }
                return;
            }

            if ((await _store.GetPendingTaskMovesAsync(cancellationToken: cancellationToken)
                    .ConfigureAwait(false)).Any(move => move.TaskUid == conflict.LocalTask.Uid))
            {
                // A move can commit after an ordinary pull conflict was read.
                // That older chooser cannot authorize its remote obligations.
                RaiseStatus(SyncRunStatus.AttentionRequired, null);
                return;
            }

            Account? conflictAccount = (await _store.GetAccountsAsync(cancellationToken).ConfigureAwait(false))
                .FirstOrDefault(account => account.Id == conflict.AccountId);
            TodoList? conflictList = conflictAccount is null ? null
                : (await _store.GetSyncListsAsync(conflictAccount.Id, cancellationToken: cancellationToken)
                    .ConfigureAwait(false)).FirstOrDefault(list => list.Id == conflict.ListId);
            string? conflictSecret = conflictAccount is null ? null
                : await _credentialStore.GetSecretAsync(conflictAccount.CredentialKey, conflictAccount.Username,
                    cancellationToken).ConfigureAwait(false);
            if (conflictAccount is null || conflictList is null || conflictSecret is null)
            { RaiseStatus(SyncRunStatus.AttentionRequired, null); return; }
            var conflictEndpoint = new MoveEndpoint(conflictAccount, conflictList, conflictSecret);
            CalDavContent? currentRemote = await ReadMoveResourceAsync(conflictEndpoint,
                new Uri(conflict.RemoteHref, UriKind.Absolute), cancellationToken).ConfigureAwait(false);
            if (conflict.RemoteDeleted ? currentRemote is not null
                : currentRemote is null || currentRemote.ETag != conflict.RemoteETag || conflict.RemoteTask is null
                    || !MovePayloadMatches(_writer.WriteCalendar(conflictList, [conflict.RemoteTask], _clock.UtcNow),
                        currentRemote.Content))
            { RaiseStatus(SyncRunStatus.AttentionRequired, null); return; }
            bool resolved = await _store.ResolveRemoteConflictAsync(conflict, choice, cancellationToken)
                .ConfigureAwait(false);
            RaiseStatus(resolved ? SyncRunStatus.Success : SyncRunStatus.AttentionRequired, null);
            return;
        }
        catch (HttpRequestException exception)
        {
            RaiseStatus(SyncRunStatus.Offline, DiagnosticException.Describe(exception));
        }
        catch (CalDavProtocolException exception)
        {
            RaiseStatus(SyncRunStatus.AttentionRequired,
                DiagnosticException.Describe(exception, exception.StatusCode));
        }
        finally
        {
            _syncGate.Release();
        }
    }

    public void Dispose()
    {
        if (Interlocked.Exchange(ref _disposed, 1) != 0)
        {
            return;
        }

        _syncGate.Dispose();
    }

    private async Task<SyncRunResult> SyncAccountCoreAsync(
        Account account,
        CancellationToken cancellationToken,
        IReadOnlySet<long>? selectedLists = null)
    {
        var result = new SyncRunResult { Status = SyncRunStatus.Success };
        try
        {
            string? secret = await _credentialStore.GetSecretAsync(account.CredentialKey,
                account.Username, cancellationToken).ConfigureAwait(false);
            if (secret is null)
            {
                return new SyncRunResult
                {
                    Status = SyncRunStatus.AttentionRequired,
                    ServerStatusCode = HttpStatusCode.Unauthorized,
                };
            }
            IReadOnlySet<string>? discoveredCollectionUrls = null;
            if (selectedLists is null)
                discoveredCollectionUrls = await DiscoverAndRefreshCollectionsAsync(account, secret, cancellationToken).ConfigureAwait(false);
            IReadOnlyList<TodoList> lists = await _store.GetSyncListsAsync(
                account.Id,
                includeDeleted: true,
                cancellationToken).ConfigureAwait(false);
            var conflictedUids = new HashSet<string>(StringComparer.Ordinal);
            var accountListIds = lists.Select(value => value.Id).ToHashSet();
            if (selectedLists is not null) lists = lists.Where(list => selectedLists.Contains(list.Id)).ToArray();
            var blockedListIds = new HashSet<long>();
            await ExecuteTaskMovesAsync(account.Id, result, conflictedUids, cancellationToken)
                .ConfigureAwait(false);
            foreach (TodoList list in lists.Where(value => !value.IsDeleted && value.RemoteUrl is not null))
            {
                SetActiveList(list.Id);
                try
                {
                    await PullListAsync(
                        account,
                        secret,
                        list,
                        accountListIds,
                        blockedListIds,
                        result,
                        conflictedUids,
                        cancellationToken).ConfigureAwait(false);
                }
                catch (CalDavProtocolException ex) when (ex.StatusCode == HttpStatusCode.NotFound && !list.IsDefault)
                {
                    discoveredCollectionUrls ??= (await _client.GetCollectionsAsync(account, secret, cancellationToken).ConfigureAwait(false))
                        .Select(collection => collection.Url.AbsoluteUri)
                        .ToHashSet(StringComparer.Ordinal);
                    if (discoveredCollectionUrls.Contains(list.RemoteUrl!))
                        throw;
                    await _store.ReconcileRemotelyDeletedListAsync(list.Id, account.Id, list.RemoteUrl!, cancellationToken)
                        .ConfigureAwait(false);
                    blockedListIds.Add(list.Id);
                    result.PulledCount++;
                }
            }

            SetActiveList(null);
            await PushChangesAsync(
                account,
                secret,
                blockedListIds.Count == 0 ? lists : lists.Where(value => !blockedListIds.Contains(value.Id)).ToArray(),
                result,
                conflictedUids,
                cancellationToken).ConfigureAwait(false);
            SetActiveList(null);
            foreach (SyncConflict conflict in result.Conflicts.Where(value => value.TaskMoveId is null))
            {
                IReadOnlyList<TodoTask> family = await _store.GetTaskFamilyForSyncAsync(conflict.LocalTask.Uid,
                    cancellationToken).ConfigureAwait(false);
                conflict.LocalFamily = family;
                TodoTask? current = family.FirstOrDefault(task => task.Uid == conflict.LocalTask.Uid);
                if (current is not null) conflict.LocalTask = current;
            }
            if (result.Status != SyncRunStatus.Error)
            {
                await _store.SetAccountLastSyncAsync(account.Id, _clock.UtcNow, cancellationToken)
                    .ConfigureAwait(false);
                account.LastSync = _clock.UtcNow;
                if (result.Conflicts.Count > 0) result.Status = SyncRunStatus.AttentionRequired;
            }

            return result;
        }
        catch (OperationCanceledException) when (!cancellationToken.IsCancellationRequested)
        {
            return new SyncRunResult
            {
                Status = SyncRunStatus.Offline,
                ErrorMessage = "The CalDAV server did not respond.",
            };
        }
        catch (HttpRequestException exception)
        {
            return new SyncRunResult
            {
                Status = SyncRunStatus.Offline,
                ErrorMessage = DiagnosticException.Describe(exception),
            };
        }
        catch (CalDavProtocolException exception)
        {
            SetProtocolFailure(result, exception);
            return result;
        }
        finally
        {
            SetActiveList(null);
        }
    }

    private static void SetProtocolFailure(SyncRunResult result, CalDavProtocolException exception)
    {
        result.Status = exception.StatusCode is HttpStatusCode.TooManyRequests
            or HttpStatusCode.BadGateway
            or HttpStatusCode.ServiceUnavailable
            or HttpStatusCode.GatewayTimeout
            ? SyncRunStatus.Offline
            : SyncRunStatus.Error;
        result.ServerStatusCode = exception.StatusCode;
        result.WriteRejection = exception.WriteRejection;
        result.ErrorMessage = DiagnosticException.Describe(exception, exception.StatusCode);
    }

    private async Task<IReadOnlySet<string>> DiscoverAndRefreshCollectionsAsync(
        Account account,
        string secret,
        CancellationToken cancellationToken)
    {
        await EnsureDiscoveryAsync(account, secret, cancellationToken).ConfigureAwait(false);
        IReadOnlyList<CalDavCollection> collections = await _client.GetCollectionsAsync(
            account,
            secret,
            cancellationToken).ConfigureAwait(false);
        string? canonical = Cloud.CloudDavBinding.CanonicalTasksUrl(account);
        // Check the hosted default before inserting other downloaded calendars, regardless of discovery order.
        foreach (CalDavCollection collection in canonical is null ? collections.AsEnumerable() :
            collections.OrderByDescending(c => c.Url.AbsoluteUri == canonical))
        {
            await _store.UpsertRemoteListAsync(
                account.Id,
                collection.Url.AbsoluteUri,
                collection.DisplayName,
                collection.CTag,
                collection.SyncToken,
                usePristineDeviceDefault: collection.Url.AbsoluteUri == canonical, cancellationToken).ConfigureAwait(false);
        }
        return collections.Select(collection => collection.Url.AbsoluteUri).ToHashSet(StringComparer.Ordinal);
    }

    private async Task EnsureDiscoveryAsync(
        Account account,
        string secret,
        CancellationToken cancellationToken)
    {
        if (!string.IsNullOrWhiteSpace(account.PrincipalUrl)
            && !string.IsNullOrWhiteSpace(account.HomeSetUrl))
        {
            return;
        }

        CalDavDiscovery discovery = await _client.DiscoverAsync(
            account,
            secret,
            cancellationToken).ConfigureAwait(false);
        account.PrincipalUrl = discovery.PrincipalUrl.AbsoluteUri;
        account.HomeSetUrl = discovery.HomeSetUrl.AbsoluteUri;
        await _store.UpdateAccountDiscoveryAsync(
            account.Id,
            account.PrincipalUrl,
            account.HomeSetUrl,
            cancellationToken).ConfigureAwait(false);
    }

    private async Task PullListAsync(
        Account account,
        string secret,
        TodoList list,
        IReadOnlySet<long> accountListIds,
        HashSet<long> blockedListIds,
        SyncRunResult result,
        HashSet<string> conflictedUids,
        CancellationToken cancellationToken)
    {
        CalDavDelta delta = await _client.GetCollectionDeltaAsync(
            account,
            secret,
            list,
            cancellationToken).ConfigureAwait(false);
        IReadOnlyList<RemoteTaskState> states = await _store.GetRemoteTaskStatesAsync(
            list.Id,
            cancellationToken).ConfigureAwait(false);
        var activeMoveUids = (await _store.GetPendingTaskMovesAsync(cancellationToken: cancellationToken)
                .ConfigureAwait(false)).Select(move => move.TaskUid).ToHashSet(StringComparer.Ordinal);
        var collectionUrl = new Uri(list.RemoteUrl!, UriKind.Absolute);
        if (states.Any(state => !activeMoveUids.Contains(state.Uid) &&
            (!Uri.TryCreate(state.RemoteHref, UriKind.Absolute, out Uri? href) || !IsTaskResourceInCollection(href, collectionUrl))))
        {
            // Older clients could bind a list to another calendar without retiring
            // its task addresses. That calendar cannot confirm deletions at the old one.
            blockedListIds.Add(list.Id);
            result.Status = SyncRunStatus.AttentionRequired;
            return;
        }
        Dictionary<string, RemoteTaskState> statesByHref = states.ToDictionary(
            state => NormalizeHref(state.RemoteHref),
            StringComparer.OrdinalIgnoreCase);
        var presentHrefs = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var updates = new List<RemoteTaskUpdate>();
        var deletions = new List<string>();
        bool moveDeferred = false;

        foreach (CalDavResource resource in delta.Resources)
        {
            string href = NormalizeHref(resource.Href);
            statesByHref.TryGetValue(href, out RemoteTaskState? state);
            CalDavContent? verified = null;
            if (resource.IsDeleted)
            {
                if (state is not null && activeMoveUids.Contains(state.Uid))
                {
                    moveDeferred = true;
                    continue;
                }
                // Nextcloud can coalesce DELETE then CREATE at the same href into a single
                // 404 in sync-collection. Verify current membership before accepting deletion.
                if (!IsTaskResourceInCollection(resource.Url, new Uri(list.RemoteUrl!, UriKind.Absolute)))
                {
                    result.Status = SyncRunStatus.AttentionRequired;
                    return;
                }
                verified = await ReadMoveResourceAsync(new MoveEndpoint(account, list, secret),
                    resource.Url, cancellationToken).ConfigureAwait(false);
                if (verified is not null && !IsStrongETag(verified.ETag))
                {
                    if (state is not null) conflictedUids.Add(state.Uid);
                    result.Status = SyncRunStatus.AttentionRequired;
                    return;
                }
            }
            if (resource.IsDeleted && verified is null)
            {
                if (state?.IsDirty == true)
                {
                    if (state.RemoteETag is null && await _store.IsRestoringAcknowledgedDeletionAsync(
                            state.Uid, href, cancellationToken).ConfigureAwait(false)) continue;
                    TodoTask local = await GetRequiredTaskAsync(state.Uid, cancellationToken)
                        .ConfigureAwait(false);
                    AddConflict(
                        result,
                        conflictedUids,
                        account,
                        list,
                        local,
                        remoteTask: null,
                        href,
                        remoteETag: null,
                        remoteDeleted: true);
                }
                else
                {
                    deletions.Add(href);
                }

                continue;
            }

            presentHrefs.Add(href);
            string? observedTag = verified?.ETag ?? resource.ETag;
            if (state is not null && IsStrongETag(observedTag)
                && string.Equals(state.RemoteETag, observedTag, StringComparison.Ordinal))
            {
                continue;
            }

            CalDavContent content = verified ?? await _client.GetTaskAsync(
                account,
                secret,
                resource.Url,
                cancellationToken).ConfigureAwait(false);
            IcalCalendar? calendar;
            try { calendar = _reader.Read(content.Content); }
            catch (IcalFormatException) { calendar = null; }
            // Ignore an ordinary event on first sight. A known task changing into an
            // event, a malformed resource, or a recurring master plus exceptions must
            // stay untouched: our writer emits one task per CalDAV resource.
            if (state is null && calendar is { HasNonTaskComponent: true, Tasks.Count: 0 }) continue;
            if (calendar is not { HasNonTaskComponent: false, Tasks.Count: 1 })
            {
                result.IncompatibleCalendars.Add(list.DisplayName);
                if (state is not null) conflictedUids.Add(state.Uid);
                if (calendar is not null)
                    foreach (TodoTask unsupported in calendar.Tasks) conflictedUids.Add(unsupported.Uid);
                moveDeferred = true; // retain this list's cursor, but allow unrelated tasks through
                continue;
            }
            TodoTask remoteTask = calendar.Tasks[0];
            if (state is not null && remoteTask.Uid != state.Uid)
            {
                // A different UID at this URL is not a restoration. Keep the old binding
                // and its pending edits, and do not authorize destructive conflict choices.
                conflictedUids.Add(state.Uid);
                result.Status = SyncRunStatus.AttentionRequired;
                return;
            }
            TodoTask? localTask = state is null
                ? await _store.GetTaskForSyncAsync(remoteTask.Uid, cancellationToken)
                    .ConfigureAwait(false)
                : await _store.GetTaskForSyncAsync(state.Uid, cancellationToken)
                    .ConfigureAwait(false);
            if (activeMoveUids.Contains(remoteTask.Uid))
            {
                moveDeferred = true;
                continue;
            }

            if (localTask is not null && localTask.ListId != list.Id)
            {
                if (!localTask.IsDirty && await TryAdoptRemoteMoveAsync(localTask, list,
                        new RemoteTaskUpdate { Task = remoteTask, Href = href, ETag = content.ETag ?? resource.ETag },
                        result, cancellationToken).ConfigureAwait(false)) continue;
                // UIDs are unique locally, but possession of a UID on a different
                // server does not authorize moving or resolving a private task.
                if (!accountListIds.Contains(localTask.ListId))
                {
                    conflictedUids.Add(localTask.Uid);
                    moveDeferred = true;
                    continue;
                }
                moveDeferred |= !localTask.IsDirty;
                AddConflict(result, conflictedUids, account, list, localTask, remoteTask,
                    href, content.ETag ?? resource.ETag, remoteDeleted: false);
                continue;
            }

            if (localTask?.IsDirty == true)
            {
                AddConflict(
                    result,
                    conflictedUids,
                    account,
                    list,
                    localTask,
                    remoteTask,
                    href,
                    content.ETag ?? resource.ETag,
                    remoteDeleted: false);
                continue;
            }

            updates.Add(new RemoteTaskUpdate
            {
                Task = remoteTask,
                Href = href,
                ETag = content.ETag ?? resource.ETag,
            });
        }

        if (delta.IsFullSnapshot)
        {
            foreach (RemoteTaskState state in states)
            {
                string href = NormalizeHref(state.RemoteHref);
                if (presentHrefs.Contains(href) || state.IsDeleted)
                {
                    continue;
                }

                if (activeMoveUids.Contains(state.Uid))
                {
                    moveDeferred = true;
                    continue;
                }

                if (state.IsDirty)
                {
                    if (state.RemoteETag is null && await _store.IsRestoringAcknowledgedDeletionAsync(
                            state.Uid, href, cancellationToken).ConfigureAwait(false)) continue;
                    TodoTask local = await GetRequiredTaskAsync(state.Uid, cancellationToken)
                        .ConfigureAwait(false);
                    AddConflict(
                        result,
                        conflictedUids,
                        account,
                        list,
                        local,
                        remoteTask: null,
                        href,
                        remoteETag: null,
                        remoteDeleted: true);
                }
                else
                {
                    deletions.Add(href);
                }
            }
        }

        if (updates.Count > 0 || deletions.Count > 0)
        {
            RemotePullApplyResult applied = await _store.ApplyRemotePullAsync(
                list.Id,
                updates,
                deletions,
                states,
                cancellationToken).ConfigureAwait(false);
            result.PulledCount += applied.AppliedCount;
            foreach (SyncConflict conflict in applied.Conflicts)
            {
                AddConflict(result, conflictedUids, account, list, conflict.LocalTask,
                    conflict.RemoteTask, conflict.RemoteHref, conflict.RemoteETag, conflict.RemoteDeleted);
            }

            if (applied.HasDeferredChanges)
            {
                result.Status = SyncRunStatus.AttentionRequired;
                return;
            }
        }

        if (moveDeferred)
        {
            result.Status = SyncRunStatus.AttentionRequired;
            return;
        }

        if (result.Conflicts.Any(conflict => conflict.ListId == list.Id))
        {
            // Retain the delta position so unresolved pulls survive dismissal/restart.
            return;
        }

        await _store.SetListSyncMetadataAsync(
            list.Id,
            account.Id,
            list.RemoteUrl,
            delta.CTag ?? list.RemoteCTag,
            delta.SyncToken ?? list.SyncToken,
            cancellationToken: cancellationToken).ConfigureAwait(false);
    }

    private async Task PushChangesAsync(
        Account account,
        string secret,
        IReadOnlyList<TodoList> lists,
        SyncRunResult result,
        HashSet<string> conflictedUids,
        CancellationToken cancellationToken)
    {
        IReadOnlyList<SyncChange> changes = await _store.GetPendingSyncChangesAsync(
            account.Id,
            cancellationToken).ConfigureAwait(false);
        Dictionary<long, TodoList> listsById = lists.ToDictionary(list => list.Id);
        var deniedLists = new HashSet<long>();
        var listsWithRefusedWrites = new HashSet<long>();
        var refusedFamilies = new HashSet<string>(StringComparer.Ordinal);
        CalDavProtocolException? refusal = null;
        foreach (SyncChange change in changes.Where(value => value.EntityType == SyncEntityType.List
                     && value.Operation == ChangeOperation.Create && value.List is { IsDeleted: false, RemoteUrl: null } l && listsById.ContainsKey(l.Id)))
        {
            TodoList list = change.List!;
            SetActiveList(list.Id);
            Uri url = await _client.CreateCollectionAsync(account, secret, list.Uid, list.DisplayName,
                cancellationToken).ConfigureAwait(false);
            await _store.MarkListChangeSyncedAsync(change.Id, list.Uid, url.AbsoluteUri,
                cancellationToken).ConfigureAwait(false);
            list.RemoteUrl = url.AbsoluteUri;
            listsById[list.Id] = list;
            result.PushedCount++;
        }
        foreach (SyncChange change in changes
                     .OrderBy(value => value.EntityType == SyncEntityType.Task ? 0 : 1)
                     .ThenBy(value => value.Id))
        {
            if (change.EntityType == SyncEntityType.Task)
            {
                TodoTask task = change.Task
                    ?? throw new InvalidOperationException("A task sync change has no task.");
                if (deniedLists.Contains(task.ListId) || refusedFamilies.Contains(task.ParentUid ?? task.Uid)
                    || conflictedUids.Contains(task.Uid)
                    || task.ParentUid is not null && conflictedUids.Contains(task.ParentUid)
                    || !listsById.TryGetValue(task.ListId, out TodoList? list)
                    || string.IsNullOrWhiteSpace(list.RemoteUrl))
                {
                    continue;
                }

                SetActiveList(list.Id);
                try
                {
                    await PushTaskAsync(account, secret, list, change, task, result, conflictedUids,
                        cancellationToken).ConfigureAwait(false);
                }
                catch (CalDavProtocolException exception) when (exception.StatusCode == HttpStatusCode.Forbidden)
                {
                    // A data precondition applies to this task. Keep its family queued together;
                    // a plain 403 can apply to the whole calendar. Never delete the list over either.
                    listsWithRefusedWrites.Add(list.Id);
                    if (exception.WriteRejection is null) deniedLists.Add(list.Id);
                    else refusedFamilies.Add(task.ParentUid ?? task.Uid);
                    refusal ??= exception;
                }
                continue;
            }

            TodoList changedList = change.List
                ?? throw new InvalidOperationException("A list sync change has no list.");
            if (change.Operation == ChangeOperation.Create) continue;
            if (listsWithRefusedWrites.Contains(changedList.Id) || !listsById.ContainsKey(changedList.Id)
                || string.IsNullOrWhiteSpace(changedList.RemoteUrl))
            {
                continue;
            }

            SetActiveList(changedList.Id);
            Uri collectionUrl = new(changedList.RemoteUrl, UriKind.Absolute);
            if (change.Operation == ChangeOperation.Delete || changedList.IsDeleted)
            {
                try
                {
                    await _client.DeleteCollectionAsync(
                        account,
                        secret,
                        collectionUrl,
                        cancellationToken).ConfigureAwait(false);
                }
                catch (CalDavProtocolException exception) when (exception.StatusCode is HttpStatusCode.MethodNotAllowed or HttpStatusCode.Forbidden)
                {
                    refusal ??= exception;
                    continue;
                }
                await _store.MarkListChangeSyncedAsync(
                    change.Id,
                    changedList.Uid,
                    remoteUrl: null,
                    cancellationToken).ConfigureAwait(false);
            }
            else
            {
                await _client.RenameCollectionAsync(
                    account,
                    secret,
                    collectionUrl,
                    changedList.DisplayName,
                    cancellationToken).ConfigureAwait(false);
                await _store.MarkListChangeSyncedAsync(
                    change.Id,
                    changedList.Uid,
                    changedList.RemoteUrl,
                    cancellationToken).ConfigureAwait(false);
            }

            result.PushedCount++;
        }
        if (refusal is not null) SetProtocolFailure(result, refusal);
    }

    private async Task PushTaskAsync(
        Account account,
        string secret,
        TodoList list,
        SyncChange change,
        TodoTask task,
        SyncRunResult result,
        HashSet<string> conflictedUids,
        CancellationToken cancellationToken)
    {
        Uri resourceUrl = string.IsNullOrWhiteSpace(task.RemoteHref)
            ? new Uri(
                EnsureTrailingSlash(new Uri(list.RemoteUrl!, UriKind.Absolute)),
                Uri.EscapeDataString(task.Uid) + ".ics")
            : new Uri(task.RemoteHref, UriKind.Absolute);
        if (!IsTaskResourceInCollection(resourceUrl, new Uri(list.RemoteUrl!, UriKind.Absolute)))
        {
            result.Status = SyncRunStatus.AttentionRequired;
            return;
        }
        if (change.Operation == ChangeOperation.Delete || task.IsDeleted)
        {
            if (!await _store.CanPushTaskDeletionAsync(task, cancellationToken).ConfigureAwait(false))
            {
                result.Status = SyncRunStatus.AttentionRequired;
                // A pre-v8 parent-only deletion (including an import removal) never
                // recorded consent to delete a live step. Let the user review the family.
                if (task.IsDeleted && task.ParentUid is null)
                {
                    IReadOnlyList<TodoTask> family = await _store.GetTaskFamilyForSyncAsync(
                        task.Uid, cancellationToken).ConfigureAwait(false);
                    if (family.FirstOrDefault() is { IsDeleted: true } root && root.Sequence == task.Sequence
                        && root.ListId == task.ListId && root.RemoteHref == task.RemoteHref && root.RemoteETag == task.RemoteETag
                        && family.Count > 1 && family.Skip(1).All(step => step.ListId == root.ListId
                            && !conflictedUids.Contains(step.Uid)))
                    {
                        await AddPushConflictAsync(account, secret, list, task, resourceUrl, result,
                            conflictedUids, cancellationToken).ConfigureAwait(false);
                    }
                }
                return;
            }
            if (string.IsNullOrWhiteSpace(task.RemoteHref))
            {
                await _store.MarkTaskChangeSyncedAsync(
                    change.Id,
                    task.Uid,
                    remoteHref: null,
                    remoteETag: null,
                    cancellationToken).ConfigureAwait(false);
                result.PushedCount++;
                return;
            }

            if (!IsStrongETag(task.RemoteETag))
            {
                // A restore followed by another deletion may retain the last href but no ETag.
                // Its name alone never authorizes removing a replacement written by another client.
                CalDavContent? current = await ReadMoveResourceAsync(new MoveEndpoint(account, list, secret),
                    resourceUrl, cancellationToken).ConfigureAwait(false);
                if (current is not null)
                {
                    IcalCalendar calendar = _reader.Read(current.Content);
                    if (calendar.Tasks.Count == 1 && calendar.Tasks[0].Uid == task.Uid && IsStrongETag(current.ETag))
                        AddConflict(result, conflictedUids, account, list, task, calendar.Tasks[0], resourceUrl.AbsoluteUri,
                            current.ETag, remoteDeleted: false);
                    else result.Status = SyncRunStatus.AttentionRequired;
                    return;
                }
                await _store.MarkTaskChangeSyncedAsync(change.Id, task.Uid, resourceUrl.AbsoluteUri, null,
                    cancellationToken).ConfigureAwait(false);
                result.PushedCount++;
                return;
            }
            CalDavWriteResult delete = await _client.DeleteTaskAsync(
                account,
                secret,
                resourceUrl,
                task.RemoteETag,
                cancellationToken).ConfigureAwait(false);
            if (delete.IsConflict)
            {
                await AddPushConflictAsync(
                    account,
                    secret,
                    list,
                    task,
                    resourceUrl,
                    result,
                    conflictedUids,
                    cancellationToken).ConfigureAwait(false);
                return;
            }

            EnsureWriteSucceeded(delete, "DELETE", resourceUrl);
            await _store.MarkTaskChangeSyncedAsync(
                change.Id,
                task.Uid,
                resourceUrl.AbsoluteUri,
                remoteETag: null,
                cancellationToken).ConfigureAwait(false);
            result.PushedCount++;
            return;
        }

        byte[] payload = _writer.WriteTaskRevision(list, task, _clock.UtcNow);
        CalDavWriteResult put = await _client.PutTaskAsync(
            account,
            secret,
            resourceUrl,
            payload,
            task.RemoteETag,
            cancellationToken).ConfigureAwait(false);
        if (put.IsConflict)
        {
            await AddPushConflictAsync(
                account,
                secret,
                list,
                task,
                resourceUrl,
                result,
                conflictedUids,
                cancellationToken).ConfigureAwait(false);
            return;
        }

        EnsureWriteSucceeded(put, "PUT", resourceUrl);
        await _store.MarkTaskChangeSyncedAsync(
            change.Id,
            task.Uid,
            resourceUrl.AbsoluteUri,
            put.ETag,
            cancellationToken).ConfigureAwait(false);
        result.PushedCount++;
    }

    private async Task AddPushConflictAsync(
        Account account,
        string secret,
        TodoList list,
        TodoTask localTask,
        Uri resourceUrl,
        SyncRunResult result,
        HashSet<string> conflictedUids,
        CancellationToken cancellationToken)
    {
        CalDavContent? content = await ReadMoveResourceAsync(new MoveEndpoint(account, list, secret),
            resourceUrl, cancellationToken).ConfigureAwait(false);
        if (content is not null)
        {
            if (!IsStrongETag(content.ETag))
            {
                conflictedUids.Add(localTask.Uid);
                result.Status = SyncRunStatus.AttentionRequired;
                return;
            }
            IcalCalendar calendar = _reader.Read(content.Content);
            TodoTask? remoteTask = calendar.Tasks.Count == 1 ? calendar.Tasks[0] : null;
            AddConflict(
                result,
                conflictedUids,
                account,
                list,
                localTask,
                remoteTask,
                resourceUrl.AbsoluteUri,
                content.ETag,
                remoteDeleted: false);
        }
        else
        {
            AddConflict(
                result,
                conflictedUids,
                account,
                list,
                localTask,
                remoteTask: null,
                resourceUrl.AbsoluteUri,
                remoteETag: null,
                remoteDeleted: true);
        }
    }

    private async Task ApplyConflictRemoteAsync(
        SyncConflict conflict,
        CancellationToken cancellationToken)
    {
        if (conflict.RemoteDeleted)
        {
            await _store.ApplyRemoteChangesAsync(
                conflict.ListId,
                [],
                [conflict.RemoteHref],
                cancellationToken,
                deleteLocalSteps: true).ConfigureAwait(false);
            return;
        }

        TodoTask remoteTask = conflict.RemoteTask
            ?? throw new InvalidOperationException("The conflict has no remote task state.");
        await _store.ApplyRemoteChangesAsync(
            conflict.ListId,
            [new RemoteTaskUpdate
            {
                Task = remoteTask,
                Href = conflict.RemoteHref,
                ETag = conflict.RemoteETag,
            }],
            [],
            cancellationToken).ConfigureAwait(false);
    }

    private async Task<TodoTask> GetRequiredTaskAsync(
        string uid,
        CancellationToken cancellationToken)
    {
        return await _store.GetTaskForSyncAsync(uid, cancellationToken).ConfigureAwait(false)
            ?? throw new KeyNotFoundException($"Task '{uid}' was not found.");
    }

    private async Task<string> GetRequiredSecretAsync(
        Account account,
        CancellationToken cancellationToken)
    {
        return await _credentialStore.GetSecretAsync(
            account.CredentialKey,
            account.Username,
            cancellationToken).ConfigureAwait(false)
            ?? throw new InvalidOperationException(
                $"Credentials for '{account.DisplayName}' are unavailable.");
    }

    private static void AddConflict(
        SyncRunResult result,
        HashSet<string> conflictedUids,
        Account account,
        TodoList list,
        TodoTask localTask,
        TodoTask? remoteTask,
        string href,
        string? remoteETag,
        bool remoteDeleted)
    {
        if (!remoteDeleted && remoteTask?.Uid != localTask.Uid)
        {
            // Another resource now owns this href. No choice about the original task
            // authorizes adopting the replacement or deleting it with its new ETag.
            conflictedUids.Add(localTask.Uid);
            result.Status = SyncRunStatus.AttentionRequired;
            return;
        }
        if (!conflictedUids.Add(localTask.Uid))
        {
            SyncConflict? deletion = result.Conflicts.FirstOrDefault(conflict => conflict.LocalTask.Uid == localTask.Uid
                && conflict.RemoteDeleted && conflict.ListId != list.Id);
            if (deletion is null || remoteDeleted || remoteTask?.Uid != localTask.Uid) return;
            result.Conflicts.Remove(deletion);
        }

        result.Conflicts.Add(new SyncConflict
        {
            AccountId = account.Id,
            ListId = list.Id,
            ListName = list.DisplayName,
            LocalTask = localTask,
            RemoteTask = remoteTask,
            RemoteHref = href,
            RemoteETag = remoteETag,
            RemoteDeleted = remoteDeleted,
        });
    }

    private void RaiseStatus(SyncRunStatus status, string? message)
    {
        StatusChanged?.Invoke(this, new SyncStatusChangedEventArgs(status, message));
    }

    private static void EnsureWriteSucceeded(
        CalDavWriteResult result,
        string operation,
        Uri resourceUrl)
    {
        if (!result.IsSuccess)
        {
            throw new CalDavProtocolException(
                $"{operation} '{resourceUrl}' failed with HTTP {(int)result.StatusCode}.",
                result.StatusCode) { WriteRejection = result.WriteRejection };
        }
    }

    private static Uri EnsureTrailingSlash(Uri value)
    {
        return value.AbsoluteUri.EndsWith("/", StringComparison.Ordinal)
            ? value
            : new Uri(value.AbsoluteUri + "/", UriKind.Absolute);
    }

    private static string NormalizeHref(string value)
    {
        return new Uri(value, UriKind.Absolute).AbsoluteUri;
    }

    private static bool IsTaskResourceInCollection(Uri resource, Uri collection)
        => resource.Scheme.Equals(collection.Scheme, StringComparison.OrdinalIgnoreCase)
            && resource.IdnHost.Equals(collection.IdnHost, StringComparison.OrdinalIgnoreCase)
            && resource.Port == collection.Port && resource.UserInfo.Length == 0
            && resource.Fragment.Length == 0 && resource.Query == collection.Query
            && new Uri(resource, ".").AbsolutePath.Equals(
                EnsureTrailingSlash(collection).AbsolutePath, StringComparison.Ordinal);

    private static void ValidateServerUrl(string value)
    {
        if (!Uri.TryCreate(value, UriKind.Absolute, out Uri? uri)
            || (uri.Scheme != Uri.UriSchemeHttps && uri.Scheme != Uri.UriSchemeHttp)
            || (uri.Scheme == Uri.UriSchemeHttp && !uri.IsLoopback))
        {
            throw new ArgumentException(
                "Use an HTTPS CalDAV URL, or HTTP only for a loopback development server.",
                nameof(value));
        }
    }

    private void ThrowIfDisposed()
    {
        ObjectDisposedException.ThrowIf(Volatile.Read(ref _disposed) != 0, this);
    }
}
