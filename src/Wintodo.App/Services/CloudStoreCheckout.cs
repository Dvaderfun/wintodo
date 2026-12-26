using Wintodo.Sync.Cloud;

namespace Wintodo.Services;

internal enum CloudStoreTerm { Month, Year }
internal enum CloudStoreOutcome { Active, NoPurchase, TrialActive, Cancelled, CheckAgain }
internal sealed record CloudStorePlans(string MonthlyPrice, string AnnualPrice, bool HasActiveLicense,
    string MonthlyInitialPrice, string AnnualInitialPrice);

// This logic never interprets a local license as access. A second attempt always starts by
// checking the server and restoring with Microsoft's current user before offering a purchase.
internal static class CloudStoreCheckout
{
    internal static async Task<CloudStoreOutcome> RunAsync(CloudAccess access, bool subscribe,
        Func<Task<CloudAccess>> restore, Func<Task<CloudStorePlans>> loadPlans,
        Func<CloudStorePlans, Task<CloudStoreTerm?>> choose, Func<CloudStoreTerm, Task<bool>> purchase,
        CancellationToken ct)
    {
        if (access.State == CloudAccessState.PaidActive) return CloudStoreOutcome.Active;
        access = await restore();
        if (access.State == CloudAccessState.PaidActive) return CloudStoreOutcome.Active;
        if (!subscribe) return CloudStoreOutcome.NoPurchase;
        if (access.State == CloudAccessState.TrialActive) return CloudStoreOutcome.TrialActive;

        var plans = await loadPlans();
        if (plans.HasActiveLicense) return CloudStoreOutcome.CheckAgain;
        var term = await choose(plans);
        if (term is null) return CloudStoreOutcome.Cancelled;
        ct.ThrowIfCancellationRequested();
        // The choice dialog can remain open for a while. Recheck the same account/session
        // immediately before asking the Store to charge, including another device's purchase.
        access = await restore();
        if (access.State == CloudAccessState.PaidActive) return CloudStoreOutcome.Active;
        if (access.State == CloudAccessState.TrialActive) return CloudStoreOutcome.TrialActive;
        ct.ThrowIfCancellationRequested();
        if (!await purchase(term.Value)) return CloudStoreOutcome.CheckAgain;
        return (await restore()).State == CloudAccessState.PaidActive
            ? CloudStoreOutcome.Active : CloudStoreOutcome.CheckAgain;
    }
}
