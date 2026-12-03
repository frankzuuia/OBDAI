param(
  [string]$TargetHostname = 'obdai.frkqr.com',
  [switch]$DryRunOnly
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

# SACRED INFRASTRUCTURE GUARDRAIL: ONLY obdai.frkqr.com MAY EVER BE TARGETED
if ($TargetHostname -cne 'obdai.frkqr.com') {
  throw "SECURITY_ISOLATION_BREACH_BLOCKED: Prohibited hostname '$TargetHostname'. Only 'obdai.frkqr.com' is permitted; all other frkqr.com subdomains and DNS records are strictly untouchable."
}

$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$WranglerConfigPath = Join-Path $RepoRoot 'portal-cloudflare\wrangler.jsonc'
$WranglerRaw = Get-Content $WranglerConfigPath -Raw

if (-not $WranglerRaw.Contains('"pattern": "obdai.frkqr.com"')) {
  throw 'SECURITY_ISOLATION_BREACH_BLOCKED: wrangler.jsonc route pattern does not match obdai.frkqr.com.'
}

if ($DryRunOnly) {
  Write-Host '[deploy-cloudflare-obdai-only] Isolation guardrails verified (DryRunOnly=true). Target strictly locked to obdai.frkqr.com.'
  exit 0
}

Push-Location (Join-Path $RepoRoot 'portal-cloudflare')
try {
  npx --yes wrangler deploy --config wrangler.jsonc
  if ($LASTEXITCODE -ne 0) {
    throw "Wrangler deploy exited with code $LASTEXITCODE"
  }
} finally {
  Pop-Location
}
