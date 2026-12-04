Add-Type @'
using System;
using System.Runtime.InteropServices;
public static class SyncGateWindow {
    [DllImport("user32.dll")] public static extern bool ShowWindowAsync(IntPtr hwnd, int command);
    [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr hwnd);
    [DllImport("user32.dll")] public static extern uint GetDpiForWindow(IntPtr hwnd);
    [DllImport("user32.dll")] private static extern IntPtr SetThreadDpiAwarenessContext(IntPtr context);
    [DllImport("user32.dll")] private static extern bool SetWindowPos(IntPtr hwnd, IntPtr after, int x, int y, int w, int h, uint flags);
    public static void Resize(IntPtr hwnd, int widthPx, int heightPx) {
        var previous = SetThreadDpiAwarenessContext(new IntPtr(-4)); // UIA reports physical screen pixels.
        if (previous == IntPtr.Zero) throw new InvalidOperationException("Cannot select per-monitor DPI awareness.");
        try {
            if (!SetWindowPos(hwnd, IntPtr.Zero, 0, 0, widthPx, heightPx, 0x16)) // No move, z-order change or activation.
                throw new InvalidOperationException("Could not resize the test window.");
        } finally { SetThreadDpiAwarenessContext(previous); }
    }
}
'@

# Locate a viewport where the two complete cards and their available actions are visible.
function Save-VisibleSyncOptions([int]$AppPid, [IntPtr]$WindowHandle, [string]$ScreenshotPath, [bool]$HasCloudAction, [switch]$Paused) {
    Add-Type -AssemblyName UIAutomationClient,UIAutomationTypes
    $window = [System.Windows.Automation.AutomationElement]::FromHandle($WindowHandle)
    function Find-OptionElement([string]$id) {
        $c = [System.Windows.Automation.PropertyCondition]::new([System.Windows.Automation.AutomationElement]::AutomationIdProperty, $id)
        $window.FindFirst([System.Windows.Automation.TreeScope]::Descendants, $c)
    }
    $viewer = Find-OptionElement 'Todo.Settings.ScrollViewer'
    $scroll = $viewer.GetCurrentPattern([System.Windows.Automation.ScrollPattern]::Pattern)
    $viewport = $viewer.Current.BoundingRectangle
    # UIA can report a visible card against the viewport edge before the screenshot
    # compositor catches up. Leave room beneath it so its border and last text line survive.
    $bottomLimit = [Math]::Min($viewport.Bottom, $window.Current.BoundingRectangle.Bottom) - [Math]::Min(200.0, $viewport.Height / 3.0)
    $visibleIds = @('Todo.Settings.Sync.CustomServer','Todo.Settings.Cloud.Service','Todo.Settings.Sync.Configure','Todo.Settings.Cloud.Hint')
    if ($Paused) {
        $visibleIds = @('Todo.Settings.Sync.Status','Todo.Settings.Sync.ListSummary','Todo.Settings.Cloud.Status','Todo.Settings.Cloud.Connect')
    } elseif ($HasCloudAction) { $visibleIds += 'Todo.Settings.Cloud.Connect' }
    foreach ($percent in 0, 5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55, 60, 65, 70, 75, 80, 85, 90, 95, 100) {
        if ($scroll.Current.VerticallyScrollable) { $scroll.SetScrollPercent([System.Windows.Automation.ScrollPattern]::NoScroll, $percent) }
        $until=[DateTime]::UtcNow.AddSeconds(2)
        while ($scroll.Current.VerticallyScrollable -and [Math]::Abs($scroll.Current.VerticalScrollPercent - $percent) -gt 1 -and [DateTime]::UtcNow -lt $until) { Start-Sleep -Milliseconds 50 }
        $visible = $true
        foreach ($id in $visibleIds) {
            $element = Find-OptionElement $id
            if (!$element -or $element.Current.IsOffscreen) { $visible = $false; break }
            $r = $element.Current.BoundingRectangle
            if ($r.Width -le 0 -or $r.Height -le 0 -or $r.Left -lt $viewport.Left - 1 -or $r.Right -gt $viewport.Right + 1 -or $r.Top -lt $viewport.Top - 1 -or $r.Bottom -gt $bottomLimit) { $visible=$false; break }
            if ($id -eq 'Todo.Settings.Sync.CustomServer' -and $r.Height -lt 64) { $visible=$false; break }
            if ($id -eq 'Todo.Settings.Cloud.Service' -and $r.Height -lt 64) { $visible=$false; break }
            if ($id -in 'Todo.Settings.Sync.Configure','Todo.Settings.Cloud.Connect' -and $r.Height -lt 30) { $visible=$false; break }
        }
        if ($visible -and !$Paused) {
            foreach ($heading in 'Custom CalDAV server', 'Wintodo Cloud Sync') {
                $name = [System.Windows.Automation.PropertyCondition]::new([System.Windows.Automation.AutomationElement]::NameProperty, $heading)
                $named = @($window.FindAll([System.Windows.Automation.TreeScope]::Descendants, $name) | Where-Object { !$_.Current.IsOffscreen })
                if (!$named.Count) { $visible=$false; break }
            }
        }
        if ($visible) {
            winapp ui screenshot -a $AppPid -o $ScreenshotPath | Out-Null
            if ($LASTEXITCODE -ne 0 -or !(Test-Path -LiteralPath $ScreenshotPath -PathType Leaf) -or
                (Get-Item -LiteralPath $ScreenshotPath).Length -eq 0) { throw 'Could not capture the sync controls.' }
            return
        }
        if (!$scroll.Current.VerticallyScrollable) { break }
    }
    throw "Could not display these controls together in the Settings viewport: $($visibleIds -join ', ')."
}

function Show-SyncSignInOptions([int]$AppPid, [IntPtr]$WindowHandle, [string]$ScreenshotPath, [bool]$HasCloudAction) {
    Add-Type -AssemblyName UIAutomationClient,UIAutomationTypes
    $window = [System.Windows.Automation.AutomationElement]::FromHandle($WindowHandle)
    $original = $window.Current.BoundingRectangle
    $scale = [SyncGateWindow]::GetDpiForWindow($WindowHandle) / 96.0
    try {
        foreach ($width in 1000, 640) {
            $target = [Math]::Round($width * $scale)
            [SyncGateWindow]::Resize($WindowHandle, $target, $original.Height)
            if ([Math]::Abs($window.Current.BoundingRectangle.Width - $target) -gt 1) { throw "Sign-in options did not resize to $width DIPs." }
            $path = if ($width -eq 640) {
                Join-Path (Split-Path -Parent $ScreenshotPath) ([IO.Path]::GetFileNameWithoutExtension($ScreenshotPath) + '-640.png')
            } else { $ScreenshotPath }
            Save-VisibleSyncOptions $AppPid $WindowHandle $path $HasCloudAction
        }
    } finally { [SyncGateWindow]::Resize($WindowHandle, $original.Width, $original.Height) }
}
