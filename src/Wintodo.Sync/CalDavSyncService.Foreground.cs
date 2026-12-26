using Wintodo.Core.Models;
using Wintodo.Sync.Cloud;

namespace Wintodo.Sync;

public sealed partial class CalDavSyncService
{
    /// <summary>One managed home listing checks all connected collections. An advertised token is
    /// only a hint: only a successful ordinary delta pull can commit it to the local database.</summary>
    public async Task<IReadOnlySet<long>> CheckForegroundChangesAsync(Account account, CancellationToken cancellationToken = default)
    {
        ThrowIfDisposed();
        var canonical = CloudDavBinding.CanonicalTasksUrl(account) ?? throw new InvalidOperationException("Cloud account home is unavailable.");
        await _syncGate.WaitAsync(cancellationToken).ConfigureAwait(false);
        try
        {
            var lists = await _store.GetSyncListsAsync(account.Id, includeDeleted: true, cancellationToken).ConfigureAwait(false);
            var changed = new HashSet<long>();
            if (lists.Count != 0)
            {
                var pending = await _store.GetPendingSyncListIdsAsync(account.Id, cancellationToken).ConfigureAwait(false);
                foreach (var list in lists)
                    if (pending.Contains(list.Id)) changed.Add(list.Id);
            }
            string secret = await _credentialStore.GetSecretAsync(account.CredentialKey, account.Username, cancellationToken)
                .ConfigureAwait(false) ?? throw new CalDavProtocolException("Device credential unavailable.", System.Net.HttpStatusCode.Unauthorized);
            var home = await _client.GetCollectionsAsync(account, secret, cancellationToken).ConfigureAwait(false);
            var collections = home.ToDictionary(c => c.Url.AbsoluteUri, StringComparer.Ordinal);
            var selectedUrls = new HashSet<string>(StringComparer.Ordinal);
            foreach (var list in lists)
            {
                if (list.RemoteUrl is null) continue;
                selectedUrls.Add(list.RemoteUrl);
                if (list.IsDeleted) continue;
                if (!collections.TryGetValue(list.RemoteUrl, out var remote) ||
                    !(remote.SyncToken is { } token ? list.SyncToken == token : remote.CTag is { } tag && list.RemoteCTag == tag))
                    changed.Add(list.Id);
            }
            // An already-open device should also discover a list another device just published.
            // Known paused and deleted calendars are deliberately absent from the work set.
            if (home.Any(c => !selectedUrls.Contains(c.Url.AbsoluteUri)))
            {
                var known = await _store.GetKnownCollectionUrlsAsync(account.Id, cancellationToken).ConfigureAwait(false);
                foreach (var remote in home.Where(c => !known.Contains(c.Url.AbsoluteUri)))
                {
                    var url = remote.Url.AbsoluteUri;
                    var list = await _store.UpsertRemoteListAsync(account.Id, url, remote.DisplayName, remote.CTag,
                        remote.SyncToken, url == canonical, cancellationToken).ConfigureAwait(false);
                    if (list.RemoteUrl == url && list.IsSyncEnabled && !list.IsDeleted) changed.Add(list.Id);
                }
            }
            return changed;
        }
        finally { _syncGate.Release(); }
    }

    /// <summary>A foreground hint narrows the ordinary conflict-safe sync; list selection is re-read under the gate.</summary>
    public Task<SyncRunResult> SyncForegroundChangesAsync(Account account, IReadOnlySet<long> listIds, CancellationToken cancellationToken = default) =>
        SyncAccountAsync(account, listIds, cancellationToken);
}
