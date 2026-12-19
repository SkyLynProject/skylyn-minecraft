param([string]$Gradle = "gradle")
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
$log = Join-Path $PSScriptRoot "build-host.log"
Start-Transcript -Path $log -Force
try {
  & java -version
  if ($LASTEXITCODE -ne 0) { throw "Java unavailable" }
  & (Join-Path $PSScriptRoot "test-core.ps1")
  if ($LASTEXITCODE -ne 0) { throw "Core tests failed" }
  if (-not (Get-Command $Gradle -ErrorAction SilentlyContinue)) {
    throw "Install JDK 21 and Gradle 8.12.1, or pass -Gradle with its full executable path."
  }
  Push-Location (Join-Path $PSScriptRoot "neoforge-1.21.1")
  try {
    & $Gradle --version
    if ($LASTEXITCODE -ne 0) { throw "Gradle unavailable" }
    & $Gradle clean build --stacktrace --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Host build failed; do not install any previous jar." }
    & python (Join-Path $PSScriptRoot "tools/build_gate.py") --verify-only
    if ($LASTEXITCODE -ne 0) { throw "Runtime JAR identity validation failed." }
    Write-Host "Runtime gate still pending."
  } finally { Pop-Location }
} finally { Stop-Transcript }
