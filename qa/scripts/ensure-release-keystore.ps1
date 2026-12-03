Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$AndroidDir = Join-Path $RepoRoot 'android'
$VaultDir = Join-Path $env:USERPROFILE '.obdai-keystore'

if (-not (Test-Path $VaultDir)) {
  New-Item -ItemType Directory -Path $VaultDir -Force | Out-Null
}

$JksPath = Join-Path $VaultDir 'obdai-release-signing.jks'
$VaultPropsPath = Join-Path $VaultDir 'keystore.properties'
$AndroidPropsPath = Join-Path $AndroidDir 'keystore.properties'
$KeyAlias = 'obdai_frkqr_release'

if (-not ((Test-Path $JksPath) -and (Test-Path $VaultPropsPath))) {
  Write-Host '[ensure-release-keystore] Generating 4096-bit RSA production Keystore in ~/.obdai-keystore ...'
  $rngBytes = New-Object byte[] 24
  [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($rngBytes)
  $randomSecret = ([Convert]::ToBase64String($rngBytes) -replace '[^A-Za-z0-9]', '') + 'Obd9!'

  & keytool.exe -genkeypair `
    -v `
    -keystore $JksPath `
    -alias $KeyAlias `
    -keyalg RSA `
    -keysize 4096 `
    -sigalg SHA256withRSA `
    -validity 10000 `
    -storepass $randomSecret `
    -keypass $randomSecret `
    -dname 'CN=obdAI Production, OU=Automotive AI, O=FRKQR, L=CDMX, ST=CDMX, C=MX' | Out-Null

  if ($LASTEXITCODE -ne 0) {
    throw "keytool failed with exit code $LASTEXITCODE"
  }

  $escapedJks = $JksPath.Replace('\', '/')
  $propsContent = @(
    "storeFile=$escapedJks",
    "storePassword=$randomSecret",
    "keyAlias=$KeyAlias",
    "keyPassword=$randomSecret"
  ) -join "`n"

  Set-Content -Path $VaultPropsPath -Value "$propsContent`n" -Encoding Ascii
}

Copy-Item -Path $VaultPropsPath -Destination $AndroidPropsPath -Force

# Read storePassword solely in memory to extract public SHA-256 certificate fingerprint (never print password!)
$lines = Get-Content $VaultPropsPath
$pwLine = $lines | Where-Object { $_ -like 'storePassword=*' } | Select-Object -First 1
$pw = $pwLine.Substring('storePassword='.Length).Trim()

$certInfo = & keytool.exe -list -v -keystore $JksPath -alias $KeyAlias -storepass $pw
$sha256Line = ($certInfo | Where-Object { $_ -match 'SHA256:' } | Select-Object -First 1).Trim()
$sha1Line = ($certInfo | Where-Object { $_ -match 'SHA1:' } | Select-Object -First 1).Trim()

Write-Host "[ensure-release-keystore] Keystore READY at $JksPath"
Write-Host "[ensure-release-keystore] Public $sha256Line"
Write-Host "[ensure-release-keystore] Public $sha1Line"
