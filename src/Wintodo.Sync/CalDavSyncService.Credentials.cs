using System.Net;
using Wintodo.Core.Models;

namespace Wintodo.Sync;

public sealed partial class CalDavSyncService
{
    /// <summary>Check whether this device still holds a stored password locally, without making a network request.</summary>
    public async Task<bool> HasStoredDevicePasswordAsync(Account account, CancellationToken ct)
    {
        ThrowIfDisposed();
        ArgumentNullException.ThrowIfNull(account);
        return await _credentialStore.GetSecretAsync(account.CredentialKey, account.Username, ct).ConfigureAwait(false) is not null;
    }

    /// <summary>Check the current password without sending queued edits. Only a missing or rejected password calls for reissue.</summary>
    public async Task<bool> HasValidDevicePasswordAsync(Account account, CancellationToken ct)
    {
        ThrowIfDisposed();
        ArgumentNullException.ThrowIfNull(account);
        await _syncGate.WaitAsync(ct).ConfigureAwait(false);
        try
        {
            string? password = await _credentialStore.GetSecretAsync(account.CredentialKey, account.Username, ct).ConfigureAwait(false);
            if (password is null) return false;
            try { await VerifyCalendarHomeAsync(account, password, ct).ConfigureAwait(false); }
            catch (CalDavProtocolException ex) when (ex.StatusCode == HttpStatusCode.Unauthorized) { return false; }
            return true;
        }
        finally { _syncGate.Release(); }
    }

    /// <summary>With the same account and calendar home, replace only the device password.</summary>
    public async Task RenewDevicePasswordAsync(Account account, string password, CancellationToken ct)
    {
        ThrowIfDisposed();
        ArgumentNullException.ThrowIfNull(account);
        ArgumentException.ThrowIfNullOrWhiteSpace(password);
        await _syncGate.WaitAsync(ct).ConfigureAwait(false);
        try
        {
            await VerifyCalendarHomeAsync(account, password, ct).ConfigureAwait(false);
            await _credentialStore.SaveAsync(account.CredentialKey, account.Username, password, ct).ConfigureAwait(false);
        }
        finally { _syncGate.Release(); }
    }

    private async Task VerifyCalendarHomeAsync(Account account, string password, CancellationToken ct)
    {
        CalDavDiscovery verified = await _client.DiscoverAsync(account, password, ct).ConfigureAwait(false);
        if (verified.HomeSetUrl.AbsoluteUri != account.HomeSetUrl || verified.PrincipalUrl.AbsoluteUri != account.PrincipalUrl)
            throw new InvalidDataException("The device credential belongs to another calendar home.");
    }
}
