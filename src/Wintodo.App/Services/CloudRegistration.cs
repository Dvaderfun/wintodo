using System.Text.Json;
using System.Text.Json.Serialization;

namespace Wintodo.Services;

// Only a package built explicitly with the publisher's non-secret registration can enable Cloud.
internal sealed class CloudRegistration
{
    public Uri? ApiOrigin { get; set; }
    public Uri? AuthorizationEndpoint { get; set; }
    public Uri? TokenEndpoint { get; set; }
    public string? ClientId { get; set; }
    public string? Scope { get; set; }

    internal static CloudRegistration? Load()
    {
#if WINTODO_CLOUD_REGISTRATION
        try
        {
            using var input = File.OpenRead(Path.Combine(AppContext.BaseDirectory, "Assets", "WintodoCloud.json"));
            if (input.Length > 8192) return null;
            var cfg = JsonSerializer.Deserialize(input, CloudRegistrationJson.Default.CloudRegistration);
#if WINTODO_STORE_QUALIFICATION
            // A Store-associated flight must never send a Store purchase key to a fixture or staging.
            if (cfg is null || !IsHttps(cfg.ApiOrigin) || !IsHttps(cfg.AuthorizationEndpoint) || !IsHttps(cfg.TokenEndpoint) ||
                cfg.ApiOrigin!.AbsoluteUri != "https://wintodo.univera.app/" ||
                cfg.AuthorizationEndpoint?.AbsoluteUri != "https://wintodo.univera.app/authorize" ||
                cfg.TokenEndpoint?.AbsoluteUri != "https://wintodo.univera.app/token" ||
                cfg.ClientId != "wintodo-production-windows" || cfg.Scope != "CloudSync.Access" ||
                !MicrosoftCloudStore.HasStoreIdentity())
                return null;
#endif
            if (cfg is not null && IsHttps(cfg.ApiOrigin) && cfg.ApiOrigin!.AbsolutePath == "/"
                && IsHttps(cfg.AuthorizationEndpoint) && IsHttps(cfg.TokenEndpoint)
                && cfg.AuthorizationEndpoint!.Authority == cfg.TokenEndpoint!.Authority
                && !string.IsNullOrWhiteSpace(cfg.ClientId) && !string.IsNullOrWhiteSpace(cfg.Scope))
                return cfg;
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException or JsonException) { }
#endif
        return null;
    }

    private static bool IsHttps(Uri? uri) => uri is { IsAbsoluteUri: true } && uri.Scheme == Uri.UriSchemeHttps
        && uri.UserInfo.Length == 0 && uri.Fragment.Length == 0 && uri.Query.Length == 0;
}

[JsonSerializable(typeof(CloudRegistration))]
internal sealed partial class CloudRegistrationJson : JsonSerializerContext;
