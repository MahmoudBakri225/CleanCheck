$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Initialize-Java.ps1')
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$maven = Join-Path $projectRoot 'mvnw.cmd'
$classes = @(
  'SourceDiscoveryTest','CleanCheckConfigTest','FixEngineUnitTest','ReviewFixesTest',
  'QualityScoreBoundaryTest','QualityScoreTest','CsvReportExporterTest',
  'BuiltInRulesTest','SecurityRulesTest','ManualCaseAutomationTest'
) -join ','
Push-Location $projectRoot
try {
  & $maven "-Dtest=$classes" test
  if ($LASTEXITCODE -ne 0) { throw "Unit test suite failed with exit code $LASTEXITCODE." }
} finally { Pop-Location }

