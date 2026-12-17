using System.Net;
using System.Net.Http.Headers;
using System.Runtime.CompilerServices;
using System.Text;
using System.Xml;
using System.Xml.Linq;
using Wintodo.Core.IO;
using Wintodo.Core.Models;
using Wintodo.Core.Services;

namespace Wintodo.Sync;

public sealed class CalDavClient
{
    private const int MaximumXmlCharacters = 16 * 1024 * 1024;
    private const int MaximumCalendarBytes = 32 * 1024 * 1024;
    private const int MaximumRetryAfterAttempts = 2;
    private const string PagingHeader = "Wintodo-DAV-Paging";
    private const string CursorHeader = "Wintodo-DAV-Cursor";
    private const string NextHeader = "Wintodo-DAV-Next";
    private static readonly TimeSpan DefaultRetryAfterDelay = TimeSpan.FromSeconds(2);
    private static readonly TimeSpan MaximumRetryAfterDelay = TimeSpan.FromSeconds(10);
    private static readonly XNamespace Dav = "DAV:";
    private static readonly XNamespace CalDav = "urn:ietf:params:xml:ns:caldav";
    private static readonly XNamespace CalendarServer = "http://calendarserver.org/ns/";
    private static readonly XNamespace WintodoDav = "urn:univera:wintodo:caldav";
    private static readonly HttpMethod PropFind = new("PROPFIND");
    private static readonly HttpMethod Report = new("REPORT");
    private static readonly HttpMethod MkCalendar = new("MKCALENDAR");
    private static readonly HttpMethod PropPatch = new("PROPPATCH");
    private readonly HttpClient _httpClient;
    private readonly IClock? _clock;
    private readonly Func<TimeSpan, CancellationToken, Task> _delayAsync;

    /// <summary>Creates the production CalDAV transport without implicit redirects.</summary>
    public static HttpClient CreateHttpClient() => new(new HttpClientHandler { AllowAutoRedirect = false })
    {
        Timeout = TimeSpan.FromSeconds(30),
    };

    /// <summary>
    /// Uses a transport with automatic redirects disabled. Use
    /// <see cref="CreateHttpClient"/> for the production network handler.
    /// </summary>
    public CalDavClient(HttpClient httpClient)
        : this(httpClient, clock: null, delayAsync: null)
    {
    }

    internal CalDavClient(
        HttpClient httpClient,
        IClock? clock,
        Func<TimeSpan, CancellationToken, Task>? delayAsync = null)
    {
        ArgumentNullException.ThrowIfNull(httpClient);
        _httpClient = httpClient;
        _clock = clock;
        _delayAsync = delayAsync ?? DefaultDelayAsync;
    }

    private static Task DefaultDelayAsync(TimeSpan delay, CancellationToken cancellationToken) =>
        Task.Delay(delay, cancellationToken);

    public async Task<CalDavDiscovery> DiscoverAsync(
        Account account,
        string secret,
        CancellationToken cancellationToken = default)
    {
        using CancellationTokenSource deadline = CreateDeadline(cancellationToken);
        cancellationToken = deadline.Token;
        Uri serverUrl = ValidateServerUrl(account.ServerUrl);
        XDocument initial = await SendXmlAsync(
            PropFind,
            serverUrl,
            account,
            secret,
            depth: "0",
            CreatePropFind(Dav + "current-user-principal", CalDav + "calendar-home-set"),
            cancellationToken);
        XElement? initialProp = GetSuccessfulProperties(initial).FirstOrDefault();
        string? principalHref = initialProp?
            .Element(Dav + "current-user-principal")?
            .Element(Dav + "href")?
            .Value;
        string? homeHref = initialProp?
            .Element(CalDav + "calendar-home-set")?
            .Element(Dav + "href")?
            .Value;

        Uri principalUrl = string.IsNullOrWhiteSpace(principalHref)
            ? serverUrl
            : ResolveHref(serverUrl, principalHref);
        Uri homeBase = serverUrl;
        if (string.IsNullOrWhiteSpace(homeHref))
        {
            homeBase = principalUrl;
            XDocument principal = await SendXmlAsync(
                PropFind,
                principalUrl,
                account,
                secret,
                depth: "0",
                CreatePropFind(CalDav + "calendar-home-set"),
                cancellationToken);
            homeHref = GetSuccessfulProperties(principal)
                .Select(properties => properties
                    .Element(CalDav + "calendar-home-set")?
                    .Element(Dav + "href")?
                    .Value)
                .FirstOrDefault(value => !string.IsNullOrWhiteSpace(value));
        }

        if (string.IsNullOrWhiteSpace(homeHref))
        {
            throw new InvalidOperationException(
                "The server did not advertise a CalDAV calendar-home-set.");
        }

        return new CalDavDiscovery
        {
            PrincipalUrl = principalUrl,
            HomeSetUrl = ResolveHref(homeBase, homeHref),
        };
    }

    public async Task<IReadOnlyList<CalDavCollection>> GetCollectionsAsync(
        Account account,
        string secret,
        CancellationToken cancellationToken = default)
    {
        using CancellationTokenSource deadline = CreateDeadline(cancellationToken);
        cancellationToken = deadline.Token;
        if (string.IsNullOrWhiteSpace(account.HomeSetUrl))
        {
            throw new InvalidOperationException("CalDAV discovery has not completed.");
        }

        Uri homeSetUrl = new(account.HomeSetUrl, UriKind.Absolute);
        XDocument body = CreatePropFind(Dav + "resourcetype", Dav + "displayname", Dav + "sync-token",
            CalendarServer + "getctag", CalDav + "supported-calendar-component-set");
        var collections = new List<CalDavCollection>();
        await foreach (var page in ReadListingPagesAsync(PropFind, homeSetUrl, account, secret, body,
                           allowSyncFallback: false, cancellationToken))
        {
            collections.AddRange(ParseCollections(page.Document, homeSetUrl));
        }
        return collections;
    }

    private static IEnumerable<CalDavCollection> ParseCollections(XDocument document, Uri homeSetUrl)
    {
        foreach (XElement response in document.Descendants(Dav + "response"))
        {
            XElement? properties = GetSuccessfulProperties(response).FirstOrDefault();
            if (properties is null
                || properties.Element(Dav + "resourcetype")?.Element(CalDav + "calendar") is null)
            {
                continue;
            }

            XElement? components = properties.Element(CalDav + "supported-calendar-component-set");
            bool supportsTodo = components is null
                || !components.Elements(CalDav + "comp").Any()
                || components.Elements(CalDav + "comp").Any(component =>
                    string.Equals(
                        (string?)component.Attribute("name"),
                        "VTODO",
                        StringComparison.OrdinalIgnoreCase));
            if (!supportsTodo)
            {
                continue;
            }

            string? href = response.Element(Dav + "href")?.Value;
            if (string.IsNullOrWhiteSpace(href))
            {
                continue;
            }

            Uri url = ResolveHref(homeSetUrl, href);
            yield return new CalDavCollection
            {
                Url = url,
                DisplayName = properties.Element(Dav + "displayname")?.Value.Trim()
                    is { Length: > 0 } name
                    ? name
                    : Uri.UnescapeDataString(url.Segments.Last().Trim('/')),
                CTag = EmptyToNull(properties.Element(CalendarServer + "getctag")?.Value),
                SyncToken = EmptyToNull(properties.Element(Dav + "sync-token")?.Value),
            };
        }
    }

    public async Task<CalDavDelta> GetCollectionDeltaAsync(
        Account account,
        string secret,
        TodoList list,
        CancellationToken cancellationToken = default)
    {
        using CancellationTokenSource deadline = CreateDeadline(cancellationToken);
        cancellationToken = deadline.Token;
        if (string.IsNullOrWhiteSpace(list.RemoteUrl))
        {
            throw new InvalidOperationException("The list is not linked to a CalDAV collection.");
        }

        Uri collectionUrl = new(list.RemoteUrl, UriKind.Absolute);
        if (!string.IsNullOrWhiteSpace(list.SyncToken))
        {
            CalDavDelta? changes = await ReadCollectionListingAsync(
                Report,
                collectionUrl,
                account,
                secret,
                new XDocument(
                    new XElement(
                        Dav + "sync-collection",
                        new XAttribute(XNamespace.Xmlns + "d", Dav.NamespaceName),
                        new XElement(Dav + "sync-token", list.SyncToken),
                        new XElement(Dav + "sync-level", "1"),
                        new XElement(Dav + "prop", new XElement(Dav + "getetag")))),
                isFullSnapshot: false,
                cancellationToken);
            if (changes is not null) return changes;
        }

        string? currentCTag = await GetCollectionCTagAsync(
            collectionUrl,
            account,
            secret,
            cancellationToken);
        if (!string.IsNullOrWhiteSpace(list.RemoteCTag)
            && string.Equals(list.RemoteCTag, currentCTag, StringComparison.Ordinal))
        {
            return new CalDavDelta
            {
                IsFullSnapshot = false,
                CTag = currentCTag,
            };
        }

        CalDavDelta delta = await ReadCollectionListingAsync(
            PropFind,
            collectionUrl,
            account,
            secret,
            CreatePropFind(Dav + "getetag", Dav + "getcontenttype", Dav + "sync-token",
                CalendarServer + "getctag"),
            isFullSnapshot: true,
            cancellationToken) ?? throw InvalidListing("missing full collection listing");
        delta.CTag ??= currentCTag;
        return delta;
    }

    public async Task<CalDavContent> GetTaskAsync(
        Account account,
        string secret,
        Uri resourceUrl,
        CancellationToken cancellationToken = default)
    {
        using CancellationTokenSource deadline = CreateDeadline(cancellationToken);
        cancellationToken = deadline.Token;
        using HttpResponseMessage response = await SendRequestAsync(() =>
        {
            HttpRequestMessage request = CreateRequest(HttpMethod.Get, resourceUrl, account, secret);
            request.Headers.Accept.Add(new MediaTypeWithQualityHeaderValue("text/calendar"));
            return request;
        }, cancellationToken);
        if (!response.IsSuccessStatusCode)
        {
            string body = await ReadLimitedStringAsync(response, cancellationToken);
            ThrowProtocol(response.StatusCode, "CalDAV resource GET failed", body);
        }

        await using Stream source = await OpenBoundedBodyAsync(response, MaximumCalendarBytes, cancellationToken);
        using var buffer = new MemoryStream();
        await source.CopyToAsync(buffer, cancellationToken);
        byte[] content = buffer.ToArray();
        cancellationToken.ThrowIfCancellationRequested();

        return new CalDavContent
        {
            Content = content,
            ETag = response.Headers.ETag?.Tag,
        };
    }

    public async Task<CalDavWriteResult> PutTaskAsync(
        Account account,
        string secret,
        Uri resourceUrl,
        byte[] content,
        string? expectedETag,
        CancellationToken cancellationToken = default)
    {
        using CancellationTokenSource deadline = CreateDeadline(cancellationToken);
        cancellationToken = deadline.Token;
        using HttpResponseMessage response = await SendRequestAsync(() =>
        {
            HttpRequestMessage request = CreateRequest(HttpMethod.Put, resourceUrl, account, secret);
            request.Content = new ByteArrayContent(content);
            request.Content.Headers.ContentType = MediaTypeHeaderValue.Parse("text/calendar; charset=utf-8");
            AddConditionalHeader(request, expectedETag);
            return request;
        }, cancellationToken);
        return await ReadWriteResultAsync(
            response,
            resourceUrl,
            account,
            secret,
            cancellationToken);
    }

    public async Task<CalDavWriteResult> DeleteTaskAsync(
        Account account,
        string secret,
        Uri resourceUrl,
        string? expectedETag,
        CancellationToken cancellationToken = default)
    {
        using CancellationTokenSource deadline = CreateDeadline(cancellationToken);
        cancellationToken = deadline.Token;
        using HttpResponseMessage response = await SendRequestAsync(() =>
        {
            HttpRequestMessage request = CreateRequest(HttpMethod.Delete, resourceUrl, account, secret);
            if (!string.IsNullOrWhiteSpace(expectedETag))
            {
                request.Headers.TryAddWithoutValidation("If-Match", expectedETag);
            }
            return request;
        }, cancellationToken);
        return new CalDavWriteResult
        {
            StatusCode = response.StatusCode,
            IsSuccess = response.IsSuccessStatusCode || response.StatusCode == HttpStatusCode.NotFound,
            IsConflict = response.StatusCode == HttpStatusCode.PreconditionFailed,
        };
    }

    public Task<Uri> CreateCollectionAsync(
        Account account,
        string secret,
        string listUid,
        string displayName,
        CancellationToken cancellationToken = default) =>
        CreateCollectionAtUrlAsync(account, secret, GetNewCollectionUrl(account, listUid), displayName, cancellationToken);

    internal static Uri GetNewCollectionUrl(Account account, string listUid)
    {
        if (string.IsNullOrWhiteSpace(account.HomeSetUrl))
        {
            throw new InvalidOperationException("CalDAV discovery has not completed.");
        }

        Uri home = EnsureTrailingSlash(new Uri(account.HomeSetUrl, UriKind.Absolute));
        return new Uri(home, Uri.EscapeDataString(listUid) + "/");
    }

    internal async Task<Uri> CreateCollectionAtUrlAsync(Account account, string secret, Uri url,
        string displayName, CancellationToken cancellationToken, string? publicationProof = null)
    {
        using CancellationTokenSource deadline = CreateDeadline(cancellationToken);
        cancellationToken = deadline.Token;
        var properties = new XElement(
            Dav + "prop",
            new XElement(Dav + "displayname", displayName),
            new XElement(
                Dav + "resourcetype",
                new XElement(Dav + "collection"),
                new XElement(CalDav + "calendar")),
            new XElement(
                CalDav + "supported-calendar-component-set",
                new XElement(CalDav + "comp", new XAttribute("name", "VTODO"))));
        string? marker = publicationProof is null ? null : "Created by Wintodo: " + publicationProof;
        if (marker is not null) properties.Add(new XElement(CalDav + "calendar-description", marker));
        var body = new XDocument(
            new XElement(
                CalDav + "mkcalendar",
                new XAttribute(XNamespace.Xmlns + "d", Dav.NamespaceName),
                new XAttribute(XNamespace.Xmlns + "c", CalDav.NamespaceName),
                new XElement(Dav + "set", properties)));
        using HttpResponseMessage response = await SendAsync(
            MkCalendar,
            url,
            account,
            secret,
            depth: null,
            body: body,
            cancellationToken: cancellationToken, requireNew: marker is not null);
        if (marker is not null && response.StatusCode is HttpStatusCode.MethodNotAllowed or HttpStatusCode.PreconditionFailed)
        {
            if (await ConfirmsPublicationAsync(account, secret, url, marker, cancellationToken).ConfigureAwait(false)) return url;
            throw new CalendarPublicationNeedsReviewException(url);
        }
        if (marker is not null && response.IsSuccessStatusCode && response.StatusCode != HttpStatusCode.Created)
            throw new CalendarPublicationNeedsReviewException(url);
        if (!response.IsSuccessStatusCode && response.StatusCode != HttpStatusCode.MethodNotAllowed)
        {
            string responseBody = await ReadLimitedStringAsync(response, cancellationToken);
            ThrowProtocol(response.StatusCode, "MKCALENDAR failed", responseBody);
        }

        return url;
    }

    private async Task<bool> ConfirmsPublicationAsync(Account account, string secret, Uri url, string marker,
        CancellationToken cancellationToken)
    {
        using HttpResponseMessage response = await SendAsync(PropFind, url, account, secret, "0",
            CreatePropFind(Dav + "resourcetype", CalDav + "supported-calendar-component-set", CalDav + "calendar-description"),
            cancellationToken).ConfigureAwait(false);
        if (response.StatusCode != HttpStatusCode.MultiStatus) return false;
        string xml = await ReadLimitedStringAsync(response, cancellationToken).ConfigureAwait(false);
        XDocument doc = await ParseXmlAsync(xml, cancellationToken).ConfigureAwait(false);
        var matches = doc.Root?.Elements(Dav + "response").Where(entry =>
            entry.Element(Dav + "href")?.Value is { Length: > 0 } href && Uri.TryCreate(url, href, out Uri? exact)
            && string.Equals(exact.AbsoluteUri, url.AbsoluteUri, StringComparison.Ordinal)).Take(2).ToArray();
        if (doc.Root?.Name != Dav + "multistatus" || matches is not { Length: 1 }) return false;
        var props = GetSuccessfulProperties(matches[0]).SelectMany(prop => prop.Elements()).ToLookup(prop => prop.Name);
        return props[Dav + "resourcetype"].Count() == 1 && props[Dav + "resourcetype"].Single() is { } type
            && type.Element(Dav + "collection") is not null && type.Element(CalDav + "calendar") is not null
            && props[CalDav + "supported-calendar-component-set"].Count() == 1
            && props[CalDav + "supported-calendar-component-set"].Single().Elements(CalDav + "comp")
                .Any(comp => string.Equals((string?)comp.Attribute("name"), "VTODO", StringComparison.OrdinalIgnoreCase))
            && props[CalDav + "calendar-description"].Count() == 1
            && string.Equals(props[CalDav + "calendar-description"].Single().Value, marker, StringComparison.Ordinal);
    }

    public async Task RenameCollectionAsync(
        Account account,
        string secret,
        Uri collectionUrl,
        string displayName,
        CancellationToken cancellationToken = default)
    {
        using CancellationTokenSource deadline = CreateDeadline(cancellationToken);
        cancellationToken = deadline.Token;
        var body = new XDocument(
            new XElement(
                Dav + "propertyupdate",
                new XAttribute(XNamespace.Xmlns + "d", Dav.NamespaceName),
                new XElement(
                    Dav + "set",
                    new XElement(Dav + "prop", new XElement(Dav + "displayname", displayName)))));
        using HttpResponseMessage response = await SendAsync(
            PropPatch,
            collectionUrl,
            account,
            secret,
            depth: null,
            body,
            cancellationToken);
        if (!response.IsSuccessStatusCode && response.StatusCode != HttpStatusCode.MultiStatus)
        {
            string responseBody = await ReadLimitedStringAsync(response, cancellationToken);
            ThrowProtocol(response.StatusCode, "Collection PROPPATCH failed", responseBody);
        }
    }

    public async Task DeleteCollectionAsync(
        Account account,
        string secret,
        Uri collectionUrl,
        CancellationToken cancellationToken = default)
    {
        using CancellationTokenSource deadline = CreateDeadline(cancellationToken);
        cancellationToken = deadline.Token;
        using HttpResponseMessage response = await SendRequestAsync(
            () => CreateRequest(HttpMethod.Delete, collectionUrl, account, secret),
            cancellationToken);
        if (!response.IsSuccessStatusCode && response.StatusCode != HttpStatusCode.NotFound)
        {
            string body = await ReadLimitedStringAsync(response, cancellationToken);
            ThrowProtocol(response.StatusCode, "Collection DELETE failed", body);
        }
    }

    public static Uri ResolveHref(Uri baseUrl, string href)
    {
        // Resolve in the context of the DAV request: on Unix an isolated "/path"
        // parsed as an absolute URI would otherwise be an implicit file URL.
        var resolved = new Uri(baseUrl, href);
        EnsureSameOrigin(baseUrl, resolved);
        return resolved;
    }

    private async Task<string?> GetCollectionCTagAsync(
        Uri collectionUrl,
        Account account,
        string secret,
        CancellationToken cancellationToken)
    {
        XDocument document = await SendXmlAsync(
            PropFind,
            collectionUrl,
            account,
            secret,
            depth: "0",
            CreatePropFind(CalendarServer + "getctag"),
            cancellationToken);
        return GetSuccessfulProperties(document)
            .Select(properties => EmptyToNull(properties.Element(CalendarServer + "getctag")?.Value))
            .FirstOrDefault(value => value is not null);
    }

    private async Task<CalDavWriteResult> ReadWriteResultAsync(
        HttpResponseMessage response,
        Uri resourceUrl,
        Account account,
        string secret,
        CancellationToken cancellationToken)
    {
        var result = new CalDavWriteResult
        {
            StatusCode = response.StatusCode,
            WriteRejection = response.StatusCode == HttpStatusCode.Forbidden
                ? await ReadWriteRejectionAsync(response, cancellationToken).ConfigureAwait(false) : null,
            IsSuccess = response.IsSuccessStatusCode,
            IsConflict = response.StatusCode == HttpStatusCode.PreconditionFailed,
            ETag = response.Headers.ETag?.Tag,
        };
        if (result.IsSuccess && string.IsNullOrWhiteSpace(result.ETag))
        {
            XDocument document = await SendXmlAsync(
                PropFind,
                resourceUrl,
                account,
                secret,
                depth: "0",
                CreatePropFind(Dav + "getetag"),
                cancellationToken);
            result.ETag = GetSuccessfulProperties(document)
                .Select(properties => EmptyToNull(properties.Element(Dav + "getetag")?.Value))
                .FirstOrDefault(value => value is not null);
        }

        return result;
    }

    private static async Task<CalendarWriteRejection?> ReadWriteRejectionAsync(
        HttpResponseMessage response, CancellationToken cancellationToken)
    {
        string? mediaType = response.Content.Headers.ContentType?.MediaType;
        if (!string.Equals(mediaType, "application/xml", StringComparison.OrdinalIgnoreCase) &&
            !string.Equals(mediaType, "text/xml", StringComparison.OrdinalIgnoreCase)) return null;
        const int limit = 8 * 1024;
        try
        {
            await using Stream stream = await OpenBoundedBodyAsync(response, limit, cancellationToken);
            using XmlReader reader = XmlReader.Create(stream, new XmlReaderSettings {
                Async = true, DtdProcessing = DtdProcessing.Prohibit, XmlResolver = null, MaxCharactersInDocument = limit,
            });
            XElement? root = (await XDocument.LoadAsync(reader, LoadOptions.None, cancellationToken)).Root;
            if (root?.Name != Dav + "error") return null;
            if (root.Element(CalDav + "valid-calendar-data") is not null) return CalendarWriteRejection.InvalidData;
            if (root.Element(CalDav + "no-uid-conflict") is not null) return CalendarWriteRejection.UidConflict;
        }
        catch (Exception e) when (e is XmlException or InvalidDataException or IOException or HttpRequestException)
        {
            // An unreadable optional diagnostic must not replace the original HTTP refusal.
        }
        return null;
    }

    private async Task<CalDavDelta?> ReadCollectionListingAsync(
        HttpMethod method, Uri collectionUrl, Account account, string secret, XDocument body,
        bool isFullSnapshot, CancellationToken cancellationToken)
    {
        var delta = new CalDavDelta { IsFullSnapshot = isFullSnapshot };
        await foreach (var page in ReadListingPagesAsync(method, collectionUrl, account, secret, body,
                           allowSyncFallback: !isFullSnapshot, cancellationToken))
        {
            AddDeltaPage(delta, page.Document, collectionUrl, page.IsPaged);
            if (page.IsFinal)
            {
                if (page.IsPaged) ReadFinalCheckpoint(delta, page.Document, collectionUrl);
                // Our Cloud service omits the token on nonfinal pages. If an intermediary
                // removed Next from the first page, it must not be treated as a full snapshot.
                if (Cloud.CloudDavBinding.IsManaged(account) && delta.SyncToken is null)
                    throw InvalidListing("the Cloud listing lacks a final sync token");
                return delta;
            }
        }
        // An initial sync-collection REPORT may reject an unsupported or expired token.
        return null;
    }

    private static void AddDeltaPage(
        CalDavDelta delta,
        XDocument document,
        Uri collectionUrl,
        bool paged)
    {
        if (!paged) delta.SyncToken = EmptyToNull(document.Root?.Element(Dav + "sync-token")?.Value);
        foreach (XElement response in document.Descendants(Dav + "response"))
        {
            string? href = response.Element(Dav + "href")?.Value;
            if (string.IsNullOrWhiteSpace(href))
            {
                continue;
            }

            Uri url = ResolveHref(collectionUrl, href);
            XElement? properties = GetSuccessfulProperties(response).FirstOrDefault();
            if (!paged)
            {
                delta.CTag ??= EmptyToNull(properties?.Element(CalendarServer + "getctag")?.Value);
                delta.SyncToken ??= EmptyToNull(properties?.Element(Dav + "sync-token")?.Value);
            }
            if (SameResource(collectionUrl, url))
            {
                continue;
            }

            bool deleted = ReadListingStatus(response) is 404 or 410;
            string? etag = EmptyToNull(properties?.Element(Dav + "getetag")?.Value);
            string? contentType = EmptyToNull(properties?.Element(Dav + "getcontenttype")?.Value);
            if (paged && !deleted && (!EntityTagHeaderValue.TryParse(etag, out var tag) || tag.IsWeak || tag.Tag == "*"))
            {
                throw InvalidListing("a paged resource lacks a strong ETag");
            }
            if (!deleted && delta.IsFullSnapshot && etag is null
                && contentType?.Contains("text/calendar", StringComparison.OrdinalIgnoreCase) != true)
            {
                continue;
            }

            delta.Resources.Add(new CalDavResource
            {
                Url = url,
                Href = url.AbsoluteUri,
                ETag = etag,
                IsDeleted = deleted,
            });
        }

    }

    private static void ReadFinalCheckpoint(CalDavDelta delta, XDocument document, Uri collectionUrl)
    {
        IEnumerable<XElement> metadata = document.Root!.Elements();
        if (delta.IsFullSnapshot)
        {
            metadata = metadata.Where(response => response.Name == Dav + "response" &&
                    response.Element(Dav + "href") is { } href && SameResource(collectionUrl, ResolveHref(collectionUrl, href.Value)))
                .SelectMany(GetSuccessfulProperties).SelectMany(prop => prop.Elements());
        }
        XElement[] tokens = metadata.Where(element => element.Name == Dav + "sync-token").Take(2).ToArray();
        if (tokens.Length != 1 || EmptyToNull(tokens[0].Value) is not { } token)
        {
            throw InvalidListing("the final page lacks a single sync token");
        }

        delta.SyncToken = token;
        delta.CTag = EmptyToNull(metadata.FirstOrDefault(element => element.Name == CalendarServer + "getctag")?.Value);
    }

    private async IAsyncEnumerable<(XDocument Document, bool IsPaged, bool IsFinal)> ReadListingPagesAsync(
        HttpMethod method, Uri url, Account account, string secret, XDocument body, bool allowSyncFallback,
        [EnumeratorCancellation] CancellationToken cancellationToken)
    {
        var cursors = new HashSet<string>(StringComparer.Ordinal);
        var members = new HashSet<string>(StringComparer.Ordinal);
        string? cursor = null;
        do
        {
            using HttpResponseMessage response = await SendAsync(method, url, account, secret, "1", body,
                cancellationToken, paging: true, cursor: cursor);
            string? next = ReadNextCursor(response);
            bool paged = cursor is not null || next is not null;
            string responseBody = await ReadLimitedStringAsync(response, cancellationToken);
            if (!paged && allowSyncFallback && response.StatusCode is HttpStatusCode.Forbidden or HttpStatusCode.Conflict)
            {
                yield break;
            }
            if (paged || allowSyncFallback
                ? response.StatusCode != HttpStatusCode.MultiStatus
                : !response.IsSuccessStatusCode)
            {
                // A failed continuation must never become a full or partial snapshot.
                ThrowProtocol(response.StatusCode, $"CalDAV {method.Method} listing failed", responseBody);
            }
            if (next is not null && !cursors.Add(next)) throw InvalidListing("a page cursor repeated");

            XDocument document;
            try
            {
                document = await ParseXmlAsync(responseBody, cancellationToken);
            }
            catch (XmlException) when (paged)
            {
                throw InvalidListing("a page contains malformed XML");
            }
            ValidateListingPage(document, url, paged, next is not null, allowSyncFallback, members);
            yield return (document, paged, next is null);
            cursor = next;
        }
        while (cursor is not null);
    }

    private static string? ReadNextCursor(HttpResponseMessage response)
    {
        if (!response.Headers.TryGetValues(NextHeader, out var values)) return null;
        string[] supplied = values.Take(2).ToArray();
        if (supplied.Length != 1 || supplied[0].Length is < 1 or > 1024 ||
            supplied[0].Any(c => !char.IsAsciiLetterOrDigit(c) && c is not '-' and not '_'))
        {
            throw InvalidListing("an invalid page cursor");
        }
        return supplied[0];
    }

    private static void ValidateListingPage(XDocument document, Uri url, bool paged, bool hasNext, bool syncReport,
        HashSet<string> members)
    {
        if (document.Root is not { } root || root.Name != Dav + "multistatus")
        {
            throw InvalidListing("the response is not a DAV multistatus");
        }
        XElement[] markers = root.Elements(WintodoDav + "more").Take(2).ToArray();
        if (markers.Length != (hasNext ? 1 : 0) ||
            (hasNext && (markers[0].Nodes().Any() || markers[0].Attributes().Any(attribute => !attribute.IsNamespaceDeclaration))))
        {
            throw InvalidListing("the page marker and continuation header are missing or disagree");
        }
        bool seenSelf = false;
        bool foundMember = false;
        foreach (XElement entry in root.Descendants(Dav + "response"))
        {
            int? status = ReadListingStatus(entry);
            // RFC 6578 uses a 507 status on the collection to mark a truncated report.
            if (status == 507) throw InvalidListing("the DAV listing was truncated");
            if (!paged) continue;

            XElement[] hrefs = entry.Elements(Dav + "href").Take(2).ToArray();
            if (entry.Parent != root || hrefs.Length != 1 || string.IsNullOrWhiteSpace(hrefs[0].Value))
            {
                throw InvalidListing("a page contains an invalid member response");
            }
            Uri member;
            try
            {
                member = ResolveHref(url, hrefs[0].Value);
            }
            catch (Exception exception) when (exception is InvalidOperationException or UriFormatException)
            {
                throw InvalidListing("a paged member address is outside the DAV origin or invalid");
            }
            if (SameResource(url, member))
            {
                if (seenSelf || status is not (null or >= 200 and < 300))
                    throw InvalidListing("a page contains invalid collection metadata");
                seenSelf = true;
                continue;
            }
            if (!member.AbsolutePath.StartsWith(EnsureTrailingSlash(url).AbsolutePath, StringComparison.Ordinal) ||
                member.Query.Length != 0 || !members.Add(member.AbsoluteUri.TrimEnd('/')))
            {
                throw InvalidListing("a paged member is outside this collection or is repeated");
            }
            if (status is not (null or >= 200 and < 300) && !(syncReport && status is 404 or 410))
            {
                throw InvalidListing("a paged member response failed");
            }
            foundMember = true;
        }
        if (hasNext && !foundMember) throw InvalidListing("a nonfinal page contains no members");
    }

    private static int? ReadListingStatus(XElement entry)
    {
        if (entry.Element(Dav + "status") is not { } status) return null;
        string[] parts = status.Value.Split(' ', 3, StringSplitOptions.RemoveEmptyEntries);
        return parts.Length >= 2 && parts[1].Length == 3 && int.TryParse(parts[1], out int code) ? code : 0;
    }

    private static CalDavProtocolException InvalidListing(string reason) =>
        new($"The CalDAV server returned an incomplete or invalid listing: {reason}.", HttpStatusCode.BadGateway);

    private async Task<XDocument> SendXmlAsync(
        HttpMethod method,
        Uri url,
        Account account,
        string secret,
        string? depth,
        XDocument body,
        CancellationToken cancellationToken)
    {
        using HttpResponseMessage response = await SendAsync(
            method,
            url,
            account,
            secret,
            depth,
            body,
            cancellationToken);
        string responseBody = await ReadLimitedStringAsync(response, cancellationToken);
        if (!response.IsSuccessStatusCode && response.StatusCode != HttpStatusCode.MultiStatus)
        {
            ThrowProtocol(response.StatusCode, $"{method.Method} failed", responseBody);
        }

        return await ParseXmlAsync(responseBody, cancellationToken);
    }

    private async Task<HttpResponseMessage> SendAsync(
        HttpMethod method,
        Uri url,
        Account account,
        string secret,
        string? depth,
        XDocument body,
        CancellationToken cancellationToken, bool requireNew = false, bool paging = false, string? cursor = null)
    {
        string xmlPayload = body.ToString(SaveOptions.DisableFormatting);
        return await SendRequestAsync(
            () => CreateXmlRequest(method, url, account, secret, depth, xmlPayload, requireNew, paging, cursor),
            cancellationToken);
    }

    private static HttpRequestMessage CreateXmlRequest(
        HttpMethod method,
        Uri url,
        Account account,
        string secret,
        string? depth,
        string xmlPayload,
        bool requireNew,
        bool paging,
        string? cursor)
    {
        HttpRequestMessage request = CreateRequest(method, url, account, secret);
        if (requireNew) request.Headers.IfNoneMatch.Add(EntityTagHeaderValue.Any);
        if (depth is not null)
        {
            request.Headers.TryAddWithoutValidation("Depth", depth);
        }
        if (paging)
        {
            request.Headers.TryAddWithoutValidation(PagingHeader, "1");
            if (cursor is not null) request.Headers.TryAddWithoutValidation(CursorHeader, cursor);
        }

        request.Content = new StringContent(
            xmlPayload,
            Encoding.UTF8,
            "application/xml");
        return request;
    }

    private async Task<HttpResponseMessage> SendRequestAsync(
        Func<HttpRequestMessage> createRequest,
        CancellationToken cancellationToken)
    {
        for (int attempt = 0; ; attempt++)
        {
            using HttpRequestMessage request = createRequest();
            HttpResponseMessage response = await _httpClient.SendAsync(
                request, HttpCompletionOption.ResponseHeadersRead, cancellationToken).ConfigureAwait(false);
            if ((int)response.StatusCode is >= 300 and < 400)
            {
                HttpStatusCode statusCode = response.StatusCode;
                response.Dispose();
                // Reject even same-origin redirects before reading their body. The network
                // handler must never replay authenticated requests underneath origin checks.
                throw new CalDavProtocolException("The CalDAV server returned an unsupported redirect.", statusCode);
            }

            if (response.StatusCode == HttpStatusCode.TooManyRequests && attempt < MaximumRetryAfterAttempts)
            {
                TimeSpan delay = GetRetryAfterDelay(response, attempt);
                response.Dispose();
                await _delayAsync(delay, cancellationToken).ConfigureAwait(false);
                continue;
            }

            return response;
        }
    }

    private TimeSpan GetRetryAfterDelay(HttpResponseMessage response, int attempt)
    {
        TimeSpan delay = TimeSpan.FromTicks(DefaultRetryAfterDelay.Ticks * (attempt + 1));
        if (response.Headers.RetryAfter is { } retryAfter)
        {
            if (retryAfter.Delta is { } delta)
            {
                delay = delta;
            }
            else if (retryAfter.Date is { } retryAt && _clock is not null)
            {
                delay = retryAt - _clock.UtcNow;
            }
        }

        if (delay < TimeSpan.Zero)
        {
            return TimeSpan.Zero;
        }

        return delay > MaximumRetryAfterDelay ? MaximumRetryAfterDelay : delay;
    }

    private static HttpRequestMessage CreateRequest(
        HttpMethod method,
        Uri url,
        Account account,
        string secret)
    {
        EnsureSameOrigin(ValidateServerUrl(account.ServerUrl), url);
        var request = new HttpRequestMessage(method, url);
        string value = Convert.ToBase64String(
            Encoding.UTF8.GetBytes(account.Username + ":" + secret));
        request.Headers.Authorization = new AuthenticationHeaderValue("Basic", value);
        request.Headers.UserAgent.ParseAdd("Wintodo/1.0");
        return request;
    }

    private static XDocument CreatePropFind(params XName[] properties)
    {
        return new XDocument(
            new XElement(
                Dav + "propfind",
                new XAttribute(XNamespace.Xmlns + "d", Dav.NamespaceName),
                new XAttribute(XNamespace.Xmlns + "c", CalDav.NamespaceName),
                new XAttribute(XNamespace.Xmlns + "cs", CalendarServer.NamespaceName),
                new XElement(Dav + "prop", properties.Select(name => new XElement(name)))));
    }

    private static IEnumerable<XElement> GetSuccessfulProperties(XContainer container)
    {
        return container.Descendants(Dav + "propstat")
            .Where(propstat =>
                propstat.Element(Dav + "status")?.Value.Contains(" 200 ", StringComparison.Ordinal)
                == true)
            .Select(propstat => propstat.Element(Dav + "prop"))
            .Where(prop => prop is not null)
            .Cast<XElement>();
    }

    private static void AddConditionalHeader(HttpRequestMessage request, string? expectedETag)
    {
        if (string.IsNullOrWhiteSpace(expectedETag))
        {
            request.Headers.TryAddWithoutValidation("If-None-Match", "*");
        }
        else
        {
            request.Headers.TryAddWithoutValidation("If-Match", expectedETag);
        }
    }

    private static Uri ValidateServerUrl(string value)
    {
        if (!Uri.TryCreate(value, UriKind.Absolute, out Uri? url)
            || (url.Scheme != Uri.UriSchemeHttps && url.Scheme != Uri.UriSchemeHttp)
            || !string.IsNullOrEmpty(url.UserInfo)
            || !string.IsNullOrEmpty(url.Fragment))
        {
            throw new ArgumentException("A valid HTTP or HTTPS server URL is required.", nameof(value));
        }

        if (url.Scheme == Uri.UriSchemeHttp && !url.IsLoopback)
        {
            throw new ArgumentException(
                "CalDAV requires HTTPS except for a loopback development server.",
                nameof(value));
        }

        return url;
    }

    private static void EnsureSameOrigin(Uri serverUrl, Uri requestUrl)
    {
        if (!string.Equals(serverUrl.Scheme, requestUrl.Scheme, StringComparison.OrdinalIgnoreCase)
            || !string.Equals(serverUrl.IdnHost, requestUrl.IdnHost, StringComparison.OrdinalIgnoreCase)
            || serverUrl.Port != requestUrl.Port
            || !string.IsNullOrEmpty(requestUrl.UserInfo)
            || !string.IsNullOrEmpty(requestUrl.Fragment))
        {
            throw new InvalidOperationException(
                "The CalDAV server returned a URL outside the configured server origin.");
        }
    }

    private static async Task<XDocument> ParseXmlAsync(string value, CancellationToken cancellationToken)
    {
        var settings = new XmlReaderSettings
        {
            Async = true,
            DtdProcessing = DtdProcessing.Prohibit,
            XmlResolver = null,
            MaxCharactersInDocument = MaximumXmlCharacters,
        };
        using var textReader = new StringReader(value);
        using XmlReader reader = XmlReader.Create(textReader, settings);
        return await XDocument.LoadAsync(reader, LoadOptions.PreserveWhitespace, cancellationToken);
    }

    private static async Task<string> ReadLimitedStringAsync(
        HttpResponseMessage response,
        CancellationToken cancellationToken)
    {
        await using Stream source = await OpenBoundedBodyAsync(response, MaximumXmlCharacters, cancellationToken);
        string? charset = response.Content.Headers.ContentType?.CharSet?.Trim('"');
        Encoding encoding = string.IsNullOrWhiteSpace(charset) ? Encoding.UTF8 : Encoding.GetEncoding(charset);
        using var reader = new StreamReader(source, encoding, detectEncodingFromByteOrderMarks: true);
        string value = await reader.ReadToEndAsync(cancellationToken);
        if (value.Length > MaximumXmlCharacters)
        {
            throw new InvalidOperationException("The CalDAV XML response exceeds the 16 MB limit.");
        }

        return value;
    }

    private CancellationTokenSource CreateDeadline(CancellationToken cancellationToken)
    {
        var deadline = CancellationTokenSource.CreateLinkedTokenSource(cancellationToken);
        TimeSpan maximum = TimeSpan.FromSeconds(100);
        deadline.CancelAfter(_httpClient.Timeout != Timeout.InfiniteTimeSpan && _httpClient.Timeout < maximum
            ? _httpClient.Timeout : maximum);
        return deadline;
    }

    private static async Task<Stream> OpenBoundedBodyAsync(HttpResponseMessage response, long maximumBytes,
        CancellationToken cancellationToken)
    {
        if (response.Content.Headers.ContentLength > maximumBytes)
            throw new InvalidDataException("The CalDAV response exceeds the byte limit.");
        if (response.Content.Headers.ContentEncoding.Count != 0)
            throw new InvalidDataException("The CalDAV response uses an unsupported content encoding.");
        Stream source = await response.Content.ReadAsStreamAsync(cancellationToken);
        return new BoundedReadStream(source, maximumBytes, cancellationToken, response.Content.Headers.ContentLength);
    }

    private static Uri EnsureTrailingSlash(Uri value)
    {
        return value.AbsoluteUri.EndsWith("/", StringComparison.Ordinal)
            ? value
            : new Uri(value.AbsoluteUri + "/", UriKind.Absolute);
    }

    private static bool SameResource(Uri left, Uri right)
    {
        return string.Equals(
            left.AbsoluteUri.TrimEnd('/'),
            right.AbsoluteUri.TrimEnd('/'),
            StringComparison.OrdinalIgnoreCase);
    }

    private static string? EmptyToNull(string? value)
    {
        return string.IsNullOrWhiteSpace(value) ? null : value.Trim();
    }

    private static void ThrowProtocol(
        HttpStatusCode statusCode,
        string operation,
        string? responseBody)
    {
        throw new CalDavProtocolException(
            $"{operation} with HTTP {(int)statusCode} ({statusCode}).",
            statusCode,
            responseBody);
    }
}
