param([string]$Gradle = "wrapper", [switch]$Offline)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
$log = Join-Path $root "build-host.log"
Start-Transcript -Path $log -Force
try {
  & java -version
  if ($LASTEXITCODE -ne 0) { throw "Java unavailable" }
  $gate = Join-Path $root "tools/build_gate.py"
  $gateArgs = @($gate, "--gradle", $Gradle)
  if ($Offline) { $gateArgs += "--offline" }
  & python @gateArgs
  if ($LASTEXITCODE -ne 0) { throw "Build gate failed; do not install any prior JAR." }
  Write-Host "Build and JAR identity passed; runtime gate still pending."
} finally { Stop-Transcript }
