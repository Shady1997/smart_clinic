# Creates the single config file ".env" (from .env.example) and fills in any empty secrets with random values.
# Safe to run again: it never overwrites values you have set.
# Usage (PowerShell, in the project folder):   .\scripts\configure.ps1
# If Windows blocks scripts:   powershell -ExecutionPolicy Bypass -File .\scripts\configure.ps1
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
$utf8 = New-Object System.Text.UTF8Encoding($false)   # no BOM, LF kept as-is

function Read-Lines($path) { if (Test-Path $path) { [System.IO.File]::ReadAllLines((Resolve-Path $path)) } else { @() } }
function Get-EnvValue($lines, $key) {
  $line = $lines | Where-Object { $_ -match "^$([regex]::Escape($key))=" } | Select-Object -Last 1
  if ($line) { return $line.Substring($key.Length + 1) } else { return '' }
}
function Set-EnvValue([ref]$lines, $key, $value) {
  $found = $false
  $lines.Value = @($lines.Value | ForEach-Object { if (-not $found -and $_ -match "^$([regex]::Escape($key))=") { $found = $true; "$key=$value" } else { $_ } })
  if (-not $found) { $lines.Value += "$key=$value" }
}
function New-Secret([int]$length) {
  $chars = [char[]]'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789'
  $bytes = New-Object byte[] $length
  [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
  -join ($bytes | ForEach-Object { $chars[$_ % $chars.Length] })
}
function New-Base64Key {
  $bytes = New-Object byte[] 32
  [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
  [Convert]::ToBase64String($bytes)
}

if (-not (Test-Path .env)) { Copy-Item .env.example .env; Write-Host 'Created .env from .env.example' }
$lines = Read-Lines '.env'

if (Test-Path .env.ngrok) {
  $old = Read-Lines '.env.ngrok'
  foreach ($k in 'APP_DOMAIN','NGROK_AUTHTOKEN','PLATFORM_ADMIN_EMAILS','JWT_SECRET','FIELD_ENCRYPTION_KEY','IDENTITY_HMAC_KEY','PAYMENT_SANDBOX_SECRET') {
    $v = Get-EnvValue $old $k
    if ($v -and -not (Get-EnvValue $lines $k)) { Set-EnvValue ([ref]$lines) $k $v }
  }
  Move-Item .env.ngrok .env.ngrok.migrated -Force
  Write-Host 'Moved your ngrok settings and keys from .env.ngrok into .env.'
}

# Settings added in newer versions: append them (with the example's value) so .env stays complete.
$added = @(Read-Lines '.env.example' | Where-Object { $_ -match '^[A-Z][A-Z0-9_]*=' } | Where-Object {
  $k = $_.Substring(0, $_.IndexOf('=')); -not ($lines | Where-Object { $_ -match "^$([regex]::Escape($k))=" }) })
if ($added.Count -gt 0) {
  $lines += ''
  $lines += "# -- Added from .env.example on $(Get-Date -Format yyyy-MM-dd) (see .env.example for what each one does) --"
  $lines += $added
  Write-Host "Added $($added.Count) new setting(s) to .env: $(($added | ForEach-Object { $_.Substring(0, $_.IndexOf('=')) }) -join ' ')"
}

if (-not (Get-EnvValue $lines 'JWT_SECRET'))             { Set-EnvValue ([ref]$lines) 'JWT_SECRET' (New-Secret 64) }
if (-not (Get-EnvValue $lines 'FIELD_ENCRYPTION_KEY'))   { Set-EnvValue ([ref]$lines) 'FIELD_ENCRYPTION_KEY' (New-Base64Key) }
if (-not (Get-EnvValue $lines 'IDENTITY_HMAC_KEY'))      { Set-EnvValue ([ref]$lines) 'IDENTITY_HMAC_KEY' (New-Secret 48) }
if (-not (Get-EnvValue $lines 'PAYMENT_SANDBOX_SECRET')) { Set-EnvValue ([ref]$lines) 'PAYMENT_SANDBOX_SECRET' (New-Secret 32) }

[System.IO.File]::WriteAllText((Join-Path (Get-Location) '.env'), (($lines -join "`n") + "`n"), $utf8)
Write-Host "Config file ready: $(Join-Path (Get-Location) '.env')"
Write-Host 'Edit it (e.g. notepad .env) to set email (Gmail), AI (Ollama/OpenAI/Claude), payments and notifications. Back it up - it holds your keys.'
