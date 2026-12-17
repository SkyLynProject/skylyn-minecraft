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
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $valid = @()
    foreach ($jar in (Get-ChildItem build/libs -Filter *.jar)) {
      $zip = [IO.Compression.ZipFile]::OpenRead($jar.FullName)
      try {
        $entry = $zip.GetEntry("META-INF/neoforge.mods.toml")
        if ($null -eq $entry -or $null -eq $zip.GetEntry("skylyn/minecraft/host/SkyLynMod.class")) { continue }
        $reader = New-Object IO.StreamReader($entry.Open())
        try { $metadata = $reader.ReadToEnd() } finally { $reader.Dispose() }
        if ($metadata -match 'version="0\.1\.0-alpha\.59\.9"' -and $metadata -match 'modId="skylyn_minecraft"') { $valid += $jar }
      } finally { $zip.Dispose() }
    }
    if ($valid.Count -ne 1) { throw "Expected exactly one matching runtime jar." }
    $valid | Get-FileHash -Algorithm SHA256
    Write-Host "BUILD GATE PASSED: $($valid[0].FullName)"
    Write-Host "Runtime gate still pending."
  } finally { Pop-Location }
} finally { Stop-Transcript }
