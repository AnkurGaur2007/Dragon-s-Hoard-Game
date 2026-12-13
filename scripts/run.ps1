# Run the built jar. No arguments: build if missing, then serve.
$ErrorActionPreference = "Stop"
Set-Location (Split-Path -Parent $PSScriptRoot)
$jar = "target/dragons-hoard.jar"
if ($args.Count -eq 0) {
  if (-not (Test-Path $jar)) {
    $mvn = if ($env:MVN) { $env:MVN } else { "mvn" }
    & $mvn -q -B package
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
  }
  $args = @("serve")
}
if (-not (Test-Path $jar)) { Write-Error "missing $jar; run scripts/qa.ps1 first"; exit 1 }
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME "bin/java.exe" } else { "java" }
& $java -jar $jar @args
exit $LASTEXITCODE
