param([string]$PresentationPath)
$ErrorActionPreference = 'Stop'
if ([string]::IsNullOrWhiteSpace($PresentationPath)) {
  $PresentationPath = Join-Path $PSScriptRoot '..\..\..\..\Project\CleanCheck_Presentation.pptx'
}
if (-not (Test-Path $PresentationPath)) { $PresentationPath = 'D:\Project\CleanCheck_Presentation.pptx' }
if (-not (Test-Path $PresentationPath)) { throw 'Pass -PresentationPath pointing to the presentation file.' }
$resolved = (Resolve-Path $PresentationPath).Path
Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [System.IO.Compression.ZipFile]::OpenRead($resolved)
try {
  $slides = @($archive.Entries | Where-Object { $_.FullName -match '^ppt/slides/slide[0-9]+\.xml$' })
  if ($slides.Count -ne 37) { throw "Expected 37 slides, found $($slides.Count)." }
  $texts = foreach ($slide in $slides) {
    $stream = $slide.Open()
    try {
      $reader = New-Object IO.StreamReader($stream)
      $xml = [xml]$reader.ReadToEnd()
      $ns = New-Object System.Xml.XmlNamespaceManager($xml.NameTable)
      $ns.AddNamespace('a','http://schemas.openxmlformats.org/drawingml/2006/main')
      @($xml.SelectNodes('//a:t',$ns) | ForEach-Object { $_.InnerText }) -join ' '
    } finally { $stream.Dispose() }
  }
  $allText = $texts -join ' '
  foreach ($required in @('CleanCheck','CODE TITANS','SECURITY','38')) {
    if ($allText -notmatch [regex]::Escape($required)) { throw "Presentation is missing expected text: $required" }
  }
  Write-Host "Presentation checks passed: $($slides.Count) slides; required project content found."
} finally { $archive.Dispose() }
