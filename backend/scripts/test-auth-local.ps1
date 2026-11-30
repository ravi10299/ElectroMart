#requires -Version 5.1
[CmdletBinding()]
param(
    [string]$BaseUrl = 'http://localhost:8080',
    [ValidateSet('', 'http://localhost:8080', 'http://localhost:4200')]
    [string]$BrowserOrigin = ''
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$uri = [Uri]$BaseUrl
if (-not $uri.IsAbsoluteUri -or $uri.Scheme -ne 'http' -or
    @('localhost', '127.0.0.1') -notcontains $uri.Host -or
    $uri.UserInfo -or $uri.Query -or $uri.Fragment -or $uri.AbsolutePath -ne '/') {
    throw 'Use the exact loopback HTTP origin of the local development server.'
}
$origin = $uri.GetLeftPart([UriPartial]::Authority)
if ([string]::IsNullOrEmpty($BrowserOrigin)) { $BrowserOrigin = $origin }
$session = New-Object Microsoft.PowerShell.Commands.WebRequestSession
$username = Read-Host 'ElectroMart Admin username (not the MySQL account)'
$secret = Read-Host 'ElectroMart Admin password' -AsSecureString
$pointer = [IntPtr]::Zero
$password = $null
$body = $null
$login = $null
$renewed = $null
$headers = $null
$csrf = $null
$signedIn = $false
$signedOut = $false

try {
    $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secret)
    $password = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)
    $csrf = Invoke-RestMethod -Uri "$origin/api/v1/auth/csrf" -WebSession $session
    $headers = @{ 'Origin' = $BrowserOrigin; 'X-CSRF-Token' = $csrf.data.token }
    $body = @{ username = $username; password = $password } | ConvertTo-Json -Compress
    $loginRequest = @{
        Method = 'Post'; Uri = "$origin/api/v1/auth/login"; WebSession = $session
        Headers = $headers; ContentType = 'application/json; charset=utf-8'
        Body = [Text.Encoding]::UTF8.GetBytes($body)
    }
    $login = Invoke-RestMethod @loginRequest
    $signedIn = $true
    $password = $null; $body = $null; $loginRequest = $null
    Write-Host 'PASS: login succeeded.'

    $me = Invoke-RestMethod -Uri "$origin/api/v1/auth/me" -Headers @{ Authorization = "Bearer $($login.data.accessToken)" }
    if ($me.data.username -cne $username.ToLowerInvariant()) { throw 'The authenticated user did not match.' }
    Write-Host ("PASS: authenticated user {0}, role {1}." -f $me.data.username, $me.data.role)

    # Login invalidated its CSRF context; bootstrap again before the next cookie POST.
    $csrf = Invoke-RestMethod -Uri "$origin/api/v1/auth/csrf" -WebSession $session
    $headers = @{ 'Origin' = $BrowserOrigin; 'X-CSRF-Token' = $csrf.data.token }
    $renewed = Invoke-RestMethod -Method Post -Uri "$origin/api/v1/auth/refresh" -WebSession $session -Headers $headers -ContentType 'application/json'
    $null = Invoke-RestMethod -Uri "$origin/api/v1/auth/me" -Headers @{ Authorization = "Bearer $($renewed.data.accessToken)" }
    Write-Host 'PASS: refresh succeeded and the new access token works.'

    $null = Invoke-RestMethod -Method Post -Uri "$origin/api/v1/auth/logout" -WebSession $session -Headers $headers -ContentType 'application/json'
    $signedOut = $true
    $revoked = $false
    try {
        $null = Invoke-RestMethod -Uri "$origin/api/v1/auth/me" -Headers @{ Authorization = "Bearer $($renewed.data.accessToken)" }
    } catch {
        if ($_.Exception.Response -and [int]$_.Exception.Response.StatusCode -eq 401) { $revoked = $true }
        else { throw }
    }
    if (-not $revoked) { throw 'The logged-out access token was unexpectedly accepted.' }
    Write-Host 'PASS: logout revoked the session; the old access token now receives 401.'
    Write-Host 'Authentication smoke test complete.'
} finally {
    if ($signedIn -and -not $signedOut) {
        try {
            $csrf = Invoke-RestMethod -Uri "$origin/api/v1/auth/csrf" -WebSession $session
            $cleanupHeaders = @{ 'Origin' = $BrowserOrigin; 'X-CSRF-Token' = $csrf.data.token }
            $null = Invoke-RestMethod -Method Post -Uri "$origin/api/v1/auth/logout" -WebSession $session -Headers $cleanupHeaders -ContentType 'application/json'
        } catch {
            Write-Warning 'Server logout could not be confirmed. Retry cleanup when the backend is available.'
        }
    }
    if ($pointer -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer) }
    $secret.Dispose()
    $password = $null; $body = $null; $loginRequest = $null; $login = $null; $renewed = $null
    $csrf = $null; $headers = $null; $session = $null; $cleanupHeaders = $null
}
