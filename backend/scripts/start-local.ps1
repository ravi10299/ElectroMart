#requires -Version 5.1
[CmdletBinding()]
param(
    [string]$DatabaseUsername = 'electromart_app',
    [string]$MigrationUsername = 'electromart_migrator',
    [string]$DatabaseUrl = 'jdbc:mysql://127.0.0.1:3306/electromart_db?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true'
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

function Read-DatabaseSecret([string]$Prompt) {
    $secret = Read-Host -Prompt $Prompt -AsSecureString
    $pointer = [IntPtr]::Zero
    try {
        $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secret)
        return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)
    }
    finally {
        if ($pointer -ne [IntPtr]::Zero) {
            [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer)
        }
        $secret.Dispose()
    }
}

$mavenCommand = Get-Command mvn.cmd -ErrorAction Stop
$variableNames = @(
    'ELECTROMART_DB_URL', 'ELECTROMART_DB_USERNAME', 'ELECTROMART_DB_PASSWORD',
    'ELECTROMART_FLYWAY_USERNAME', 'ELECTROMART_FLYWAY_PASSWORD'
)
$previousValues = @{}
foreach ($name in $variableNames) {
    $previousValues[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
}

$locationPushed = $false
try {
    $env:ELECTROMART_DB_URL = $DatabaseUrl
    $env:ELECTROMART_DB_USERNAME = $DatabaseUsername
    $env:ELECTROMART_DB_PASSWORD = Read-DatabaseSecret "MySQL password for $DatabaseUsername"
    $env:ELECTROMART_FLYWAY_USERNAME = $MigrationUsername
    $env:ELECTROMART_FLYWAY_PASSWORD = Read-DatabaseSecret "MySQL password for $MigrationUsername"
    if ([string]::IsNullOrEmpty($env:ELECTROMART_DB_PASSWORD) -or
        [string]::IsNullOrEmpty($env:ELECTROMART_FLYWAY_PASSWORD)) {
        throw 'Both database passwords are required.'
    }

    Push-Location (Split-Path -Parent $PSScriptRoot)
    $locationPushed = $true
    Write-Host 'Starting ElectroMart on http://localhost:8080. Stop with Ctrl+C.'
    & $mavenCommand.Source spring-boot:run
    if ($LASTEXITCODE -ne 0) {
        throw "Maven stopped with exit code $LASTEXITCODE."
    }
}
finally {
    if ($locationPushed) { Pop-Location }
    foreach ($name in $variableNames) {
        [Environment]::SetEnvironmentVariable($name, $previousValues[$name], 'Process')
    }
}
