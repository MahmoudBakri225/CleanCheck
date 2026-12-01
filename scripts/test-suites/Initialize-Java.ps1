if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
  $jdkRoot = Join-Path $env:ProgramFiles 'Java'
  $jdk = Get-ChildItem $jdkRoot -Directory -Filter 'jdk-*' -ErrorAction SilentlyContinue |
    Sort-Object Name -Descending | Select-Object -First 1
  if (-not $jdk) { throw 'A JDK is required. Install JDK 21 or newer and set JAVA_HOME.' }
  $env:JAVA_HOME = $jdk.FullName
}
if (-not (Test-Path (Join-Path $env:JAVA_HOME 'bin\javac.exe'))) {
  throw "JAVA_HOME does not point to a JDK: $env:JAVA_HOME"
}
Write-Host "Using JDK at $env:JAVA_HOME"

# Keep Maven's wrapper cache under the current user profile, not the sandbox drive root.
if (-not [string]::IsNullOrWhiteSpace($env:USERPROFILE)) {
  $userHomeOption = '-Duser.home=' + $env:USERPROFILE
  if ($env:MAVEN_OPTS -notmatch [regex]::Escape($userHomeOption)) { $env:MAVEN_OPTS = ($env:MAVEN_OPTS + ' ' + $userHomeOption).Trim() }
}
