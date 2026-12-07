using CommunityToolkit.Mvvm.ComponentModel;
using Wintodo.Core.Models;

namespace Wintodo.ViewModels;

public sealed partial class SyncListOptionViewModel(
    TodoList initialList,
    Func<SyncListOptionViewModel, bool, Task> changed) : ObservableObject
{
    private bool _refreshing;
    internal TodoList List { get; private set; } = initialList;
    internal bool IsApplyingChoice { get; set; }
    public string AutomationId => $"Todo.Settings.Sync.List.{List.Uid}";
    public string ProgressAutomationId => $"Todo.Settings.Sync.Progress.{List.Uid}";
    public string ActivityAutomationId => $"Todo.Settings.Sync.Activity.{List.Uid}";

    [ObservableProperty] public partial string DisplayName { get; set; } = string.Empty;
    [ObservableProperty] public partial string CountDescription { get; set; } = string.Empty;
    [ObservableProperty] public partial string RowDescription { get; set; } = string.Empty;
    [ObservableProperty] public partial string AccessibleName { get; set; } = string.Empty;
    [ObservableProperty] public partial string ActivityText { get; set; } = string.Empty;
    [ObservableProperty] public partial bool ShowProgress { get; set; }
    [ObservableProperty, NotifyPropertyChangedFor(nameof(IsAvailable))]
    public partial bool IsEnabled { get; set; }
    [ObservableProperty, NotifyPropertyChangedFor(nameof(IsAvailable))]
    internal partial bool CanEnableSync { get; set; }
    [ObservableProperty, NotifyPropertyChangedFor(nameof(IsAvailable))]
    internal partial bool IsChoosing { get; set; }

    public bool IsAvailable => !IsChoosing && (IsEnabled || CanEnableSync);

    internal void Refresh(TodoList list, string count, string description, string accessibleName, bool canEnable)
    {
        List = list;
        DisplayName = list.DisplayName;
        CountDescription = count;
        RowDescription = description;
        AccessibleName = accessibleName;
        CanEnableSync = canEnable;
        // A navigation refresh can complete while this user's choice is awaiting the network.
        if (!IsChoosing) RestoreSwitch();
    }

    internal void RestoreSwitch()
    {
        _refreshing = true;
        try { IsEnabled = List.IsSyncEnabled; }
        finally { _refreshing = false; }
    }

    partial void OnIsEnabledChanged(bool value)
    {
        if (!_refreshing) _ = changed(this, value);
    }
}
