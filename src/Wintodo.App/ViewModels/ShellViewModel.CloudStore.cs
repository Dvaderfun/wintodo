using System.Net;
using CommunityToolkit.Mvvm.Input;
using Wintodo.Services;
using Wintodo.Sync.Cloud;

namespace Wintodo.ViewModels;

public sealed partial class ShellViewModel
{
    public bool HasStoreQualification
    {
        get
        {
#if WINTODO_STORE_BILLING
            return HasCloudRegistration;
#else
            return false;
#endif
        }
    }

    private bool CanUseCloudStore() => HasStoreQualification && CanConnectCloud();

    [RelayCommand(CanExecute = nameof(CanUseCloudStore))]
    private Task RestoreCloudStoreAsync() => UseCloudStoreAsync(false);

    [RelayCommand(CanExecute = nameof(CanUseCloudStore))]
    private Task SubscribeCloudStoreAsync() => UseCloudStoreAsync(true);

#if WINTODO_STORE_BILLING
    internal event Func<CloudStorePlans, Task<CloudStoreTerm?>>? ChooseStoreSubscription;

    private async Task UseCloudStoreAsync(bool subscribe)
    {
        if (!CanUseCloudStore() || _cloud.Value is not { } cfg || ChooseStoreSubscription is not { } choose) return;
        var ct = _cloudLifetime.Token;
        IsSyncBusy = true;
        try
        {
            SetUnconnectedCloud(null);
            var signIn = await GetCloudSignInAsync(cfg, ct);
            if (signIn is null) return;
            string token = signIn.AccessToken;
            using var api = new CloudAccountClient(cfg.ApiOrigin!);
            string account = _syncAccount?.Username ?? await api.RegisterAsync(token, ct);
            var access = await api.GetStatusAsync(account, token, ct);
            if (_syncAccount is null) SetUnconnectedCloud((account, CloudSignInName(signIn)));
            if (IsManagedCloud && access.State is not (CloudAccessState.PaidActive or CloudAccessState.TrialActive))
            {
                _cloudUntil = null;
                CloudNeedsAccessCheck();
                await _taskStore.SetSettingAsync(CloudSetting(_syncAccount!, "until"), string.Empty, ct);
            }
            var store = new Lazy<MicrosoftCloudStore>(() => new(App.WindowHandle));
            CloudStoreTicket? offered = null;
            async Task<CloudAccess> Restore()
            {
                var ticket = await api.GetMicrosoftStoreTicketAsync(account, token, ct);
                if (offered is not null && (offered.MonthlyProductId != ticket.MonthlyProductId ||
                                             offered.AnnualProductId != ticket.AnnualProductId))
                    throw new InvalidDataException("Store offers changed.");
                offered = ticket;
                string key = await store.Value.PurchaseIdAsync(ticket, ct);
                return await api.VerifyMicrosoftStorePurchaseAsync(account, token, key, ct);
            }
            var result = await CloudStoreCheckout.RunAsync(access, subscribe, Restore,
                () => store.Value.PlansAsync(offered!, ct), choose, term => store.Value.PurchaseAsync(term), ct);
            CloudAccessText = _resources.GetString(result switch
            {
                CloudStoreOutcome.Active => "Cloud_StoreVerified",
                CloudStoreOutcome.TrialActive => "Cloud_StoreTrialActive",
                CloudStoreOutcome.NoPurchase => "Cloud_StoreNoPurchase",
                CloudStoreOutcome.Cancelled => "Cloud_StoreCancelled",
                _ => "Cloud_StoreCheckAgain",
            });
        }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { }
        catch (MicrosoftSignInException ex) when (ex.Failure == MicrosoftSignInFailure.Cancelled)
        { CloudAccessText = _resources.GetString("Cloud_SignInCancelled"); }
        catch (Exception ex)
        {
            CloudAccessText = _resources.GetString(ex is HttpRequestException { StatusCode: HttpStatusCode.Conflict }
                ? "Cloud_StoreOtherAccount" : "Cloud_StoreCheckAgain");
        }
        finally { IsSyncBusy = false; }
    }
#else
    private static Task UseCloudStoreAsync(bool subscribe) => Task.CompletedTask;
#endif
}
