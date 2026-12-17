using System.Net;
using System.Net.Http.Json;
using System.Text.Json.Serialization;

namespace Wintodo.Sync.Cloud;

public sealed partial class CloudAccountClient
{
    private const string MicrosoftBillingPath = "v1/account/billing/microsoft";

    public async Task<CloudStoreTicket> GetMicrosoftStoreTicketAsync(string account, string token, CancellationToken ct)
    {
        CloudResponse reply = await RequestAsync(HttpMethod.Get, MicrosoftBillingPath + "/ticket", token, HttpStatusCode.OK, ct);
        CheckAccount(reply, account);
        if (!IsStoreToken(reply.ServiceTicket) || !IsProductId(reply.MonthlyProductId)
            || !IsProductId(reply.AnnualProductId) || reply.MonthlyProductId == reply.AnnualProductId)
            throw new InvalidDataException("Invalid Microsoft Store billing configuration.");
        return new CloudStoreTicket(account, reply.ServiceTicket!, reply.MonthlyProductId!, reply.AnnualProductId!);
    }

    public async Task<CloudAccess> VerifyMicrosoftStorePurchaseAsync(string account, string token, string customerId,
        CancellationToken ct)
    {
        RequireAccountId(account);
        if (!IsStoreToken(customerId)) throw new InvalidDataException("Missing or invalid Store purchase key.");
        var content = JsonContent.Create(new MicrosoftStoreProof { CustomerId = customerId }, CloudJsonContext.Default.MicrosoftStoreProof);
        CloudResponse reply = await RequestAsync(HttpMethod.Post, MicrosoftBillingPath, token, HttpStatusCode.OK, ct, content);
        return ParseAccess(reply, account);
    }

    private static bool IsProductId(string? id) => id is { Length: 12 } &&
        id.All(c => c is >= '0' and <= '9' or >= 'A' and <= 'Z');

    private static bool IsStoreToken(string? value) => value is { Length: > 0 and <= 32768 }
        && value.All(c => c is >= '!' and <= '~');
}

// Avoid generated record ToString methods on objects that carry credentials.
public sealed class CloudStoreTicket(string accountId, string serviceTicket, string monthlyProductId, string annualProductId)
{
    public string AccountId { get; } = accountId;
    public string ServiceTicket { get; } = serviceTicket;
    public string MonthlyProductId { get; } = monthlyProductId;
    public string AnnualProductId { get; } = annualProductId;
}

internal sealed class MicrosoftStoreProof
{
    [JsonPropertyName("customer_id")] public required string CustomerId { get; init; }
}
