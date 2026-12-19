param([string]$Gradle = "wrapper", [switch]$Offline)
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
$log = Join-Path $PSScriptRoot "build-host.log"
Start-Transcript -Path $log -Force
try {
  & java -version
  if ($LASTEXITCODE -ne 0) { throw "Java unavailable" }
  $gate = Join-Path $PSScriptRoot "tools/build_gate.py"
  $gateArgs = @($gate, "--gradle", $Gradle)
  if ($Offline) { $gateArgs += "--offline" }
  & python @gateArgs
  if ($LASTEXITCODE -ne 0) { throw "Build gate failed; do not install any prior JAR." }
  Write-Host "Build and JAR identity passed; runtime gate still pending."
} finally { Stop-Transcript }
