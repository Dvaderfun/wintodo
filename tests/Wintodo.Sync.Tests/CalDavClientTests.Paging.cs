using System.Net;
using Wintodo.Core.Models;
using Wintodo.Sync;

namespace Wintodo.Sync.Tests;

public sealed partial class CalDavClientTests
{
    [Fact]
    public async Task CalendarListing_MergesPagesAndRepeatsTheOriginalRequest()
    {
        using var handler = new ScriptedHandler(
            request => Page(request, "PROPFIND", null, Home + Calendar("first/", "first-token"), "next_1"),
            request => Page(request, "PROPFIND", "next_1", Home + Calendar("second/", "second-token")));
        using var http = new HttpClient(handler);

        IReadOnlyList<CalDavCollection> collections = await new CalDavClient(http).GetCollectionsAsync(
            CreateAccount(), "synthetic", TestContext.Current.CancellationToken);

        Assert.Equal(["first-token", "second-token"], collections.Select(collection => collection.SyncToken));
        Assert.Equal(["/calendars/alice/first/", "/calendars/alice/second/"],
            collections.Select(collection => collection.Url.AbsolutePath));
    }

    [Fact]
    public async Task PagedCollectionSnapshot_UsesOnlyTheFinalCollectionMetadata()
    {
        using var handler = new ScriptedHandler(
            _ => XmlResponse(Listing(Metadata("before-read", "old"))),
            request => Page(request, "PROPFIND", null, Metadata("not-a-checkpoint", "partial") + Member("one.ics"), "after-one"),
            request => Page(request, "PROPFIND", "after-one", Metadata("complete", "current") + Member("two.ics")));
        using var http = new HttpClient(handler);

        CalDavDelta delta = await new CalDavClient(http).GetCollectionDeltaAsync(CreateAccount(), "synthetic",
            new TodoList { RemoteUrl = ResourceUrl }, TestContext.Current.CancellationToken);

        Assert.True(delta.IsFullSnapshot);
        Assert.Equal("complete", delta.SyncToken);
        Assert.Equal("current", delta.CTag);
        Assert.Equal(["/cal/tasks/one.ics", "/cal/tasks/two.ics"], delta.Resources.Select(resource => resource.Url.AbsolutePath));
    }

    [Fact]
    public async Task PagedIncrementalDelta_PreservesDeletionsAndFinalToken()
    {
        using var handler = new ScriptedHandler(
            request => Page(request, "REPORT", null, Member("one.ics"), "after-one"),
            request => Page(request, "REPORT", "after-one", """
                <d:response><d:href>/cal/tasks/removed.ics</d:href><d:status>HTTP/1.1 404 Not Found</d:status></d:response>
                <d:sync-token>complete</d:sync-token>
                """));
        using var http = new HttpClient(handler);

        CalDavDelta delta = await ReadPagedDelta(http);

        Assert.False(delta.IsFullSnapshot);
        Assert.Equal("complete", delta.SyncToken);
        Assert.Collection(delta.Resources, member => Assert.False(member.IsDeleted), member => Assert.True(member.IsDeleted));
    }

    [Theory]
    [InlineData("bad cursor", null, "two.ics", true)]
    [InlineData("after-one", "after-one", "two.ics", true)]
    [InlineData("after-one", null, "one.ics", true)]
    [InlineData("after-one", null, "two.ics", false)]
    public async Task InvalidPages_DoNotReturnAnIncompleteDelta(string first, string? next, string member, bool finalToken)
    {
        using var handler = new ScriptedHandler(
            request => Page(request, "REPORT", null, Member("one.ics"), first),
            request => Page(request, "REPORT", "after-one", Member(member) +
                (finalToken ? "<d:sync-token>complete</d:sync-token>" : string.Empty), next));
        using var http = new HttpClient(handler);

        CalDavProtocolException error = await Assert.ThrowsAsync<CalDavProtocolException>(() => ReadPagedDelta(http));

        Assert.Equal(HttpStatusCode.BadGateway, error.StatusCode);
    }

    [Fact]
    public async Task FailedContinuation_DoesNotFallBackLikeAnExpiredSyncToken()
    {
        using var handler = new ScriptedHandler(
            request => Page(request, "REPORT", null, Member("one.ics"), "after-one"),
            request =>
            {
                Assert.Equal("after-one", request.Headers.GetValues("Wintodo-DAV-Cursor").Single());
                return XmlResponse("<d:error xmlns:d=\"DAV:\"/>", HttpStatusCode.Conflict);
            });
        using var http = new HttpClient(handler);

        CalDavProtocolException error = await Assert.ThrowsAsync<CalDavProtocolException>(() => ReadPagedDelta(http));

        Assert.Equal(HttpStatusCode.Conflict, error.StatusCode);
    }

    [Fact]
    public async Task TruncatedSyncReport_DoesNotAdvanceCheckpointWithoutPaging()
    {
        using var handler = new ScriptedHandler(_ => XmlResponse(Listing(Member("one.ics") + """
            <d:response><d:href>/cal/tasks/</d:href><d:status>HTTP/1.1 507 Insufficient Storage</d:status></d:response>
            <d:sync-token>partial</d:sync-token>
            """)));
        using var http = new HttpClient(handler);

        CalDavProtocolException error = await Assert.ThrowsAsync<CalDavProtocolException>(() => ReadPagedDelta(http));

        Assert.Equal(HttpStatusCode.BadGateway, error.StatusCode);
    }

    [Fact]
    public async Task ManagedSnapshot_RejectsMissingFinalTokenEvenWithoutContinuationHeader()
    {
        using var handler = new ScriptedHandler(
            _ => XmlResponse(Listing(Metadata("before-read", "old"))),
            request => Page(request, "PROPFIND", null, Member("one.ics")));
        using var http = new HttpClient(handler);
        Account account = CreateAccount();
        account.CredentialKey = "Wintodo.Cloud.synthetic";

        CalDavProtocolException error = await Assert.ThrowsAsync<CalDavProtocolException>(() => new CalDavClient(http)
            .GetCollectionDeltaAsync(account, "synthetic", new TodoList { RemoteUrl = ResourceUrl },
                TestContext.Current.CancellationToken));

        Assert.Equal(HttpStatusCode.BadGateway, error.StatusCode);
    }

    [Theory]
    [InlineData(null, true)]
    [InlineData("after-one", false)]
    public async Task Snapshot_RejectsPartialPageIfTheHeaderOrXmlMarkerWasStripped(string? next, bool marker)
    {
        using var handler = new ScriptedHandler(
            _ => XmlResponse(Listing(Metadata("before-read", "old"))),
            request => Page(request, "PROPFIND", null, Member("one.ics"), next, marker));
        using var http = new HttpClient(handler);

        CalDavProtocolException error = await Assert.ThrowsAsync<CalDavProtocolException>(() => new CalDavClient(http)
            .GetCollectionDeltaAsync(CreateAccount(), "synthetic", new TodoList { RemoteUrl = ResourceUrl },
                TestContext.Current.CancellationToken));

        Assert.Equal(HttpStatusCode.BadGateway, error.StatusCode);
    }

    private const string ResourceUrl = "https://dav.example/cal/tasks/";
    private const string Home = "<d:response><d:href>/calendars/alice/</d:href></d:response>";

    private static Task<CalDavDelta> ReadPagedDelta(HttpClient http) => new CalDavClient(http).GetCollectionDeltaAsync(
        CreateAccount(), "synthetic", new TodoList { RemoteUrl = ResourceUrl, SyncToken = "before" },
        TestContext.Current.CancellationToken);

    private static string Calendar(string href, string token) => $$"""
        <d:response><d:href>{{href}}</d:href><d:propstat><d:prop>
        <d:resourcetype><d:collection/><c:calendar/></d:resourcetype><d:sync-token>{{token}}</d:sync-token>
        </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
        """;

    private static string Metadata(string token, string ctag) => $$"""
        <d:response><d:href>/cal/tasks/</d:href><d:propstat><d:prop>
        <d:sync-token>{{token}}</d:sync-token><cs:getctag>{{ctag}}</cs:getctag>
        </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
        """;

    private static string Member(string href) => $$"""
        <d:response><d:href>/cal/tasks/{{href}}</d:href><d:propstat><d:prop><d:getetag>"v1"</d:getetag>
        </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
        """;

    private static string Listing(string body) => $$"""
        <d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:cs="http://calendarserver.org/ns/">{{body}}</d:multistatus>
        """;

    private static HttpResponseMessage Page(HttpRequestMessage request, string method, string? cursor, string body,
        string? next = null, bool? marker = null)
    {
        Assert.Equal(method, request.Method.Method);
        Assert.Equal("1", request.Headers.GetValues("Depth").Single());
        Assert.Equal("1", request.Headers.GetValues("Wintodo-DAV-Paging").Single());
        Assert.Equal(cursor, request.Headers.TryGetValues("Wintodo-DAV-Cursor", out var cursors) ? cursors.Single() : null);
        if (method == "REPORT")
        {
            Assert.Equal(ResourceUrl, request.RequestUri!.AbsoluteUri);
            Assert.Contains("<d:sync-token>before</d:sync-token>", CapturedRequest.From(request).Body, StringComparison.Ordinal);
        }
        if (marker ?? (next is not null)) body += "<u:more xmlns:u=\"urn:univera:wintodo:caldav\"/>";
        HttpResponseMessage response = XmlResponse(Listing(body));
        if (next is not null) Assert.True(response.Headers.TryAddWithoutValidation("Wintodo-DAV-Next", next));
        return response;
    }
}
