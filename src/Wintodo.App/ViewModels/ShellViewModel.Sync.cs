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
    [NotifyCanExecuteChangedFor(nameof(RestoreCloudStoreCommand))]
    [NotifyCanExecuteChangedFor(nameof(SubscribeCloudStoreCommand))]
    public partial bool IsSyncBusy { get; set; }

    [ObservableProperty]
    [NotifyCanExecuteChangedFor(nameof(ConnectCalDavCommand))]
    [NotifyCanExecuteChangedFor(nameof(DisconnectCalDavCommand))]
    [NotifyCanExecuteChangedFor(nameof(SyncNowCommand))]
    [NotifyCanExecuteChangedFor(nameof(ConnectCloudCommand))]
    [NotifyCanExecuteChangedFor(nameof(RestoreCloudStoreCommand))]
    [NotifyCanExecuteChangedFor(nameof(SubscribeCloudStoreCommand))]
    [NotifyPropertyChangedFor(nameof(ShowCloudAccount))]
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

    [ObservableProperty]
    public partial IList<object> ServerSyncLists { get; set; } = [];

    [ObservableProperty]
    public partial IList<object> DeviceSyncLists { get; set; } = [];

    private void InitializeSync(CalDavSyncService syncService)
    {
        _syncService = syncService;
        _dispatcherQueue = DispatcherQueue.GetForCurrentThread();
        _syncService.StatusChanged += OnSyncStatusChanged;
        SetSyncStatus(SyncRunStatus.Idle);
    }

    internal async Task InitializeSyncAsync(CancellationToken cancellationToken)
    {
        IReadOnlyList<Account> accounts = await _taskStore.GetAccountsAsync(cancellationToken);
        _syncAccount = accounts.FirstOrDefault();
        IsSyncConnected = _syncAccount is not null;
        SyncAccountDisplayName = _syncAccount?.DisplayName ?? string.Empty;
        await RestoreCloudAccessAsync(cancellationToken);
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

    private void LoadSyncListOptions(IReadOnlyList<TodoList> lists)
    {
        var server = new List<object>();
        var device = new List<object>();
        int enabledListCount = 0;
        foreach (TodoList list in lists.Where(list => !list.IsDeleted))
        {
            bool onServer = list.AccountId is not null && list.RemoteUrl is not null;
            string count = string.Format(DisplayCulture.Current, _resources.GetString("Sync_OpenTaskCount"),
                list.IncompleteTaskCount);
            string label = string.Format(DisplayCulture.Current, _resources.GetString(
                onServer ? "Sync_ServerListLabel" : "Sync_DeviceListLabel"), list.DisplayName);
            (onServer ? server : device).Add(new SyncListOptionViewModel(list, count, label, !_cloudCheckRequired, SetListSyncEnabledAsync));
            if (onServer && list.IsSyncEnabled) enabledListCount++;
        }
        ServerSyncLists = server;
        DeviceSyncLists = device;
        if (_enabledListCount != enabledListCount)
        {
            _enabledListCount = enabledListCount;
            OnPropertyChanged(nameof(SyncListSummary));
        }
        if (_lastSyncStatus is SyncRunStatus.Success or SyncRunStatus.Idle)
            SetSyncStatus(_lastSyncStatus);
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
        }
        finally
        {
            IsSyncBusy = false;
        }
    }

    private async Task SetListSyncEnabledAsync(
        SyncListOptionViewModel option,
        bool isEnabled)
    {
        if (_syncAccount is null || IsSyncBusy)
        {
            option.SetWithoutCallback(!isEnabled);
            return;
        }

        IsSyncBusy = true;
        bool choiceSaved = false;
        try
        {
            if (isEnabled && IsManagedCloud && CloudWritesPaused()) { option.SetWithoutCallback(false); return; }
            if (isEnabled && option.List.RemoteUrl is null)
            {
                string message = string.Format(DisplayCulture.Current, _resources.GetString("Sync_PublishMessage"),
                    option.DisplayName, IsManagedCloud ? _syncAccount.Username : _syncAccount.DisplayName, new Uri(_syncAccount.ServerUrl).Authority,
                    option.CountDescription);
                if (PublishListRequested is null || !await PublishListRequested.Invoke(message))
                {
                    option.SetWithoutCallback(false);
                    return;
                }
                // Access can expire while the user reviews the destination.
                if (IsManagedCloud && CloudWritesPaused()) { option.SetWithoutCallback(false); return; }
            }
            await _syncService.SetListSyncEnabledAsync(
                _syncAccount,
                option.List,
                isEnabled);
            choiceSaved = true;
            await RefreshNavigationAsync();
            if (isEnabled)
            {
                await ExecuteSyncAndRefreshAsync(promptConflicts: true, CancellationToken.None);
            }
        }
        catch (PendingTaskMoveException) when (!choiceSaved)
        {
            option.SetWithoutCallback(!isEnabled);
            ShowPendingTaskMoveGuidance();
        }
        catch (Exception exception)
        {
            // This command has no caller cancellation token. A transport timeout can
            // arrive as OperationCanceledException and must also restore the toggle.
            Trace.WriteLine($"WINTODO_SYNC_LIST_EXCEPTION={DiagnosticException.Describe(exception)}");
            if (!choiceSaved) option.SetWithoutCallback(!isEnabled);
            else
            {
                // Discovery and first sync can fail after the choice is durable. Never
                // present an enabled upload as private because the refresh failed.
                try { LoadSyncListOptions(await _taskStore.GetListsAsync()); }
                catch (Exception readError) { Trace.WriteLine($"WINTODO_SYNC_LIST_RELOAD={DiagnosticException.Describe(readError)}"); }
            }
            SetSyncStatus(SyncRunStatus.Error);
            SyncErrorMessage = choiceSaved ? _resources.GetString("Sync_ListChoiceSavedRetry") : FriendlySyncError(exception);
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
        await RefreshNavigationAsync(cancellationToken);
        if (result.ServerStatusCode == HttpStatusCode.Unauthorized && IsManagedCloud)
            CloudNeedsAccessCheck();
        else if (result.IncompatibleCalendars.Count != 0)
        {
            SyncErrorMessage = string.Format(DisplayCulture.Current, _resources.GetString("Sync_IncompatibleCalendars"),
                string.Join(DisplayCulture.Current.TextInfo.ListSeparator + " ", result.IncompatibleCalendars));
            IsSyncErrorOpen = true;
        }
        else if (result.ServerStatusCode is { } code)
            SyncErrorMessage = FriendlySyncError(new CalDavProtocolException(string.Empty, code));
        TaskList.RefreshOpenSuggestions();
        if (promptConflicts && result.Conflicts.Count > 0)
        {
            SyncConflictsRequested?.Invoke(result.Conflicts);
        }
    }

    private void OnSyncStatusChanged(object? sender, SyncStatusChangedEventArgs args)
    {
        if (!string.IsNullOrWhiteSpace(args.Message))
        {
            Trace.WriteLine($"WINTODO_SYNC_STATUS={(int)args.Status}");
        }

        _dispatcherQueue.TryEnqueue(() => SetSyncStatus(args.Status));
    }

    private void ShowPendingTaskMoveGuidance()
    {
        SetSyncStatus(SyncRunStatus.AttentionRequired);
        SyncErrorMessage = _resources.GetString("Sync_PendingMovesMessage");
        IsSyncErrorOpen = true;
    }

    private void SetSyncStatus(SyncRunStatus status)
    {
        _lastSyncStatus = status;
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
        if (IsManagedCloud && _cloudCheckRequired)
            SyncStatusText = CloudPausedStatus;
        SyncStatusGlyph = IsManagedCloud && _cloudCheckRequired ? "\uE769" : status switch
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
            CalDavProtocolException { StatusCode: HttpStatusCode.Forbidden } => "Sync_CheckPermission",
            CalDavProtocolException { StatusCode: HttpStatusCode.InsufficientStorage } when IsManagedCloud => "Sync_CloudCapacity",
            CalDavProtocolException { StatusCode: HttpStatusCode.InsufficientStorage } => "Sync_CheckCapacity",
            ArgumentException => "Sync_CheckAddress",
            HttpRequestException or OperationCanceledException => "Sync_CheckNetwork",
            _ => "Sync_ErrorRetry",
        });
    }
}
