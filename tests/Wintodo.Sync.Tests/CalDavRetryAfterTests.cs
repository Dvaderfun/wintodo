using System.Net;
using System.Net.Http.Headers;
using System.Text;
using Wintodo.Core.Models;

namespace Wintodo.Sync.Tests;

public sealed class CalDavRetryAfterTests
{
    [Fact]
    public async Task ClientRetries429WithRetryAfterDeltaAndCapsAtTenSeconds()
    {
        var ct = TestContext.Current.CancellationToken;
        var delays = new List<TimeSpan>();
        int attempts = 0;
        using var handler = new QueueHandler(_ =>
        {
            attempts++;
            return attempts switch
            {
                1 => TooManyRequests(new RetryConditionHeaderValue(TimeSpan.FromSeconds(3))),
                2 => TooManyRequests(new RetryConditionHeaderValue(TimeSpan.FromSeconds(120))),
                _ => new HttpResponseMessage(HttpStatusCode.OK)
                {
                    Content = new ByteArrayContent(Encoding.UTF8.GetBytes("BEGIN:VCALENDAR\r\nEND:VCALENDAR\r\n")),
                },
            };
        });
        using var http = new HttpClient(handler);
        var clock = new MoveClock();
        var client = new CalDavClient(http, clock, (delay, _) =>
        {
            delays.Add(delay);
            return Task.CompletedTask;
        });

        CalDavContent task = await client.GetTaskAsync(CreateAccount(), "secret",
            new Uri("https://dav.example/cal/tasks/item.ics"), ct);

        Assert.Equal(3, attempts);
        Assert.Equal([TimeSpan.FromSeconds(3), TimeSpan.FromSeconds(10)], delays);
        Assert.Contains("VCALENDAR", Encoding.UTF8.GetString(task.Content), StringComparison.Ordinal);
    }

    [Fact]
    public async Task ClientUsesClockForHttpDateAndDefaultBackoffWithoutHeader()
    {
        var ct = TestContext.Current.CancellationToken;
        var clock = new MoveClock();
        var delays = new List<TimeSpan>();
        int attempts = 0;
        using var handler = new QueueHandler(_ =>
        {
            attempts++;
            return attempts switch
            {
                1 => TooManyRequests(new RetryConditionHeaderValue(clock.UtcNow.AddSeconds(4))),
                2 => TooManyRequests(null),
                _ => new HttpResponseMessage(HttpStatusCode.Created)
                {
                    Headers = { ETag = new EntityTagHeaderValue("\"etag-1\"") },
                },
            };
        });
        using var http = new HttpClient(handler);
        var client = new CalDavClient(http, clock, (delay, _) =>
        {
            delays.Add(delay);
            return Task.CompletedTask;
        });

        CalDavWriteResult write = await client.PutTaskAsync(CreateAccount(), "secret",
            new Uri("https://dav.example/cal/tasks/item.ics"), Encoding.UTF8.GetBytes("BEGIN:VCALENDAR\r\nEND:VCALENDAR\r\n"),
            null, ct);

        Assert.True(write.IsSuccess);
        Assert.Equal(3, attempts);
        Assert.Equal([TimeSpan.FromSeconds(4), TimeSpan.FromSeconds(4)], delays);
    }

    [Fact]
    public async Task ClientStopsAfterTwoRetriesAndSurfaces429WithDefaultSchedule()
    {
        var ct = TestContext.Current.CancellationToken;
        var delays = new List<TimeSpan>();
        int attempts = 0;
        using var handler = new QueueHandler(_ =>
        {
            attempts++;
            return TooManyRequests(null);
        });
        using var http = new HttpClient(handler);
        var client = new CalDavClient(http, new MoveClock(), (delay, _) =>
        {
            delays.Add(delay);
            return Task.CompletedTask;
        });

        CalDavWriteResult delete = await client.DeleteTaskAsync(CreateAccount(), "secret",
            new Uri("https://dav.example/cal/tasks/item.ics"), "\"e1\"", ct);

        Assert.False(delete.IsSuccess);
        Assert.Equal(HttpStatusCode.TooManyRequests, delete.StatusCode);
        Assert.Equal(3, attempts);
        Assert.Equal([TimeSpan.FromSeconds(2), TimeSpan.FromSeconds(4)], delays);
    }

    [Fact]
    public async Task Exhausted429OnPushMarksSyncOfflineAndKeepsLocalChangesQueued()
    {
        var ct = TestContext.Current.CancellationToken;
        await using MoveTestFixture f = await MoveTestFixture.CreateAsync();
        TodoTask task = await f.Store.CreateTaskAsync(new TodoTask { ListId = f.Source.Id, Summary = "Keep queued on 429" }, ct);
        int puts = 0;
        f.Server.RejectPut = _ =>
        {
            puts++;
            return TooManyRequests(new RetryConditionHeaderValue(TimeSpan.Zero));
        };

        SyncRunResult throttled = await f.SyncAsync();

        Assert.Equal(SyncRunStatus.Offline, throttled.Status);
        Assert.Equal(HttpStatusCode.TooManyRequests, throttled.ServerStatusCode);
        Assert.Equal(3, puts);
        Assert.Empty(f.Server.Tasks(f.Source.RemoteUrl!));
        Assert.Contains(await f.Store.GetPendingSyncChangesAsync(f.SourceAccount.Id, ct),
            c => c.EntityUid == task.Uid);

        f.Server.RejectPut = null;
        SyncRunResult recovered = await f.SyncAsync();
        Assert.Equal(SyncRunStatus.Success, recovered.Status);
        TodoTask pushed = Assert.Single(f.Server.Tasks(f.Source.RemoteUrl!));
        Assert.Equal(task.Uid, pushed.Uid);
        Assert.Empty(await f.Store.GetPendingSyncChangesAsync(f.SourceAccount.Id, ct));
    }

    [Fact]
    public async Task DisconnectDeletedCloudAccountClearsPendingMovesAndPreservesLocalTasks()
    {
        var ct = TestContext.Current.CancellationToken;
        await using MoveTestFixture f = await MoveTestFixture.CreateAsync();
        TodoTask task = await f.SeedAsync("cloud-deleted-task");
        await f.Store.MoveTaskAsync(task.Uid, f.Destination.Id, cancellationToken: ct);
        Assert.NotEmpty(await f.Store.GetPendingTaskMovesAsync(f.SourceAccount.Id, ct));

        await Assert.ThrowsAsync<PendingTaskMoveException>(async () =>
        {
            using var http = new HttpClient(f.Server, disposeHandler: false);
            using var sync = new CalDavSyncService(f.Store, f.Credentials, f.Clock, http);
            await sync.DisconnectAsync(f.SourceAccount, ct);
        });

        using (var http = new HttpClient(f.Server, disposeHandler: false))
        using (var sync = new CalDavSyncService(f.Store, f.Credentials, f.Clock, http))
        {
            await sync.DisconnectDeletedCloudAccountAsync(f.SourceAccount, ct);
        }

        Assert.Empty(await f.Store.GetAccountsAsync(ct));
        Assert.Empty(await f.Store.GetPendingTaskMovesAsync(cancellationToken: ct));
        Assert.Null(await f.Credentials.GetSecretAsync(f.SourceAccount.CredentialKey, f.SourceAccount.Username, ct));
        TodoTask kept = (await f.Store.GetTaskAsync(task.Uid, ct))!;
        Assert.Equal(f.Destination.Id, kept.ListId);
        Assert.Null((await f.Store.GetListsAsync(ct)).Single(l => l.Id == f.Destination.Id).AccountId);
    }

    private static HttpResponseMessage TooManyRequests(RetryConditionHeaderValue? retryAfter)
    {
        var response = new HttpResponseMessage(HttpStatusCode.TooManyRequests);
        if (retryAfter is not null)
        {
            response.Headers.RetryAfter = retryAfter;
        }
        return response;
    }

    private static Account CreateAccount() => new()
    {
        DisplayName = "Cloud",
        ServerUrl = "https://dav.example/",
        Username = "acc_0123456789abcdef0123456789abcdef",
        CredentialKey = "Wintodo.Cloud.dev_0123456789abcdef0123456789abcdef",
        PrincipalUrl = "https://dav.example/principals/user/",
        HomeSetUrl = "https://dav.example/cal/",
    };

    private sealed class QueueHandler(Func<HttpRequestMessage, HttpResponseMessage> respond) : HttpMessageHandler
    {
        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct) =>
            Task.FromResult(respond(request));
    }
}
