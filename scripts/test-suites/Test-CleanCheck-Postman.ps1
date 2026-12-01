param([string]$BaseUrl = 'http://127.0.0.1:8181')
$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$collection = Join-Path $projectRoot 'postman\CleanCheck_Local_API.postman_collection.json'
$newman = Get-Command newman -ErrorAction SilentlyContinue
if (-not $newman) { throw 'Newman is not installed. Import the collection into Postman and run it there, or install Newman first.' }
& $newman.Source run $collection --env-var "baseUrl=$BaseUrl"
if ($LASTEXITCODE -ne 0) { throw "Postman collection failed with exit code $LASTEXITCODE." }
