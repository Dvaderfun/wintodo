using System.Text;
using Wintodo.Core.Models;

namespace Wintodo.Sync.Tests;

public sealed partial class CalDavSyncServiceTests
{
    private static readonly byte[] EventResource = Encoding.UTF8.GetBytes(
        "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\nUID:event\r\n" +
        "DTSTART:20261201T120000Z\r\nSUMMARY:Appointment\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n");

    [Fact]
    public async Task MixedCalendar_SyncsTaskAlongsideEventWithoutWritingTheEvent()
    {
        var ct = TestContext.Current.CancellationToken;
        await using MoveTestFixture f = await MoveTestFixture.CreateAsync();
        TodoTask task = await f.SeedAsync();
        task.Summary = "Updated on another device";
        f.Server.Seed(f.SourceHref, f.Serialize(f.Source, task));
        string eventHref = f.Source.RemoteUrl + "event.ics";
        f.Server.Seed(eventHref, EventResource);

        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        Assert.Equal(task.Summary, (await f.Store.GetTaskAsync(task.Uid, ct))!.Summary);
        await f.ReopenAsync();
        f.Server.Requests.Clear();
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        Assert.DoesNotContain(f.Server.Requests, r => r.Url == eventHref);
    }

    [Fact]
    public async Task KnownTaskHrefBecomingEvent_PreservesBothVersionsAndRetries()
    {
        var ct = TestContext.Current.CancellationToken;
        await using MoveTestFixture f = await MoveTestFixture.CreateAsync();
        TodoTask task = await f.SeedAsync();
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        task.Summary = "Local edit";
        await f.Store.UpdateTaskAsync(task, ct);
        f.Server.Seed(f.SourceHref, EventResource);
        foreach (int attempt in new[] { 1, 2 })
        {
            if (attempt == 2) await f.ReopenAsync();
            f.Server.Requests.Clear();
            SyncRunResult held = await f.SyncAsync();
            Assert.Equal(SyncRunStatus.AttentionRequired, held.Status);
            Assert.Contains(f.Source.DisplayName, held.IncompatibleCalendars);
            Assert.Contains(f.Server.Requests, r => r.Method == "GET" && r.Url == f.SourceHref);
            Assert.DoesNotContain(f.Server.Requests, r => r.Method is "PUT" or "DELETE");
            Assert.Equal("Local edit", (await f.Store.GetTaskAsync(task.Uid, ct))!.Summary);
        }
    }

    [Theory]
    [InlineData(true)]
    [InlineData(false)]
    public async Task UnsupportedResourceDoesNotPreventAnUnrelatedTaskFromSyncing(bool recurringExceptions)
    {
        var ct = TestContext.Current.CancellationToken;
        await using MoveTestFixture f = await MoveTestFixture.CreateAsync();
        TodoTask held = await f.SeedAsync();
        TodoTask other = await f.SeedAsync("ordinary", fileName: "ordinary.ics");
        Assert.Equal(SyncRunStatus.Success, (await f.SyncAsync()).Status);
        await f.Store.RenameTaskAsync(held.Uid, "Keep my offline edit", ct);
        string serverBody = recurringExceptions
            ? "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VTODO\r\nUID:original-task\r\nSUMMARY:Series\r\nDTSTART;VALUE=DATE:20261201\r\nRRULE:FREQ=DAILY\r\nEND:VTODO\r\nBEGIN:VTODO\r\nUID:original-task\r\nRECURRENCE-ID;VALUE=DATE:20261202\r\nSUMMARY:One occurrence\r\nEND:VTODO\r\nEND:VCALENDAR\r\n"
            : "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VTODO\r\n";
        f.Server.Seed(f.SourceHref, Encoding.UTF8.GetBytes(serverBody));
        other.Summary = "Changed by the other device";
        f.Server.Seed(f.Source.RemoteUrl + "ordinary.ics", f.Serialize(f.Source, other));

        SyncRunResult partial = await f.SyncAsync();
        Assert.Equal(SyncRunStatus.AttentionRequired, partial.Status);
        Assert.Contains(f.Source.DisplayName, partial.IncompatibleCalendars);
        Assert.Equal(other.Summary, (await f.Store.GetTaskAsync(other.Uid, ct))!.Summary);
        Assert.Equal("Keep my offline edit", (await f.Store.GetTaskAsync(held.Uid, ct))!.Summary);
        Assert.DoesNotContain(f.Server.Requests, r => r.Method is "PUT" or "DELETE");
        Assert.Equal(serverBody, Encoding.UTF8.GetString(f.Server.Content(f.SourceHref)));
    }
}
