param(
    [Parameter(Mandatory)]
    [int]$Port,
    [Parameter(Mandatory)]
    [string]$ReadyFile
)

$ErrorActionPreference = "Stop"
$listener = [System.Net.HttpListener]::new()
$listener.Prefixes.Add("http://127.0.0.1:$Port/")
$listener.Start()
Set-Content -LiteralPath $ReadyFile -Value "ready" -Encoding ascii
$version = 1
$resources = @{}
$collections = @{ '/cal/tasks/' = 'Tasks' }
$createCount = 0
$discoveryLog = Join-Path (Split-Path -Parent $ReadyFile) 'fixture-discovery.log'
$holdRead = Join-Path (Split-Path -Parent $ReadyFile) 'hold-tasks-read'
$offline = Join-Path (Split-Path -Parent $ReadyFile) 'tasks-offline'

function Get-MultiStatus {
    param([string]$Inner)

    return @"
<?xml version="1.0" encoding="utf-8"?>
<d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:cs="http://calendarserver.org/ns/">
$Inner
</d:multistatus>
"@
}

function Get-ResourceResponses([string]$Collection, [int]$SinceVersion) {
    foreach ($resourcePath in ($resources.Keys | Sort-Object)) {
        $entry = $resources[$resourcePath]
        if (!$resourcePath.StartsWith($Collection, [StringComparison]::Ordinal) -or $entry.Version -le $SinceVersion) { continue }
        "<d:response><d:href>$resourcePath</d:href><d:propstat><d:prop><d:getetag>`"v$($entry.Version)`"</d:getetag><d:getcontenttype>text/calendar</d:getcontenttype></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>"
    }
}

function Get-CollectionResponse([string]$Collection) {
    $name = [Security.SecurityElement]::Escape($collections[$Collection])
    "<d:response><d:href>$Collection</d:href><d:propstat><d:prop><d:resourcetype><d:collection/><c:calendar/></d:resourcetype><d:displayname>$name</d:displayname><cs:getctag>ctag-$version</cs:getctag><d:sync-token>token-$version</d:sync-token><c:supported-calendar-component-set><c:comp name=""VTODO""/></c:supported-calendar-component-set></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>"
}

try {
    while ($listener.IsListening) {
        $context = $listener.GetContext()
        $request = $context.Request
        $response = $context.Response
        $path = $request.Url.AbsolutePath
        $method = $request.HttpMethod
        # Only the synthetic second client can reach this calendar while
        # Wintodo makes a competing local edit. Other lists stay reachable.
        if ($path.StartsWith('/cal/tasks/', [StringComparison]::Ordinal) -and
            [IO.File]::Exists($offline) -and $request.Headers['X-Wintodo-Fixture-Peer'] -cne '1') {
            $response.StatusCode = 503
            $response.Close()
            continue
        }
        if ($path -eq '/cal/tasks/' -and $method -in @('REPORT', 'PROPFIND') -and [IO.File]::Exists($holdRead)) {
            # This guest gate holds a real list read until the test confirms the other row.
            $wait = [Diagnostics.Stopwatch]::StartNew()
            while ([IO.File]::Exists($holdRead) -and $wait.Elapsed.TotalSeconds -lt 25) {
                Start-Sleep -Milliseconds 50
            }
        }
        $isDiscovery = $method -eq 'PROPFIND' -and $path -in '/', '/principal/', '/cal/'
        if ($isDiscovery) {
            $source = if ($request.Headers['X-Wintodo-Fixture-Probe'] -ceq '1') { 'probe' } else { 'app' }
            Add-Content -LiteralPath $discoveryLog -Value ("{0:o} {1} accepted {2}" -f [DateTime]::UtcNow, $source, $path)
        }
        $body = ""
        $status = 207
        $contentType = 'application/xml; charset=utf-8'

        if ($method -eq 'GET' -and $path -eq '/fixture-state') {
            # Read-only evidence from this disposable loopback server, independent of UI state.
            $contentType = 'application/json'
            $status = 200
            $body = @{ created = $createCount; resources = @($resources.Keys | ForEach-Object {
                @{ path = $_; calendar = $resources[$_].Content }
            }) } | ConvertTo-Json -Depth 3 -Compress
        } elseif ($method -eq "PROPFIND" -and $path -eq "/") {
            $body = Get-MultiStatus @"
  <d:response><d:href>/</d:href><d:propstat><d:prop>
    <d:current-user-principal><d:href>/principal/</d:href></d:current-user-principal>
  </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
"@
        } elseif ($method -eq "PROPFIND" -and $path -eq "/principal/") {
            $body = Get-MultiStatus @"
  <d:response><d:href>/principal/</d:href><d:propstat><d:prop>
    <c:calendar-home-set><d:href>/cal/</d:href></c:calendar-home-set>
  </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
"@
        } elseif ($method -eq "PROPFIND" -and $path -eq "/cal/") {
            $body = Get-MultiStatus (($collections.Keys | Sort-Object | ForEach-Object { Get-CollectionResponse $_ }) -join "`n")
        } elseif ($method -eq "PROPFIND" -and $collections.ContainsKey($path)) {
            $entries = if ($request.Headers['Depth'] -eq '1') { (Get-ResourceResponses $path 0) -join "`n" }
            $body = Get-MultiStatus ((Get-CollectionResponse $path) + $entries)
        } elseif ($method -eq "REPORT" -and $collections.ContainsKey($path)) {
            $reader = [IO.StreamReader]::new($request.InputStream)
            try { $report = $reader.ReadToEnd() } finally { $reader.Dispose() }
            $since = if ($report -match '>token-(\d+)<') { [int]$Matches[1] } else { 0 }
            $entries = (Get-ResourceResponses $path $since) -join "`n"
            $body = Get-MultiStatus "$entries<d:sync-token>token-$version</d:sync-token>"
        } elseif ($method -eq 'MKCALENDAR' -and $path -match '^/cal/[a-fA-F0-9-]+/$') {
            if ($collections.ContainsKey($path)) { $status = 405 }
            else {
                $reader = [IO.StreamReader]::new($request.InputStream)
                try { [xml]$mk = $reader.ReadToEnd() } finally { $reader.Dispose() }
                $collections[$path] = $mk.SelectSingleNode("//*[local-name()='displayname' and namespace-uri()='DAV:']").InnerText
                $createCount++
                $status = 201
            }
        } elseif ($path -match '^(/cal/[A-Za-z0-9_-]+/)[A-Za-z0-9_-]+\.ics$' -and $method -eq 'PUT' -and $collections.ContainsKey($Matches[1])) {
            $reader = [IO.StreamReader]::new($request.InputStream)
            try { $calendar = $reader.ReadToEnd() } finally { $reader.Dispose() }
            if ($request.Headers['If-Match'] -and (!$resources.ContainsKey($path) -or
                $request.Headers['If-Match'] -cne ('"v' + $resources[$path].Version + '"'))) {
                $status = 412
            } elseif ($request.Headers['If-None-Match'] -eq '*' -and $resources.ContainsKey($path)) {
                $status = 412
            } elseif ($calendar -match '(?m)^SUMMARY:Capacity fixture task\r?$') {
                $status = 507
            } else {
                $status = if ($resources.ContainsKey($path)) { 204 } else { 201 }
                $version++
                $resources[$path] = @{ Content = $calendar; Version = $version }
                $response.Headers['ETag'] = '"v' + $version + '"'
            }
        } elseif ($method -eq 'GET' -and $resources.ContainsKey($path)) {
            $entry = $resources[$path]
            $body = $entry.Content
            $contentType = 'text/calendar; charset=utf-8'
            $response.Headers['ETag'] = '"v' + $entry.Version + '"'
            $status = 200
        } elseif ($method -eq "PROPPATCH") {
            $body = Get-MultiStatus ""
        } else {
            $status = 204
        }

        $response.StatusCode = $status
        if ($body) {
            $bytes = [Text.Encoding]::UTF8.GetBytes($body)
            $response.ContentType = $contentType
            $response.ContentLength64 = $bytes.Length
            $response.OutputStream.Write($bytes, 0, $bytes.Length)
        }
        $response.Close()
        if ($isDiscovery) { Add-Content -LiteralPath $discoveryLog -Value ("{0:o} {1} returned {2} {3}" -f [DateTime]::UtcNow, $source, $status, $path) }
    }
} finally {
    $listener.Stop()
    $listener.Close()
}
