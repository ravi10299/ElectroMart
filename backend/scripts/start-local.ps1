#requires -Version 5.1
[CmdletBinding()]
param(
    [ValidateSet('run', 'bootstrap-admin', 'init-key', 'migrate')]
    [string]$Mode = 'run',
    [string]$DatabaseUsername = 'electromart_app',
    [string]$MigrationUsername = 'electromart_migrator',
    [ValidateSet('http://localhost:8080', 'http://localhost:4200')]
    [string]$BrowserOrigin = 'http://localhost:8080',
    [string]$DatabaseUrl = 'jdbc:mysql://127.0.0.1:3306/electromart_db?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true',
    [string]$KeyDirectory = (Join-Path ([Environment]::GetFolderPath('LocalApplicationData')) 'ElectroMart\secrets')
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

function Read-DatabaseSecret([string]$Prompt) {
    $secret = Read-Host -Prompt $Prompt -AsSecureString
    $pointer = [IntPtr]::Zero
    try {
        $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secret)
        return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)
    } finally {
        if ($pointer -ne [IntPtr]::Zero) {
            [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer)
        }
        $secret.Dispose()
    }
}

function Read-WithDefault([string]$Prompt, [string]$Default) {
    $value = Read-Host "$Prompt (Enter = $Default)"
    if ([string]::IsNullOrWhiteSpace($value)) { return $Default }
    return $value
}

$mavenCommand = Get-Command mvn.cmd -ErrorAction Stop
$backendDirectory = Split-Path -Parent $PSScriptRoot
$repositoryDirectory = Split-Path -Parent $backendDirectory
$keyPath = [IO.Path]::GetFullPath($KeyDirectory)
if ($keyPath.Equals($repositoryDirectory, [StringComparison]::OrdinalIgnoreCase) -or
    $keyPath.StartsWith($repositoryDirectory + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Choose a signing-key directory outside the Git repository.'
}

$variableNames = @(
    'ELECTROMART_DB_URL', 'ELECTROMART_DB_USERNAME', 'ELECTROMART_DB_PASSWORD',
    'ELECTROMART_FLYWAY_USERNAME', 'ELECTROMART_FLYWAY_PASSWORD',
    'ELECTROMART_KEY_DIRECTORY', 'ELECTROMART_JWT_PRIVATE_KEY', 'ELECTROMART_JWT_PUBLIC_KEY',
    'SPRING_PROFILES_ACTIVE', 'ELECTROMART_AUTH_ISSUER', 'ELECTROMART_ALLOWED_ORIGIN',
    'ELECTROMART_ADMIN_USERNAME', 'ELECTROMART_ADMIN_PASSWORD', 'ELECTROMART_ADMIN_DISPLAY_NAME',
    'ELECTROMART_SHOP_CODE', 'ELECTROMART_SHOP_NAME', 'ELECTROMART_SHOP_ADDRESS'
)
$previousValues = @{}
foreach ($name in $variableNames) {
    $previousValues[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
}

$locationPushed = $false
$confirmation = $null
try {
    Push-Location $backendDirectory
    $locationPushed = $true
    $env:SPRING_PROFILES_ACTIVE = 'local'
    $env:ELECTROMART_AUTH_ISSUER = 'urn:electromart:local'
    $env:ELECTROMART_ALLOWED_ORIGIN = $BrowserOrigin
    $env:ELECTROMART_KEY_DIRECTORY = $keyPath
    $env:ELECTROMART_JWT_PRIVATE_KEY = Join-Path $keyPath 'private.pem'
    $env:ELECTROMART_JWT_PUBLIC_KEY = Join-Path $keyPath 'public.pem'

    if ($Mode -eq 'init-key' -or $Mode -eq 'run') {
        & $mavenCommand.Source '-Dspring-boot.run.arguments=--electromart.maintenance=init-key' spring-boot:run
        if ($LASTEXITCODE -ne 0) { throw 'Signing-key initialization failed.' }
        if ($Mode -eq 'init-key') { return }
    }

    Write-Host 'Use the saved MySQL account passwords below. These are separate from the ElectroMart Admin password.'
    $env:ELECTROMART_DB_URL = $DatabaseUrl
    $env:ELECTROMART_DB_USERNAME = $DatabaseUsername
    $env:ELECTROMART_DB_PASSWORD = Read-DatabaseSecret "Existing MySQL password for $DatabaseUsername"
    $env:ELECTROMART_FLYWAY_USERNAME = $MigrationUsername
    $env:ELECTROMART_FLYWAY_PASSWORD = Read-DatabaseSecret "Existing MySQL password for $MigrationUsername"
    if ([string]::IsNullOrEmpty($env:ELECTROMART_DB_PASSWORD) -or
        [string]::IsNullOrEmpty($env:ELECTROMART_FLYWAY_PASSWORD)) {
        throw 'Both existing database account passwords are required.'
    }

    if ($Mode -eq 'bootstrap-admin') {
        $env:ELECTROMART_ADMIN_USERNAME = Read-Host 'Choose the first ElectroMart Admin username'
        $env:ELECTROMART_ADMIN_DISPLAY_NAME = Read-Host 'Admin display name'
        $env:ELECTROMART_ADMIN_PASSWORD = Read-DatabaseSecret 'Choose the Admin password (12+ characters, maximum 72 UTF-8 bytes)'
        $confirmation = Read-DatabaseSecret 'Repeat the Admin password'
        if ($env:ELECTROMART_ADMIN_PASSWORD -cne $confirmation) { throw 'Admin passwords do not match.' }
        $confirmation = $null
        $env:ELECTROMART_SHOP_CODE = Read-WithDefault 'Shop code' 'MAIN'
        $env:ELECTROMART_SHOP_NAME = Read-WithDefault 'Shop name' 'ElectroMart'
        $env:ELECTROMART_SHOP_ADDRESS = Read-Host 'Shop address'
        & $mavenCommand.Source '-Dspring-boot.run.arguments=--electromart.maintenance=bootstrap-admin' spring-boot:run
    } elseif ($Mode -eq 'migrate') {
        & $mavenCommand.Source '-Dspring-boot.run.arguments=--electromart.maintenance=migrate' spring-boot:run
    } else {
        Write-Host 'Starting the loopback-only development server at http://localhost:8080. Stop with Ctrl+C.'
        Write-Host "Trusted browser origin: $BrowserOrigin"
        & $mavenCommand.Source spring-boot:run
    }
    if ($LASTEXITCODE -ne 0) { throw "Maven stopped with exit code $LASTEXITCODE." }
} finally {
    $confirmation = $null
    if ($locationPushed) { Pop-Location }
    foreach ($name in $variableNames) {
        [Environment]::SetEnvironmentVariable($name, $previousValues[$name], 'Process')
    }
}
