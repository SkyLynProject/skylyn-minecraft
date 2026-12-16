# SkyLyn Minecraft - NeoForge 1.21.1 test environment launcher.
# Starts the local proxy bridge, then runs the requested Gradle task.
#
# Usage:
#   powershell -ExecutionPolicy Bypass -File .\tools\run-test-env.ps1 build
#   powershell -ExecutionPolicy Bypass -File .\tools\run-test-env.ps1 runServer
#   powershell -ExecutionPolicy Bypass -File .\tools\run-test-env.ps1 runClient

param(
    [Parameter(Mandatory = $true)][string]$Task,
    [string]$RewriteIp = "95.173.204.16"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$jdk = "C:/Users/haojun0823/.jdks/jdk-21.0.2"

# 1. Start the proxy bridge if port 17890 is not already listening.
$listening = Get-NetTCPConnection -LocalPort 17890 -State Listen -ErrorAction SilentlyContinue
if (-not $listening) {
    Write-Host "[env] starting proxy bridge (rewrite -> $RewriteIp)"
    $bridge = Start-Process -FilePath "python" `
        -ArgumentList @(
            "$root/tools/proxy_bridge.py",
            "--listen-port", "17890",
            "--upstream-port", "7890",
            "--rewrite-host", "maven.neoforged.net",
            "--rewrite-ip", $RewriteIp
        ) -PassThru -WindowStyle Hidden
    Start-Sleep -Seconds 2
    Write-Host "[env] bridge pid $($bridge.Id)"
} else {
    Write-Host "[env] proxy bridge already listening on 17890"
}

# 2. Run the Gradle task with JDK 21.
$env:JAVA_HOME = $jdk
Push-Location "$root/neoforge-1.21.1"
try {
    & ".\gradlew.bat" $Task "--no-daemon" "--console=plain"
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} finally {
    Pop-Location
}
