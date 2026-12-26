using CommunityToolkit.Mvvm.Input;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls.Primitives;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.Windows.ApplicationModel.Resources;
using System.ComponentModel;
using System.Globalization;
using Windows.ApplicationModel;
using Wintodo.ViewModels;
using Wintodo.Services;

namespace Wintodo.Controls;

public sealed partial class SettingsView : UserControl
{
    public static readonly DependencyProperty ViewModelProperty =
        DependencyProperty.Register(
            nameof(ViewModel),
            typeof(ShellViewModel),
            typeof(SettingsView),
            new PropertyMetadata(null, (sender, args) =>
            {
                if (sender is SettingsView { IsLoaded: true } view)
                    view.AttachDialogs(args.NewValue as ShellViewModel);
            }));

    private ShellViewModel? _dialogOwner;

    public SettingsView()
    {
        PackageVersion version = Package.Current.Id.Version;
        VersionText = string.Format(
            DisplayCulture.Current,
            new ResourceLoader().GetString("Settings_VersionFormat"),
            version.Major,
            version.Minor,
            version.Build,
            version.Revision);
        WeekStartOptions = [
            new ResourceLoader().GetString("Settings_WeekStartSystem"),
            .. DisplayCulture.Current.DateTimeFormat.DayNames,
        ];
        LicenceSections = [new ResourceLoader().GetString("SettingsLicencesText/Text")];
        InitializeComponent();
        Loaded += (_, _) => AttachDialogs(ViewModel);
        Unloaded += (_, _) => AttachDialogs(null);
    }

    public string VersionText { get; }

    private void OnCloudStatusChanged(object? sender, PropertyChangedEventArgs args)
    {
        // Announce from the active card: the status text itself is collapsed until the first message.
        if (args.PropertyName != nameof(ShellViewModel.CloudAccessText) || !IsLoaded ||
            sender is not ShellViewModel model || string.IsNullOrEmpty(model.CloudAccessText)) return;
        UIElement? host = CloudServiceCard.Visibility == Visibility.Visible ? CloudServiceCard
            : SyncAccountCard.Visibility == Visibility.Visible && model.IsManagedCloud ? SyncAccountCard
            : null;
        if (host is null) return;
        var peer = FrameworkElementAutomationPeer.FromElement(host)
            ?? FrameworkElementAutomationPeer.CreatePeerForElement(host);
        peer?.RaiseNotificationEvent(AutomationNotificationKind.Other, AutomationNotificationProcessing.MostRecent,
            model.CloudAccessText, "Wintodo.CloudStatus");
    }

    private void AttachDialogs(ShellViewModel? owner)
    {
        if (_dialogOwner == owner) return;
        if (_dialogOwner is not null)
        {
            _dialogOwner.PropertyChanged -= OnCloudStatusChanged;
            _dialogOwner.PublishListRequested -= ConfirmPublishListAsync;
            _dialogOwner.DisconnectAccountRequested -= ConfirmDisconnectAsync;
            _dialogOwner.StartCloudTrialRequested -= ConfirmCloudTrialAsync;
            _dialogOwner.DeleteCloudAccountRequested -= ConfirmDeleteCloudAccountAsync;
#if WINTODO_STORE_BILLING
            _dialogOwner.ChooseStoreSubscription -= ChooseStoreSubscriptionAsync;
#endif
            _dialogOwner.ChooseCloudDeviceToRevoke -= ChooseDeviceToRevokeAsync;
        }
        _dialogOwner = owner;
        if (owner is null) return;
        owner.PropertyChanged += OnCloudStatusChanged;
        owner.PublishListRequested += ConfirmPublishListAsync;
        owner.DisconnectAccountRequested += ConfirmDisconnectAsync;
        owner.StartCloudTrialRequested += ConfirmCloudTrialAsync;
        owner.DeleteCloudAccountRequested += ConfirmDeleteCloudAccountAsync;
#if WINTODO_STORE_BILLING
        owner.ChooseStoreSubscription += ChooseStoreSubscriptionAsync;
#endif
        owner.ChooseCloudDeviceToRevoke += ChooseDeviceToRevokeAsync;
    }

    public string[] WeekStartOptions { get; }

    public string[] LicenceSections { get; }

    private void OnLicencesExpanderLoaded(object sender, RoutedEventArgs args)
    {
        DispatcherQueue.TryEnqueue(() => AssignLicenceExpanderId(LicencesExpander));
    }

    private static void AssignLicenceExpanderId(DependencyObject root)
    {
        for (int index = 0; index < VisualTreeHelper.GetChildrenCount(root); index++)
        {
            DependencyObject child = VisualTreeHelper.GetChild(root, index);
            if (child is Expander)
            {
                AutomationProperties.SetAutomationId(child, "Todo.Settings.About.Licences.Toggle");
            }
            AssignLicenceExpanderId(child);
        }
    }

    public ShellViewModel ViewModel
    {
        get => (ShellViewModel)GetValue(ViewModelProperty);
        set => SetValue(ViewModelProperty, value);
    }

    public static Visibility BoolToVisibility(bool value)
    {
        return value ? Visibility.Visible : Visibility.Collapsed;
    }

    public static Visibility InvertBoolToVisibility(bool value)
    {
        return value ? Visibility.Collapsed : Visibility.Visible;
    }

    public static Visibility TextToVisibility(string? value) =>
        string.IsNullOrEmpty(value) ? Visibility.Collapsed : Visibility.Visible;

    [RelayCommand]
    private async Task ConfigureCalDavAsync()
    {
        if (ViewModel.IsSyncBusy || ViewModel.IsSyncConnected) return;
        CalDavDialog.XamlRoot = XamlRoot;
        await CalDavDialog.ShowAsync();
    }

    private void OnCalDavDialogOpened(ContentDialog sender, ContentDialogOpenedEventArgs args)
    {
        // A dismissed dialog keeps whatever was half-typed, so reopening it
        // restores the server and username but never the password.
        ViewModel.CalDavPassword = string.Empty;
        CalDavDialogError.IsOpen = false;
        DispatcherQueue.TryEnqueue(() =>
        {
            foreach (Popup popup in VisualTreeHelper.GetOpenPopupsForXamlRoot(XamlRoot))
            {
                SetDialogButtonId(popup.Child, "PrimaryButton", "Todo.Settings.Sync.Connect");
                SetDialogButtonId(popup.Child, "CloseButton", "Todo.Dialog.CalDav.Cancel");
            }
        });
        CalDavServerBox.Focus(FocusState.Programmatic);
    }

    private void OnCalDavDialogClosed(ContentDialog sender, ContentDialogClosedEventArgs args)
    {
        ViewModel.CalDavPassword = string.Empty;
    }

    private async Task<bool> ConfirmPublishListAsync(string message)
    {
        PublishListMessage.Text = message;
        PublishListDialog.XamlRoot = XamlRoot;
        return await PublishListDialog.ShowAsync() == ContentDialogResult.Primary;
    }

    private async Task<bool> ConfirmCloudTrialAsync()
    {
        var r = new ResourceLoader();
        var dialog = new SyncConfirmationDialog("Todo.Dialog.Cloud.Trial")
        {
            XamlRoot = XamlRoot, Title = r.GetString("Cloud_TrialTitle"), Content = r.GetString("Cloud_TrialTerms"),
            PrimaryButtonText = r.GetString("Cloud_StartTrial"), CloseButtonText = r.GetString("Cloud_Cancel"),
            DefaultButton = ContentDialogButton.Close,
        };
        return await dialog.ShowAsync() == ContentDialogResult.Primary;
    }

    private async Task<bool> ConfirmDeleteCloudAccountAsync(string account)
    {
        if (!IsLoaded || XamlRoot is null) return false;
        var r = new ResourceLoader();
        var body = new TextBlock
        {
            Text = string.Format(DisplayCulture.Current, r.GetString("Cloud_DeleteBody"), account),
            TextWrapping = TextWrapping.Wrap,
        };
        AutomationProperties.SetAutomationId(body, "Todo.Dialog.Cloud.DeleteAccount.Body");
        var manage = new HyperlinkButton
        {
            Content = r.GetString("Cloud_DeleteManageSubscription"),
            NavigateUri = new Uri("https://account.microsoft.com/services"),
        };
        AutomationProperties.SetAutomationId(manage, "Todo.Dialog.Cloud.DeleteAccount.ManageSubscription");
        var panel = new StackPanel { Spacing = 12 };
        panel.Children.Add(body);
        panel.Children.Add(manage);
        var dialog = new SyncConfirmationDialog("Todo.Dialog.Cloud.DeleteAccount")
        {
            XamlRoot = XamlRoot, Title = r.GetString("Cloud_DeleteTitle"), Content = panel,
            PrimaryButtonText = r.GetString("Cloud_DeleteConfirm"), CloseButtonText = r.GetString("Cloud_Cancel"),
            DefaultButton = ContentDialogButton.Close,
        };
        return await dialog.ShowAsync() == ContentDialogResult.Primary;
    }

    private async Task<bool> ConfirmDisconnectAsync(string account)
    {
        var r = new ResourceLoader();
        var dialog = new SyncConfirmationDialog("Todo.Dialog.Sync.Disconnect")
        {
            XamlRoot = XamlRoot, Title = r.GetString("Sync_DisconnectTitle"),
            Content = new TextBlock { Text = string.Format(DisplayCulture.Current, r.GetString("Sync_DisconnectBody"), account), TextWrapping = TextWrapping.Wrap },
            PrimaryButtonText = r.GetString("Sync_DisconnectConfirm"), CloseButtonText = r.GetString("Sync_KeepConnected"),
            DefaultButton = ContentDialogButton.Close,
        };
        return await dialog.ShowAsync() == ContentDialogResult.Primary;
    }

#if WINTODO_STORE_BILLING
    private async Task<CloudStoreTerm?> ChooseStoreSubscriptionAsync(CloudStorePlans plans)
    {
        if (!IsLoaded || XamlRoot is null) return null;
        var r = new ResourceLoader();
        var dialog = new SyncConfirmationDialog("Todo.Dialog.Cloud.Store")
        {
            XamlRoot = XamlRoot, Title = r.GetString("Cloud_StoreChoiceTitle"),
            Content = new TextBlock { Text = string.Format(DisplayCulture.Current, r.GetString("Cloud_StoreChoiceBody"),
                plans.MonthlyInitialPrice, plans.AnnualInitialPrice), TextWrapping = TextWrapping.Wrap },
            PrimaryButtonText = string.Format(DisplayCulture.Current, r.GetString("Cloud_StoreMonthly"), plans.MonthlyPrice),
            SecondaryButtonText = string.Format(DisplayCulture.Current, r.GetString("Cloud_StoreAnnual"), plans.AnnualPrice),
            CloseButtonText = r.GetString("Cloud_Cancel"), DefaultButton = ContentDialogButton.Close,
        };
        return (await dialog.ShowAsync()) switch
        {
            ContentDialogResult.Primary => CloudStoreTerm.Month,
            ContentDialogResult.Secondary => CloudStoreTerm.Year,
            _ => null,
        };
    }
#endif

    private async Task<int?> ChooseDeviceToRevokeAsync(IReadOnlyList<string> devices)
    {
        var r = new ResourceLoader();
        var picker = new ComboBox { Header = r.GetString("Cloud_ChooseDevice"), ItemsSource = devices };
        AutomationProperties.SetAutomationId(picker, "Todo.Dialog.Cloud.Devices.Picker");
        var panel = new StackPanel { Spacing = 12 };
        panel.Children.Add(new TextBlock { Text = r.GetString("Cloud_RevokeHint"), TextWrapping = TextWrapping.Wrap });
        panel.Children.Add(picker);
        var dialog = new SyncConfirmationDialog("Todo.Dialog.Cloud.Devices")
        {
            XamlRoot = XamlRoot, Title = r.GetString("Cloud_RevokeTitle"), Content = panel,
            PrimaryButtonText = r.GetString("Cloud_Revoke"), CloseButtonText = r.GetString("Cloud_Cancel"),
            DefaultButton = ContentDialogButton.Close, IsPrimaryButtonEnabled = false,
        };
        picker.SelectionChanged += (_, _) => dialog.IsPrimaryButtonEnabled = picker.SelectedIndex >= 0;
        return await dialog.ShowAsync() == ContentDialogResult.Primary ? picker.SelectedIndex : null;
    }

    private sealed partial class SyncConfirmationDialog : ContentDialog
    {
        public SyncConfirmationDialog(string id) => AutomationProperties.SetAutomationId(this, id);

        protected override void OnApplyTemplate()
        {
            base.OnApplyTemplate();
            string id = AutomationProperties.GetAutomationId(this);
            if (GetTemplateChild("PrimaryButton") is Button primary)
                AutomationProperties.SetAutomationId(primary, id + ".Confirm");
            if (GetTemplateChild("SecondaryButton") is Button secondary)
                AutomationProperties.SetAutomationId(secondary, id + ".Alternate");
            if (GetTemplateChild("CloseButton") is Button close)
                AutomationProperties.SetAutomationId(close, id + ".Cancel");
        }
    }

    private void OnPublishListDialogOpened(ContentDialog sender, ContentDialogOpenedEventArgs args)
    {
        DispatcherQueue.TryEnqueue(() =>
        {
            foreach (Popup popup in VisualTreeHelper.GetOpenPopupsForXamlRoot(XamlRoot))
            {
                SetDialogButtonId(popup.Child, "PrimaryButton", "Todo.Dialog.PublishList.Upload");
                SetDialogButtonId(popup.Child, "CloseButton", "Todo.Dialog.PublishList.Cancel");
            }
        });
    }

    public static bool CanSubmitCalDav(string server, string username, string password, bool isBusy)
    {
        return !isBusy && !string.IsNullOrWhiteSpace(server)
            && !string.IsNullOrWhiteSpace(username) && !string.IsNullOrWhiteSpace(password);
    }

    public static bool Not(bool value) => !value;

    private static void SetDialogButtonId(DependencyObject root, string name, string id)
    {
        for (int index = 0; index < VisualTreeHelper.GetChildrenCount(root); index++)
        {
            DependencyObject child = VisualTreeHelper.GetChild(root, index);
            if (child is FrameworkElement element
                && (element.Name == name || AutomationProperties.GetAutomationId(element) == name))
            {
                AutomationProperties.SetAutomationId(element, id);
                return;
            }
            SetDialogButtonId(child, name, id);
        }
    }

    private async void OnCalDavDialogPrimaryClick(
        ContentDialog sender,
        ContentDialogButtonClickEventArgs args)
    {
        if (ViewModel is not { } viewModel || !viewModel.ConnectCalDavCommand.CanExecute(null))
        {
            args.Cancel = true;
            return;
        }

        // The deferral keeps the dialog on screen for the round trip, so a
        // rejected credential is reported where it was typed instead of behind
        // a dialog that already dismissed itself.
        ContentDialogButtonClickDeferral deferral = args.GetDeferral();
        CalDavDialogError.IsOpen = false;
        try
        {
            await viewModel.ConnectCalDavCommand.ExecuteAsync(null);
            if (!viewModel.IsSyncConnected)
            {
                args.Cancel = true;
                CalDavDialogError.Message = viewModel.SyncErrorMessage;
                CalDavDialogError.IsOpen = true;
                viewModel.IsSyncErrorOpen = false;
            }
        }
        finally
        {
            deferral.Complete();
        }
    }
}
