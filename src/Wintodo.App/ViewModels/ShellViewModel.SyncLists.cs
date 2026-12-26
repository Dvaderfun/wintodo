using System.Diagnostics;
using System.Net;
using CommunityToolkit.Mvvm.ComponentModel;
using Wintodo.Core.Models;
using Wintodo.Core.Services;
using Wintodo.Services;
using Wintodo.Sync;
using Wintodo.Sync.Cloud;

namespace Wintodo.ViewModels;

public sealed partial class ShellViewModel
{
    // SettingsExpander.ItemsSource projects IList<object> in packaged Native AOT.
    [ObservableProperty] public partial IList<object> SyncLists { get; set; } = [];
    private TaskCompletionSource? _syncIdle;
    private TaskCompletionSource? _uploadReview;
    private long? _activeListId;

    partial void OnIsSyncBusyChanged(bool value)
    {
        if (value) _syncIdle = new(TaskCreationOptions.RunContinuationsAsynchronously);
        else
        {
            var ready = _syncIdle;
            _syncIdle = null;
            ready?.TrySetResult();
        }
    }

    private void LoadSyncListOptions(IReadOnlyList<TodoList> lists)
    {
        var existing = SyncLists.Cast<SyncListOptionViewModel>().ToDictionary(row => row.List.Uid, StringComparer.Ordinal);
        var options = new List<object>();
        int enabledListCount = 0;
        foreach (TodoList list in lists.Where(list => !list.IsDeleted))
        {
            if (!existing.TryGetValue(list.Uid, out var option)) option = new(list, SetListSyncEnabledAsync, SetTasksViewAsync);
            RefreshSyncListOption(option, list);
            ShowTransferActivity(option);
            options.Add(option);
            if (list.IsSyncEnabled) enabledListCount++;
        }
        if (!SyncLists.SequenceEqual(options)) SyncLists = options;
        if (_enabledListCount != enabledListCount)
        {
            _enabledListCount = enabledListCount;
            OnPropertyChanged(nameof(SyncListSummary));
        }
        if (_lastSyncStatus is SyncRunStatus.Success or SyncRunStatus.Idle) SetSyncStatus(_lastSyncStatus);
    }

    private void RefreshSyncListOption(SyncListOptionViewModel option, TodoList list)
    {
        bool linked = list.AccountId is not null && list.RemoteUrl is not null;
        string count = string.Format(DisplayCulture.Current, _resources.GetString("Sync_OpenTaskCount"), list.IncompleteTaskCount);
        string descriptionKey = !linked ? (list.IsDefault && IsManagedCloud ? "Sync_DefaultDeviceRow" : "Sync_DeviceRow")
            : list.IncludedInCloudDefault ? "Sync_IncludedServerRow" : list.IsDefault ? "Sync_DefaultServerRow"
            : _syncAccount is { } account && list.RemoteUrl == CloudDavBinding.CanonicalTasksUrl(account)
                ? "Sync_CloudCalendarRow" : "Sync_ServerRow";
        string description = string.Format(DisplayCulture.Current, _resources.GetString(descriptionKey), count);
        string name = string.Format(DisplayCulture.Current, _resources.GetString(linked ? "Sync_ServerListLabel" : "Sync_DeviceListLabel"), list.DisplayName);
        option.Refresh(list, count, description, name, !_cloudCheckRequired);
        option.CanChangeTasksView = IsManagedCloud && !_cloudCheckRequired && list.CanChooseCloudDefaultInclusion;
        option.TasksViewAction = option.CanChangeTasksView
            ? _resources.GetString(list.IncludedInCloudDefault ? "Sync_ShowSeparately" : "Sync_ShowInTasks") : string.Empty;
    }

    private async Task SetTasksViewAsync(SyncListOptionViewModel row, bool included)
    {
        if (_syncAccount is not { } account || !IsManagedCloud || _cloudCheckRequired || row.IsChoosing ||
            row.List.AccountId != account.Id || !row.CanChangeTasksView || !SyncLists.Contains(row)) return;
        var ct = _cloudLifetime.Token;
        row.IsChoosing = true;
        try
        {
            await _taskStore.SetCloudDefaultInclusionAsync(account.Id, row.List.Id, included, ct, expectedRemoteUrl: row.List.RemoteUrl);
            await RefreshNavigationAsync(ct);
        }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { }
        catch (Exception error)
        {
            Trace.WriteLine($"WINTODO_TASKS_VIEW_EXCEPTION={DiagnosticException.Describe(error)}");
            SyncErrorMessage = _resources.GetString("Sync_TasksViewUnavailable");
            IsSyncErrorOpen = true;
        }
        finally { row.IsChoosing = false; }
    }

    private void OnActiveSyncListChanged(long? id) => _dispatcherQueue.TryEnqueue(() =>
    {
        long? previous = _activeListId;
        _activeListId = id;
        foreach (SyncListOptionViewModel row in SyncLists)
            if (row.List.Id == previous || row.List.Id == id) ShowTransferActivity(row);
    });

    private void ShowTransferActivity(SyncListOptionViewModel row)
    {
        row.ShowProgress = row.IsApplyingChoice || row.List.Id == _activeListId;
        if (!row.IsChoosing)
            row.ActivityText = row.ShowProgress ? _resources.GetString("Sync_StatusSyncing") : string.Empty;
    }

    private async Task SetListSyncEnabledAsync(SyncListOptionViewModel option, bool isEnabled)
    {
        if (_syncAccount is not { } account || option.IsChoosing) return;
        var ct = _cloudLifetime.Token;
        string? originalRemote = option.List.RemoteUrl;
        bool ownsBusy = false, saved = false;
        option.IsChoosing = true;
        try
        {
            if (isEnabled && IsManagedCloud && CloudWritesPaused()) return;
            if (isEnabled && IsManagedCloud && !await _syncService.HasStoredDevicePasswordAsync(account, ct))
            {
                CloudNeedsAccessCheck();
                return;
            }
            if (isEnabled && originalRemote is null)
            {
                // A local list needs explicit consent, even if a server list has the same name.
                // Review now; accepting a dialog must not depend on a previous list finishing.
                if (PublishListRequested is not { } review || _uploadReview is not null) return;
                var completed = _uploadReview = new(TaskCreationOptions.RunContinuationsAsynchronously);
                try
                {
                    if (!await review(PublishListMessage(account, option))) return;
                }
                finally
                {
                    _uploadReview = null;
                    completed.TrySetResult();
                }
            }

            option.ActivityText = _resources.GetString(isEnabled ? "Sync_QueuedEnable" : "Sync_QueuedPause");
            ShowTransferActivity(option);
            // Runs on the UI dispatcher. Each waiter rechecks the gate because a different
            // choice may take the turn first. No two operations can own IsSyncBusy at once.
            while (_syncIdle is { } idle) await idle.Task.WaitAsync(ct);
            ct.ThrowIfCancellationRequested();
            if (_syncAccount != account || !SyncLists.Contains(option) || option.List.RemoteUrl != originalRemote)
                return;
            if (isEnabled && IsManagedCloud && CloudWritesPaused()) return;
            if (isEnabled && IsManagedCloud && !await _syncService.HasStoredDevicePasswordAsync(account, ct))
            {
                CloudNeedsAccessCheck();
                return;
            }
            IsSyncBusy = ownsBusy = true;
            option.ActivityText = _resources.GetString("Sync_ApplyingChoice");
            option.IsApplyingChoice = true;
            ShowTransferActivity(option);
            var selected = option.List;
            await _syncService.SetListSyncEnabledAsync(account, selected, isEnabled, ct);
            saved = true;
            // The service updates the committed binding. Show it even if a concurrent
            // navigation refresh replaced its snapshot, or the subsequent refresh fails.
            RefreshSyncListOption(option, selected);
            await RefreshNavigationAsync(ct);
        }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { return; }
        catch (PendingTaskMoveException) when (!saved) { ShowPendingTaskMoveGuidance(); }
        catch (CalDavProtocolException error) when (!saved && IsManagedCloud && error.StatusCode == HttpStatusCode.Unauthorized)
        {
            CloudNeedsAccessCheck();
            return;
        }
        catch (Exception error)
        {
            Trace.WriteLine($"WINTODO_SYNC_LIST_EXCEPTION={DiagnosticException.Describe(error)}");
            SetSyncStatus(SyncRunStatus.Error);
            SyncErrorMessage = saved ? _resources.GetString("Sync_ListChoiceSavedRetry") : FriendlySyncError(error);
            return;
        }
        finally
        {
            option.IsApplyingChoice = false;
            option.IsChoosing = false;
            option.RestoreSwitch();
            ShowTransferActivity(option);
            if (ownsBusy) IsSyncBusy = false;
        }
        // The choice is durable. This switch and the others stay interactive during transfer.
        if (saved && isEnabled && !ct.IsCancellationRequested)
        {
            try { await RunSyncAsync(promptConflicts: true, ct); }
            catch (OperationCanceledException) when (ct.IsCancellationRequested) { }
        }
    }
}
