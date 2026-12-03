param(
  [string]$NewProjectId = 'obdai-frkqr-2026',
  [string]$ExpectedAccountEmail = 'figodidi@gmail.com',
  [switch]$DryRunOnly
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

# SACRED PRODUCTION FIREBASE GUARDRAIL: FORBIDDEN PROJECTS LIST
$ForbiddenProjects = @(
  'rutas-five-prod-2026',
  'ana-rutas-five-dev-2026'
)

foreach ($forbidden in $ForbiddenProjects) {
  if ($NewProjectId.Trim().ToLowerInvariant() -eq $forbidden -or $NewProjectId.ToLowerInvariant().Contains('rutas')) {
    throw "SECURITY_ISOLATION_BREACH_BLOCKED: Project '$NewProjectId' is strictly UNTOUCHABLE production infrastructure."
  }
}

if (-not $NewProjectId.ToLowerInvariant().StartsWith('obdai-')) {
  throw "SECURITY_ISOLATION_BREACH_BLOCKED: Firebase project ID must start with 'obdai-' (got '$NewProjectId')."
}

$FbConfigPath = Join-Path $env:USERPROFILE '.config\configstore\firebase-tools.json'
if (-not (Test-Path $FbConfigPath)) {
  throw 'Firebase CLI session file not found. Run firebase login with figodidi@gmail.com first.'
}

$FbConfig = Get-Content $FbConfigPath -Raw | ConvertFrom-Json
$ActiveEmail = if ($FbConfig.user -and $FbConfig.user.email) { $FbConfig.user.email.Trim() } else { '' }
if ($ActiveEmail -ne $ExpectedAccountEmail) {
  throw "ACCOUNT_MISMATCH_BLOCKED: Expected Firebase account '$ExpectedAccountEmail', found '$ActiveEmail'."
}

if ($DryRunOnly) {
  Write-Host "[provision-firebase-obdai-isolated] Isolation guardrails verified (DryRunOnly=true). Active account=$ActiveEmail, isolated project=$NewProjectId."
  exit 0
}

Write-Host "[provision-firebase-obdai-isolated] Verified account=$ActiveEmail. Ready to provision isolated project $NewProjectId."
