using System.Globalization;
using System.Net;
using CommunityToolkit.Mvvm.ComponentModel;
using CommunityToolkit.Mvvm.Input;
using Wintodo.Core.Models;
using Wintodo.Core.Services;
using Wintodo.Services;
using Wintodo.Sync.Cloud;

namespace Wintodo.ViewModels;

public sealed partial class ShellViewModel
{
    private readonly IClock _cloudClock;
    private readonly CancellationTokenSource _cloudLifetime = new();
    private readonly Lazy<CloudRegistration?> _cloud = new(CloudRegistration.Load);
    private CancellationTokenSource? _cloudBrowser;
    private string? _cloudDevice;
    // Registration precedes the trial choice. Keep only the last verified identity
    // in memory so a person who declines can delete it without activating a device.
    private (string Id, string? Name)? _unconnectedCloud;
    private DateTimeOffset? _cloudUntil;
    private bool _cloudCheckRequired;
    internal event Func<Task<bool>>? StartCloudTrialRequested;
    internal event Func<string, Task<bool>>? DeleteCloudAccountRequested;
    internal event Func<IReadOnlyList<string>, Task<int?>>? ChooseCloudDeviceToRevoke;

    internal bool IsManagedCloud => _syncAccount is { } a && (_cloudDevice is not null || CloudDavBinding.IsManaged(a));
    public bool ShowCloudSignInCard => !IsSyncConnected;
    private bool CanManageCloudAccount => !IsSyncConnected || (IsManagedCloud && CloudConfigurationProblem() is null);
    public bool HasCloudRegistration => _cloud.Value is not null;
    public bool IsCloudBrowserOpen => _cloudBrowser is not null;
    public string SyncAccountHeading => _resources.GetString(IsManagedCloud ? "Cloud_Title" : "Sync_ConnectedTitle");
    public string SyncAccountGlyph => IsManagedCloud ? "\uE753" : "\uE774";
    public bool ShowSyncAccountDetails => !IsManagedCloud || SyncAccountDisplayName != CloudFallbackName;
    public string CloudAccountHint => _resources.GetString(IsCloudBrowserOpen ? "Cloud_BrowserHint" :
        HasCloudRegistration ? "Cloud_SignInHint" : "Cloud_SignInUnavailable");
    public bool ShowConnectedCloudStatus => IsManagedCloud && !string.IsNullOrEmpty(CloudAccessText);
    public bool ShowConnectedCloudHint => IsManagedCloud && IsCloudBrowserOpen;
    public bool ShowConnectedCloudRecoveryAction => IsManagedCloud && _cloudCheckRequired && HasCloudRegistration && CloudConfigurationProblem() is null && !IsCloudBrowserOpen;
    public bool ShowConnectedCloudCancelAction => IsManagedCloud && IsCloudBrowserOpen;
    public bool ShowSyncNowButton => IsSyncConnected && !ShowConnectedCloudRecoveryAction && !ShowConnectedCloudCancelAction;
    private (string Id, string? Name)? CloudDeletionTarget => _syncAccount is null
        ? _unconnectedCloud
        : IsManagedCloud ? (_syncAccount.Username, CloudProfileLabel.ForSavedAccount(_syncAccount)) : null;
    public bool ShowDeleteCloudAccountAction => CloudDeletionTarget is not null && HasCloudRegistration &&
        CloudConfigurationProblem() is null && !IsCloudBrowserOpen;
    public bool ShowConnectedStoreQualification => HasStoreQualification && IsManagedCloud && CloudConfigurationProblem() is null;

    [ObservableProperty]
    [NotifyPropertyChangedFor(nameof(ShowConnectedCloudStatus))]
    public partial string CloudAccessText { get; set; } = string.Empty;

    partial void OnIsSyncConnectedChanged(bool value)
    {
        _unconnectedCloud = null;
        CloudIdentityChanged();
    }

    private void SetUnconnectedCloud((string Id, string? Name)? account)
    {
        if (_unconnectedCloud == account) return;
        _unconnectedCloud = account;
        OnPropertyChanged(nameof(ShowDeleteCloudAccountAction));
        DeleteCloudAccountCommand.NotifyCanExecuteChanged();
    }

    private void CloudIdentityChanged()
    {
        OnPropertyChanged(nameof(ShowCloudSignInCard));
        OnPropertyChanged(nameof(CloudAccountHint));
        OnPropertyChanged(nameof(SyncAccountHeading));
        OnPropertyChanged(nameof(SyncAccountGlyph));
        OnPropertyChanged(nameof(ShowSyncAccountDetails));
        OnPropertyChanged(nameof(ShowConnectedCloudStatus));
        OnPropertyChanged(nameof(ShowConnectedCloudHint));
        OnPropertyChanged(nameof(ShowConnectedCloudRecoveryAction));
        OnPropertyChanged(nameof(ShowConnectedCloudCancelAction));
        OnPropertyChanged(nameof(ShowSyncNowButton));
        OnPropertyChanged(nameof(ShowDeleteCloudAccountAction));
        OnPropertyChanged(nameof(ShowConnectedStoreQualification));
        ConnectCloudCommand.NotifyCanExecuteChanged();
        DeleteCloudAccountCommand.NotifyCanExecuteChanged();
        RestoreCloudStoreCommand.NotifyCanExecuteChanged();
        SubscribeCloudStoreCommand.NotifyCanExecuteChanged();
        SyncNowCommand.NotifyCanExecuteChanged();
    }

    private void ResetCloudDisplay()
    {
        _unconnectedCloud = null;
        _cloudDevice = null;
        _cloudUntil = null;
        SetCloudCheckRequired(false);
        CloudAccessText = string.Empty;
        CloudIdentityChanged();
    }

    private static string CloudSetting(Account account, string key) => $"cloud.{account.CredentialKey}.{key}";

    private string CloudFallbackName => _resources.GetString("Cloud_FallbackName");

    private string PublishListMessage(Account account, SyncListOptionViewModel option)
    {
        string message = string.Format(DisplayCulture.Current, _resources.GetString("Sync_PublishMessage"),
            option.DisplayName, IsManagedCloud ? SyncAccountDisplayName : account.DisplayName,
            new Uri(account.ServerUrl).Authority, option.CountDescription);
        if (option.List.IsDefault && CloudDavBinding.CanonicalTasksUrl(account) is not null)
            return message + " " + _resources.GetString("Sync_CombineDefault");
        bool sameTitle = SyncLists.Cast<SyncListOptionViewModel>().Any(row =>
            row.List.AccountId == account.Id && row.List.RemoteUrl is not null &&
            string.Equals(row.DisplayName, option.DisplayName, StringComparison.OrdinalIgnoreCase));
        return sameTitle ? message + " " + _resources.GetString("Sync_PublishSameTitle") : message;
    }

    private async Task ShowVerifiedCloudNameAsync(Account account, string? name, CancellationToken ct)
    {
        string label = name ?? CloudProfileLabel.ForSavedAccount(account) ?? CloudFallbackName;
        if (account.DisplayName != label)
        {
            await _taskStore.SetAccountDisplayNameAsync(account.Id, label, ct);
            account.DisplayName = label;
        }
        SyncAccountDisplayName = label;
        CloudIdentityChanged();
    }

    private string? CloudConfigurationProblem()
    {
        if (_syncAccount is not { } account) return null;
        if (!CloudDavBinding.MatchesRegistration(account, _cloud.Value?.ApiOrigin)) return "Cloud_RegistrationUnavailable";
        return CloudDavBinding.HasExpectedHome(account) ? null : "Cloud_WrongHome";
    }

    private string CloudPauseMessage => _resources.GetString(CloudConfigurationProblem() ?? "Cloud_AccessCheckNeeded");
    private string CloudPausedStatus => _resources.GetString(CloudConfigurationProblem() ?? "Cloud_Paused");

    private async Task RestoreCloudAccessAsync(CancellationToken ct)
    {
        if (_syncAccount is not { } account) return;
        // Older pilots stored only a separate device setting. New bindings carry their initial ID in
        // the same SQLite row as the account and keep a separate ID only after replacing the password.
        _cloudDevice = await _taskStore.GetSettingAsync(CloudSetting(account, "device"), ct) ?? CloudDavBinding.InitialDeviceId(account);
        if (!IsManagedCloud) return;
        SyncAccountDisplayName = CloudProfileLabel.ForSavedAccount(account) ?? CloudFallbackName;
        CloudIdentityChanged();
        if (_cloudDevice is null || CloudConfigurationProblem() is not null ||
            !await _syncService.HasStoredDevicePasswordAsync(account, ct))
        {
            CloudNeedsAccessCheck();
            return;
        }
        string? raw = await _taskStore.GetSettingAsync(CloudSetting(account, "until"), ct);
        _cloudUntil = DateTimeOffset.TryParseExact(raw, "O", CultureInfo.InvariantCulture, DateTimeStyles.None,
            out DateTimeOffset until) ? until : null;
        if (_cloudUntil is { } known && known > _cloudClock.UtcNow)
            ShowAccessEnd("Cloud_VerifiedUntil");
    }

    private void ShowAccessEnd(string key) => CloudAccessText = string.Format(DisplayCulture.Current,
        _resources.GetString(key), TimeZoneInfo.ConvertTime(_cloudUntil!.Value, _cloudClock.LocalTimeZone).ToString("g", DisplayCulture.Current));

    private void ClearExpiredAccessLabel()
    {
        if (IsManagedCloud && !_cloudCheckRequired && _cloudUntil is { } known && known <= _cloudClock.UtcNow)
        {
            _cloudUntil = null;
            CloudAccessText = string.Empty;
        }
    }

    private bool CloudWritesPaused()
    {
        // A background tick must not replace the sign-in result (e.g. expired) with a generic reminder.
        if (_cloudCheckRequired) return true;
        if (_cloudDevice is null || CloudConfigurationProblem() is not null)
        {
            CloudNeedsAccessCheck();
            return true;
        }
        return false;
    }

    private void SetCloudCheckRequired(bool required)
    {
        if (_cloudCheckRequired == required) return;
        _cloudCheckRequired = required;
        foreach (SyncListOptionViewModel option in SyncLists)
            option.CanEnableSync = !required;
        OnPropertyChanged(nameof(SyncListSummary));
        OnPropertyChanged(nameof(CloudAccountHint));
        OnPropertyChanged(nameof(ShowConnectedCloudRecoveryAction));
        OnPropertyChanged(nameof(ShowSyncNowButton));
        SyncNowCommand.NotifyCanExecuteChanged();
    }

    private void CloudNeedsAccessCheck()
    {
        Interlocked.Increment(ref _syncStatusVersion);
        SetCloudCheckRequired(true);
        CloudAccessText = CloudPauseMessage;
        SyncStatusText = CloudPausedStatus;
        SyncStatusGlyph = "\uE769";
        IsSyncErrorOpen = false;
        SyncErrorMessage = string.Empty;
    }

    private bool CanConnectCloud() => HasCloudRegistration && CanManageCloudAccount && !IsSyncBusy;

    [RelayCommand]
    private void CancelCloudSignIn() => _cloudBrowser?.Cancel();

    private void SetCloudBrowser(CancellationTokenSource? browser)
    {
        _cloudBrowser = browser;
        OnPropertyChanged(nameof(IsCloudBrowserOpen));
        OnPropertyChanged(nameof(CloudAccountHint));
        OnPropertyChanged(nameof(ShowConnectedCloudHint));
        OnPropertyChanged(nameof(ShowConnectedCloudRecoveryAction));
        OnPropertyChanged(nameof(ShowConnectedCloudCancelAction));
        OnPropertyChanged(nameof(ShowSyncNowButton));
        OnPropertyChanged(nameof(ShowDeleteCloudAccountAction));
        DeleteCloudAccountCommand.NotifyCanExecuteChanged();
    }

    private async Task<Microsoft.Security.Authentication.OAuth.TokenResponse?> GetCloudSignInAsync(CloudRegistration cfg, CancellationToken ct)
    {
        using var timeout = new CancellationTokenSource(TimeSpan.FromMinutes(10));
        using var browser = CancellationTokenSource.CreateLinkedTokenSource(ct, timeout.Token);
        SetCloudBrowser(browser);
        try
        {
            var token = await MicrosoftSignInService.RequestTokenAsync(cfg.ClientId!, cfg.AuthorizationEndpoint!,
                cfg.TokenEndpoint!, cfg.Scope!, _resources.GetString("Cloud_SignInCompletePage"),
                _resources.GetString("Cloud_SignInFailedPage"), _resources.GetString("Cloud_Title"), browser.Token);
            browser.Token.ThrowIfCancellationRequested();
            return token;
        }
        catch (OperationCanceledException) when (!ct.IsCancellationRequested && browser.IsCancellationRequested)
        {
            // Preserve the access or recovery message of an already-connected account.
            if (!IsManagedCloud) CloudAccessText = _resources.GetString(timeout.IsCancellationRequested ? "Cloud_SignInTimedOut" : "Cloud_SignInCancelled");
            return null;
        }
        finally { SetCloudBrowser(null); }
    }

    private static string? CloudSignInName(Microsoft.Security.Authentication.OAuth.TokenResponse signIn) =>
        signIn.AdditionalParams.TryGetValue("display_name", out var label)
            ? CloudProfileLabel.FromTokenParameter(label.Stringify()) : null;

    [RelayCommand(CanExecute = nameof(CanConnectCloud))]
    private async Task ConnectCloudAsync()
    {
        if (!CanConnectCloud() || _cloud.Value is not { } cfg) return;
        var ct = _cloudLifetime.Token;
        IsSyncBusy = true;
        IsSyncErrorOpen = false;
        try
        {
            SetUnconnectedCloud(null);
            if (!IsManagedCloud) CloudAccessText = string.Empty;
            var signIn = await GetCloudSignInAsync(cfg, ct);
            if (signIn is null) return;
            string token = signIn.AccessToken;
            string? name = CloudSignInName(signIn);
            if (!IsManagedCloud) CloudAccessText = _resources.GetString("Cloud_CheckingAccess");
            using var api = new CloudAccountClient(cfg.ApiOrigin!);
            Account? current = _syncAccount;
            string id = current?.Username ?? await api.RegisterAsync(token, ct);
            CloudAccess access = await api.GetStatusAsync(id, token, ct);
            // Only a status reply for the bound account can update its cached presentation.
            if (current is not null) await ShowVerifiedCloudNameAsync(current, name, ct);
            else SetUnconnectedCloud((id, name));
            if (current is null && access.State == CloudAccessState.TrialAvailable)
            {
                if (StartCloudTrialRequested is null || !await StartCloudTrialRequested.Invoke())
                {
                    CloudAccessText = _resources.GetString("Cloud_TrialDeclined");
                    return;
                }
                access = await api.ActivateTrialAsync(id, token, ct);
            }
            if (access.State is not (CloudAccessState.TrialActive or CloudAccessState.PaidActive))
            {
                if (current is not null)
                {
                    _cloudUntil = null;
                    CloudNeedsAccessCheck();
                    await _taskStore.SetSettingAsync(CloudSetting(current, "until"), string.Empty, ct);
                }
                CloudAccessText = _resources.GetString("Cloud_Expired");
                return;
            }

            if (current is not null)
            {
                try
                {
                    if (_cloudDevice is null || !await _syncService.HasValidDevicePasswordAsync(current, ct))
                        await IssueCloudDeviceAsync(api, token, id, name, current, cfg.ApiOrigin!, ct);
                }
                catch (InvalidDataException)
                {
                    CloudNeedsAccessCheck();
                    await _taskStore.SetSettingAsync(CloudSetting(current, "until"), string.Empty, ct);
                    throw;
                }
            }
            else
            {
                CloudAccessText = _resources.GetString("Cloud_ConnectingDevice");
                await IssueCloudDeviceAsync(api, token, id, name, null, cfg.ApiOrigin!, ct);
            }

            await _taskStore.SetSettingAsync(CloudSetting(_syncAccount!, "until"),
                access.AccessUntil!.Value.ToString("O", CultureInfo.InvariantCulture), ct);
            _cloudUntil = access.AccessUntil;
            SetCloudCheckRequired(false);
            ShowAccessEnd(access.State == CloudAccessState.TrialActive ? "Cloud_TrialUntil" : "Cloud_VerifiedUntil");
            await RefreshNavigationAsync(ct);
            await ExecuteSyncAndRefreshAsync(true, ct);
        }
        catch (MicrosoftSignInException ex) when (ex.Failure == MicrosoftSignInFailure.Cancelled)
        {
            if (!IsManagedCloud) CloudAccessText = _resources.GetString("Cloud_SignInCancelled");
        }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { }
        catch (Exception ex)
        {
            CloudAccessText = _resources.GetString(ex switch
            {
                HttpRequestException { StatusCode: HttpStatusCode.Conflict } => "Cloud_DeviceLimit",
                HttpRequestException { StatusCode: HttpStatusCode.Forbidden } => "Cloud_AccessDenied",
                HttpRequestException { StatusCode: HttpStatusCode.TooManyRequests } => "Cloud_TooManyRequests",
                HttpRequestException { StatusCode: HttpStatusCode.Unauthorized or HttpStatusCode.NotFound }
                    or InvalidDataException => "Cloud_SignInAgain",
                _ => "Cloud_Unavailable",
            });
        }
        finally { IsSyncBusy = false; }
    }

    private bool CanDeleteCloudAccount() => ShowDeleteCloudAccountAction && !IsSyncBusy;

    [RelayCommand(CanExecute = nameof(CanDeleteCloudAccount))]
    private async Task DeleteCloudAccountAsync()
    {
        if (!CanDeleteCloudAccount() || CloudDeletionTarget is not { } target || _cloud.Value is not { } cfg ||
            DeleteCloudAccountRequested is not { } confirm) return;
        Account? account = _syncAccount;
        var ct = _cloudLifetime.Token;
        IsSyncBusy = true;
        IsSyncErrorOpen = false;
        bool erased = false;
        try
        {
            if (!await confirm(target.Name ?? _resources.GetString("Cloud_DeleteOwner"))) return;
            ct.ThrowIfCancellationRequested();
            var signIn = await GetCloudSignInAsync(cfg, ct);
            if (signIn is null) return;
            using var api = new CloudAccountClient(cfg.ApiOrigin!);
            await api.DeleteAccountAsync(target.Id, signIn.AccessToken, ct);
            erased = true;
            if (account is not null)
            {
                await _taskStore.SetSettingAsync(CloudSetting(account, "device"), string.Empty, CancellationToken.None);
                await _taskStore.SetSettingAsync(CloudSetting(account, "until"), string.Empty, CancellationToken.None);
                await _syncService.DisconnectDeletedCloudAccountAsync(account, CancellationToken.None);
                _syncAccount = null;
                IsSyncConnected = false;
                SyncAccountDisplayName = string.Empty;
            }
            ResetCloudDisplay();
            CloudAccessText = _resources.GetString("Cloud_AccountDeleted");
            if (account is not null) await RefreshNavigationAsync(CancellationToken.None);
        }
        catch (MicrosoftSignInException ex) when (ex.Failure == MicrosoftSignInFailure.Cancelled)
        {
            CloudAccessText = _resources.GetString("Cloud_SignInCancelled");
        }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { }
        catch (Exception ex)
        {
            CloudAccessText = _resources.GetString(ex switch
            {
                _ when erased => "Cloud_DeleteCleanupFailed",
                InvalidDataException or HttpRequestException { StatusCode: HttpStatusCode.NotFound } => "Cloud_DeleteUnverified",
                HttpRequestException { StatusCode: HttpStatusCode.Forbidden } => "Cloud_AccessDenied",
                HttpRequestException { StatusCode: HttpStatusCode.TooManyRequests } => "Cloud_TooManyRequests",
                HttpRequestException { StatusCode: HttpStatusCode.Unauthorized } => "Cloud_SignInAgain",
                _ => "Cloud_DeleteFailed",
            });
        }
        finally { IsSyncBusy = false; }
    }

    private async Task IssueCloudDeviceAsync(CloudAccountClient api, string token, string id,
        string? name, Account? current, Uri origin, CancellationToken ct)
    {
        CloudDevice device;
        try { device = await api.IssueDeviceAsync(id, token, ct); }
        catch (HttpRequestException ex) when (ex.StatusCode == HttpStatusCode.Conflict && ChooseCloudDeviceToRevoke is not null)
        {
            // Never select a device on the user's behalf, even when this installation reaches the limit.
            var devices = await api.GetDevicesAsync(token, ct);
            if (devices.Count == 0) throw;
            string[] labels = devices.Select(d => string.Format(DisplayCulture.Current,
                _resources.GetString(d.Id == _cloudDevice ? "Cloud_CurrentDeviceLabel" : "Cloud_DeviceLabel"), TimeZoneInfo.ConvertTime(d.CreatedAt, _cloudClock.LocalTimeZone)
                    .ToString("g", DisplayCulture.Current), d.Id[^6..])).ToArray();
            int? choice = await ChooseCloudDeviceToRevoke.Invoke(labels);
            if (choice is not int index || (uint)index >= (uint)devices.Count) throw;
            await api.RevokeDeviceAsync(devices[index].Id, token, ct);
            device = await api.IssueDeviceAsync(id, token, ct);
        }
        try
        {
            if (current is null)
                _syncAccount = await _syncService.ConnectCloudAsync(name ?? CloudFallbackName,
                    origin, id, device.Id, device.Password, ct);
            else
            {
                // The previous password is missing/rejected. Record the new device before making its
                // password usable, so a restart cannot label a different active credential as this PC.
                await _taskStore.SetSettingAsync(CloudSetting(current, "device"), device.Id, ct);
                await _syncService.RenewDevicePasswordAsync(current, device.Password, ct);
            }
        }
        catch
        {
            // Compensate only the credential issued by this attempt; never revoke other devices.
            try { await api.RevokeDeviceAsync(device.Id, token, CancellationToken.None); }
            catch (Exception ex) when (ex is HttpRequestException or OperationCanceledException) { }
            throw;
        }
        _cloudDevice = device.Id;
        IsSyncConnected = true;
        SyncAccountDisplayName = name ?? (current is null ? null : CloudProfileLabel.ForSavedAccount(current)) ?? CloudFallbackName;
        CloudIdentityChanged();
    }
}
