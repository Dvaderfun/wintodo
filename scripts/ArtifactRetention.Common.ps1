function Get-ArtifactDirectory([string]$Path) {
    if (-not (Test-Path -LiteralPath $Path -PathType Container)) { return }
    $directory = Get-Item -LiteralPath $Path -Force -ErrorAction Stop
    for ($ancestor = $directory; $ancestor; $ancestor = $ancestor.Parent) {
        if ($ancestor.Attributes -band [IO.FileAttributes]::ReparsePoint) {
            throw "Refusing artifact cleanup through a reparse point: $($ancestor.FullName)"
        }
    }
    $directory
}

function Get-ArtifactEntry([IO.DirectoryInfo]$Parent, [string]$Name) {
    # Resolve one literal child of a verified directory. Never follow a link.
    if ($Name -in '.', '..' -or [IO.Path]::GetFileName($Name) -cne $Name) {
        throw "Expected a single artifact name: $Name"
    }
    $parentPath = (Get-ArtifactDirectory $Parent.FullName).FullName
    if (-not $parentPath) { return }
    $path = [IO.Path]::GetFullPath((Join-Path $parentPath $Name))
    if ([IO.Path]::GetDirectoryName($path) -ne $parentPath) { throw "Artifact escaped its parent: $path" }
    if (-not (Test-Path -LiteralPath $path)) { return }
    $item = Get-Item -LiteralPath $path -Force -ErrorAction Stop
    if ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) {
        Write-Warning "Skipping linked artifact: $path"
        return
    }
    $pin = if ($item.PSIsContainer) { Join-Path $path '.keep' } else { "$path.keep" }
    if (Test-Path -LiteralPath $pin) { return }

    $bytes = 0L
    $lastWrite = $item.LastWriteTimeUtc
    if ($item.PSIsContainer) {
        # PowerShell 7 does not recurse into directory links unless asked to.
        foreach ($child in Get-ChildItem -LiteralPath $path -Force -Recurse -ErrorAction Stop) {
            if ($child.Attributes -band [IO.FileAttributes]::ReparsePoint) {
                Write-Warning "Skipping artifact containing a reparse point: $path"
                return
            }
            if ($child.LastWriteTimeUtc -gt $lastWrite) { $lastWrite = $child.LastWriteTimeUtc }
            if (-not $child.PSIsContainer) { $bytes += $child.Length }
        }
    } else { $bytes = $item.Length }
    [pscustomobject]@{ Path = $path; Bytes = $bytes; LastWriteUtc = $lastWrite; Directory = $item.PSIsContainer }
}

function Remove-ArtifactEntry([IO.DirectoryInfo]$Parent, [string]$Name, $Expected) {
    $entry = Get-ArtifactEntry $Parent $Name
    if ($entry -and -not (Test-Path -LiteralPath (Join-Path $Parent.FullName '.keep')) -and
        (!$Expected -or ($entry.LastWriteUtc -eq $Expected.LastWriteUtc -and
            $entry.Bytes -eq $Expected.Bytes -and $entry.Directory -eq $Expected.Directory))) {
        Remove-Item -LiteralPath $entry.Path -Recurse:$entry.Directory -Force -Confirm:$false -ErrorAction Stop
        $entry.Bytes
    }
}
