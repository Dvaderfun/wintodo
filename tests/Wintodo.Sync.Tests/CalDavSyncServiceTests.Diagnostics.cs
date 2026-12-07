using System.Net;
using Wintodo.Core.Models;
using Wintodo.Sync;

namespace Wintodo.Sync.Tests;

public sealed partial class CalDavSyncServiceTests
{
    [Fact]
    public async Task RefusedCalendarDoesNotBlockAnIndependentCalendarOrAcknowledgeTheRefusal()
    {
        var ct = TestContext.Current.CancellationToken;
        await using MoveTestFixture f = await MoveTestFixture.CreateAsync();
        var refused = await f.Store.CreateTaskAsync(new TodoTask { ListId = f.Source.Id, Summary = "First" }, ct);
        var independent = await f.Store.CreateTaskAsync(new TodoTask { ListId = f.Destination.Id, Summary = "Second",
            Description = "Legacy\u0002text" }, ct);
        f.Server.RejectPut = request => request.Url.StartsWith(f.Source.RemoteUrl!, StringComparison.Ordinal)
            ? new HttpResponseMessage(HttpStatusCode.Forbidden) : null;
        SyncRunResult result = await f.SyncAsync();
        Assert.Equal(SyncRunStatus.Error, result.Status);
        Assert.Equal(HttpStatusCode.Forbidden, result.ServerStatusCode);
        Assert.True(result.PushedCount > 0);
        Assert.Equal(independent.Description, Assert.Single(f.Server.Tasks(f.Destination.RemoteUrl!)).Description);
        Assert.Empty(f.Server.Tasks(f.Source.RemoteUrl!));
        Assert.Contains(await f.Store.GetPendingSyncChangesAsync(f.SourceAccount.Id, ct), c => c.EntityUid == refused.Uid);
        Assert.DoesNotContain(await f.Store.GetPendingSyncChangesAsync(f.SourceAccount.Id, ct), c => c.EntityUid == independent.Uid);
        await f.ReopenAsync();
        f.Server.RejectPut = null;
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        Assert.Equal(refused.Uid, Assert.Single(f.Server.Tasks(f.Source.RemoteUrl!)).Uid);
        Assert.Equal(independent.Uid, Assert.Single(f.Server.Tasks(f.Destination.RemoteUrl!)).Uid);
    }

    [Fact]
    public async Task InvalidTaskKeepsItsStepsQueuedWhileIndependentTasksInTheSameListSync()
    {
        var ct = TestContext.Current.CancellationToken;
        await using MoveTestFixture f = await MoveTestFixture.CreateAsync();
        var parent = await f.Store.CreateTaskAsync(new TodoTask { ListId = f.Source.Id, Summary = "Parent" }, ct);
        var step = await f.Store.CreateTaskAsync(new TodoTask { ListId = f.Source.Id, ParentUid = parent.Uid, Summary = "Step" }, ct);
        var sibling = await f.Store.CreateTaskAsync(new TodoTask { ListId = f.Source.Id, Summary = "Unrelated" }, ct);
        f.Server.RejectPut = request => request.Url.EndsWith(parent.Uid + ".ics", StringComparison.Ordinal)
            ? new HttpResponseMessage(HttpStatusCode.Forbidden)
            {
                Content = new StringContent("<error xmlns='DAV:'><valid-calendar-data xmlns='urn:ietf:params:xml:ns:caldav'/></error>",
                    System.Text.Encoding.UTF8, "application/xml"),
            } : null;
        SyncRunResult result = await f.SyncAsync();
        Assert.Equal(SyncRunStatus.Error, result.Status);
        Assert.Equal(HttpStatusCode.Forbidden, result.ServerStatusCode);
        Assert.Equal(CalendarWriteRejection.InvalidData, result.WriteRejection);
        Assert.Equal(sibling.Uid, Assert.Single(f.Server.Tasks(f.Source.RemoteUrl!)).Uid);
        Assert.DoesNotContain(f.Server.Requests, request => request.Method == "PUT" && request.Url.EndsWith(step.Uid + ".ics", StringComparison.Ordinal));
        await f.ReopenAsync();
        f.Server.RejectPut = null;
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        Assert.Equal(3, f.Server.Tasks(f.Source.RemoteUrl!).Count);
        Assert.Empty(await f.Store.GetPendingSyncChangesAsync(f.SourceAccount.Id, ct));
    }

    [Theory]
    [InlineData(false, SyncRunStatus.Offline, "TYPE=Http;STATUS=503")]
    [InlineData(true, SyncRunStatus.Error, "TYPE=Other;STATUS=403")]
    public async Task FailedSync_ReportsSafeCodesWithoutPrivateServerContent(
        bool protocolFailure, SyncRunStatus expectedStatus, string expectedDiagnostic)
    {
        await using SyncFixture fixture = await SyncFixture.CreateAsync();
        var (account, _) = await fixture.CreateMappedListAsync();
        using var handler = new PrivateFailureHandler(protocolFailure);
        using var http = new HttpClient(handler);
        using var sync = new CalDavSyncService(fixture.Store,
            new FakeCredentialStore(), fixture.Clock, http);
        var messages = new List<string?>();
        sync.StatusChanged += (_, args) => messages.Add(args.Message);

        SyncRunResult result = await sync.SyncAccountAsync(account,
            TestContext.Current.CancellationToken);

        Assert.Equal(expectedStatus, result.Status);
        Assert.Equal(expectedDiagnostic, result.ErrorMessage);
        Assert.Equal(expectedDiagnostic, Assert.Single(messages, message => message is not null));
    }

    private sealed class PrivateFailureHandler(bool protocolFailure) : HttpMessageHandler
    {
        protected override Task<HttpResponseMessage> SendAsync(
            HttpRequestMessage request, CancellationToken cancellationToken)
        {
            const string markers = "Bearer SYNTHETIC-TOKEN password=SYNTHETIC-PASSWORD "
                + "person@example.invalid SYNTHETIC-TASK SYNTHETIC-ACCOUNT "
                + "https://example.invalid/SYNTHETIC-ENDPOINT C:\\Users\\SYNTHETIC-OWNER\\private.db";
            Exception failure = protocolFailure
                ? new CalDavProtocolException(markers, HttpStatusCode.Forbidden, markers)
                : new HttpRequestException(markers, new Exception(markers), HttpStatusCode.ServiceUnavailable);
            return Task.FromException<HttpResponseMessage>(failure);
        }
    }
}
