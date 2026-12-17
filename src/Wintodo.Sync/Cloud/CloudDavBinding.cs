using Wintodo.Core.Models;

namespace Wintodo.Sync.Cloud;

/// <summary>Non-secret Cloud identity saved with the account, independently of package configuration.</summary>
public static class CloudDavBinding
{
    private const string Prefix = "Wintodo.Cloud.";

    internal static string NewCredentialKey(string deviceId) =>
        Prefix + CloudAccountClient.RequireDeviceId(deviceId) + "." + Guid.NewGuid().ToString("N");

    public static bool IsManaged(Account account) => account.CredentialKey.StartsWith(Prefix, StringComparison.Ordinal);

    public static string? InitialDeviceId(Account account)
    {
        if (!IsManaged(account)) return null;
        int end = account.CredentialKey.IndexOf('.', Prefix.Length);
        string? device = end < 0 ? null : account.CredentialKey[Prefix.Length..end];
        return CloudAccountClient.IsId(device, "dev_") ? device : null;
    }

    public static bool MatchesRegistration(Account account, Uri? origin) => origin is not null &&
        new Uri(origin, "dav/").AbsoluteUri == account.ServerUrl;

    public static string? CanonicalTasksUrl(Account account) => IsManaged(account) && HasExpectedHome(account)
        ? new Uri(new Uri(account.HomeSetUrl!, UriKind.Absolute), "tasks/").AbsoluteUri : null;

    public static bool HasExpectedHome(Account account)
    {
        if (!CloudAccountClient.IsId(account.Username, "acc_") || !Uri.TryCreate(account.ServerUrl, UriKind.Absolute, out var dav))
            return false;
        var expected = new Uri(dav, account.Username + "/");
        return account.PrincipalUrl == expected.AbsoluteUri && account.HomeSetUrl == expected.AbsoluteUri;
    }
}
