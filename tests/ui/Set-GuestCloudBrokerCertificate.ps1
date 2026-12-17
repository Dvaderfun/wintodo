# PowerShell Direct runs this as the same guest user that launches the UI gate.
param(
    [Parameter(Mandatory)][ValidateSet('Install', 'Remove')][string]$Action,
    [ValidatePattern('^[A-Fa-f0-9]{40}$')][string]$Thumbprint
)
$ErrorActionPreference = 'Stop'
if ((Get-ItemPropertyValue 'HKLM:\SOFTWARE\Microsoft\Virtual Machine\Guest\Parameters' VirtualMachineName) -cne 'WintodoTest') {
    throw 'The loopback broker certificate belongs only in the disposable WintodoTest guest.'
}
$marker = 'C:\wintodo\cloud-broker-cert.txt'
$label = 'WintodoTest loopback Cloud broker'
function Remove-FixtureCertificate([string]$id) {
    # Use the original thumbprint returned to the runner, never an ID supplied by the marker.
    foreach ($path in "Cert:\LocalMachine\Root\$id", "Cert:\CurrentUser\My\$id") {
        if (Test-Path -LiteralPath $path) {
            if ($path.StartsWith('Cert:\CurrentUser\')) {
                Remove-Item -LiteralPath $path -DeleteKey -Force
            } else { Remove-Item -LiteralPath $path -Force }
        }
        if (Test-Path -LiteralPath $path) { throw 'Guest broker certificate cleanup did not finish.' }
    }
    if (Test-Path -LiteralPath $marker) { Remove-Item -LiteralPath $marker -Force }
}
if ($Action -eq 'Remove') {
    if (!$Thumbprint) { throw 'The guest fixture thumbprint is required for cleanup.' }
    $original = Get-Item -LiteralPath "Cert:\CurrentUser\My\$Thumbprint"
    if ($original.FriendlyName -cne $label) { throw 'Refusing to remove a certificate outside the Cloud sign-in fixture.' }
    Remove-FixtureCertificate $Thumbprint
    return
}
if (Test-Path -LiteralPath $marker) { throw 'Expected a clean guest broker fixture.' }
$certificate = New-SelfSignedCertificate -Type Custom -Subject 'CN=127.0.0.1' `
    -TextExtension '2.5.29.17={text}IPAddress=127.0.0.1','2.5.29.37={text}1.3.6.1.5.5.7.3.1' `
    -FriendlyName $label -KeyUsage DigitalSignature,KeyEncipherment `
    -KeyAlgorithm RSA -KeyLength 2048 -HashAlgorithm SHA256 -KeyExportPolicy NonExportable `
    -NotAfter ([DateTime]::Now.AddHours(2)) -CertStoreLocation 'Cert:\CurrentUser\My'
try {
    # Only the leaf's public DER bytes enter the guest trust store. The non-exportable
    # private key remains in the test user's Personal store; nothing is copied to the host.
    $public = [Security.Cryptography.X509Certificates.X509Certificate2]::new([byte[]]$certificate.RawData)
    $trust = [Security.Cryptography.X509Certificates.X509Store]::new('Root', 'LocalMachine')
    try {
        $trust.Open('ReadWrite')
        $trust.Add($public)
    } finally { $trust.Close(); $public.Dispose() }
    [IO.File]::WriteAllText($marker, $certificate.Thumbprint)
    $certificate.Thumbprint
} catch {
    Remove-FixtureCertificate $certificate.Thumbprint
    throw
}
