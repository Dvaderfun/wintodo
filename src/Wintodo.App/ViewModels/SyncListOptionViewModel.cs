using CommunityToolkit.Mvvm.ComponentModel;
using Wintodo.Core.Models;

namespace Wintodo.ViewModels;

public sealed partial class SyncListOptionViewModel : ObservableObject
{
    private readonly Func<SyncListOptionViewModel, bool, Task> _changed;
    private bool _suppressChanged;

    internal SyncListOptionViewModel(
        TodoList list,
        string countDescription,
        string accessibleName,
        bool canEnableSync,
        Func<SyncListOptionViewModel, bool, Task> changed)
    {
        List = list;
        DisplayName = list.DisplayName;
        CountDescription = countDescription;
        AccessibleName = accessibleName;
        CanEnableSync = canEnableSync;
        _changed = changed;
        _suppressChanged = true;
        IsEnabled = list.IsSyncEnabled;
        _suppressChanged = false;
    }

    internal TodoList List { get; }

    public string DisplayName { get; }

    public string CountDescription { get; }

    public string AccessibleName { get; }

    public string AutomationId => $"Todo.Settings.Sync.List.{List.Uid}";

    [ObservableProperty]
    [NotifyPropertyChangedFor(nameof(IsAvailable))]
    public partial bool IsEnabled { get; set; }

    [ObservableProperty]
    [NotifyPropertyChangedFor(nameof(IsAvailable))]
    internal partial bool CanEnableSync { get; set; }

    [ObservableProperty]
    [NotifyPropertyChangedFor(nameof(IsAvailable))]
    private partial bool IsChanging { get; set; }

    public bool IsAvailable => !IsChanging && (IsEnabled || CanEnableSync);

    internal void SetWithoutCallback(bool value)
    {
        _suppressChanged = true;
        IsEnabled = value;
        _suppressChanged = false;
    }

    partial void OnIsEnabledChanged(bool value)
    {
        if (!_suppressChanged)
        {
            IsChanging = true;
            _ = ApplyChangeAsync(value);
        }
    }

    private async Task ApplyChangeAsync(bool value)
    {
        try
        {
            await _changed(this, value);
        }
        finally
        {
            IsChanging = false;
        }
    }
}
