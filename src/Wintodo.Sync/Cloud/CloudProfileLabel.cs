using System.Text.Json;
using Wintodo.Core.Models;

namespace Wintodo.Sync.Cloud;

/// <summary>Display-only text. A missing profile or a legacy generated label never exposes the DAV login.</summary>
public static class CloudProfileLabel
{
    public static string? FromTokenParameter(string json)
    {
        if (json.Length > 1024) return null;
        using var value = JsonDocument.Parse(json); // A JSON value serialized by the OAuth SDK.
        return value.RootElement.ValueKind == JsonValueKind.String ? Clean(value.RootElement.GetString()) : null;
    }

    public static string? ForSavedAccount(Account account) =>
        account.Username.Length > 0 && account.DisplayName.Contains(account.Username, StringComparison.Ordinal)
            ? null : Clean(account.DisplayName);

    private static string? Clean(string? name)
    {
        if (name is null || name.Any(c => char.IsControl(c) || c is '\u061C' or '\u200E' or '\u200F'
            or >= '\u2028' and <= '\u202E' or >= '\u2066' and <= '\u2069')) return null;
        string trimmed = name.Trim();
        return trimmed.Length is > 0 and <= 128 ? trimmed : null;
    }
}
