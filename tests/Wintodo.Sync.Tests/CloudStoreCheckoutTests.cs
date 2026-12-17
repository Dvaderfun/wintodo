using Wintodo.Services;
using Wintodo.Sync.Cloud;

namespace Wintodo.Sync.Tests;

public class CloudStoreCheckoutTests
{
    private static CloudAccess State(CloudAccessState state) => new(state, null);
    private static readonly CloudAccess Expired = State(CloudAccessState.Expired);
    private static readonly CloudAccess Paid = State(CloudAccessState.PaidActive);

    [Fact]
    public async Task RestoreNeverChargesOrRequiresACatalog()
    {
        foreach (var access in new[] { Expired, Paid })
        {
            int restores = 0;
            var result = await CloudStoreCheckout.RunAsync(Expired, false, () => { restores++; return Task.FromResult(access); },
                () => throw new InvalidOperationException(), _ => throw new InvalidOperationException(),
                _ => throw new InvalidOperationException(), TestContext.Current.CancellationToken);
            Assert.Equal(1, restores);
            Assert.Equal(access == Paid ? CloudStoreOutcome.Active : CloudStoreOutcome.NoPurchase, result);
        }
    }

    [Theory]
    [InlineData(true, false, true, true, true, CloudAccessState.Expired, 0, 0, "Active")]
    [InlineData(false, true, true, true, true, CloudAccessState.Expired, 0, 1, "CheckAgain")]
    [InlineData(false, false, false, true, true, CloudAccessState.Expired, 0, 1, "Cancelled")]
    [InlineData(false, false, true, true, true, CloudAccessState.PaidActive, 0, 2, "Active")]
    [InlineData(false, false, true, true, true, CloudAccessState.TrialActive, 0, 2, "TrialActive")]
    [InlineData(false, false, true, false, false, CloudAccessState.Expired, 1, 2, "CheckAgain")]
    [InlineData(false, false, true, true, false, CloudAccessState.Expired, 1, 3, "CheckAgain")]
    [InlineData(false, false, true, true, true, CloudAccessState.Expired, 1, 3, "Active")]
    public async Task CheckoutRequiresAnExplicitChoiceAndOnlyServerVerificationCanGrantAccess(
        bool alreadyPaid, bool locallyOwned, bool choosesAnnual, bool storeSuccess, bool finalPaid,
        CloudAccessState precharge, int expectedCharges, int expectedRestores, string expectedOutcome)
    {
        int restores = 0, charges = 0;
        var outcome = await CloudStoreCheckout.RunAsync(alreadyPaid ? Paid : Expired, true,
            () => Task.FromResult(++restores switch { 1 => Expired, 2 => State(precharge), _ => finalPaid ? Paid : Expired }),
            () => Task.FromResult(new CloudStorePlans("1,90 €", "19,00 €", locallyOwned, "1,90 €", "19,00 €")),
            plans => { Assert.False(plans.HasActiveLicense); return Task.FromResult<CloudStoreTerm?>(choosesAnnual ? CloudStoreTerm.Year : null); },
            term => { Assert.Equal(CloudStoreTerm.Year, term); charges++; return Task.FromResult(storeSuccess); },
            TestContext.Current.CancellationToken);
        Assert.Equal(expectedCharges, charges);
        Assert.Equal(expectedRestores, restores);
        Assert.Equal(expectedOutcome, outcome.ToString());
    }

    [Fact]
    public async Task FailureToVerifyOwnershipCannotOpenCheckout()
    {
        await Assert.ThrowsAsync<HttpRequestException>(() => CloudStoreCheckout.RunAsync(Expired, true,
            () => throw new HttpRequestException("test conflict", null, System.Net.HttpStatusCode.Conflict),
            () => throw new InvalidOperationException(), _ => throw new InvalidOperationException(),
            _ => throw new InvalidOperationException(), TestContext.Current.CancellationToken));
    }
}
