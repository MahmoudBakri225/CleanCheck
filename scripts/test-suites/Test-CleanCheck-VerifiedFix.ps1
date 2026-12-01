$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Initialize-Java.ps1')
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$maven = Join-Path $projectRoot 'mvnw.cmd'
Push-Location $projectRoot
try {
  & $maven '-Dtest=VerifiedFixAutomationTest' test
  if ($LASTEXITCODE -ne 0) { throw "Verified Fix automation suite failed with exit code $LASTEXITCODE." }
} finally { Pop-Location }
