$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
if (Test-Path build/core) { Remove-Item build/core -Recurse -Force }
New-Item -ItemType Directory -Force build/core | Out-Null
$src = Get-ChildItem core -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$argfile = Join-Path $root "build/core-sources.txt"
Set-Content -LiteralPath $argfile -Value $src -Encoding ascii
javac --release 17 -d build/core "@$argfile"
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$tests = Get-ChildItem core/src/test/java -Recurse -Filter *.java | Sort-Object Name
foreach ($test in $tests) {
 java -ea -cp build/core "skylyn.minecraft.core.$($test.BaseName)"
 if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}
Write-Host "Core passed: $($tests.Count)"
