$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
if (Test-Path -LiteralPath '.env') {
    Write-Host 'Using existing .env. Its credentials were preserved.'
    exit 0
}
function New-SmartParkSecret {
    $bytes = New-Object byte[] 24
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return ([BitConverter]::ToString($bytes)).Replace('-', '').ToLowerInvariant()
}
@(
    'ADMIN_EMAIL=admin@example.com'
    "ADMIN_PASSWORD=$(New-SmartParkSecret)"
    "DB_PASSWORD=$(New-SmartParkSecret)"
    "MYSQL_ROOT_PASSWORD=$(New-SmartParkSecret)"
    "AI_KEY=$(New-SmartParkSecret)"
    'WEB_PORT=3000'
) | Set-Content -LiteralPath '.env' -Encoding ascii
Write-Host 'Created .env. Read ADMIN_EMAIL and ADMIN_PASSWORD there. Keep this file private.'
