using System.Net.Security;
using System.Security.Cryptography;
using System.Text;
using Wintodo.Core.Ical;
using Wintodo.Core.Models;
using Wintodo.Core.Queries;
using Wintodo.Core.Services;
using Wintodo.Data;
using Wintodo.Sync;

// A disposable loopback peer only. It calls the shipping Windows database and sync service.
const int CapacityTaskCount = 358;
const int CapacityNoteLength = 6000;
string Required(string name) => Environment.GetEnvironmentVariable(name) ?? throw new InvalidOperationException(name);
var endpoint = new Uri(Required("WINTODO_DAV_TEST_URL"));
if (endpoint.Scheme != "https" || !endpoint.IsLoopback) throw new InvalidOperationException("Loopback HTTPS only");
string directory = Required("WINTODO_DAV_TEST_DIR"), pin = Required("WINTODO_DAV_TEST_CERT_SHA256");
string secret = Required("WINTODO_DAV_TEST_SECRET");
bool freshCapacityReader = args[0] == "read-capacity";
string database = Path.Combine(directory, freshCapacityReader ? "windows-capacity-fresh.sqlite" : "windows.sqlite");
if (freshCapacityReader && File.Exists(database)) throw new InvalidOperationException("Expected a fresh Windows reader store.");
using var handler = new HttpClientHandler { AllowAutoRedirect = false,
    ServerCertificateCustomValidationCallback = (request, cert, _, errors) =>
        request.RequestUri is { IsLoopback: true } uri && uri.Authority == endpoint.Authority && cert != null &&
        (errors & ~SslPolicyErrors.RemoteCertificateChainErrors) == 0 &&
        cert.GetCertHashString(HashAlgorithmName.SHA256).Equals(pin, StringComparison.OrdinalIgnoreCase) };
using var trace = new RestoreTrace(handler, directory, args[0] == "verify-phone-family");
using var barrier = new StepDeleteBarrier(trace,directory);
using var capacityTrace = new CapacityReaderTrace(barrier, freshCapacityReader);
using var http = new HttpClient(capacityTrace);
var clock = new SystemClock();
await using var store = new SqliteTaskStore(database, clock);
await store.InitializeAsync();
using var service = new CalDavSyncService(store, new FixtureCredential(secret), clock, http);
if (args[0] == "setup-capacity")
{
    TodoList privateList = await store.CreateListAsync("Capacity private");
    TodoTask privateTask = await store.CreateTaskAsync(new TodoTask { ListId = privateList.Id, Summary = "Keep on Windows" });
    TodoList share = await store.CreateListAsync("Capacity list");
    var uids = new List<string>(CapacityTaskCount);
    string notes = new('x', CapacityNoteLength);
    for (int i = 1; i <= CapacityTaskCount; i++)
    {
        TodoTask capacityTask = await store.CreateTaskAsync(new TodoTask
        {
            ListId = share.Id,
            Summary = $"Capacity task {i}",
            Description = notes,
        });
        uids.Add(capacityTask.Uid);
    }

    TodoTask capacityStep = await store.AddStepAsync(uids[0], "Capacity step");
    Account created = await service.ConnectAsync("Fixture", endpoint.AbsoluteUri, "fixture", secret);
    await service.SetListSyncEnabledAsync(created, share, true);
    await File.WriteAllLinesAsync(Path.Combine(directory, "capacity-uids.txt"), uids.Append(capacityStep.Uid).Append(privateTask.Uid));
    // The second peer records an empty checkpoint before the Windows upload starts.
    return;
}
if (freshCapacityReader)
{
    string[] expected = await File.ReadAllLinesAsync(Path.Combine(directory, "capacity-uids.txt"));
    if (expected.Length != CapacityTaskCount + 2 || expected.Distinct().Count() != expected.Length)
        throw new InvalidOperationException("Missing expected fixture identities.");

    Account reader = await service.ConnectAsync("Fixture reader", endpoint.AbsoluteUri, "fixture", secret);
    await Sync(reader);
    IReadOnlyList<TodoList> discovered = await store.GetListsAsync();
    TodoList shared = discovered.Single(list => list.DisplayName == "Capacity list");
    if (!capacityTrace.ContinuedListings.Contains(shared.RemoteUrl!) || string.IsNullOrWhiteSpace(shared.SyncToken))
        throw new InvalidOperationException("Fresh Windows did not follow a continuation and commit the final sync token.");
    if (discovered.Any(list => list.DisplayName == "Capacity private") || await store.GetTaskAsync(expected[^1]) is not null)
        throw new InvalidOperationException("The private Windows list or task reached the new device.");

    IReadOnlyList<RemoteTaskState> states = await store.GetRemoteTaskStatesAsync(shared.Id);
    if (states.Count != CapacityTaskCount + 1 || !states.Select(value => value.Uid).ToHashSet().SetEquals(expected[..^1]))
        throw new InvalidOperationException("Fresh Windows did not retain exactly the expected resource UIDs.");
    var tasks = (await store.GetTasksAsync(ListQuery.ForList(shared.Id))).ToDictionary(item => item.Uid);
    string notes = new('x', CapacityNoteLength);
    for (int i = 0; i < CapacityTaskCount; i++)
    {
        if (!tasks.TryGetValue(expected[i], out var received) || received.Summary != $"Capacity task {i + 1}" || received.Description != notes)
            throw new InvalidOperationException($"Fresh Windows lost task {i + 1} content.");
    }
    TodoTask? receivedStep = await store.GetTaskAsync(expected[^2]);
    if (receivedStep?.ParentUid != expected[0] || receivedStep.Summary != "Capacity step")
        throw new InvalidOperationException("Fresh Windows lost the step or parent relationship.");

    SyncRunResult settled = await service.SyncAccountAsync(reader);
    if (settled.Status != SyncRunStatus.Success || settled.PulledCount != 0 || settled.PushedCount != 0)
        throw new InvalidOperationException("The follow-up Windows sync was not clean.");
    Console.WriteLine($"Fresh Windows followed DAV pages for {states.Count} resources and kept the private list off this device.");
    return;
}
if (args[0] == "setup")
{
    await store.CreateListAsync("Only on Windows");
    TodoList share = await store.CreateListAsync("Handoff");
    Account created = await service.ConnectAsync("Fixture", endpoint.AbsoluteUri, "fixture", secret);
    await service.SetListSyncEnabledAsync(created, share, true);
    await Sync(created);
    return;
}
Account account = (await store.GetAccountsAsync()).Single();
if (args[0] == "publish-capacity")
{
    await Sync(account);
    return;
}
if (args[0] == "verify-android-publication")
{
    await Sync(account);
    TodoList list = (await store.GetListsAsync()).Single(value => value.DisplayName == "Published from phone");
    TodoTask? parent = await store.GetTaskAsync(File.ReadAllText(Path.Combine(directory, "published-parent.txt")));
    TodoTask? publishedStep = await store.GetTaskAsync(File.ReadAllText(Path.Combine(directory, "published-step.txt")));
    if (parent?.ListId != list.Id || publishedStep?.ListId != list.Id || publishedStep.ParentUid != parent.Uid
        || (await store.GetListsAsync()).Any(value => value.DisplayName == "Only on phone"))
        throw new InvalidOperationException("Explicit Android publication lost a task, its step or list privacy.");
    var phoneDay = DateOnly.ParseExact(await File.ReadAllTextAsync(Path.Combine(directory, "published-day.txt")),
        "yyyy-MM-dd", System.Globalization.CultureInfo.InvariantCulture);
    var myDay = await store.GetTasksAsync(ListQuery.ForSmartList(ListQueryKind.MyDay));
    var today = ((IClock)clock).Today;
    if (parent.MyDayDate != phoneDay || myDay.Any(t => t.Uid == parent.Uid) != (today == phoneDay))
        throw new InvalidOperationException("The Android task lost its My Day membership on Windows.");
    var reply = await store.CreateTaskAsync(new TodoTask { ListId = list.Id, Summary = "From Windows My Day", MyDayDate = today });
    await Sync(account);
    await File.WriteAllTextAsync(Path.Combine(directory, "windows-day-uid.txt"), reply.Uid);
    await File.WriteAllTextAsync(Path.Combine(directory, "windows-day.txt"), today.ToString("yyyy-MM-dd", System.Globalization.CultureInfo.InvariantCulture));
    Console.WriteLine("Android published one existing list; Windows received the original task and step.");
    return;
}
string uid = File.ReadAllText(Path.Combine(directory, "uid.txt")).Trim();
string child = File.ReadAllText(Path.Combine(directory, "child.txt")).Trim();
if (args[0] is "review-step" or "keep-server-step")
{
    SyncConflict held = await StepConflict();
    if (args[0] == "keep-server-step")
    {
        await service.ResolveConflictAsync(held, SyncConflictChoice.KeepTheirs);
        await Sync(account);
        TodoTask? recovered = await store.GetTaskAsync(child);
        if (await store.GetTaskAsync(uid) is null || recovered?.ParentUid != uid || recovered.Summary != held.RemoteTask!.Summary)
            throw new InvalidOperationException("Windows did not restore the server step with its parent");
    }
    return;
}
await Sync(account);
if (args[0] == "verify-removed-family")
{
    if (await store.GetTaskAsync(uid) != null || await store.GetTaskAsync(child) != null)
        throw new InvalidOperationException("Explicit family deletion did not reach Windows");
    return;
}
var task = await store.GetTaskAsync(uid) ?? throw new InvalidOperationException("Missing mobile task");
var step = await store.GetTaskAsync(child) ?? throw new InvalidOperationException("Missing mobile step");
if (step.ParentUid != uid) throw new InvalidOperationException("Step relationship changed");
switch (args[0])
{
    case "complete":
        if (task.Summary != "Offline on phone") throw new InvalidOperationException("Wrong initial task");
        await store.CompleteTaskAsync(uid);
        // Previous Windows clients use the field-preserving export writer for PUT. Check
        // that they, too, can send completion for the phone's newly authored task.
        TodoTask completed = await store.GetTaskAsync(uid) ?? throw new InvalidOperationException("Missing completed task");
        var list = (await store.GetListsAsync()).Single(x => x.Id == completed.ListId);
        byte[] legacy = new IcalWriter(TimeZoneInfo.Utc).WriteCalendar(list, [completed], clock.UtcNow);
        if (!Encoding.UTF8.GetString(legacy).Contains("\r\nSTATUS:COMPLETED\r\n", StringComparison.Ordinal))
            throw new InvalidOperationException("The earlier Windows writer cannot publish this phone task's completion");
        break;
    case "edit":
        await store.RenameTaskAsync(uid, "Windows revision");
        break;
    case "verify":
        if (task.Summary != "Phone revision" || task.Status != Wintodo.Core.Models.TaskStatus.Completed)
            throw new InvalidOperationException("Conflict choice or completion lost");
        break;
    case "edit-step":
        await store.RenameTaskAsync(child, "Step edited on Windows");
        break;
    case "delete-family":
        await store.DeleteTaskAsync(uid);
        break;
    case "delete-with-step-race":
        barrier.Step = new Uri(endpoint, step.RemoteHref!);
        await store.DeleteTaskAsync(uid);
        await StepConflict();
        if (!barrier.Rejected) throw new InvalidOperationException("Expected a real 412 on the stale step DELETE");
        return;
    case "verify-phone-family":
        if (step.Summary != "Step retained on phone" || task.Summary != "Phone revision" ||
            task.Status != Wintodo.Core.Models.TaskStatus.Completed)
            throw new InvalidOperationException("Windows did not receive the phone's restored parent and edited step");
        break;
    case "edit-step-again":
        await store.RenameTaskAsync(child, "Another checklist revision");
        break;
    case "verify-family":
        if (step.Summary != "Step edited on Windows" || task.Summary != "Phone revision" ||
            task.Status != Wintodo.Core.Models.TaskStatus.Completed)
            throw new InvalidOperationException("The recovered task or step changed");
        break;
    default: throw new ArgumentException("Unknown phase");
}
await Sync(account);

async Task Sync(Account current)
{
    var result = await service.SyncAccountAsync(current);
    if (result.Status != SyncRunStatus.Success) throw new InvalidOperationException($"Windows sync: {result.Status}, {result.ErrorMessage}");
}

async Task<SyncConflict> StepConflict()
{
    var result = await service.SyncAccountAsync(account);
    var held = result.Conflicts.Single();
    if (result.Status != SyncRunStatus.AttentionRequired || held.LocalTask.Uid != child || !held.LocalTask.IsDeleted ||
        held.RemoteTask?.Uid != child || held.RemoteTask.ParentUid != uid || held.RemoteTask.Summary != "Published during Windows deletion")
        throw new InvalidOperationException("The remote step edit was not held for review");
    return held;
}

// Pause the first conditional step DELETE only after Windows has completed its pull.
// The Android peer commits its edit before this handler forwards the request to the actual server.
sealed class StepDeleteBarrier(HttpMessageHandler inner, string directory) : DelegatingHandler(inner)
{
    public Uri? Step { get; set; }
    public bool Rejected { get; private set; }
    protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken)
    {
        if (Step == null || request.Method != HttpMethod.Delete)
            return await base.SendAsync(request,cancellationToken);
        if (request.RequestUri != Step || Rejected || !request.Headers.Contains("If-Match"))
            throw new InvalidOperationException("Unexpected Windows DELETE while the step was in dispute");
        await File.WriteAllTextAsync(Path.Combine(directory,"step-delete-ready"), "", cancellationToken);
        using var timeout = CancellationTokenSource.CreateLinkedTokenSource(cancellationToken);
        timeout.CancelAfter(TimeSpan.FromSeconds(60));
        while (!File.Exists(Path.Combine(directory,"phone-step-published"))) await Task.Delay(50,timeout.Token);
        var response = await base.SendAsync(request,cancellationToken);
        Rejected = response.StatusCode == System.Net.HttpStatusCode.PreconditionFailed;
        return response;
    }
}

sealed class FixtureCredential(string secret) : ICredentialStore
{
    public Task SaveAsync(string resource, string username, string value, CancellationToken cancellationToken = default) => Task.CompletedTask;
    public Task<string?> GetSecretAsync(string resource, string username, CancellationToken cancellationToken = default) => Task.FromResult<string?>(secret);
    public Task DeleteAsync(string resource, string username, CancellationToken cancellationToken = default) => Task.CompletedTask;
}

// Observe continuation requests in the real fixture without logging cursor or credential values.
sealed class CapacityReaderTrace(HttpMessageHandler inner, bool enabled) : DelegatingHandler(inner)
{
    public HashSet<string> ContinuedListings { get; } = new(StringComparer.Ordinal);

    protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken)
    {
        string method = request.Method.Method;
        if (enabled && method is not ("PROPFIND" or "REPORT" or "GET"))
            throw new InvalidOperationException("The fresh Windows capacity peer attempted a DAV write.");
        HttpResponseMessage response = await base.SendAsync(request, cancellationToken);
        if (enabled && method == "PROPFIND" && response.IsSuccessStatusCode && request.Headers.Contains("Wintodo-DAV-Cursor"))
            ContinuedListings.Add(request.RequestUri!.AbsoluteUri);
        return response;
    }
}

// The loopback fixture contains only generated data. Keep the exact restore delta
// for provider debugging without logging Authorization or any other HTTP header.
sealed class RestoreTrace(HttpMessageHandler inner, string directory, bool enabled) : DelegatingHandler(inner)
{
    protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken)
    {
        var response = await base.SendAsync(request, cancellationToken);
        if (enabled && request.Method.Method == "REPORT")
        {
            string sent = request.Content == null ? "" : await request.Content.ReadAsStringAsync(cancellationToken);
            string received = await response.Content.ReadAsStringAsync(cancellationToken);
            await File.AppendAllTextAsync(Path.Combine(directory, "restore-report.txt"), $"{sent}\n{(int)response.StatusCode}: {received}\n", cancellationToken);
        }
        return response;
    }
}
