# Windows (PowerShell) version of tunnel.sh — publish the app at your free ngrok address.
# All settings live in the single config file .env (project root).
#   .\deploy\ngrok\tunnel.ps1 setup     once: creates .env if needed, asks for ngrok token + domain + admin email
#   .\deploy\ngrok\tunnel.ps1 up        build + start (first time 10-20 min), then prints the public URL
#   .\deploy\ngrok\tunnel.ps1 url | status | logs [service] | down
# If Windows blocks scripts:  powershell -ExecutionPolicy Bypass -File .\deploy\ngrok\tunnel.ps1 setup
param([Parameter(Position = 0)][string]$Command = 'help', [Parameter(Position = 1)][string]$Service = '')
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path (Split-Path $PSScriptRoot -Parent) -Parent)
$utf8 = New-Object System.Text.UTF8Encoding($false)

function Read-Env { if (Test-Path .env) { [System.IO.File]::ReadAllLines((Resolve-Path .env)) } else { @() } }
function Get-Setting($key) {
  $line = Read-Env | Where-Object { $_ -match "^$([regex]::Escape($key))=" } | Select-Object -Last 1
  if ($line) { $line.Substring($key.Length + 1) } else { '' }
}
function Set-Setting($key, $value) {
  $found = $false
  $lines = @(Read-Env | ForEach-Object { if (-not $found -and $_ -match "^$([regex]::Escape($key))=") { $found = $true; "$key=$value" } else { $_ } })
  if (-not $found) { $lines += "$key=$value" }
  [System.IO.File]::WriteAllText((Join-Path (Get-Location) '.env'), (($lines -join "`n") + "`n"), $utf8)
}
function Dc { docker compose -f docker-compose.yml -f docker-compose.tunnel.yml @args }
function Need-Env {
  if (Test-Path .env.ngrok) { & "$PWD\scripts\configure.ps1" | Out-Null }
  foreach ($k in 'NGROK_AUTHTOKEN', 'APP_DOMAIN', 'JWT_SECRET') {
    if (-not (Get-Setting $k)) { Write-Host "$k is empty in .env - run: .\deploy\ngrok\tunnel.ps1 setup"; exit 1 }
  }
}

switch ($Command) {
  'setup' {
    & "$PWD\scripts\configure.ps1"
    if (-not (Get-Setting 'NGROK_AUTHTOKEN')) {
      Write-Host '1) https://dashboard.ngrok.com -> Your Authtoken -> copy it.'
      $tok = Read-Host '   Paste your ngrok authtoken'
      if ($tok.Length -lt 20) { Write-Host "That doesn't look like an authtoken."; exit 1 }
      Set-Setting 'NGROK_AUTHTOKEN' $tok.Trim()
    }
    if (-not (Get-Setting 'APP_DOMAIN')) {
      Write-Host '2) https://dashboard.ngrok.com -> Domains -> your free domain (e.g. name-word-1234.ngrok-free.dev).'
      $d = (Read-Host '   Your ngrok domain').Trim() -replace '^https?://', '' -replace '/.*$', ''
      if ($d -notmatch '\.') { Write-Host 'A domain is required.'; exit 1 }
      Set-Setting 'APP_DOMAIN' $d
    }
    $admin = Get-Setting 'PLATFORM_ADMIN_EMAILS'
    if (-not $admin -or $admin -eq 'admin@smartclinic.local') {
      $e = (Read-Host '3) Your email (becomes the platform super-admin after you sign up with it)').Trim()
      if ($e -notmatch '@') { Write-Host 'A valid email is required.'; exit 1 }
      Set-Setting 'PLATFORM_ADMIN_EMAILS' $e
    }
    Write-Host "`nSaved in .env for https://$(Get-Setting 'APP_DOMAIN'). Next: .\deploy\ngrok\tunnel.ps1 up"
  }
  'up' {
    Need-Env
    if (docker compose -p smart-clinic ps -q) { Write-Host 'Stopping the local stack first (its data is kept)...'; docker compose -p smart-clinic down }
    Dc up -d --build
    Write-Host 'Waiting for the API to become healthy (first start can take a few minutes)...'
    for ($i = 0; $i -lt 90; $i++) {
      $id = Dc ps -q api
      if ($id -and (docker inspect -f '{{.State.Health.Status}}' $id) -eq 'healthy') { break }
      Start-Sleep -Seconds 5
    }
    Dc ps
    Write-Host "`nPublic address:  https://$(Get-Setting 'APP_DOMAIN')"
    Write-Host 'Mail viewer (on this machine, when using Mailpit):  http://localhost:8025'
  }
  'url'    { Need-Env; Write-Host "https://$(Get-Setting 'APP_DOMAIN')" }
  'status' { Need-Env; Dc ps }
  'logs'   { Need-Env; if ($Service) { Dc logs -f --tail=100 $Service } else { Dc logs -f --tail=100 } }
  'down'   { Need-Env; Dc down }
  default  { Get-Content $PSCommandPath -TotalCount 6 | Select-Object -Skip 1 }
}
