Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$AndroidDir = Join-Path $RepoRoot 'android'
if (-not (Test-Path $AndroidDir)) {
  New-Item -ItemType Directory -Path $AndroidDir -Force | Out-Null
}

$SdkRoot = if ($env:ANDROID_HOME -and (Test-Path $env:ANDROID_HOME)) {
  $env:ANDROID_HOME
} else {
  Join-Path $env:LOCALAPPDATA 'Android\Sdk'
}

if (-not (Test-Path $SdkRoot)) {
  New-Item -ItemType Directory -Path $SdkRoot -Force | Out-Null
}

$SdkManager = Join-Path $SdkRoot 'cmdline-tools\latest\bin\sdkmanager.bat'
if (-not (Test-Path $SdkManager)) {
  Write-Host '[ensure-android-sdk] Querying official Google Android repository2-3.xml manifest...'
  [xml]$manifest = Invoke-RestMethod -Uri 'https://dl.google.com/android/repository/repository2-3.xml'
  $pkgNode = $manifest.SelectSingleNode("//remotePackage[@path='cmdline-tools;latest']")
  if (-not $pkgNode) {
    throw 'Failed to locate cmdline-tools;latest in official Google manifest.'
  }

  $winArchive = $pkgNode.archives.archive | Where-Object { $_.'host-os' -eq 'windows' } | Select-Object -First 1
  if (-not $winArchive) {
    throw 'Failed to locate Windows archive for cmdline-tools;latest.'
  }

  $zipName = $winArchive.complete.url
  $expectedSha1 = ($winArchive.complete.checksum.'#text').Trim().ToLowerInvariant()
  $downloadUrl = "https://dl.google.com/android/repository/$zipName"
  $tempZip = Join-Path $env:TEMP $zipName

  Write-Host "[ensure-android-sdk] Downloading $downloadUrl ..."
  Invoke-WebRequest -Uri $downloadUrl -OutFile $tempZip -UseBasicParsing

  $actualSha1 = (Get-FileHash -Path $tempZip -Algorithm SHA1).Hash.ToLowerInvariant()
  if ($actualSha1 -ne $expectedSha1) {
    Remove-Item -Path $tempZip -Force -ErrorAction SilentlyContinue
    throw "SHA-1 mismatch for $zipName. Expected $expectedSha1, got $actualSha1."
  }

  $extractTemp = Join-Path $env:TEMP 'obdai_cmdline_extract'
  if (Test-Path $extractTemp) {
    Remove-Item -Path $extractTemp -Recurse -Force
  }
  Expand-Archive -Path $tempZip -DestinationPath $extractTemp -Force

  $latestParent = Join-Path $SdkRoot 'cmdline-tools'
  $latestTarget = Join-Path $latestParent 'latest'
  if (-not (Test-Path $latestParent)) {
    New-Item -ItemType Directory -Path $latestParent -Force | Out-Null
  }
  if (Test-Path $latestTarget) {
    Remove-Item -Path $latestTarget -Recurse -Force
  }

  Move-Item -Path (Join-Path $extractTemp 'cmdline-tools') -Destination $latestTarget
  Remove-Item -Path $extractTemp -Recurse -Force -ErrorAction SilentlyContinue
  Remove-Item -Path $tempZip -Force -ErrorAction SilentlyContinue
  Write-Host '[ensure-android-sdk] Installed official Android Command-Line Tools (SHA-1 verified).'
}

$AndroidCliExe = Join-Path $SdkRoot 'cmdline-tools\latest\bin\android.exe'
$Platform35Dir = Join-Path $SdkRoot 'platforms\android-35'
$BuildTools35Dir = Join-Path $SdkRoot 'build-tools\35.0.0'
$PlatformToolsDir = Join-Path $SdkRoot 'platform-tools'

if (-not ((Test-Path $Platform35Dir) -and (Test-Path $BuildTools35Dir) -and (Test-Path $PlatformToolsDir))) {
  Write-Host '[ensure-android-sdk] Installing platform-tools, platforms;android-35 and build-tools;35.0.0...'
  if (Test-Path $AndroidCliExe) {
    $yesInputs = (1..25 | ForEach-Object { 'y' }) -join "`n"
    $yesInputs | & $AndroidCliExe "--sdk=$SdkRoot" sdk install 'platform-tools' 'platforms;android-35' 'build-tools;35.0.0' | Out-Host
    if ($LASTEXITCODE -ne 0) {
      throw "android.exe sdk install failed with exit code $LASTEXITCODE"
    }
  } else {
    $yesInputs = (1..25 | ForEach-Object { 'y' }) -join "`n"
    $yesInputs | & cmd.exe /c "`"$SdkManager`" `"--sdk_root=$SdkRoot`" --licenses" | Out-Null
    & cmd.exe /c "`"$SdkManager`" `"--sdk_root=$SdkRoot`" `"platform-tools`" `"platforms;android-35`" `"build-tools;35.0.0`"" | Out-Host
    if ($LASTEXITCODE -ne 0) {
      throw "sdkmanager package installation failed with exit code $LASTEXITCODE"
    }
  }
}

$EscapedSdkRoot = $SdkRoot.Replace('\', '\\').Replace(':', '\:')
$LocalPropertiesPath = Join-Path $AndroidDir 'local.properties'
Set-Content -Path $LocalPropertiesPath -Value "sdk.dir=$EscapedSdkRoot`n" -Encoding Ascii

$GradlewBat = Join-Path $AndroidDir 'gradlew.bat'
$WrapperJar = Join-Path $AndroidDir 'gradle\wrapper\gradle-wrapper.jar'
if (-not ((Test-Path $GradlewBat) -and (Test-Path $WrapperJar))) {
  $GradleVersion = '8.11.1'
  $GradleBootstrapRoot = Join-Path $env:LOCALAPPDATA 'GradleBootstrap'
  $GradleBinExe = Join-Path $GradleBootstrapRoot "gradle-$GradleVersion\bin\gradle.bat"

  if (-not (Test-Path $GradleBinExe)) {
    if (-not (Test-Path $GradleBootstrapRoot)) {
      New-Item -ItemType Directory -Path $GradleBootstrapRoot -Force | Out-Null
    }
    $gradleUrl = "https://services.gradle.org/distributions/gradle-$GradleVersion-bin.zip"
    $gradleShaUrl = "$gradleUrl.sha256"
    $expectedSha256 = (Invoke-RestMethod -Uri $gradleShaUrl).Trim().ToLowerInvariant()
    $gradleZip = Join-Path $env:TEMP "gradle-$GradleVersion-bin.zip"

    Write-Host "[ensure-android-sdk] Downloading official Gradle $GradleVersion (SHA-256 verified)..."
    Invoke-WebRequest -Uri $gradleUrl -OutFile $gradleZip -UseBasicParsing
    $actualSha256 = (Get-FileHash -Path $gradleZip -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($actualSha256 -ne $expectedSha256) {
      Remove-Item -Path $gradleZip -Force -ErrorAction SilentlyContinue
      throw "SHA-256 mismatch for Gradle $GradleVersion. Expected $expectedSha256, got $actualSha256."
    }

    Expand-Archive -Path $gradleZip -DestinationPath $GradleBootstrapRoot -Force
    Remove-Item -Path $gradleZip -Force -ErrorAction SilentlyContinue
  }

  Write-Host "[ensure-android-sdk] Generating Gradle Wrapper $GradleVersion in android/..."
  Push-Location $AndroidDir
  try {
    & $GradleBinExe wrapper --gradle-version $GradleVersion --distribution-type bin --no-daemon | Out-Host
    if ($LASTEXITCODE -ne 0) {
      throw "Gradle wrapper generation failed with exit code $LASTEXITCODE"
    }
  } finally {
    Pop-Location
  }
}

Write-Host "[ensure-android-sdk] READY. ANDROID_HOME=$SdkRoot"
