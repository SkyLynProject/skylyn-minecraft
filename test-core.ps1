$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
New-Item -ItemType Directory -Force build/core | Out-Null
$src = Get-ChildItem core -Recurse -Filter *.java | ForEach-Object { $_.FullName }
javac --release 17 -d build/core $src
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
foreach ($test in @("Smoke","LifecycleSmoke","MoveSmoke")) {
 java -cp build/core "skylyn.minecraft.core.$test"
 if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}
