using System.Diagnostics;
using System.Net;
using CommunityToolkit.Mvvm.ComponentModel;
using CommunityToolkit.Mvvm.Input;
using Microsoft.UI.Dispatching;
using Wintodo.Core.Models;
using Wintodo.Sync;
using Wintodo.Core.Services;
using Wintodo.Services;

namespace Wintodo.ViewModels;

public sealed partial class ShellViewModel
{
    private CalDavSyncService _syncService = null!;
    private DispatcherQueue _dispatcherQueue = null!;
    private Account? _syncAccount;
    private SyncRunStatus _lastSyncStatus;
    private int _enabledListCount;
    private long _syncStatusVersion;

    internal event Action<IReadOnlyList<SyncConflict>>? SyncConflictsRequested;
    internal event Func<string, Task<bool>>? PublishListRequested;
    internal event Func<string, Task<bool>>? DisconnectAccountRequested;

    [ObservableProperty]
    [NotifyCanExecuteChangedFor(nameof(ConnectCalDavCommand))]
    public partial string CalDavServerUrl { get; set; } = string.Empty;

    [ObservableProperty]
    [NotifyCanExecuteChangedFor(nameof(ConnectCalDavCommand))]
    public partial string CalDavUsername { get; set; } = string.Empty;

    [ObservableProperty]
    [NotifyCanExecuteChangedFor(nameof(ConnectCalDavCommand))]
    public partial string CalDavPassword { get; set; } = string.Empty;

    [ObservableProperty]
    [NotifyCanExecuteChangedFor(nameof(ConnectCalDavCommand))]
    [NotifyCanExecuteChangedFor(nameof(DisconnectCalDavCommand))]
    [NotifyCanExecuteChangedFor(nameof(SyncNowCommand))]
    [NotifyCanExecuteChangedFor(nameof(ConnectCloudCommand))]
    [NotifyCanExecuteChangedFor(nameof(DeleteCloudAccountCommand))]
    [NotifyCanExecuteChangedFor(nameof(RestoreCloudStoreCommand))]
    [NotifyCanExecuteChangedFor(nameof(SubscribeCloudStoreCommand))]
    public partial bool IsSyncBusy { get; set; }

    [ObservableProperty]
    [NotifyCanExecuteChangedFor(nameof(ConnectCalDavCommand))]
    [NotifyCanExecuteChangedFor(nameof(DisconnectCalDavCommand))]
    [NotifyCanExecuteChangedFor(nameof(SyncNowCommand))]
    [NotifyCanExecuteChangedFor(nameof(ConnectCloudCommand))]
    [NotifyCanExecuteChangedFor(nameof(DeleteCloudAccountCommand))]
    [NotifyCanExecuteChangedFor(nameof(RestoreCloudStoreCommand))]
    [NotifyCanExecuteChangedFor(nameof(SubscribeCloudStoreCommand))]
    public partial bool IsSyncConnected { get; set; }

    [ObservableProperty]
    public partial bool IsSyncConflictDialogLoaded { get; set; }

    [ObservableProperty]
    public partial string SyncAccountDisplayName { get; set; } = string.Empty;

    [ObservableProperty]
    public partial string SyncStatusText { get; set; } = string.Empty;

    public string SyncListSummary => _enabledListCount switch
    {
        0 when _cloudCheckRequired => _resources.GetString("Sync_NoSelectedLists"),
        0 => _resources.GetString("Sync_ChooseLists"),
        1 => _resources.GetString("Sync_OneSelectedList"),
        _ => string.Format(DisplayCulture.Current, _resources.GetString("Sync_SelectedLists"), _enabledListCount),
    };

    [ObservableProperty]
    public partial string SyncStatusGlyph { get; set; } = "\uE895";

    // SyncStatusText only renders inside the connected-account card, so a failed
    // connect \u2014 which leaves IsSyncConnected false \u2014 would otherwise report
    // nothing at all. These drive a section-level InfoBar instead.
    [ObservableProperty]
    public partial bool IsSyncErrorOpen { get; set; }

    [ObservableProperty]
    public partial string SyncErrorMessage { get; set; } = string.Empty;

    private void InitializeSync(CalDavSyncService syncService)
    {
        _syncService = syncService;
        _dispatcherQueue = DispatcherQueue.GetForCurrentThread();
        _syncService.StatusChanged += OnSyncStatusChanged;
        _syncService.ActiveListChanged += OnActiveSyncListChanged;
        SetSyncStatus(SyncRunStatus.Idle);
    }

    internal async Task InitializeSyncAsync(CancellationToken cancellationToken)
    {
        IReadOnlyList<Account> accounts = await _taskStore.GetAccountsAsync(cancellationToken);
        _syncAccount = accounts.FirstOrDefault();
        IsSyncConnected = _syncAccount is not null;
        await RestoreCloudAccessAsync(cancellationToken);
        if (!IsManagedCloud) SyncAccountDisplayName = _syncAccount?.DisplayName ?? string.Empty;
        bool hasPendingMoves = await _taskStore.HasPendingTaskMovesAsync(cancellationToken);
        if (hasPendingMoves && _syncAccount is null)
        {
            ShowPendingTaskMoveGuidance();
        }
        else
        {
            SetSyncStatus(hasPendingMoves ? SyncRunStatus.AttentionRequired
                : _syncAccount?.LastSync is null ? SyncRunStatus.Idle : SyncRunStatus.Success);
        }
    }

    [RelayCommand(CanExecute = nameof(CanConnectCalDav))]
    private async Task ConnectCalDavAsync()
    {
        IsSyncErrorOpen = false;
        SyncErrorMessage = string.Empty;
        IsSyncBusy = true;
        try
        {
            _syncAccount = await _syncService.ConnectAsync(
                CalDavUsername.Trim(),
                CalDavServerUrl.Trim(),
                CalDavUsername.Trim(),
                CalDavPassword);
            CalDavPassword = string.Empty;
            IsSyncConnected = true;
            SyncAccountDisplayName = _syncAccount.DisplayName;
            await RefreshNavigationAsync();
            await ExecuteSyncAndRefreshAsync(promptConflicts: true, CancellationToken.None);
        }
        catch (Exception exception)
        {
            Trace.WriteLine($"WINTODO_SYNC_CONNECT_EXCEPTION={DiagnosticException.Describe(exception)}");
            SetSyncStatus(SyncRunStatus.Error);
            SyncErrorMessage = FriendlySyncError(exception);
        }
        finally
        {
            IsSyncBusy = false;
        }
    }

    private bool CanConnectCalDav()
    {
        return !IsSyncConnected
            && !IsSyncBusy
            && !string.IsNullOrWhiteSpace(CalDavServerUrl)
            && !string.IsNullOrWhiteSpace(CalDavUsername)
            && !string.IsNullOrWhiteSpace(CalDavPassword);
    }

    [RelayCommand(CanExecute = nameof(CanUseCalDavAccount))]
    private async Task DisconnectCalDavAsync()
    {
        if (_syncAccount is not { } account || IsSyncBusy)
        {
            return;
        }

        IsSyncBusy = true;
        try
        {
            if (DisconnectAccountRequested is null || !await DisconnectAccountRequested.Invoke(SyncAccountDisplayName))
                return;
            await _syncService.DisconnectAsync(account);
            _syncAccount = null;
            ResetCloudDisplay();
            IsSyncConnected = false;
            SyncAccountDisplayName = string.Empty;
            await RefreshNavigationAsync();
        }
        catch (PendingTaskMoveException)
        {
            ShowPendingTaskMoveGuidance();
        }
        catch (Exception exception) when (exception is not OperationCanceledException)
        {
            Trace.WriteLine($"WINTODO_SYNC_DISCONNECT_EXCEPTION={DiagnosticException.Describe(exception)}");
            SetSyncStatus(SyncRunStatus.Error);
        }
        finally
        {
            IsSyncBusy = false;
        }
    }

    [RelayCommand(CanExecute = nameof(CanSyncNow))]
    private Task SyncNowAsync()
    {
        return RunSyncAsync(promptConflicts: true);
    }

    private bool CanUseCalDavAccount()
    {
        return IsSyncConnected && !IsSyncBusy;
    }

    private bool CanSyncNow() => CanUseCalDavAccount() && !(IsManagedCloud && _cloudCheckRequired);

    internal Task RunBackgroundSyncAsync(CancellationToken cancellationToken = default)
    {
        return !IsSyncConnected || IsSyncBusy
            ? Task.CompletedTask
            : RunSyncAsync(promptConflicts: true, cancellationToken);
    }

    internal bool CanCheckForegroundCloud => IsManagedCloud && !_cloudCheckRequired;

    internal bool IsForegroundCloudEdit(IReadOnlyList<long> ids) => CanCheckForegroundCloud &&
        SyncLists.Cast<SyncListOptionViewModel>().Any(row => row.List.IsSyncEnabled && ids.Contains(row.List.Id));

    // Don't disable the list picker, reset a text draft or rebuild navigation just to check an idle account.
    internal async Task<bool> CheckForegroundCloudAsync()
    {
        if (IsSyncBusy || _syncAccount is not { } account || !CanCheckForegroundCloud || CloudWritesPaused()) return true;
        var ct = _cloudLifetime.Token;
        bool ownsBusy = false;
        try
        {
            var changed = await _syncService.CheckForegroundChangesAsync(account, ct);
            if (_syncAccount != account || IsSyncBusy || CloudWritesPaused()) return true;
            if (changed.Count == 0)
            {
                ClearExpiredAccessLabel();
                if (_lastSyncStatus is SyncRunStatus.Offline or SyncRunStatus.Error) SetSyncStatus(SyncRunStatus.Success);
                return true;
            }
            IsSyncBusy = ownsBusy = true;
            var result = await _syncService.SyncForegroundChangesAsync(account, changed, ct);
            bool discovered = changed.Except(SyncLists.Cast<SyncListOptionViewModel>().Select(row => row.List.Id)).Any();
            await ApplySyncResultAsync(result, promptConflicts: false, refreshNavigation: discovered || result.PulledCount > 0 || result.PushedCount > 0, ct);
            // Keep unresolved conflicts available through Sync now; don't reopen a modal every five seconds.
            return result.Status == SyncRunStatus.Success;
        }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { return true; }
        catch (Exception e)
        {
            if (_syncAccount != account) return true;
            if (e is CalDavProtocolException { StatusCode: HttpStatusCode.Unauthorized }) CloudNeedsAccessCheck();
            else
            {
                bool transient = e is HttpRequestException or OperationCanceledException
                    or CalDavProtocolException
                    {
                        StatusCode: HttpStatusCode.TooManyRequests
                            or HttpStatusCode.BadGateway
                            or HttpStatusCode.ServiceUnavailable
                            or HttpStatusCode.GatewayTimeout
                    };
                SetSyncStatus(transient ? SyncRunStatus.Offline : SyncRunStatus.Error);
                if (!transient) SyncErrorMessage = FriendlySyncError(e);
            }
            return false;
        }
        finally { if (ownsBusy) IsSyncBusy = false; }
    }

    internal Task ResolveSyncConflictAsync(
        SyncConflict conflict,
        SyncConflictChoice choice,
        CancellationToken cancellationToken = default)
    {
        Undo.Invalidate([conflict.LocalTask.Uid]);
        return _syncService.ResolveConflictAsync(conflict, choice, cancellationToken);
    }

    internal Task PushConflictResolutionsAsync(CancellationToken cancellationToken = default)
    {
        return RunSyncAsync(promptConflicts: true, cancellationToken);
    }

    internal void DisposeSync()
    {
        _cloudLifetime.Cancel();
        _cloudLifetime.Dispose();
        _syncService.StatusChanged -= OnSyncStatusChanged;
        _syncService.ActiveListChanged -= OnActiveSyncListChanged;
        _taskStore.StoreChanged -= OnUndoStoreChanged;
        TaskList.DisposeUndo();
    }

    private async Task RunSyncAsync(
        bool promptConflicts,
        CancellationToken cancellationToken = default)
    {
        if (!IsSyncConnected || IsSyncBusy)
        {
            return;
        }

        IsSyncBusy = true;
        try
        {
            await ExecuteSyncAndRefreshAsync(promptConflicts, cancellationToken);
        }
        catch (Exception exception) when (exception is not OperationCanceledException)
        {
            Trace.WriteLine($"WINTODO_SYNC_EXCEPTION={DiagnosticException.Describe(exception)}");
            SetSyncStatus(SyncRunStatus.Error);
            SyncErrorMessage = FriendlySyncError(exception);
        }
        finally
        {
            IsSyncBusy = false;
        }
    }

    private async Task ExecuteSyncAndRefreshAsync(
        bool promptConflicts,
        CancellationToken cancellationToken)
    {
        if (IsManagedCloud && CloudWritesPaused()) return;
        SyncRunResult result = await _syncService.SyncAllAsync(cancellationToken);
        await ApplySyncResultAsync(result, promptConflicts, refreshNavigation: true, cancellationToken);
    }

    private async Task ApplySyncResultAsync(SyncRunResult result, bool promptConflicts, bool refreshNavigation, CancellationToken cancellationToken)
    {
        if (refreshNavigation) await RefreshNavigationAsync(cancellationToken);
        if (result.PulledCount > 0) await TaskList.ReloadAsync(cancellationToken);
        if (result.ServerStatusCode == HttpStatusCode.Unauthorized && IsManagedCloud)
            CloudNeedsAccessCheck();
        else if (result.IncompatibleCalendars.Count != 0)
        {
            SetSyncStatus(result.Status);
            SyncErrorMessage = string.Format(DisplayCulture.Current, _resources.GetString("Sync_IncompatibleCalendars"),
                string.Join(DisplayCulture.Current.TextInfo.ListSeparator + " ", result.IncompatibleCalendars));
            IsSyncErrorOpen = true;
        }
        else if (result.ServerStatusCode is { } code)
        {
            SetSyncStatus(result.Status);
            SyncErrorMessage = FriendlySyncError(new CalDavProtocolException(string.Empty, code) { WriteRejection = result.WriteRejection });
            IsSyncErrorOpen = true;
        }
        else
        {
            SetSyncStatus(result.Status);
            if (result.Status == SyncRunStatus.Success)
                ClearExpiredAccessLabel();
        }
        if (refreshNavigation) TaskList.RefreshOpenSuggestions();
        if (promptConflicts && result.Conflicts.Count > 0)
        {
            // A choice reviewed during this transfer already has the only available ContentDialog.
            if (_uploadReview is { } review) await review.Task.WaitAsync(cancellationToken);
            SyncConflictsRequested?.Invoke(result.Conflicts);
        }
    }

    private void OnSyncStatusChanged(object? sender, SyncStatusChangedEventArgs args)
    {
        if (!string.IsNullOrWhiteSpace(args.Message))
        {
            Trace.WriteLine($"WINTODO_SYNC_STATUS={(int)args.Status}");
        }

        long version = Volatile.Read(ref _syncStatusVersion);
        _dispatcherQueue.TryEnqueue(() =>
        {
            if (Volatile.Read(ref _syncStatusVersion) == version)
                ApplySyncStatusCore(args.Status);
        });
    }

    private void ShowPendingTaskMoveGuidance()
    {
        SetSyncStatus(SyncRunStatus.AttentionRequired);
        SyncErrorMessage = _resources.GetString("Sync_PendingMovesMessage");
        IsSyncErrorOpen = true;
    }

    private void SetSyncStatus(SyncRunStatus status)
    {
        Interlocked.Increment(ref _syncStatusVersion);
        ApplySyncStatusCore(status);
    }

    private void ApplySyncStatusCore(SyncRunStatus status)
    {
        _lastSyncStatus = status;
        if (IsManagedCloud && _cloudCheckRequired)
        {
            SyncStatusText = CloudPausedStatus;
            SyncStatusGlyph = "\uE769";
            IsSyncErrorOpen = false;
            SyncErrorMessage = string.Empty;
            return;
        }

        string key = status switch
        {
            SyncRunStatus.Syncing => "Sync_StatusSyncing",
            SyncRunStatus.Success when IsSyncConnected && _enabledListCount == 0 => "Sync_StatusNoLists",
            SyncRunStatus.Success => "Sync_StatusUpToDate",
            SyncRunStatus.Offline => "Sync_StatusOffline",
            SyncRunStatus.AttentionRequired => "Sync_StatusAttention",
            SyncRunStatus.Error => "Sync_StatusError",
            _ when IsSyncConnected => "Sync_StatusWaiting",
            _ => "Sync_StatusNotConnected",
        };
        SyncStatusText = _resources.GetString(key);
        SyncStatusGlyph = status switch
        {
            SyncRunStatus.Syncing => "\uE895",
            SyncRunStatus.Success when _enabledListCount == 0 => "\uE895",
            SyncRunStatus.Success => "\uE73E",
            SyncRunStatus.Offline => "\uE704",
            SyncRunStatus.AttentionRequired => "\uE7BA",
            SyncRunStatus.Error => "\uEA39",
            _ => "\uE895",
        };

        if (status == SyncRunStatus.Error)
        {
            // Service/provider messages can include account URLs or task content.
            SyncErrorMessage = _resources.GetString("Sync_ErrorRetry");
            IsSyncErrorOpen = true;
            return;
        }

        IsSyncErrorOpen = false;
        SyncErrorMessage = string.Empty;
    }

    private string FriendlySyncError(Exception exception)
    {
        if (exception is CalendarPublicationNeedsReviewException review)
            return string.Format(DisplayCulture.Current, _resources.GetString("Sync_ReviewPublication"),
                review.CalendarUrl.GetComponents(UriComponents.SchemeAndServer | UriComponents.Path, UriFormat.UriEscaped));
        return _resources.GetString(exception switch
        {
            CalDavProtocolException { StatusCode: HttpStatusCode.Unauthorized } => "Sync_CheckCredentials",
            CalDavProtocolException { WriteRejection: CalendarWriteRejection.InvalidData } => "Sync_ServerRejectedTask",
            CalDavProtocolException { WriteRejection: CalendarWriteRejection.UidConflict } => "Sync_ServerConflictingTask",
            CalDavProtocolException { StatusCode: HttpStatusCode.Forbidden } => "Sync_CheckPermission",
            CalDavProtocolException { StatusCode: HttpStatusCode.MethodNotAllowed } => "Sync_DeleteListNotSupported",
            CalDavProtocolException { StatusCode: HttpStatusCode.InsufficientStorage } when IsManagedCloud => "Sync_CloudCapacity",
            CalDavProtocolException { StatusCode: HttpStatusCode.InsufficientStorage } => "Sync_CheckCapacity",
            CalDavProtocolException { StatusCode: HttpStatusCode.TooManyRequests } when IsManagedCloud => "Cloud_TooManyRequests",
            CalDavProtocolException
            {
                StatusCode: HttpStatusCode.BadGateway
                    or HttpStatusCode.ServiceUnavailable
                    or HttpStatusCode.GatewayTimeout
            } when IsManagedCloud => "Cloud_Unavailable",
            CalDavProtocolException
            {
                StatusCode: HttpStatusCode.TooManyRequests
                    or HttpStatusCode.BadGateway
                    or HttpStatusCode.ServiceUnavailable
                    or HttpStatusCode.GatewayTimeout
            } => "Sync_CheckNetwork",
            ArgumentException => "Sync_CheckAddress",
            HttpRequestException or OperationCanceledException when IsManagedCloud => "Cloud_Unavailable",
            HttpRequestException or OperationCanceledException => "Sync_CheckNetwork",
            _ => "Sync_ErrorRetry",
        });
    }
}
