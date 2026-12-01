$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Initialize-Java.ps1')
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$maven = Join-Path $projectRoot 'mvnw.cmd'
Push-Location $projectRoot
try {
  & $maven '-Dtest=WebServerApiTest' test
  if ($LASTEXITCODE -ne 0) { throw "API integration test suite failed with exit code $LASTEXITCODE." }
} finally { Pop-Location }

