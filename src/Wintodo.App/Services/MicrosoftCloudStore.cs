#if WINTODO_STORE_QUALIFICATION
using System.Runtime.InteropServices;
using System.Runtime.InteropServices.Marshalling;
using Windows.Services.Store;
using Wintodo.Sync.Cloud;

namespace Wintodo.Services;

// ADR-031: the only native commerce adapter. Not compiled into public or DEV builds.
internal sealed partial class MicrosoftCloudStore
{
    private readonly StoreContext _context;
    private StoreSku? _month, _year;

    [LibraryImport("kernel32.dll", StringMarshalling = StringMarshalling.Utf16)]
    private static partial int GetCurrentPackageFamilyName(ref uint length, [Out, MarshalUsing(ConstantElementCount = 65)] char[] buffer);

    internal static bool HasStoreIdentity()
    {
        // Desktop package identity includes both the package name and its publisher ID.
        var name = new char[65];
        uint length = (uint)name.Length;
        return GetCurrentPackageFamilyName(ref length, name) == 0 && length is > 0 and <= 65 &&
            name.AsSpan(0, (int)length - 1).SequenceEqual("47371DermenzhyStudio.Wintodo_rg7xtn0gdgdnp");
    }

    internal MicrosoftCloudStore(nint owner)
    {
        if (owner == 0) throw new InvalidOperationException("The Store requires an owning window.");
        _context = StoreContext.GetDefault();
        WinRT.Interop.InitializeWithWindow.Initialize(_context, owner);
    }

    internal async Task<string> PurchaseIdAsync(CloudStoreTicket ticket, CancellationToken ct) =>
        await _context.GetCustomerPurchaseIdAsync(ticket.ServiceTicket, ticket.AccountId).AsTask(ct);

    internal async Task<CloudStorePlans> PlansAsync(CloudStoreTicket ticket, CancellationToken ct)
    {
        // Only this package's associated products, then only the two IDs the signed-in service allowed.
        var catalog = await _context.GetAssociatedStoreProductsAsync(["Durable"]).AsTask(ct);
        if (catalog.ExtendedError is not null) throw new InvalidDataException("The Store catalog is unavailable.");
        var month = Select(catalog, ticket.MonthlyProductId, CloudStoreTerm.Month);
        var year = Select(catalog, ticket.AnnualProductId, CloudStoreTerm.Year);
        var license = await _context.GetAppLicenseAsync().AsTask(ct);
        bool owned = license.AddOnLicenses.Values.Any(l => l.IsActive &&
            (l.SkuStoreId.StartsWith(ticket.MonthlyProductId + "/", StringComparison.Ordinal) ||
             l.SkuStoreId.StartsWith(ticket.AnnualProductId + "/", StringComparison.Ordinal)));
        (_month, _year) = (month, year);
        return new(month.Price.FormattedRecurrencePrice, year.Price.FormattedRecurrencePrice, owned,
            month.Price.FormattedPrice, year.Price.FormattedPrice);
    }

    private static StoreSku Select(StoreProductQueryResult catalog, string id, CloudStoreTerm term)
    {
        if (!catalog.Products.TryGetValue(id, out var product) || product.StoreId != id || product.ProductKind != "Durable" ||
            product.Skus.Count != 1 || product.Skus[0] is not { IsSubscription: true } sku ||
            sku.SubscriptionInfo is not { HasTrialPeriod: false } info || !sku.StoreId.StartsWith(id + "/", StringComparison.Ordinal) ||
            string.IsNullOrWhiteSpace(sku.Price.FormattedPrice) || string.IsNullOrWhiteSpace(sku.Price.FormattedRecurrencePrice))
            throw new InvalidDataException("Unexpected Store subscription.");
        bool valid = term == CloudStoreTerm.Month
            ? info.BillingPeriod == 1 && info.BillingPeriodUnit == StoreDurationUnit.Month
            : (info.BillingPeriod == 1 && info.BillingPeriodUnit == StoreDurationUnit.Year) ||
              (info.BillingPeriod == 12 && info.BillingPeriodUnit == StoreDurationUnit.Month);
        return valid ? sku : throw new InvalidDataException("Unexpected Store billing period.");
    }

    internal async Task<bool> PurchaseAsync(CloudStoreTerm term)
    {
        var sku = (term == CloudStoreTerm.Month ? _month : _year)
            ?? throw new InvalidOperationException("Load the Store offer first.");
        // Do not cancel or retry an in-flight commerce operation: a charge may already have committed.
        var result = await sku.RequestPurchaseAsync();
        return result.ExtendedError is null && result.Status is StorePurchaseStatus.Succeeded or StorePurchaseStatus.AlreadyPurchased;
    }
}
#endif
